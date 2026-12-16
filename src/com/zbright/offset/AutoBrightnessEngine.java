package com.zbright.offset;

import android.content.Context;
import android.database.ContentObserver;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * 自动亮度引擎：读环境光 → 在系统曲线上取值 → 叠加偏移 → 渐变写入。
 */
public class AutoBrightnessEngine implements SensorEventListener {

    public interface Listener {
        void onState(float lux, int base, int target, int written, boolean outdoor, int nightSub);
    }

    /** 界面订阅用，服务不依赖它 */
    public static volatile Listener listener;

    private final Context ctx;
    private final BrightnessCurve curve;
    private final SensorManager sm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Handler anim = new Handler(Looper.getMainLooper());

    private volatile float smooth = -1f;
    private int lastTarget = -1;
    private int lastWritten = -1;
    private volatile int curBase = -1;
    private volatile int curNightSub = 0;
    
    private volatile boolean outdoorOn = false;
    /** 连续同向判定次数，避免一道车灯/闪光就让亮度顶到最大 */
    private int outdoorStreak = 0;
    private static final int OUTDOOR_CONFIRM = 3;
    private volatile boolean running = false;
    private long lastPublish = 0L;

    private int animFrom;
    private int animTo;
    private int animFrame;
    /** 自己正在推渐变时不接管外部写入 */
    private volatile boolean animating = false;
    private ContentObserver brightObserver;
    /** 手动改亮度的瞬间值，避免被自己的写盘覆盖掉 */
    private volatile int manualValue = -1;
    /** 手动调整前后的静默期，这期间不写盘（防止插一帧导致闪） */
    private volatile long holdUntil = 0L;

    /** 用户手动改亮度后的接管：把手动值换算成偏移量存下来 */
    private final Runnable adoptTask = new Runnable() {
        @Override
        public void run() {
            adoptExternal();
        }
    };

    public AutoBrightnessEngine(Context ctx, BrightnessCurve curve) {
        this.ctx = ctx.getApplicationContext();
        this.curve = curve;
        this.sm = (SensorManager) this.ctx.getSystemService(Context.SENSOR_SERVICE);
    }

    public boolean isRunning() {
        return running;
    }

    public void start() {
        if (running) return;
        running = true;
        if (sm != null) {
            try {
                Sensor s = sm.getDefaultSensor(Sensor.TYPE_LIGHT);
                if (s != null) sm.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL);
            } catch (Throwable ignored) {
            }
        }
        ui.removeCallbacks(modeGuard);
        ui.post(modeGuard);
        watchBrightness();
        evaluate();
        ui.removeCallbacks(timeTick);
        ui.postDelayed(timeTick, 15000);
    }

    /** 息屏时暂停，避免锁屏期间反复写 setting */
    public void pause() {
        running = false;
        animating = false;
        anim.removeCallbacks(tick);
        ui.removeCallbacks(timeTick);
        ui.removeCallbacks(adoptTask);
        unwatchBrightness();
        if (sm != null) {
            try {
                sm.unregisterListener(this);
            } catch (Throwable ignored) {
            }
        }
    }

    /** 监听 SCREEN_BRIGHTNESS：别人（手动滑条 / 系统设置 / 系统自动亮度）改了，就跟过去 */
    private void watchBrightness() {
        if (brightObserver != null) return;
        brightObserver = new ContentObserver(ui) {
            @Override
            public void onChange(boolean selfChange) {
                if (!running) return;
                manualValue = readCurrent();
                // 不是自己写的：立刻停掉渐变并短暂封锁写盘，避免拖滑条时被插一帧
                if (lastWritten < 0 || Math.abs(manualValue - lastWritten) > 2) {
                    anim.removeCallbacks(tick);
                    animating = false;
                    holdUntil = SystemClock.elapsedRealtime() + 600L;
                }
                ui.removeCallbacks(adoptTask);
                ui.postDelayed(adoptTask, 250);
            }
        };
        try {
            ctx.getContentResolver().registerContentObserver(
                    Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                    false, brightObserver);
        } catch (Throwable t) {
            brightObserver = null;
        }
    }

    private void unwatchBrightness() {
        if (brightObserver == null) return;
        try {
            ctx.getContentResolver().unregisterContentObserver(brightObserver);
        } catch (Throwable ignored) {
        }
        brightObserver = null;
    }

    /**
     * 手动亮度优先：外部写入的值直接反推成偏移量存起来，曲线（基准）不动，
     * 之后仍按"曲线 + 新的偏移量"接管，不会把手动调整拉回去。
     */
    /**
     * 手动亮度优先：外部写入的值直接反推成偏移量存起来，曲线（基准）不动，
     * 之后仍按"曲线 + 新的偏移量"接管。
     * 关键：这里**不写盘**——手动值就是用户要的亮度，写一次就会闪一下。
     * 只把引擎自己的状态对齐到这个值，后续环境光变化才继续按曲线走。
     */
    private void adoptExternal() {
        if (!running) return;
        if (curBase <= 0) return;
        int cur = manualValue >= 0 ? manualValue : readCurrent();
        manualValue = -1;
        if (lastWritten >= 0 && Math.abs(cur - lastWritten) <= 2) return; // 自己写的
        // 户外高亮期间目标是上限，手动值没有偏移量语义，不接管
        if (outdoorOn) return;
        int lim = Math.max(60, curve.settingMax / 4);
        int want = cur + curNightSub - curBase;
        if (want > lim) want = lim;
        if (want < -lim) want = -lim;
        // 立刻停掉可能还在跑的渐变，否则帧动画会把手动值顶掉
        anim.removeCallbacks(tick);
        animating = false;
        if (Math.abs(want - OffsetStore.getOffset(ctx)) > 1) {
            OffsetStore.setOffset(ctx, want);
        }
        // 认可屏上的手动值，不重写：lastWritten/lastTarget 都对齐它，避免下一拍又渐变一次
        int stored = OffsetStore.getOffset(ctx);
        lastWritten = cur;
        lastTarget = clamp(curBase + stored - curNightSub);
        publish();
    }

    public void stop() {
        pause();
        ui.removeCallbacks(modeGuard);
        if (outdoorOn) {
            outdoorOn = false;
            OutdoorMode.exitHbm(ctx);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!running) return;
        float raw = event.values[0];
        if (raw < 0f) return;
        if (smooth < 0f) {
            smooth = raw;
        } else {
            smooth = smooth * 0.85f + raw * 0.15f;
        }
        evaluate();
        publish();
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    /** 立刻按当前环境光重算一次 */
    public void evaluate() {
        if (smooth < 0f) return;
        if (SystemClock.elapsedRealtime() < holdUntil) return; // 手动调整静默期，不插写盘
        int base = curve.luxToSetting(smooth);
        curBase = base;

        // 夜间直接在"曲线 + 偏移"的基础上再减一个固定量（默认 90），不用百分比系数
        curNightSub = NightSchedule.currentSubtract(ctx);

        // 户外高亮优先级最高：强光下直接顶到 setting 上限
        boolean want = OutdoorMode.decide(ctx, smooth, outdoorOn);
        if (want != outdoorOn) {
            if (++outdoorStreak >= OUTDOOR_CONFIRM) {
                outdoorOn = want;
                outdoorStreak = 0;
                if (outdoorOn) OutdoorMode.enterHbm(ctx);
                else OutdoorMode.exitHbm(ctx);
            }
        } else {
            outdoorStreak = 0;
        }
        int target;
        if (outdoorOn) {
            target = curve.settingMax;
        } else {
            target = clamp(base + OffsetStore.getOffset(ctx) - curNightSub);
        }
        if (lastTarget >= 0 && Math.abs(target - lastTarget) < Math.max(1, curve.settingMax / 100)) {
            return;
        }
        lastTarget = target;
        aim(target);
    }

    private int clamp(int v) {
        if (v < curve.settingMin) return curve.settingMin;
        if (v > curve.settingMax) return curve.settingMax;
        return v;
    }

    private int readCurrent() {
        try {
            return Settings.System.getInt(ctx.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, curve.settingMax / 2);
        } catch (Throwable t) {
            return curve.settingMax / 2;
        }
    }

    private void aim(int target) {
        anim.removeCallbacks(tick);
        animFrom = lastWritten >= 0 ? lastWritten : readCurrent();
        animTo = target;
        animFrame = 0;
        if (animFrom == animTo) {
            animating = false;
            write(animTo);
            return;
        }
        animating = true;
        anim.post(tick);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            animFrame++;
            final int total = 10;
            float t = Math.min(1f, animFrame / (float) total);
            float eased = 1f - (1f - t) * (1f - t);
            int v = Math.round(animFrom + (animTo - animFrom) * eased);
            write(v);
            if (animFrame < total) {
                anim.postDelayed(this, 35);
            } else {
                animating = false;
            }
        }
    };

    private void write(int v) {
        if (v == lastWritten) return;
        lastWritten = v;
        manualValue = -1;
        try {
            Settings.System.putInt(ctx.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, v);
        } catch (Throwable ignored) {
        }
    }

    /**
     * 定时复核。环境光没变化时不会有传感器回调，
     * 但 22:00 到点、以及过渡段里系数每分钟都在变，必须靠这个定时器把新值推下去。
     */
    private final Runnable timeTick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            evaluate();
            publish();
            ui.postDelayed(this, 30000);
        }
    };

    /** 有人把系统自动亮度重新打开时，拉回手动模式 */
    private final Runnable modeGuard = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            try {
                int mode = Settings.System.getInt(ctx.getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                if (mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                    Settings.System.putInt(ctx.getContentResolver(),
                            Settings.System.SCREEN_BRIGHTNESS_MODE,
                            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                    lastTarget = -1;
                    evaluate();
                }
            } catch (Throwable ignored) {
            }
            ui.postDelayed(this, 4000);
        }
    };

    private void publish() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastPublish < 400L) return;
        lastPublish = now;
        Listener l = listener;
        if (l != null) {
            l.onState(smooth, curBase, lastTarget, lastWritten, outdoorOn, curNightSub);
        }
    }
}

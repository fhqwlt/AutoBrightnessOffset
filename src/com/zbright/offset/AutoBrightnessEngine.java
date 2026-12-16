package com.zbright.offset;

import android.content.Context;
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
        evaluate();
        ui.removeCallbacks(timeTick);
        ui.postDelayed(timeTick, 15000);
    }

    /** 息屏时暂停，避免锁屏期间反复写 setting */
    public void pause() {
        running = false;
        anim.removeCallbacks(tick);
        ui.removeCallbacks(timeTick);
        if (sm != null) {
            try {
                sm.unregisterListener(this);
            } catch (Throwable ignored) {
            }
        }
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
            write(animTo);
            return;
        }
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
            if (animFrame < total) anim.postDelayed(this, 35);
        }
    };

    private void write(int v) {
        if (v == lastWritten) return;
        lastWritten = v;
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

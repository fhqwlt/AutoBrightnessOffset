package com.zbright.offset;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;

/**
 * 无障碍服务在这里只承担"常驻 + 开机自动启动"的载体作用，
 * 不读取、不操作任何界面内容。真正的亮度写入走 WRITE_SETTINGS。
 */
public class BrightnessService extends AccessibilityService {

    private static volatile BrightnessService instance;

    public static BrightnessService peek() {
        return instance;
    }

    private BrightnessCurve curve;
    private AutoBrightnessEngine engine;
    private BroadcastReceiver screenRx;
    private boolean screenOn = true;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        curve = new BrightnessCurve(this);
        registerScreenReceiver();
        if (OffsetStore.isEnabled(this)) {
            startEngine();
        }
    }

    public void applyEnabled(boolean on) {
        OffsetStore.setEnabled(this, on);
        if (on) {
            startEngine();
        } else {
            stopEngine();
        }
    }

    /** 偏移量变化后立即重算；若此前因缺权限没起来，这里补启动 */
    public void reapply() {
        if (engine == null) {
            if (OffsetStore.isEnabled(this)) startEngine();
            return;
        }
        engine.evaluateNow();
    }

    private void startEngine() {
        if (curve == null) curve = new BrightnessCurve(this);
        if (!Settings.System.canWrite(this)) return;
        if (engine == null) engine = new AutoBrightnessEngine(this, curve);
        try {
            Settings.System.putInt(getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        } catch (Throwable ignored) {
        }
        if (screenOn) {
            engine.start();
        } else {
            engine.pause();
        }
    }

    private void stopEngine() {
        if (engine != null) {
            engine.stop();
            engine = null;
        }
    }

    private void registerScreenReceiver() {
        if (screenRx != null) return;
        screenRx = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                String a = i.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                    screenOn = false;
                    if (engine != null) engine.pause();
                } else if (Intent.ACTION_SCREEN_ON.equals(a)) {
                    screenOn = true;
                    if (engine != null) engine.start();
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        try {
            registerReceiver(screenRx, f);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 不需要任何界面事件
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (instance == this) instance = null;
        stopEngine();
        if (screenRx != null) {
            try {
                unregisterReceiver(screenRx);
            } catch (Throwable ignored) {
            }
            screenRx = null;
        }
        return super.onUnbind(intent);
    }
}

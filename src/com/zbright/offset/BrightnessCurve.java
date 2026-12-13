package com.zbright.offset;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;

/**
 * 从 framework 资源里读出手机自己的自动亮度曲线：
 *   config_autoBrightnessLevels          环境光断点(lux, 升序)
 *   config_autoBrightnessLcdBacklightValues  对应的 setting 目标值(0..settingMax)
 *
 * 读不到时退回一条通用曲线，形态接近 AOSP 默认。
 * 注意：这里算出来的是 setting 域的值，写进 SCREEN_BRIGHTNESS 后
 * 系统仍会用它自己的 setting→背光映射曲线，所以"按手机曲线"这一层永远成立。
 */
public final class BrightnessCurve {

    public final int settingMax;
    public final int settingMin;
    public final boolean fromSystem;
    public final int levelCount;

    private final float[] xs;
    private final float[] ys;

    public BrightnessCurve(Context ctx) {
        Resources res = ctx.getResources();

        int max = cfgInt(res, "config_screenBrightnessSettingMaximum", 255);
        int min = cfgInt(res, "config_screenBrightnessSettingMinimum", 1);
        settingMax = Math.max(2, max);
        settingMin = Math.max(1, Math.min(min, settingMax - 1));

        float[] levels = fArr(res, "config_autoBrightnessLevels");
        int[] back = iArr(res, "config_autoBrightnessLcdBacklightValues");

        boolean ok = levels != null && levels.length > 0 && back != null && back.length >= 2;
        if (ok) {
            int n = levels.length;
            levelCount = n;
            if (back.length >= n + 2) {
                // AOSP 语义：back 比 levels 多出首尾各一个
                xs = new float[n + 2];
                ys = new float[n + 2];
                xs[0] = 0f;
                ys[0] = back[0];
                for (int i = 0; i < n; i++) {
                    xs[i + 1] = levels[i];
                    ys[i + 1] = back[i + 1];
                }
                xs[n + 1] = 200000f;
                ys[n + 1] = back[n + 1];
            } else {
                // 一一对应
                xs = new float[n];
                ys = new float[n];
                for (int i = 0; i < n; i++) {
                    xs[i] = levels[i];
                    ys[i] = back[Math.min(i, back.length - 1)];
                }
            }
            fromSystem = true;
        } else {
            levelCount = 0;
            xs = new float[]{0f, 5f, 20f, 50f, 150f, 400f, 1000f, 3000f, 10000f, 200000f};
            ys = new float[]{
                    settingMin,
                    settingMax * 0.06f,
                    settingMax * 0.12f,
                    settingMax * 0.20f,
                    settingMax * 0.36f,
                    settingMax * 0.54f,
                    settingMax * 0.72f,
                    settingMax * 0.86f,
                    settingMax * 0.95f,
                    settingMax
            };
            fromSystem = false;
        }

        for (int i = 0; i < ys.length; i++) {
            if (ys[i] < settingMin) ys[i] = settingMin;
            if (ys[i] > settingMax) ys[i] = settingMax;
        }
        // 确保 xs 严格递增，避免插值除零
        for (int i = 1; i < xs.length; i++) {
            if (xs[i] <= xs[i - 1]) xs[i] = xs[i - 1] + 0.001f;
        }
    }

    /** 环境光 → setting 域基础亮度 */
    public int luxToSetting(float lux) {
        if (lux < 0f) lux = 0f;
        int last = xs.length - 1;
        if (lux <= xs[0]) return Math.round(ys[0]);
        if (lux >= xs[last]) return Math.round(ys[last]);
        int i = 0;
        while (i < last && xs[i + 1] <= lux) i++;
        if (i >= last) return Math.round(ys[last]);
        float span = xs[i + 1] - xs[i];
        float t = span <= 0f ? 0f : (lux - xs[i]) / span;
        float v = ys[i] + t * (ys[i + 1] - ys[i]);
        return Math.round(v);
    }

    private static int cfgInt(Resources res, String name, int def) {
        try {
            int id = res.getIdentifier(name, "integer", "android");
            if (id == 0) return def;
            return res.getInteger(id);
        } catch (Throwable t) {
            return def;
        }
    }

    private static float[] fArr(Resources res, String name) {
        TypedArray ta = null;
        try {
            int id = res.getIdentifier(name, "array", "android");
            if (id == 0) return null;
            ta = res.obtainTypedArray(id);
            int n = ta.length();
            if (n == 0) return null;
            float[] out = new float[n];
            for (int i = 0; i < n; i++) out[i] = ta.getFloat(i, 0f);
            return out;
        } catch (Throwable t) {
            return null;
        } finally {
            if (ta != null) ta.recycle();
        }
    }

    private static int[] iArr(Resources res, String name) {
        TypedArray ta = null;
        try {
            int id = res.getIdentifier(name, "array", "android");
            if (id == 0) return null;
            ta = res.obtainTypedArray(id);
            int n = ta.length();
            if (n == 0) return null;
            int[] out = new int[n];
            for (int i = 0; i < n; i++) out[i] = ta.getInt(i, 0);
            return out;
        } catch (Throwable t) {
            return null;
        } finally {
            if (ta != null) ta.recycle();
        }
    }
}

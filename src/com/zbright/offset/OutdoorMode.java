package com.zbright.offset;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

/**
 * 户外高亮：环境光超过阈值时把 setting 顶到上限，回到室内自动回落。
 * 用迟滞（进入阈值 / 退出阈值不同）避免在临界光线下反复横跳。
 */
public final class OutdoorMode {

    private static final String PREF = "brightness_outdoor";
    private static final String K_ENABLED = "o_enabled";
    private static final String K_INDEX = "o_index";

    /** 可选阈值（lux），滑条按序号选，避免线性滑条跨度太大不好点 */
    public static final int[] LEVELS = {
            500, 800, 1200, 2000, 3000, 4000, 6000, 8000, 12000, 16000, 24000
    };
    public static final int DEFAULT_INDEX = 5;      // 4000 lux
    /** 退出阈值 = 进入阈值 × RATIO，防止在临界值上抖动 */
    private static final float RATIO = 0.8f;

    private OutdoorMode() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context c) {
        return sp(c).getBoolean(K_ENABLED, true);
    }

    public static void setEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean(K_ENABLED, v).apply();
    }

    public static int index(Context c) {
        int i = sp(c).getInt(K_INDEX, DEFAULT_INDEX);
        if (i < 0) i = 0;
        if (i > LEVELS.length - 1) i = LEVELS.length - 1;
        return i;
    }

    public static void setIndex(Context c, int i) {
        if (i < 0) i = 0;
        if (i > LEVELS.length - 1) i = LEVELS.length - 1;
        sp(c).edit().putInt(K_INDEX, i).apply();
    }

    public static int threshold(Context c) {
        return LEVELS[index(c)];
    }

    /**
     * @param wasMax 上一轮是否已经处于高亮状态
     * @return 本轮是否该顶到最大亮度
     */
    public static boolean decide(Context c, float lux, boolean wasMax) {
        if (!isEnabled(c)) return false;
        int th = threshold(c);
        if (wasMax) return lux > th * RATIO;
        return lux >= th;
    }

    public static String label(int i) {
        int v = LEVELS[Math.max(0, Math.min(i, LEVELS.length - 1))];
        if (v >= 1000) {
            return (v % 1000 == 0 ? String.valueOf(v / 1000) : String.format("%.1f", v / 1000f)) + "k lux";
        }
        return v + " lux";
    }

    // ---- 激发亮度（HBM）尽力而为 ----
    // 真正的 HBM（背光 > 1.0、峰值 nits）由 DisplayPowerController 内部按环境光决定，
    // 第三方应用没有公开接口。能做的是：把厂商的阳光屏/HBM 开关推到"允许"，
    // 让系统的 HBM 判定不被这个开关挡住；退出户外时还原成原来的值。
    private static final String KEY_HBM = "hbm_switch_state";
    private static final String K_HBM_SAVED = "o_hbm_saved";

    private static int readSysInt(Context c, String key) {
        try {
            return Settings.System.getInt(c.getContentResolver(), key, Integer.MIN_VALUE);
        } catch (Throwable t) {
            return Integer.MIN_VALUE;
        }
    }

    public static void enterHbm(Context c) {
        int old = readSysInt(c, KEY_HBM);
        if (old == Integer.MIN_VALUE) return;          // 这台机器没有这个开关
        sp(c).edit().putInt(K_HBM_SAVED, old).apply();
        if (old != 1) {
            try {
                Settings.System.putInt(c.getContentResolver(), KEY_HBM, 1);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void exitHbm(Context c) {
        int saved = sp(c).getInt(K_HBM_SAVED, Integer.MIN_VALUE);
        if (saved == Integer.MIN_VALUE) return;
        sp(c).edit().remove(K_HBM_SAVED).apply();
        try {
            Settings.System.putInt(c.getContentResolver(), KEY_HBM, saved);
        } catch (Throwable ignored) {
        }
    }
}

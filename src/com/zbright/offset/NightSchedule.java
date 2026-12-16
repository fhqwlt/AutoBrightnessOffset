package com.zbright.offset;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;

import java.util.Calendar;

/**
 * 夜间时段调光：夜间在"曲线 + 偏移"的基础上，再往更暗的方向减一个固定量。
 * 不用百分比系数，减多少就是多少，写在明面上好判断。
 * 两端各用 RAMP_MIN 分钟做线性过渡，避免 22:00 整点画面突然暗一截。
 */
public final class NightSchedule {

    private static final String PREF = "brightness_night";
    private static final String K_ENABLED = "n_enabled";
    private static final String K_START = "n_start";
    private static final String K_END = "n_end";
    private static final String K_SUB = "n_sub";
    private static final String K_THEME = "n_theme";

    /** 夜间主题：0=跟随夜间压暗时段，1=始终开启，2=始终关闭 */
    public static final int THEME_FOLLOW = 0;
    public static final int THEME_ON = 1;
    public static final int THEME_OFF = 2;

    /** 夜间窗口两端的过渡时长（分钟） */
    public static final int RAMP_MIN = 40;
    /** 默认夜间再减多少（setting 单位） */
    public static final int DEFAULT_SUB = 90;
    /** 旧版本的上限，仅作兜底 */
    private static final int MAX_SUB = 400;

    private static int sMaxSub = 0;

    /**
     * 夜间再减的上限：与偏移量滑条同量程（settingMax ÷ 4，本机 511），
     * 曲线修正后基础亮度到了 400~2047，原来 0~400 的行程不够用了。
     */
    public static int maxSub(Context c) {
        if (sMaxSub == 0) {
            int max = 2047;
            try {
                Resources res = c.getResources();
                int id = res.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android");
                if (id != 0) max = res.getInteger(id);
            } catch (Throwable ignored) {
            }
            if (max < 2) max = 2047;
            sMaxSub = Math.max(60, max / 4);
        }
        return sMaxSub;
    }

    private NightSchedule() {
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

    public static int startHour(Context c) {
        return clampHour(sp(c).getInt(K_START, 22));
    }

    public static void setStartHour(Context c, int v) {
        sp(c).edit().putInt(K_START, clampHour(v)).apply();
    }

    public static int endHour(Context c) {
        return clampHour(sp(c).getInt(K_END, 7));
    }

    public static void setEndHour(Context c, int v) {
        sp(c).edit().putInt(K_END, clampHour(v)).apply();
    }

    /** 夜间再减多少，0~maxSub() */
    public static int subtract(Context c) {
        int v = sp(c).getInt(K_SUB, DEFAULT_SUB);
        int max = maxSub(c);
        if (v < 0) v = 0;
        if (v > max) v = max;
        return v;
    }

    public static void setSubtract(Context c, int v) {
        int max = maxSub(c);
        if (v < 0) v = 0;
        if (v > max) v = max;
        sp(c).edit().putInt(K_SUB, v).apply();
    }

    /**
     * 当前该减多少（已含两端过渡）。0 = 不减。
     */
    public static int currentSubtract(Context c) {
        return Math.round(subtract(c) * depth(c));
    }

    /** 夜间压暗的深度 0..1，1 表示完全进入夜间 */
    public static float depth(Context c) {
        if (!isEnabled(c)) return 0f;
        int s = startHour(c) * 60;
        int e = endHour(c) * 60;
        if (s == e) return 0f;                        // 起止相同视为关闭
        int len = ((e - s) + 1440) % 1440;             // 夜间窗口分钟数（可跨零点）
        int x = ((nowMinutes() - s) + 1440) % 1440;    // 距夜间开始多久
        if (x >= len) return 0f;                       // 白天
        float ramp = Math.min(RAMP_MIN, Math.max(1f, len / 4f));
        float d = Math.min(1f, Math.min(x / ramp, (len - x) / ramp));
        if (d < 0f) d = 0f;
        return d;
    }

    public static int themeMode(Context c) {
        int v = sp(c).getInt(K_THEME, THEME_FOLLOW);
        if (v < 0 || v > 2) v = THEME_FOLLOW;
        return v;
    }

    public static void setThemeMode(Context c, int v) {
        if (v < 0 || v > 2) v = THEME_FOLLOW;
        sp(c).edit().putInt(K_THEME, v).apply();
    }

    /** 界面现在该不该用黑色主题 */
    public static boolean isDarkUiNow(Context c) {
        switch (themeMode(c)) {
            case THEME_ON:
                return true;
            case THEME_OFF:
                return false;
            default:
                return isNightNow(c);
        }
    }

    /** 当前是否已进入夜间窗口（含过渡段） */
    public static boolean isNightNow(Context c) {
        return depth(c) > 0.001f;
    }

    public static String rangeText(Context c) {
        return hm(startHour(c)) + " – " + hm(endHour(c));
    }

    public static String hm(int hour) {
        return (hour < 10 ? "0" : "") + hour + ":00";
    }

    public static int nowMinutes() {
        Calendar cal = Calendar.getInstance();
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
    }

    private static int clampHour(int h) {
        if (h < 0) return 0;
        if (h > 23) return 23;
        return h;
    }
}

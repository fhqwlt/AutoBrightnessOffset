package com.zbright.offset;

import android.content.Context;
import android.content.SharedPreferences;

/** 极简配置存储：偏移量 + 总开关。 */
public final class OffsetStore {

    private static final String PREF = "brightness_offset";
    private static final String K_OFFSET = "offset";
    private static final String K_ENABLED = "enabled";

    private OffsetStore() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static int getOffset(Context c) {
        return sp(c).getInt(K_OFFSET, 0);
    }

    public static void setOffset(Context c, int v) {
        sp(c).edit().putInt(K_OFFSET, v).apply();
    }

    public static boolean isEnabled(Context c) {
        return sp(c).getBoolean(K_ENABLED, true);
    }

    public static void setEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean(K_ENABLED, v).apply();
    }
}

package com.zbright.offset;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.CompoundButton;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

public class MainActivity extends Activity implements SeekBar.OnSeekBarChangeListener {

    private TextView tvCurve;
    private TextView tvRange;
    private TextView tvLive;
    private TextView tvPerm;
    private TextView tvAcc;
    private TextView tvOffset;
    private SeekBar sb;
    private Switch sw;

    private Switch swNight;
    private SeekBar sbNightPercent;
    private SeekBar sbNightStart;
    private SeekBar sbNightEnd;
    private TextView tvNightPercent;
    private TextView tvNightStart;
    private TextView tvNightEnd;
    private TextView tvNightNow;

    private Switch swOutdoor;
    private SeekBar sbOutdoor;
    private TextView tvOutdoorThreshold;
    private TextView tvOutdoorNow;
    private float lastLux = -1f;
    private boolean lastOutdoor = false;
    private int lastNightSub = 0;

    private BrightnessCurve curve;
    /** 偏移上下限，按机型 setting 域动态缩放（8~2047 的机器不能用固定 ±100） */
    private int lim;
    /** 初始化期间不要因为 setProgress 触发写盘和重算 */
    private boolean binding = true;
    /** 夜间压暗生效时，界面跟着换黑底主题 */
    private boolean darkUi;
    private RadioGroup rgNightTheme;
    private ScrollView svRoot;
    /** 主题切换要重建界面：记「锚点子项 + 子项内偏移」，比记绝对 scrollY 稳 */
    private static int sAnchorChild = -1;
    private static int sAnchorOffset = 0;
    /** 正在拖滑条 / 拖完后待切主题 */
    private boolean dragging;
    private boolean pendingTheme;

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 整窗渐变底：深色近黑蓝，浅色浅灰白 */
    private void applySkin() {
        if (svRoot == null) return;
        svRoot.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                darkUi ? new int[]{0xFF0B1017, 0xFF121A26}
                       : new int[]{0xFFF7F9FC, 0xFFE6ECF4}));
        tintControls();
    }

    /** 厂商主题会给 Switch / SeekBar 上橙色，这里强制统一成蓝 */
    private void tintControls() {
        int acc = darkUi ? 0xFF5B9BFF : 0xFF2F7BEA;
        int track = darkUi ? 0x665B9BFF : 0x552F7BEA;
        ColorStateList accList = ColorStateList.valueOf(acc);
        ColorStateList trackList = ColorStateList.valueOf(track);
        ColorStateList baseList = ColorStateList.valueOf(darkUi ? 0x33FFFFFF : 0x1F000000);
        Switch[] switches = new Switch[]{sw, swNight, swOutdoor};
        for (Switch s : switches) {
            if (s == null) continue;
            if (s.getThumbDrawable() != null) s.getThumbDrawable().setTintList(accList);
            if (s.getTrackDrawable() != null) s.getTrackDrawable().setTintList(trackList);
        }
        SeekBar[] bars = new SeekBar[]{sb, sbNightPercent, sbNightStart, sbNightEnd, sbOutdoor};
        for (SeekBar b : bars) {
            if (b == null) continue;
            b.setProgressTintList(accList);
            b.setThumbTintList(accList);
            b.setProgressBackgroundTintList(baseList);
        }
    }

    private int cText() {
        return darkUi ? 0xFFE9F0F8 : 0xFF16202B;
    }

    private int cSub() {
        return darkUi ? 0xFF8C99AB : 0xFF5D6B7A;
    }

    /**
     * 厂商主题（Flyme）会给 TextView 套自己的偏暖字色，textColorPrimary 被忽略。
     * 这里把没被业务代码着色的文字统一刷成主题正文/次要色；绿红蓝这类状态色保留。
     */
    private void recolorTexts(View v) {
        if (v instanceof android.widget.TextView) {
            android.widget.TextView t = (android.widget.TextView) v;
            int cur = t.getCurrentTextColor();
            boolean state = cur == cGreen() || cur == cRed() || cur == cBlue() || cur == cOrange();
            if (!state) {
                float big = 15f * getResources().getDisplayMetrics().scaledDensity;
                t.setTextColor(t.getTextSize() >= big ? cText() : cSub());
            }
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup gp = (ViewGroup) v;
            for (int i = 0; i < gp.getChildCount(); i++) recolorTexts(gp.getChildAt(i));
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        darkUi = NightSchedule.isDarkUiNow(this);
        setTheme(darkUi ? R.style.AppThemeDark : R.style.AppTheme);
        super.onCreate(b);
        setContentView(R.layout.activity_main);

        curve = new BrightnessCurve(this);

        tvCurve = (TextView) findViewById(R.id.tvCurve);
        tvRange = (TextView) findViewById(R.id.tvRange);
        tvLive = (TextView) findViewById(R.id.tvLive);
        tvPerm = (TextView) findViewById(R.id.tvPerm);
        tvAcc = (TextView) findViewById(R.id.tvAcc);
        tvOffset = (TextView) findViewById(R.id.tvOffset);
        sb = (SeekBar) findViewById(R.id.sbOffset);
        sw = (Switch) findViewById(R.id.swEnabled);

        swNight = (Switch) findViewById(R.id.swNight);
        sbNightPercent = (SeekBar) findViewById(R.id.sbNightPercent);
        sbNightStart = (SeekBar) findViewById(R.id.sbNightStart);
        sbNightEnd = (SeekBar) findViewById(R.id.sbNightEnd);
        tvNightPercent = (TextView) findViewById(R.id.tvNightPercent);
        tvNightStart = (TextView) findViewById(R.id.tvNightStart);
        tvNightEnd = (TextView) findViewById(R.id.tvNightEnd);
        tvNightNow = (TextView) findViewById(R.id.tvNightNow);

        swOutdoor = (Switch) findViewById(R.id.swOutdoor);
        sbOutdoor = (SeekBar) findViewById(R.id.sbOutdoor);
        tvOutdoorThreshold = (TextView) findViewById(R.id.tvOutdoorThreshold);
        tvOutdoorNow = (TextView) findViewById(R.id.tvOutdoorNow);

        Button btnPerm = (Button) findViewById(R.id.btnPerm);
        Button btnAcc = (Button) findViewById(R.id.btnAcc);

        svRoot = (ScrollView) findViewById(R.id.scrollRoot);
        applySkin();
        recolorTexts(svRoot);
        TextView btnSet = (TextView) findViewById(R.id.btnSettings);
        if (btnSet != null) {
            btnSet.setTextColor(darkUi ? 0xFF5B9BFF : 0xFF2F7BEA);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(12));
            g.setColor(darkUi ? 0x14FFFFFF : 0xCCFFFFFF);
            g.setStroke(Math.max(1, dp(1)), darkUi ? 0x2BFFFFFF : 0x1F000000);
            btnSet.setBackground(g);
            btnSet.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                }
            });
        }
        rgNightTheme = (RadioGroup) findViewById(R.id.rgNightTheme);
        rgNightTheme.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                if (binding) return;
                int mode = modeOf(checkedId);
                if (NightSchedule.themeMode(MainActivity.this) == mode) return;
                NightSchedule.setThemeMode(MainActivity.this, mode);
                needThemeSwitch();
            }
        });
        if (sAnchorChild >= 0) {
            svRoot.setAlpha(0f);
            restoreScrollAnchor();
        }

        btnPerm.setOnClickListener(v -> {
            Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            try {
                startActivity(i);
            } catch (Throwable ignored) {
            }
        });

        btnAcc.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } catch (Throwable ignored) {
            }
        });

        lim = Math.max(60, curve.settingMax / 4);
        sb.setMax(lim * 2);
        sb.setOnSeekBarChangeListener(this);

        sbNightPercent.setMax(NightSchedule.maxSub(this));
        sbNightStart.setMax(23);
        sbNightEnd.setMax(23);

        swNight.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (binding) return;
                NightSchedule.setEnabled(MainActivity.this, isChecked);
                applyNightChange();
            }
        });
        sbNightPercent.setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                int p = progress;
                tvNightPercent.setText("夜间再减 " + p);
                if (binding || !fromUser) return;
                NightSchedule.setSubtract(MainActivity.this, p);
                applyNightChange();
            }
        });
        sbNightStart.setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                tvNightStart.setText("夜间开始 " + NightSchedule.hm(progress));
                if (binding || !fromUser) return;
                NightSchedule.setStartHour(MainActivity.this, progress);
                applyNightChange();
            }
        });
        sbNightEnd.setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                tvNightEnd.setText("夜间结束 " + NightSchedule.hm(progress));
                if (binding || !fromUser) return;
                NightSchedule.setEndHour(MainActivity.this, progress);
                applyNightChange();
            }
        });

        sbOutdoor.setMax(OutdoorMode.LEVELS.length - 1);
        swOutdoor.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (binding) return;
                OutdoorMode.setEnabled(MainActivity.this, isChecked);
                updateOutdoorUi();
                BrightnessService svc = BrightnessService.peek();
                if (svc != null) svc.reapply();
            }
        });
        sbOutdoor.setOnSeekBarChangeListener(new SimpleSeek() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                tvOutdoorThreshold.setText("触发阈值：" + OutdoorMode.label(progress));
                if (binding || !fromUser) return;
                OutdoorMode.setIndex(MainActivity.this, progress);
                updateOutdoorUi();
                BrightnessService svc = BrightnessService.peek();
                if (svc != null) svc.reapply();
            }
        });

        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                OffsetStore.setEnabled(MainActivity.this, isChecked);
                BrightnessService svc = BrightnessService.peek();
                if (svc != null) svc.applyEnabled(isChecked);
                if (!isChecked) tvLive.setText("已停止接管");
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (needThemeSwitch()) return;
        int off = OffsetStore.getOffset(this);
        if (off < -lim) off = -lim;
        if (off > lim) off = lim;
        sb.setProgress(off + lim);
        showOffset(off);
        sw.setChecked(OffsetStore.isEnabled(this));

        binding = true;
        swNight.setChecked(NightSchedule.isEnabled(this));
        sbNightPercent.setProgress(NightSchedule.subtract(this));
        sbNightStart.setProgress(NightSchedule.startHour(this));
        sbNightEnd.setProgress(NightSchedule.endHour(this));
        rgNightTheme.check(checkIdOf(NightSchedule.themeMode(this)));
        swOutdoor.setChecked(OutdoorMode.isEnabled(this));
        sbOutdoor.setProgress(OutdoorMode.index(this));
        lastOutdoor = false;
        lastLux = -1f;
        updateNightUi();
        updateOutdoorUi();
        binding = false;

        AutoBrightnessEngine.listener = new AutoBrightnessEngine.Listener() {
            @Override
            public void onState(final float lux, final int base,
                                final int target, final int written, final boolean outdoor,
                                final int nightSub) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        lastLux = lux;
                        lastOutdoor = outdoor;
                        lastNightSub = nightSub;
                        StringBuilder line = new StringBuilder();
                        line.append(String.format("环境光 %.1f lux → 曲线 %d / 目标 %d / 已写入 %d",
                                lux, base, target, written));
                        if (nightSub > 0) line.append(" · 夜间 −").append(nightSub);
                        if (outdoor) line.append(" · 户外高亮");
                        tvLive.setText(line.toString());
                        if (!binding) {
                            // 手动调亮度会被引擎换算成新的偏移量，这里跟着刷新，不把手动值拉回去
                            int off = OffsetStore.getOffset(MainActivity.this);
                            showOffset(off);
                            if (!dragging && sb != null) sb.setProgress(off + lim);
                            updateNightUi();
                            updateOutdoorUi();
                            needThemeSwitch();
                        }
                    }
                });
            }
        };

        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        AutoBrightnessEngine.listener = null;
    }

    private void refresh() {
        if (curve.fromSystem) {
            tvCurve.setText("曲线：已读到系统 config，" + curve.levelCount + " 个光强断点");
        } else {
            tvCurve.setText("曲线：未读到系统 config，使用内置兜底曲线");
        }
        tvRange.setText("亮度区间：" + curve.settingMin + " ~ " + curve.settingMax);

        boolean canWrite = Settings.System.canWrite(this);
        tvPerm.setText(canWrite ? "① 修改系统设置：已授权" : "① 修改系统设置：未授权");
        tvPerm.setTextColor(canWrite ? cGreen() : cRed());

        boolean acc = isAccessibilityOn();
        tvAcc.setText(acc ? "② 无障碍服务：已开启" : "② 无障碍服务：未开启");
        tvAcc.setTextColor(acc ? cGreen() : cRed());

        if (!canWrite) {
            tvLive.setText("未获得写入权限，偏移不会生效");
        } else if (!acc) {
            tvLive.setText("服务未运行，偏移暂不生效");
        } else if (!OffsetStore.isEnabled(this)) {
            tvLive.setText("已停止接管");
        }
    }

    private boolean isAccessibilityOn() {
        if (BrightnessService.peek() != null) return true;
        try {
            ComponentName cn = new ComponentName(this, BrightnessService.class);
            String flat = cn.flattenToString();
            String v = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (v == null) return false;
            String lower = v.toLowerCase();
            return lower.contains(flat.toLowerCase())
                    || lower.contains(cn.flattenToShortString().toLowerCase());
        } catch (Throwable t) {
            return false;
        }
    }

    private void showOffset(int off) {
        tvOffset.setText((off > 0 ? "+" : "") + off);
    }

    /** 夜间压暗生效 ↔ 界面黑底，状态变化时自动重建界面 */
    private boolean needThemeSwitch() {
        // 手指还按在滑条上时不重建（重建会把拖动打断、位置也会跳），松手后再切
        if (dragging) {
            pendingTheme = true;
            return false;
        }
        boolean wantDark = NightSchedule.isDarkUiNow(this);
        if (wantDark == darkUi) return false;
        darkUi = wantDark;
        try {
            recreate();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 重建前记下当前顶部那一行是什么、以及它被卷走了多少 */
    private void captureScrollAnchor() {
        if (svRoot == null || svRoot.getChildCount() == 0) return;
        View content = svRoot.getChildAt(0);
        if (!(content instanceof ViewGroup)) return;
        ViewGroup box = (ViewGroup) content;
        int y = svRoot.getScrollY();
        for (int i = 0; i < box.getChildCount(); i++) {
            View c = box.getChildAt(i);
            if (c.getBottom() > y) {
                sAnchorChild = i;
                sAnchorOffset = Math.max(0, y - c.getTop());
                return;
            }
        }
        sAnchorChild = box.getChildCount() - 1;
        sAnchorOffset = 0;
    }

    /** 重建后按同一个锚点精确回位，布局量完再滚，避免被上限截断 */
    private void restoreScrollAnchor() {
        if (svRoot == null || svRoot.getChildCount() == 0) return;
        View content = svRoot.getChildAt(0);
        if (!(content instanceof ViewGroup)) {
            svRoot.setAlpha(1f);
            return;
        }
        ViewGroup box = (ViewGroup) content;
        final int idx = sAnchorChild;
        final int off = sAnchorOffset;
        sAnchorChild = -1;
        if (idx < 0 || idx >= box.getChildCount()) {
            svRoot.setAlpha(1f);
            return;
        }
        final View anchor = box.getChildAt(idx);
        svRoot.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (svRoot.getViewTreeObserver().isAlive()) {
                    svRoot.getViewTreeObserver().removeOnPreDrawListener(this);
                }
                svRoot.scrollTo(0, Math.max(0, anchor.getTop() - off));
                svRoot.setAlpha(1f);
                return true;
            }
        });
    }

    private static int modeOf(int checkedId) {
        if (checkedId == R.id.rbThemeDark) return NightSchedule.THEME_ON;
        if (checkedId == R.id.rbThemeLight) return NightSchedule.THEME_OFF;
        return NightSchedule.THEME_FOLLOW;
    }

    private static int checkIdOf(int mode) {
        if (mode == NightSchedule.THEME_ON) return R.id.rbThemeDark;
        if (mode == NightSchedule.THEME_OFF) return R.id.rbThemeLight;
        return R.id.rbThemeFollow;
    }

    private int cMuted() {
        return darkUi ? 0xFF9E9E9E : 0xFF666666;
    }

    private int cGreen() {
        return darkUi ? 0xFF81C784 : 0xFF2E7D32;
    }

    private int cRed() {
        return darkUi ? 0xFFE57373 : 0xFFC62828;
    }

    private int cBlue() {
        return darkUi ? 0xFF64B5F6 : 0xFF1565C0;
    }

    private int cOrange() {
        return darkUi ? 0xFF5B9BFF : 0xFF2F7BEA;
    }

    private void updateOutdoorUi() {
        int i = OutdoorMode.index(this);
        int th = OutdoorMode.threshold(this);
        tvOutdoorThreshold.setText("触发阈值：" + OutdoorMode.label(i));

        if (!OutdoorMode.isEnabled(this)) {
            tvOutdoorNow.setText("户外高亮：已关闭");
            tvOutdoorNow.setTextColor(cMuted());
            return;
        }
        String lux = lastLux < 0f ? "未知" : String.format("%.1f lux", lastLux);
        if (lastOutdoor) {
            tvOutdoorNow.setText("户外高亮：已触发，亮度顶到上限（当前环境光 " + lux + "）");
            tvOutdoorNow.setTextColor(cOrange());
        } else {
            int exit = Math.round(th * 0.8f);
            String exitText = exit >= 1000
                    ? (exit % 1000 == 0 ? String.valueOf(exit / 1000) : String.format("%.1f", exit / 1000f)) + "k lux"
                    : exit + " lux";
            tvOutdoorNow.setText("户外高亮：未触发，当前 " + lux + "，达到 "
                    + OutdoorMode.label(i) + " 触发，降到 " + exitText + " 退出");
            tvOutdoorNow.setTextColor(cGreen());
        }
    }

    private void applyNightChange() {
        updateNightUi();
        BrightnessService svc = BrightnessService.peek();
        if (svc != null) svc.reapply();
        // 拖到刚好跨进夜间的那一刻，主题立刻跟着变，并且保持当前滚动位置
        needThemeSwitch();
    }

    private void updateNightUi() {
        int p = NightSchedule.subtract(this);
        int s = NightSchedule.startHour(this);
        int e = NightSchedule.endHour(this);
        tvNightPercent.setText("夜间再减 " + p);
        tvNightStart.setText("夜间开始 " + NightSchedule.hm(s));
        tvNightEnd.setText("夜间结束 " + NightSchedule.hm(e));

        String range = NightSchedule.hm(s) + " – " + NightSchedule.hm(e);
        if (!NightSchedule.isEnabled(this)) {
            tvNightNow.setText("夜间压暗：已关闭，全天都用同一条曲线");
            tvNightNow.setTextColor(cMuted());
            return;
        }
        if (s == e) {
            tvNightNow.setText("夜间压暗：起止时间相同，当前不生效");
            tvNightNow.setTextColor(cRed());
            return;
        }
        int cur = NightSchedule.currentSubtract(this);
        if (cur > 0) {
            String phase = cur < p ? "（过渡中）" : "";
            tvNightNow.setText("夜间压暗：生效中" + phase + "，当前减 " + cur + "（时段 " + range + "）");
            tvNightNow.setTextColor(cBlue());
        } else {
            tvNightNow.setText("夜间压暗：现在是白天，到 " + NightSchedule.hm(s) + " 起逐渐减到 −" + p);
            tvNightNow.setTextColor(cGreen());
        }
    }

    private abstract class SimpleSeek implements SeekBar.OnSeekBarChangeListener {
        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
            dragging = true;
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
            dragging = false;
            if (pendingTheme) {
                pendingTheme = false;
                needThemeSwitch();
            }
        }
    }

    @Override
    public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
        int off = progress - lim;
        showOffset(off);
        if (fromUser) {
            OffsetStore.setOffset(this, off);
            BrightnessService svc = BrightnessService.peek();
            if (svc != null) svc.reapply();
        }
    }

    @Override
    public void onStartTrackingTouch(SeekBar seekBar) {
    }

    @Override
    public void onStopTrackingTouch(SeekBar seekBar) {
    }
}




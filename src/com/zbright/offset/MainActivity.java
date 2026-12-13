package com.zbright.offset;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.SeekBar;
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
    private BrightnessCurve curve;
    /** 偏移上下限，按机型 setting 域动态缩放（8~2047 的机器不能用固定 ±100） */
    private int lim;

    @Override
    protected void onCreate(Bundle b) {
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

        Button btnPerm = (Button) findViewById(R.id.btnPerm);
        Button btnAcc = (Button) findViewById(R.id.btnAcc);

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
        int off = OffsetStore.getOffset(this);
        if (off < -lim) off = -lim;
        if (off > lim) off = lim;
        sb.setProgress(off + lim);
        showOffset(off);
        sw.setChecked(OffsetStore.isEnabled(this));

        AutoBrightnessEngine.listener = new AutoBrightnessEngine.Listener() {
            @Override
            public void onState(final float lux, final int base, final int target, final int written) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        tvLive.setText(String.format("环境光 %.1f lux → 基础 %d / 目标 %d / 已写入 %d",
                                lux, base, target, written));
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
        tvPerm.setTextColor(canWrite ? 0xFF2E7D32 : 0xFFC62828);

        boolean acc = isAccessibilityOn();
        tvAcc.setText(acc ? "② 无障碍服务：已开启" : "② 无障碍服务：未开启");
        tvAcc.setTextColor(acc ? 0xFF2E7D32 : 0xFFC62828);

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

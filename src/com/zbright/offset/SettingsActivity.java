package com.zbright.offset;

import android.app.Activity;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 设置：主题、关于、赞助。 */
public class SettingsActivity extends Activity {

    /** 原始收款码里中间白卡的像素范围（微信导出图 1573×2142） */
    private static final int QR_X0 = 311, QR_Y0 = 412, QR_X1 = 1261, QR_Y1 = 1452;

    private boolean dark = true;
    private int cText, cSub, cLine, cFill, cStroke, cAcc, cHint, cBgTop, cBgBot;

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void loadTheme() {
        dark = NightSchedule.isDarkUiNow(this);
        if (dark) {
            cText = 0xFFE9F0F8; cSub = 0xFF8C99AB; cLine = 0x1AFFFFFF;
            cFill = 0x14FFFFFF; cStroke = 0x2BFFFFFF; cAcc = 0xFF5B9BFF;
            cHint = 0xFF6C7A8C; cBgTop = 0xFF0B1017; cBgBot = 0xFF121A26;
        } else {
            cText = 0xFF16202B; cSub = 0xFF5D6B7A; cLine = 0x12000000;
            cFill = 0xCCFFFFFF; cStroke = 0x1F000000; cAcc = 0xFF2F7BEA;
            cHint = 0xFF9AA6B5; cBgTop = 0xFFF7F9FC; cBgBot = 0xFFE6ECF4;
        }
    }

    private GradientDrawable glass(int fill, int stroke, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(r));
        g.setStroke(dp(1), stroke);
        return g;
    }

    private android.graphics.drawable.Drawable ripple(int fill, int stroke, float r, int press) {
        GradientDrawable base = glass(fill, stroke, r);
        return new RippleDrawable(ColorStateList.valueOf(press), base, null);
    }

    private TextView label(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        return t;
    }

    private LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private LinearLayout card() {
        LinearLayout c = col();
        c.setBackground(glass(cFill, cStroke, 16f));
        c.setPadding(dp(16), dp(14), dp(16), dp(16));
        return c;
    }

    private void sec(LinearLayout parent, String s) {
        TextView t = label(s, 11.5f, cHint, true);
        t.setPadding(dp(2), 0, 0, dp(10));
        parent.addView(t);
    }

    private View gap(int h) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
        return v;
    }

    private View line() {
        View v = new View(this);
        v.setBackgroundColor(cLine);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(12);
        v.setLayoutParams(lp);
        return v;
    }

    @Override
    protected void onCreate(Bundle b) {
        setTheme(NightSchedule.isDarkUiNow(this) ? R.style.AppThemeDark : R.style.AppTheme);
        super.onCreate(b);
        // 允许命令行直接指定主题（调试/截图用）：adb ... --ez dark true
        if (getIntent() != null && getIntent().hasExtra("dark")) {
            NightSchedule.setThemeMode(this, getIntent().getBooleanExtra("dark", true)
                    ? NightSchedule.THEME_ON : NightSchedule.THEME_OFF);
        }
        loadTheme();

        LinearLayout root = col();
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{cBgTop, cBgBot}));
        root.setFitsSystemWindows(true);

        // 顶栏
        LinearLayout head = row();
        head.setPadding(dp(16), dp(16), dp(16), dp(8));

        TextView back = label("‹", 26f, cText, false);
        back.setGravity(Gravity.CENTER);
        back.setBackground(ripple(cFill, cStroke, 12f, dark ? 0x33FFFFFF : 0x1A000000));
        head.addView(back, new LinearLayout.LayoutParams(dp(38), dp(38)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        TextView title = label("设置", 19f, cText, true);
        LinearLayout.LayoutParams lpt = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lpt.leftMargin = dp(12);
        head.addView(title, lpt);
        root.addView(head);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = col();
        body.setPadding(dp(16), dp(6), dp(16), dp(28));

        // ── 外观 ──
        LinearLayout look = card();
        sec(look, "外观");
        look.addView(label("主题", 15f, cText, true));
        final int mode = NightSchedule.themeMode(this);
        TextView d = label(mode == NightSchedule.THEME_FOLLOW
                ? "跟随系统：系统切深色，这里跟着切。"
                : (dark ? "现在是深色：近黑蓝底，浅色字，夜里看不刺眼。"
                        : "现在是浅色：浅灰白底，深色字，白天看更清爽。"), 11.5f, cHint, false);
        d.setPadding(0, dp(4), 0, dp(12));
        d.setLineSpacing(dp(2), 1f);
        look.addView(d);

        LinearLayout opts = row();
        final TextView oFollow = segBtn("跟随", mode == NightSchedule.THEME_FOLLOW);
        final TextView oLight = segBtn("浅色", mode == NightSchedule.THEME_OFF);
        final TextView oDark = segBtn("深色", mode == NightSchedule.THEME_ON);
        LinearLayout.LayoutParams lpo = new LinearLayout.LayoutParams(0, dp(40), 1f);
        lpo.rightMargin = dp(8);
        opts.addView(oFollow, lpo);
        LinearLayout.LayoutParams lpo2 = new LinearLayout.LayoutParams(0, dp(40), 1f);
        lpo2.rightMargin = dp(8);
        opts.addView(oLight, lpo2);
        opts.addView(oDark, new LinearLayout.LayoutParams(0, dp(40), 1f));
        look.addView(opts);

        oFollow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setMode(NightSchedule.THEME_FOLLOW);
            }
        });
        oLight.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setMode(NightSchedule.THEME_OFF);
            }
        });
        oDark.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setMode(NightSchedule.THEME_ON);
            }
        });
        body.addView(look);
        body.addView(gap(10));

        // ── 关于 ──
        LinearLayout about = card();
        sec(about, "关于");

        about.addView(kv("作者", "fhqwlt", null));

        about.addView(line());
        about.addView(kv("GitHub 主页", "github.com/fhqwlt  ›", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUrl("https://github.com/fhqwlt");
            }
        }));

        about.addView(line());
        about.addView(kv("检查更新", "查看最新版本  ›", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUrl("https://github.com/fhqwlt/AutoBrightnessOffset/releases");
            }
        }));

        about.addView(line());
        about.addView(kv("版本", "1.4（build 5）", null));

        body.addView(about);
        body.addView(gap(10));

        // ── 赞助 ──
        LinearLayout pay = card();
        sec(pay, "自愿赞助");
        pay.addView(label("这个应用是免费的", 15f, cText, true));
        TextView pd = label("如果它帮你省了事，可以扫下面这码请我喝杯咖啡，金额随意，不影响任何功能。",
                11.5f, cHint, false);
        pd.setPadding(0, dp(4), 0, dp(14));
        pd.setLineSpacing(dp(2), 1f);
        pay.addView(pd);

        final Bitmap qr = loadQr();
        if (qr != null) {
            // assets 里放的是微信导出的原始收款码，不改一个字节（改过微信会判「截图不可用」）；
            // 界面上只用 matrix 把中间白卡那块「裁」出来看，屏幕上仍然是原图像素。
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(qr);
            iv.setScaleType(ImageView.ScaleType.MATRIX);
            iv.setBackground(glass(0xFFFFFFFF, 0x22000000, 14f));
            int vw = dp(168), vh = dp(184);
            LinearLayout.LayoutParams lpi = new LinearLayout.LayoutParams(vw, vh);
            lpi.gravity = Gravity.CENTER_HORIZONTAL;
            pay.addView(iv, lpi);
            android.graphics.Matrix mtx = new android.graphics.Matrix();
            float sc = vw / (float) (QR_X1 - QR_X0);
            mtx.setScale(sc, sc);
            mtx.postTranslate(-QR_X0 * sc, -QR_Y0 * sc);
            iv.setImageMatrix(mtx);
            iv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showQrLarge(qr);
                }
            });

            TextView save = label("保存收款码到相册", 12.5f, cAcc, true);
            save.setGravity(Gravity.CENTER);
            save.setBackground(ripple(cFill, cAcc, 12f, dark ? 0x33FFFFFF : 0x1A000000));
            LinearLayout.LayoutParams lps = new LinearLayout.LayoutParams(dp(168), dp(40));
            lps.gravity = Gravity.CENTER_HORIZONTAL;
            lps.topMargin = dp(12);
            pay.addView(save, lps);
            save.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    saveQr();
                }
            });

            TextView tip = label("保存的是微信导出的原图，一个像素没动　·　发这张给对方扫最稳", 11f, cHint, false);
            tip.setGravity(Gravity.CENTER);
            tip.setLineSpacing(dp(2), 1f);
            tip.setPadding(0, dp(10), 0, 0);
            pay.addView(tip);
        } else {
            pay.addView(label("（二维码图片缺失，重新安装完整版即可）", 11.5f, cHint, false));
        }

        body.addView(pay);

        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        // 调试/截图用：adb ... --ez qrbig true 直接弹出二维码大图
        if (getIntent() != null && getIntent().getBooleanExtra("qrbig", false)) {
            root.postDelayed(new Runnable() {
                @Override
                public void run() {
                    Bitmap bm = loadQr();
                    if (bm != null) showQrLarge(bm);
                }
            }, 600);
        }

        try {
            getWindow().setStatusBarColor(cBgTop);
            getWindow().setNavigationBarColor(cBgBot);
            View dv = getWindow().getDecorView();
            int f = dv.getSystemUiVisibility();
            if (!dark && Build.VERSION.SDK_INT >= 23) {
                f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                f &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            dv.setSystemUiVisibility(f);
        } catch (Throwable ignored) {
        }
    }

    private TextView segBtn(String text, boolean on) {
        TextView t = label(text, 13.5f, on ? 0xFFFFFFFF : cText, on);
        t.setGravity(Gravity.CENTER);
        if (on) {
            t.setBackground(ripple(cAcc, cAcc, 12f, 0x55FFFFFF));
        } else {
            t.setBackground(ripple(cFill, cStroke, 12f, dark ? 0x33FFFFFF : 0x1A000000));
        }
        return t;
    }

    private View kv(String k, String v, View.OnClickListener click) {
        LinearLayout r = row();
        r.addView(label(k, 13.5f, cSub, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView tv = label(v, 13f, click == null ? cText : cAcc, click != null);
        r.addView(tv);
        if (click != null) {
            r.setBackground(ripple(0x00000000, 0x00000000, 8f, dark ? 0x1AFFFFFF : 0x0F000000));
            r.setPadding(0, dp(2), 0, dp(2));
            r.setOnClickListener(click);
        }
        return r;
    }

    private void setMode(int mode) {
        NightSchedule.setThemeMode(this, mode);
        recreate();
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable ignored) {
        }
    }

    /** 把 assets 里的收款码按原始字节写进相册（PNG 无损，和微信导出的文件完全一致） */
    private void saveQr() {
        InputStream in = null;
        try {
            String name = "微信收款码-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                    .format(new Date()) + ".png";
            in = getAssets().open("reward/wechat.png");
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                cv.put(MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/AppVolume");
                cv.put(MediaStore.Images.Media.IS_PENDING, 1);
                Uri uri = getContentResolver()
                        .insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new RuntimeException("相册不可写");
                OutputStream out = getContentResolver().openOutputStream(uri);
                copy(in, out);
                cv.clear();
                cv.put(MediaStore.Images.Media.IS_PENDING, 0);
                getContentResolver().update(uri, cv, null, null);
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_PICTURES), "AppVolume");
                if (!dir.exists()) dir.mkdirs();
                File f = new File(dir, name);
                FileOutputStream fo = new FileOutputStream(f);
                copy(in, fo);
                MediaScannerConnection.scanFile(this,
                        new String[]{f.getAbsolutePath()}, new String[]{"image/png"}, null);
            }
            Toast.makeText(this, "已存到相册 · Pictures/AppVolume", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "保存失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
    }

    private void copy(InputStream in, OutputStream out) throws Exception {
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.flush();
        out.close();
    }

    private Bitmap loadQr() {        try {
            InputStream is = getAssets().open("reward/wechat.png");
            Bitmap bm = BitmapFactory.decodeStream(is);
            is.close();
            return bm;
        } catch (Throwable t) {
            return null;
        }
    }

    private void showQrLarge(Bitmap bm) {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = col();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackground(glass(0xFFFFFFFF, 0x33000000, 18f));
        box.setPadding(dp(18), dp(18), dp(18), dp(16));

        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bm);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int w = (int) (getResources().getDisplayMetrics().widthPixels * 0.74f);
        int h = (int) (w * bm.getHeight() / (float) bm.getWidth());
        box.addView(iv, new LinearLayout.LayoutParams(w, h));

        TextView t = new TextView(this);
        t.setText("用另一台手机的微信扫这里　·　点空白处关闭");
        t.setTextSize(12f);
        t.setTextColor(0xFF6B7480);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(12), 0, 0);
        box.addView(t);

        dlg.setContentView(box);
        Window win = dlg.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        box.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        });
        dlg.show();
    }
}




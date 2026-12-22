package com.sinmai.touch;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    static final String PREFS = "cfg";

    private static final int BG = 0xFF0E1420;
    private static final int CARD = 0xFF172033;
    private static final int BTN2 = 0xFF223049;
    private static final int ACCENT = 0xFF4DD0E1;
    private static final int ON_ACCENT = 0xFF06222B;
    private static final int TEXT = 0xFFE8EEF5;
    private static final int MUTED = 0xFF8FA0B5;
    private static final int GREEN = 0xFF69F0AE;
    private static final int AMBER = 0xFFFFD54F;
    private static final int RED = 0xFFFF6E85;

    private SharedPreferences sp;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private EditText ip, port;
    private TextView statusText, statusSub;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = column();
        root.setPadding(dp(16), dp(20), dp(16), dp(24));

        // header
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_launcher);
        head.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout titles = column();
        titles.setPadding(dp(14), 0, 0, 0);
        titles.addView(text("Sinmai Touch", 24, TEXT, true));
        titles.addView(text("手机多点触控环 · 配合 Artemis 使用", 13, MUTED, false));
        head.addView(titles);
        root.addView(head, mp(0, 0, 0, dp(16)));

        // status
        LinearLayout status = card(root);
        statusText = text("", 18, TEXT, true);
        statusSub = text("", 13, MUTED, false);
        statusSub.setPadding(0, dp(4), 0, 0);
        statusSub.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) openOverlaySettings();
        });
        status.addView(statusText);
        status.addView(statusSub);

        // connection
        LinearLayout net = card(root);
        net.addView(text("电脑连接", 15, TEXT, true));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        ip = field("电脑 IP，如 192.168.1.5", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ip.setText(sp.getString("ip", ""));
        port = field("端口", InputType.TYPE_CLASS_NUMBER);
        port.setText(String.valueOf(sp.getInt("port", 39001)));
        row.addView(ip, weight(2, 0, dp(8)));
        row.addView(port, weight(1, 0, 0));
        net.addView(row, mp(0, dp(10), 0, dp(8)));

        Button findBtn = button("自动查找电脑", BTN2, ACCENT);
        findBtn.setOnClickListener(v -> findPc(null));
        net.addView(findBtn, mp(0, 0, 0, dp(12)));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        Button startBtn = button("开启悬浮触控", ACCENT, ON_ACCENT);
        startBtn.setOnClickListener(v -> start());
        Button stopBtn = button("关闭", BTN2, RED);
        stopBtn.setOnClickListener(v -> {
            stopService(new Intent(this, OverlayService.class));
            refreshSoon();
        });
        btns.addView(startBtn, weight(2, 0, dp(8)));
        btns.addView(stopBtn, weight(1, 0, 0));
        net.addView(btns, mp(0, 0, 0, dp(8)));

        Button pauseBtn = button("暂停 / 恢复触控", BTN2, TEXT);
        pauseBtn.setOnClickListener(v -> {
            if (OverlayService.running) {
                startForegroundService(
                        new Intent(this, OverlayService.class).setAction(OverlayService.ACTION_TOGGLE));
            }
            refreshSoon();
        });
        net.addView(pauseBtn, mp(0, 0, 0, 0));

        // settings
        LinearLayout set = card(root);
        set.addView(text("触控设置", 15, TEXT, true));
        set.addView(toggle("TCP 模式（更稳，延迟略高）", "tcp", true));
        set.addView(toggle("开启时自动查找电脑（IP 会变时很有用）", "autofind", true));
        set.addView(toggle("校准模式（单指拖动圆心，双指缩放）", "calib", false));
        set.addView(toggle("显示分区（调试用）", "show", false));
        set.addView(toggle("返回键 / 返回手势退出悬浮触控", "backexit", true));

        final TextView spreadLabel = text("", 14, TEXT, false);
        spreadLabel.setPadding(0, dp(12), 0, 0);
        int spread0 = sp.getInt("spread", 10);
        spreadLabel.setText(spreadText(spread0));
        set.addView(spreadLabel);
        SeekBar seek = new SeekBar(this);
        seek.setMax(30);
        seek.setProgress(spread0);
        seek.setProgressTintList(ColorStateList.valueOf(ACCENT));
        seek.setThumbTintList(ColorStateList.valueOf(ACCENT));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                spreadLabel.setText(spreadText(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                sp.edit().putInt("spread", bar.getProgress()).apply();
                apply();
            }
        });
        set.addView(seek);
        set.addView(text("手指压在两个分区交界处时同时触发两边。误触多调小，漏触多调大，0 为只触发一个。", 12, MUTED, false));

        Button reset = button("重置圆心和大小", BTN2, TEXT);
        reset.setOnClickListener(v -> {
            sp.edit().remove("cx").remove("cy").remove("r").apply();
            apply();
        });
        set.addView(reset, mp(0, dp(12), 0, 0));

        // help
        LinearLayout help = card(root);
        help.addView(text("使用说明", 15, TEXT, true));
        TextView steps = text("1. 电脑运行 maibridge.py，手机和电脑连同一个网络\n"
                + "2. 点“自动查找电脑”（或手动填 IP），再点“开启悬浮触控”（首次要授权悬浮窗）\n"
                + "3. 打开“校准模式”，切到 Artemis，拖动、缩放黄色圆圈贴合游戏里的圆环，再关掉校准\n"
                + "4. 点悬浮层左上角小框暂停 / 恢复；按住约 1 秒，或用返回键、通知栏“停止”退出\n"
                + "5. 用 USB 调试时：电脑执行 adb reverse tcp:39001 tcp:39001，IP 填 127.0.0.1，关掉自动查找（需 TCP 模式）", 13, MUTED, false);
        steps.setLineSpacing(0, 1.15f);
        steps.setPadding(0, dp(8), 0, 0);
        help.addView(steps);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        sv.addView(root);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        boolean can = Settings.canDrawOverlays(this);
        if (!OverlayService.running) {
            statusText.setText("● 未运行");
            statusText.setTextColor(MUTED);
        } else if (OverlayService.pausedNow) {
            statusText.setText("● 已暂停");
            statusText.setTextColor(AMBER);
        } else {
            statusText.setText("● 运行中");
            statusText.setTextColor(GREEN);
        }
        statusSub.setText(can ? "悬浮窗权限：已授权" : "悬浮窗权限：未授权，点这里去授权");
        statusSub.setTextColor(can ? MUTED : RED);
    }

    private void refreshSoon() {
        handler.postDelayed(this::refresh, 500);
    }

    private void start() {
        saveNet();
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请先允许“显示在其他应用上层”，再回来点开启", Toast.LENGTH_LONG).show();
            openOverlaySettings();
            return;
        }
        if (sp.getBoolean("autofind", true) || ip.getText().toString().trim().isEmpty()) {
            findPc(this::launch);
        } else {
            launch();
        }
    }

    private void launch() {
        if (sp.getString("ip", "").isEmpty()) {
            Toast.makeText(this, "还没有电脑 IP，请先自动查找或手动填写", Toast.LENGTH_LONG).show();
            return;
        }
        startForegroundService(new Intent(this, OverlayService.class));
        Toast.makeText(this, "已开启，切到 Artemis 即可", Toast.LENGTH_SHORT).show();
        refreshSoon();
    }

    /** Probe the network for maibridge.py; fills in the IP if found. `after` runs either way. */
    private void findPc(final Runnable after) {
        saveNet();
        Toast.makeText(this, "正在查找电脑…", Toast.LENGTH_SHORT).show();
        Discovery.find(parsePort(), found -> runOnUiThread(() -> {
            if (found != null) {
                ip.setText(found);
                saveNet();
                Toast.makeText(this, "已找到电脑：" + found, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "没找到电脑。确认电脑已运行 maibridge.py，且手机和电脑在同一网络；也可以手动填 IP",
                        Toast.LENGTH_LONG).show();
            }
            if (after != null) after.run();
        }));
    }

    private void openOverlaySettings() {
        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName())));
    }

    private void apply() {
        saveNet();
        if (OverlayService.running) startForegroundService(new Intent(this, OverlayService.class));
        refreshSoon();
    }

    private int parsePort() {
        try {
            return Integer.parseInt(port.getText().toString().trim());
        } catch (NumberFormatException e) {
            return 39001;
        }
    }

    private void saveNet() {
        sp.edit().putString("ip", ip.getText().toString().trim()).putInt("port", parsePort()).apply();
    }

    private static String spreadText(int p) {
        return "一点多触范围（手指大小）：" + p + "%";
    }

    // ---- small view helpers -------------------------------------------------

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable shape(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        return c;
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = column();
        c.setBackground(shape(CARD, 16));
        c.setPadding(dp(16), dp(14), dp(16), dp(16));
        parent.addView(c, mp(0, 0, 0, dp(12)));
        return c;
    }

    private LinearLayout.LayoutParams mp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(l, t, r, b);
        return p;
    }

    private LinearLayout.LayoutParams weight(float w, int l, int r) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, w);
        p.setMargins(l, 0, r, 0);
        return p;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private EditText field(String hint, int inputType) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setInputType(inputType);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setTextColor(TEXT);
        e.setTextSize(15);
        e.setBackground(shape(BG, 10));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        return e;
    }

    private Button button(String label, int fill, int textColor) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(textColor);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setStateListAnimator(null);
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape(fill, 12), null));
        return b;
    }

    private Switch toggle(String label, final String key, boolean def) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(TEXT);
        s.setTextSize(15);
        s.setPadding(0, dp(10), 0, dp(10));
        s.setChecked(sp.getBoolean(key, def));
        s.setOnCheckedChangeListener((v, on) -> {
            sp.edit().putBoolean(key, on).apply();
            apply();
        });
        return s;
    }
}

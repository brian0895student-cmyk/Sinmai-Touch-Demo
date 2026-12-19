package com.sinmai.touch;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    static final String PREFS = "cfg";
    private SharedPreferences sp;
    private EditText ip, port;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences(PREFS, MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad * 2, pad, pad);

        TextView title = new TextView(this);
        title.setText("Sinmai Touch");
        title.setTextSize(22);
        root.addView(title);

        ip = new EditText(this);
        ip.setHint("电脑 IP，例如 192.168.1.5");
        ip.setSingleLine(true);
        ip.setText(sp.getString("ip", ""));
        root.addView(ip);

        port = new EditText(this);
        port.setHint("端口");
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        port.setText(String.valueOf(sp.getInt("port", 39001)));
        root.addView(port);

        Button start = new Button(this);
        start.setText("开启悬浮触控");
        start.setOnClickListener(v -> start());
        root.addView(start);

        Button stop = new Button(this);
        stop.setText("关闭悬浮触控");
        stop.setOnClickListener(v -> stopService(new Intent(this, OverlayService.class)));
        root.addView(stop);

        CheckBox calib = new CheckBox(this);
        calib.setText("校准模式（单指拖动圆心，双指缩放大小）");
        calib.setChecked(sp.getBoolean("calib", false));
        calib.setOnCheckedChangeListener((v, on) -> {
            sp.edit().putBoolean("calib", on).apply();
            apply();
        });
        root.addView(calib);

        CheckBox show = new CheckBox(this);
        show.setText("显示分区（调试用，游玩时可关）");
        show.setChecked(sp.getBoolean("show", false));
        show.setOnCheckedChangeListener((v, on) -> {
            sp.edit().putBoolean("show", on).apply();
            apply();
        });
        root.addView(show);

        Button reset = new Button(this);
        reset.setText("重置圆心和大小");
        reset.setOnClickListener(v -> {
            sp.edit().remove("cx").remove("cy").remove("r").apply();
            apply();
        });
        root.addView(reset);

        TextView help = new TextView(this);
        help.setPadding(0, dp(16), 0, 0);
        help.setText("用法：\n"
                + "1. 电脑上运行 maibridge.py\n"
                + "2. 填电脑 IP，点“开启悬浮触控”（首次要授权“显示在其他应用上层”）\n"
                + "3. 勾选校准模式，切到 Artemis，拖动/缩放黄色圆圈，使它贴合游戏里的圆形区域\n"
                + "4. 回来取消校准，再切到 Artemis 开玩\n"
                + "停止：点这里的“关闭”，或下拉通知栏点“停止”。");
        root.addView(help);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    private void start() {
        saveNet();
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请先允许“显示在其他应用上层”，再回来点开启", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        startForegroundService(new Intent(this, OverlayService.class));
        Toast.makeText(this, "已开启，切到 Artemis 即可", Toast.LENGTH_SHORT).show();
    }

    private void apply() {
        saveNet();
        if (OverlayService.running) startForegroundService(new Intent(this, OverlayService.class));
    }

    private void saveNet() {
        int p;
        try {
            p = Integer.parseInt(port.getText().toString().trim());
        } catch (NumberFormatException e) {
            p = 39001;
        }
        sp.edit().putString("ip", ip.getText().toString().trim()).putInt("port", p).apply();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}

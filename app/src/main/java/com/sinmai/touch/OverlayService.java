package com.sinmai.touch;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.WindowManager;

/** Keeps a full-screen transparent touch layer above other apps (e.g. Artemis) and streams touches to the PC. */
public class OverlayService extends Service implements RingView.Listener {
    static final String ACTION_STOP = "com.sinmai.touch.STOP";
    static volatile boolean running;

    private WindowManager wm;
    private RingView view;
    private Sender sender;
    private String host = "";
    private int port;
    private SharedPreferences sp;

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startForeground(1, buildNotification());
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
        sp = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);
        applyConfig();
        return START_NOT_STICKY;
    }

    private void applyConfig() {
        String h = sp.getString("ip", "").trim();
        int p = sp.getInt("port", 39001);
        if (sender == null || !h.equals(host) || p != port) {
            if (sender != null) sender.shutdown();
            host = h;
            port = p;
            sender = new Sender(h, p);
            sender.start();
        }
        if (view == null) {
            wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            view = new RingView(this);
            view.setListener(this);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            if (Build.VERSION.SDK_INT >= 28) {
                lp.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            wm.addView(view, lp);
        }
        view.setRing(sp.getFloat("cx", 0.5f), sp.getFloat("cy", 0.72f), sp.getFloat("r", 0.5f));
        view.setModes(sp.getBoolean("calib", false), sp.getBoolean("show", false));
    }

    @Override
    public void onMask(long mask) {
        if (sender != null) sender.post(mask);
    }

    @Override
    public void onRingChanged(float cx, float cy, float r) {
        sp.edit().putFloat("cx", cx).putFloat("cy", cy).putFloat("r", r).apply();
    }

    private Notification buildNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(
                new NotificationChannel("touch", "Sinmai Touch", NotificationManager.IMPORTANCE_LOW));
        Intent stop = new Intent(this, OverlayService.class).setAction(ACTION_STOP);
        PendingIntent pi = PendingIntent.getService(
                this, 0, stop, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, "touch")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentTitle("Sinmai Touch")
                .setContentText("触控悬浮层运行中")
                .setOngoing(true)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止", pi)
                .build();
    }

    @Override
    public void onDestroy() {
        running = false;
        if (view != null) {
            try {
                wm.removeView(view);
            } catch (Exception ignored) {
                // view already gone
            }
            view = null;
        }
        if (sender != null) {
            sender.shutdown();
            sender = null;
        }
        super.onDestroy();
    }
}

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
import android.view.Gravity;
import android.view.WindowManager;

/** Keeps a transparent touch layer above other apps (e.g. Artemis) and streams touches to the PC. */
public class OverlayService extends Service implements RingView.Listener {
    static final String ACTION_STOP = "com.sinmai.touch.STOP";
    static final String ACTION_TOGGLE = "com.sinmai.touch.TOGGLE";
    static volatile boolean running;

    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private RingView view;
    private Sender sender;
    private String host = "";
    private int port;
    private boolean paused;
    private SharedPreferences sp;

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String act = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(act)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_TOGGLE.equals(act) && view != null) {
            paused = !paused;
            if (sender != null) sender.post(0);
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
        boolean fresh = view == null;
        if (fresh) {
            wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            view = new RingView(this);
            view.setListener(this);
            lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    0,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            if (Build.VERSION.SDK_INT >= 28) {
                lp.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
        }
        boolean backExit = sp.getBoolean("backexit", true);
        view.setRing(sp.getFloat("cx", 0.5f), sp.getFloat("cy", 0.72f), sp.getFloat("r", 0.5f));
        view.setSpread(sp.getInt("spread", 10) / 100f);
        view.setModes(sp.getBoolean("calib", false), sp.getBoolean("show", false));
        view.setMini(paused);
        view.setGestureExclude(!backExit);

        // Back key needs window focus, so only take focus while playing with back-exit on.
        // While paused the window shrinks to the corner box and the rest of the screen is free.
        boolean focusable = backExit && !paused;
        lp.flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | (focusable ? 0 : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        if (paused) {
            lp.width = view.boxSize();
            lp.height = view.boxSize();
            lp.x = 0;
            lp.y = view.boxTop();
        } else {
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.MATCH_PARENT;
            lp.x = 0;
            lp.y = 0;
        }
        if (fresh) {
            wm.addView(view, lp);
        } else {
            wm.updateViewLayout(view, lp);
        }
    }

    @Override
    public void onMask(long mask) {
        if (sender != null) sender.post(mask);
    }

    @Override
    public void onRingChanged(float cx, float cy, float r) {
        sp.edit().putFloat("cx", cx).putFloat("cy", cy).putFloat("r", r).apply();
    }

    @Override
    public void onExit() {
        stopSelf();
    }

    @Override
    public void onTogglePause() {
        paused = !paused;
        if (sender != null) sender.post(0);
        applyConfig();
        getSystemService(NotificationManager.class).notify(1, buildNotification());
    }

    private Notification buildNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(
                new NotificationChannel("touch", "Sinmai Touch", NotificationManager.IMPORTANCE_LOW));
        int pf = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, OverlayService.class).setAction(ACTION_STOP), pf);
        PendingIntent toggle = PendingIntent.getService(this, 1,
                new Intent(this, OverlayService.class).setAction(ACTION_TOGGLE), pf);
        return new Notification.Builder(this, "touch")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentTitle("Sinmai Touch")
                .setContentText(paused ? "已暂停：可以正常操作 Artemis" : "触控悬浮层运行中")
                .setOngoing(true)
                .addAction(android.R.drawable.ic_media_pause, paused ? "恢复触控" : "暂停触控", toggle)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止", stop)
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

package com.sinmai.touch;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import java.util.Collections;

/** Transparent touch surface. Maps every finger to maimai zones; a corner box pauses / exits. */
final class RingView extends View {
    interface Listener {
        void onMask(long mask);

        void onRingChanged(float cx, float cy, float r);

        void onExit();

        void onTogglePause();
    }

    private Listener listener;
    // centre as a fraction of width / height, radius as a fraction of width
    private float cx = 0.5f, cy = 0.72f, r = 0.5f;
    private float spread = 0.1f; // how far past the nearest zone a fingertip still triggers
    private boolean calibrate, showZones, mini, excludeGestures = true;
    private long mask;
    private float lastX, lastY, lastDist;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap zoneMap; // zone boundaries in ring units, built once on first debug draw
    private final RectF dst = new RectF();

    // corner box (below the status bar, top-left): tap = pause / resume, hold 1.2 s = exit
    private final int boxTop, boxSize;
    private int boxPointer = -1;
    private long boxDownAt;
    private final Runnable exitRunnable = new Runnable() {
        @Override
        public void run() {
            boxPointer = -1;
            if (listener != null) listener.onExit();
        }
    };

    RingView(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        boxTop = (int) (72 * d);
        boxSize = (int) (72 * d);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(3f);
        text.setTextAlign(Paint.Align.CENTER);
        hint.setTextAlign(Paint.Align.CENTER);
        hint.setStrokeWidth(2f);
    }

    int boxTop() {
        return boxTop;
    }

    int boxSize() {
        return boxSize;
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setRing(float cx, float cy, float r) {
        this.cx = cx;
        this.cy = cy;
        this.r = r;
        invalidate();
    }

    void setSpread(float s) {
        spread = s;
    }

    void setModes(boolean calibrate, boolean showZones) {
        this.calibrate = calibrate;
        this.showZones = showZones;
        if (calibrate) releaseAll();
        invalidate();
    }

    /** Mini = paused: the window is only the corner box, so the rest of the screen is untouched. */
    void setMini(boolean m) {
        mini = m;
        if (m) releaseAll();
        invalidate();
    }

    void setGestureExclude(boolean exclude) {
        excludeGestures = exclude;
        applyExclusion();
    }

    private void releaseAll() {
        if (mask != 0) {
            mask = 0;
            if (listener != null) listener.onMask(0);
        }
    }

    private void applyExclusion() {
        if (Build.VERSION.SDK_INT >= 29) {
            if (excludeGestures && getWidth() > 0) {
                setSystemGestureExclusionRects(
                        Collections.singletonList(new Rect(0, 0, getWidth(), getHeight())));
            } else {
                setSystemGestureExclusionRects(Collections.<Rect>emptyList());
            }
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int rr, int b) {
        super.onLayout(changed, l, t, rr, b);
        applyExclusion();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP && listener != null) listener.onExit();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private boolean inBox(float x, float y) {
        return mini || (x < boxSize && y > boxTop && y < boxTop + boxSize);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN) {
            int i = e.getActionIndex();
            if (boxPointer < 0 && inBox(e.getX(i), e.getY(i))) {
                boxPointer = e.getPointerId(i);
                boxDownAt = SystemClock.uptimeMillis();
                postDelayed(exitRunnable, 1200);
            }
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_POINTER_UP) {
            if (boxPointer >= 0 && e.getPointerId(e.getActionIndex()) == boxPointer) {
                removeCallbacks(exitRunnable);
                boxPointer = -1;
                if (SystemClock.uptimeMillis() - boxDownAt < 500 && listener != null) {
                    listener.onTogglePause();
                }
            }
        } else if (act == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(exitRunnable);
            boxPointer = -1;
        }
        if (mini) return true;
        if (calibrate) {
            calibrateTouch(e);
            return true;
        }
        float rad = r * getWidth();
        if (rad <= 0) return true;
        long m = 0;
        if (act != MotionEvent.ACTION_UP && act != MotionEvent.ACTION_CANCEL) {
            int skip = act == MotionEvent.ACTION_POINTER_UP ? e.getActionIndex() : -1;
            float ox = cx * getWidth(), oy = cy * getHeight();
            for (int i = 0; i < e.getPointerCount(); i++) {
                if (i != skip) {
                    m |= Zones.hit((e.getX(i) - ox) / rad, (e.getY(i) - oy) / rad, spread);
                }
            }
        }
        if (m != mask) {
            mask = m;
            if (listener != null) listener.onMask(m);
            if (showZones) invalidate();
        }
        return true;
    }

    // one finger drags the ring, two fingers pinch to resize it
    private void calibrateTouch(MotionEvent e) {
        int n = e.getPointerCount();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = e.getX();
                lastY = e.getY();
                lastDist = 0;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (n >= 2) {
                    lastX = (e.getX(0) + e.getX(1)) / 2;
                    lastY = (e.getY(0) + e.getY(1)) / 2;
                    lastDist = (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
                }
                break;
            case MotionEvent.ACTION_POINTER_UP: {
                int rem = e.getActionIndex() == 0 ? 1 : 0;
                lastX = e.getX(rem);
                lastY = e.getY(rem);
                lastDist = 0;
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                float mx = e.getX(0), my = e.getY(0);
                if (n >= 2) {
                    mx = (e.getX(0) + e.getX(1)) / 2;
                    my = (e.getY(0) + e.getY(1)) / 2;
                    float d = (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
                    if (lastDist > 0) r = Math.max(0.1f, Math.min(1.5f, r * d / lastDist));
                    lastDist = d;
                }
                cx += (mx - lastX) / getWidth();
                cy += (my - lastY) / getHeight();
                lastX = mx;
                lastY = my;
                invalidate();
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (listener != null) listener.onRingChanged(cx, cy, r);
                break;
            default:
                break;
        }
    }

    /** White outline of every zone, sampled on a grid covering -MAX_R..MAX_R in ring units. */
    private static Bitmap buildZoneMap() {
        final int n = 160;
        float span = 2 * Zones.MAX_R;
        int[] id = new int[n * n];
        for (int gy = 0; gy < n; gy++) {
            for (int gx = 0; gx < n; gx++) {
                float nx = -Zones.MAX_R + (gx + 0.5f) * span / n;
                float ny = -Zones.MAX_R + (gy + 0.5f) * span / n;
                long m = (nx * nx + ny * ny > 1f) ? 0L : Zones.hit(nx, ny, 0f);
                id[gy * n + gx] = m == 0 ? -1 : Long.numberOfTrailingZeros(m);
            }
        }
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        for (int gy = 0; gy < n - 1; gy++) {
            for (int gx = 0; gx < n - 1; gx++) {
                int v = id[gy * n + gx];
                if (v != id[gy * n + gx + 1] || v != id[(gy + 1) * n + gx]) b.setPixel(gx, gy, 0x99FFFFFF);
            }
        }
        return b;
    }

    private void drawBox(Canvas c) {
        float top = mini ? 0 : boxTop;
        if (mini) {
            dot.setColor(0x99000000);
            c.drawRect(0, 0, boxSize, boxSize, dot);
        }
        hint.setColor(mini ? 0xFFFFFFFF : 0x66FFFFFF);
        hint.setStyle(Paint.Style.STROKE);
        c.drawRect(0, top, boxSize, top + boxSize, hint);
        hint.setStyle(Paint.Style.FILL);
        hint.setTextSize(boxSize * 0.2f);
        c.drawText(mini ? "点击恢复" : "点按暂停", boxSize / 2f, top + boxSize * 0.45f, hint);
        c.drawText("长按退出", boxSize / 2f, top + boxSize * 0.75f, hint);
    }

    @Override
    protected void onDraw(Canvas c) {
        drawBox(c);
        if (mini || (!calibrate && !showZones)) return;
        float w = getWidth(), ox = cx * w, oy = cy * getHeight(), rad = r * w;
        if (calibrate) c.drawColor(0x33000000);
        line.setColor(calibrate ? 0xFFFFC107 : 0x88FFFFFF);
        c.drawCircle(ox, oy, rad, line);
        c.drawLine(ox - 20, oy, ox + 20, oy, line);
        c.drawLine(ox, oy - 20, ox, oy + 20, line);
        if (zoneMap == null) zoneMap = buildZoneMap();
        float e = rad * Zones.MAX_R;
        dst.set(ox - e, oy - e, ox + e, oy + e);
        c.drawBitmap(zoneMap, null, dst, null);
        text.setTextSize(rad * 0.05f);
        text.setColor(0xFFFFFFFF);
        for (int i = 0; i < Zones.COUNT; i++) {
            boolean on = ((mask >> i) & 1L) != 0;
            float x = ox + Zones.X[i] * rad, y = oy + Zones.Y[i] * rad;
            dot.setColor(on ? 0xCCFF4444 : 0x55FFFFFF);
            c.drawCircle(x, y, rad * (on ? 0.07f : 0.03f), dot);
            c.drawText(Zones.NAMES[i], x, y - rad * 0.04f, text);
        }
    }
}

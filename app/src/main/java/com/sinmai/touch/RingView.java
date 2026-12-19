package com.sinmai.touch;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import java.util.Collections;

/** Full-screen transparent touch surface. Maps every finger to a maimai zone. */
final class RingView extends View {
    interface Listener {
        void onMask(long mask);

        void onRingChanged(float cx, float cy, float r);
    }

    private Listener listener;
    // centre as a fraction of width / height, radius as a fraction of width
    private float cx = 0.5f, cy = 0.72f, r = 0.5f;
    private boolean calibrate, showZones;
    private long mask;
    private float lastX, lastY, lastDist;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    RingView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(3f);
        text.setTextAlign(Paint.Align.CENTER);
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

    void setModes(boolean calibrate, boolean showZones) {
        this.calibrate = calibrate;
        this.showZones = showZones;
        if (calibrate && mask != 0) {
            mask = 0;
            if (listener != null) listener.onMask(0);
        }
        invalidate();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int rr, int b) {
        super.onLayout(changed, l, t, rr, b);
        if (Build.VERSION.SDK_INT >= 29) {
            // ask the system not to treat edge swipes as back gestures
            setSystemGestureExclusionRects(Collections.singletonList(new Rect(0, 0, rr - l, b - t)));
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (calibrate) {
            calibrateTouch(e);
            return true;
        }
        int action = e.getActionMasked();
        float rad = r * getWidth();
        if (rad <= 0) return true;
        long m = 0;
        if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) {
            int skip = action == MotionEvent.ACTION_POINTER_UP ? e.getActionIndex() : -1;
            float ox = cx * getWidth(), oy = cy * getHeight();
            for (int i = 0; i < e.getPointerCount(); i++) {
                if (i != skip) m |= Zones.hit((e.getX(i) - ox) / rad, (e.getY(i) - oy) / rad);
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

    @Override
    protected void onDraw(Canvas c) {
        if (!calibrate && !showZones) return;
        float w = getWidth(), ox = cx * w, oy = cy * getHeight(), rad = r * w;
        if (calibrate) c.drawColor(0x33000000);
        line.setColor(calibrate ? 0xFFFFC107 : 0x88FFFFFF);
        c.drawCircle(ox, oy, rad, line);
        c.drawLine(ox - 20, oy, ox + 20, oy, line);
        c.drawLine(ox, oy - 20, ox, oy + 20, line);
        text.setTextSize(rad * 0.05f);
        text.setColor(0xFFFFFFFF);
        for (int i = 0; i < Zones.COUNT; i++) {
            if (i == 17) continue;
            boolean on = ((mask >> i) & 1L) != 0;
            float x = ox + Zones.X[i] * rad, y = oy + Zones.Y[i] * rad;
            dot.setColor(on ? 0xCCFF4444 : 0x55FFFFFF);
            c.drawCircle(x, y, rad * (on ? 0.07f : 0.03f), dot);
            c.drawText(Zones.NAMES[i], x, y - rad * 0.04f, text);
        }
    }
}

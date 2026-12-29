// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.widget.FrameLayout;

/** Something to tap that leans toward the finger, as tile_press() in ztMETRO. */
abstract class MetroView extends FrameLayout {
    static final int PRESS_DELAY_MS = 80;
    protected static final TextPaint PAINT = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final RectF AT = new RectF();
    private float downX, downY;
    private final Runnable press = this::press;

    MetroView(Context c) {
        super(c);
        setWillNotDraw(false);
        setClickable(true);
        setFocusable(true);
        setForeground(Look.outline(0, 0, 0, 0, 0));
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                postDelayed(press, PRESS_DELAY_MS);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                release();
        }
        return super.onTouchEvent(e);
    }

    private void press() {
        float w = getWidth(), h = getHeight(), dx = downX - w / 2, dy = downY - h / 2;
        float nx = dx / w, ny = dy / h, far = (float) Math.hypot(dx, dy), len = (float) Math.hypot(nx, ny);
        float fall = Math.max(0, 1 - far / (188 * Look.p));
        float deg = 14.32f * (Math.abs(nx) + Math.abs(ny)) * fall;
        setPivotX(w / 2);
        setPivotY(h / 2);
        setCameraDistance(getRootView().getHeight() * 1.64f);
        if (len < 1e-4f) len = 1;
        animate().rotationY(nx / len * deg).rotationX(-ny / len * deg)
            .scaleX(1 - 0.12f * fall).scaleY(1 - 0.12f * fall).setDuration(80);
    }

    void release() {
        removeCallbacks(press);
        animate().cancel(); // a lean that had only just begun would go on after this and stay
        if (getRotationX() != 0 || getRotationY() != 0 || getScaleX() != 1) {
            animate().rotationX(0).rotationY(0).scaleX(1).scaleY(1).setDuration(200);
        }
    }

    @Override public boolean hasOverlappingRendering() { return false; }

    static void words(Canvas c, String s, Typeface face, float size, float x, float baseline, float width, int color) {
        PAINT.setTypeface(face);
        PAINT.setTextSize(size * Look.text);
        PAINT.setColor(color);
        PAINT.setStyle(Paint.Style.FILL);
        c.drawText(TextUtils.ellipsize(s, PAINT, Math.max(0, width), TextUtils.TruncateAt.END).toString(), x, baseline, PAINT);
    }

    static void glyph(Canvas c, Apps.App app, float cx, float cy, float size) {
        if (app.glyph == null) return;
        float k = size / Math.max(app.glyph.getWidth(), app.glyph.getHeight());
        float w = app.glyph.getWidth() * k / 2, h = app.glyph.getHeight() * k / 2;
        PAINT.setColor(0xffffffff);
        AT.set(cx - w, cy - h, cx + w, cy + h);
        c.drawBitmap(app.glyph, null, AT, PAINT);
    }
}

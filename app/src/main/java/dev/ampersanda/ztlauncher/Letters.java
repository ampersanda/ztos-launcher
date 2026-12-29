// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.FocusFinder;
import android.view.View;
import android.view.ViewGroup;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** The letters over the app list, turning in one after the other (Swivel, core/zrnboard.h in ztMETRO). */
@SuppressLint("ViewConstructor")
final class Letters extends ViewGroup {
    private static final int CELLS = 28;
    private final Paint scrim = new Paint();
    private float dark;
    private ValueAnimator run;
    private boolean open;
    private int cols = 4;

    Letters(Context c, Predicate<Character> has, Consumer<Character> pick) {
        super(c);
        setWillNotDraw(false);
        setOnClickListener(v -> close());
        setFocusable(false);
        for (int i = 0; i < CELLS; i++) {
            char letter = i == 0 ? '#' : i == 27 ? Apps.OTHER : (char) ('a' + i - 1);
            boolean live = has.test(letter);
            MetroView v = new MetroView(c) {
                @Override protected void onDraw(Canvas g) {
                    float p = Look.p;
                    g.drawColor(live ? Look.accent : 0xff262626);
                    words(g, String.valueOf(letter), Look.semilight, 27, 9 * p, getHeight() - 14 * p, getWidth(), live ? 0xffffffff : 0xff666666);
                }
            };
            v.setContentDescription(letter == Apps.OTHER ? c.getString(R.string.other_letters) : String.valueOf(letter));
            v.setEnabled(live);
            v.setOnClickListener(x -> {
                if (!open) return;
                pick.accept(letter);
                close();
            });
            addView(v);
        }
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
        // smaller on a short screen, so that every row fits
        cols = getMeasuredWidth() > getMeasuredHeight() ? 7 : 4;
        float p = Look.p, side = Math.min((getMeasuredWidth() - 32 * p - (cols - 1) * 9 * p) / cols, (getMeasuredHeight() - 9 * p) / (CELLS / cols) - 9 * p);
        int s = MeasureSpec.makeMeasureSpec((int) side, MeasureSpec.EXACTLY);
        for (int i = 0; i < CELLS; i++) getChildAt(i).measure(s, s);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int side = getChildAt(0).getMeasuredWidth(), pitch = side + Math.round(9 * Look.p);
        for (int i = 0; i < CELLS; i++) {
            int x = Math.round(16 * Look.p) + i % cols * pitch, y = Math.round(9 * Look.p) + i / cols * pitch;
            getChildAt(i).layout(x, y, x + side, y + side);
        }
    }

    @Override protected void onDraw(Canvas c) {
        scrim.setColor(Look.back);
        scrim.setAlpha(Math.round(217 * dark));
        c.drawPaint(scrim);
    }

    void open() {
        open = true;
        swing(-45, 0, 300, true);
        if (!isInTouchMode()) requestFocus();
        getChildAt(1).sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
    }

    /** The keypad stays among the letters. */
    @Override public View focusSearch(View from, int way) { return FocusFinder.getInstance().findNextFocus(this, from, way); }

    void close() {
        if (!open) return;
        open = false;
        swing(0, 60, 200, false);
    }

    private void swing(float from, float to, float life, boolean in) {
        if (run != null) run.cancel();
        float total = 12 * (CELLS - 1) + life;
        run = ValueAnimator.ofFloat(0, total);
        run.setDuration((long) total);
        run.setInterpolator(null);
        run.addUpdateListener(a -> {
            float ms = (float) a.getAnimatedValue();
            for (int i = 0; i < CELLS; i++) {
                View v = getChildAt(i);
                float t = (ms - 12 * i) / life, u = Math.max(0, Math.min(1, t));
                double k = in ? 200 / 30.0 : 5;
                double ease = in ? 1 - (Math.exp(k * (1 - u)) - 1) / (Math.exp(k) - 1) : (Math.exp(k * u) - 1) / (Math.exp(k) - 1);
                v.setCameraDistance(getHeight() * 1.64f);
                v.setPivotY(v.getHeight() / 2f);
                v.setRotationX((float) (from + (to - from) * ease));
                v.setAlpha(in ? (t < 0 ? 0 : 1) : (t >= 1 ? 0 : 1));
            }
            dark = in ? Math.min(1, ms / 100) : 1 - ms / total;
            invalidate();
            if (!in && ms >= total) post(() -> { if (getParent() != null) ((ViewGroup) getParent()).removeView(this); });
        });
        run.start();
    }
}

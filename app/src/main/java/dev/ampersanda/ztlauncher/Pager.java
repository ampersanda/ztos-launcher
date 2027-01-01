// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import java.util.function.BooleanSupplier;

/** Pages side by side: Start and the app list, or the sections of a hub. */
final class Pager extends FrameLayout {
    float page;
    BooleanSupplier locked = () -> false;
    Runnable settled = () -> { }, moved = () -> { };
    /** How much of the next page shows beside this one, in pixels. */
    int peek;
    private final int slop;
    private float downX, downY, from;
    private VelocityTracker speed;
    private ValueAnimator run;

    Pager(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setClipChildren(false);
    }

    private void show(float to) {
        page = Math.max(0, Math.min(getChildCount() - 1, to));
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            float x = (i - page) * (getWidth() - peek);
            v.setTranslationX(x);
            // the one out of sight takes no focus and is not read out
            v.setVisibility(Math.abs(x) >= getWidth() ? INVISIBLE : VISIBLE);
        }
        moved.run();
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        show(page);
    }

    void go(int to, boolean smooth) {
        if (run != null) run.cancel();
        if (!smooth || page == to) {
            show(to);
            settled.run();
            return;
        }
        run = ValueAnimator.ofFloat(page, to);
        run.setDuration(300);
        run.setInterpolator(new DecelerateInterpolator(2.2f));
        run.addUpdateListener(a -> {
            show((float) a.getAnimatedValue());
            if (page == to) settled.run();
        });
        run.start();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (locked.getAsBoolean()) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            return false;
        }
        float dx = e.getX() - downX, dy = e.getY() - downY;
        if (e.getActionMasked() != MotionEvent.ACTION_MOVE || Math.abs(dx) < slop || Math.abs(dx) < 1.5f * Math.abs(dy)) return false;
        if (page == 0 && dx > 0 || page == getChildCount() - 1 && dx < 0) return false;
        if (run != null) run.cancel();
        downX = e.getX();
        from = page;
        speed = VelocityTracker.obtain();
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (speed == null) return true;
        speed.addMovement(e);
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_MOVE) {
            show(from - (e.getX() - downX) / (getWidth() - peek));
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            speed.computeCurrentVelocity(1);
            float v = action == MotionEvent.ACTION_UP ? speed.getXVelocity() / Look.p : 0;
            speed.recycle();
            speed = null;
            go((int) (v < -0.35f ? Math.ceil(page) : v > 0.35f ? Math.floor(page) : Math.round(page)), true);
        }
        return true;
    }
}

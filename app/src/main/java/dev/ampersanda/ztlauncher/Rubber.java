// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.animation.ValueAnimator;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.AnimationUtils;
import android.view.animation.DecelerateInterpolator;
import java.util.function.Consumer;

/**
 * Past either end a list gives way to the finger slowly and is drawn back without a bounce, as
 * scroll_resist() in ztMETRO. So Start can be pulled even when all of it is on the screen. Thrown at its end, it runs
 * past it a little and comes back.
 */
final class Rubber {
    private final View list;
    private final Consumer<MotionEvent> rest;
    private final Runnable moved;
    private final int slop;
    private float downX, downY, lastY, over;
    private boolean pulling;
    /** The finger has let go of it, and it may be coasting. */
    private boolean thrown;
    private int was;
    private long wasAt;
    /** Pixels a millisecond, down the list. */
    private float speed;
    private ValueAnimator run;

    /** rest is the list's own handling of touches, which is told when the pulling takes over. */
    Rubber(View list, Consumer<MotionEvent> rest, Runnable moved) {
        this.list = list;
        this.rest = rest;
        this.moved = moved;
        slop = ViewConfiguration.get(list.getContext()).getScaledTouchSlop();
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
    }

    /** The list is now scrolled to here, in pixels. */
    void at(int scroll) {
        long now = AnimationUtils.currentAnimationTimeMillis(), took = now - wasAt;
        int by = scroll - was;
        if (by == 0 || took == 0) return;
        float before = took < 100 ? speed : 0;
        speed = by / (float) took;
        was = scroll;
        wasAt = now;
        // the step that reaches the end is cut short by it: the one before tells the speed. Without one it was put there, not thrown
        if (!thrown || before * by <= 0 || list.canScrollVertically(by)) return;
        thrown = false;
        float v = (Math.abs(before) > Math.abs(speed) ? before : speed) / Look.p;
        stop();
        run = ValueAnimator.ofFloat(0, 500);
        run.setDuration(500);
        run.setInterpolator(null); // even
        run.addUpdateListener(a -> {
            list.setTranslationY(a.getAnimatedFraction() == 1 ? 0 : -Grid.past(v, (float) a.getAnimatedValue()) * Look.p);
            moved.run();
        });
        run.start();
    }

    private void stop() {
        list.animate().cancel();
        if (run != null) run.cancel();
    }

    /** Every touch on the list goes through here first. True if it was a pull, and is not the list's. */
    boolean touch(MotionEvent e) {
        float x = e.getRawX(), y = e.getRawY(), by = y - lastY;
        lastY = y;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x;
                downY = y;
                pulling = thrown = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                if (!pulling) {
                    boolean past = by > 0 && !list.canScrollVertically(-1) || by < 0 && !list.canScrollVertically(1);
                    if (!past || Math.abs(y - downY) < slop || Math.abs(y - downY) < Math.abs(x - downX)) return false;
                    pulling = true;
                    over = list.getTranslationY();
                    stop();
                    list.getParent().requestDisallowInterceptTouchEvent(true);
                    MotionEvent cancel = MotionEvent.obtain(e);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    rest.accept(cancel);
                    cancel.recycle();
                }
                over = Grid.pull(over, by);
                list.setTranslationY(over);
                moved.run();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                thrown = !pulling;
                if (!pulling) return false;
                pulling = false;
                list.animate().translationY(0).setDuration(250).setInterpolator(new DecelerateInterpolator(2)).setUpdateListener(a -> moved.run());
                return true;
            default:
                return pulling;
        }
    }
}

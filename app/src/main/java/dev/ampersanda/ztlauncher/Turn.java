// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Matrix;
import android.view.View;
import java.util.List;
import java.util.Random;

/**
 * Tiles swinging away when an app opens and back in afterwards. The times and the curves are ztMETRO's
 * (turn_at and turn_place), which its authors measured on a Lumia 820. All tiles share one point of view.
 */
final class Turn {
    private static final float ROW = 50, LEFT = 51, OUT_LIFE = 85, TAPPED_WAIT = 80, TAPPED_LIFE = 55, IN_LIFE = 186, LAST_LATE = 70, SMALL_EARLY = 33;

    static final class Part {
        final View view;
        /** On the screen, at rest. */
        final float x, y;
        final boolean small, row, last;
        float jitStart, jitSpeed, jitTravel;

        Part(View view, float x, float y, boolean small, boolean row, boolean last) {
            this.view = view;
            this.x = x;
            this.y = y;
            this.small = small;
            this.row = row;
            this.last = last;
        }
    }

    private Turn() {}

    static ValueAnimator run(List<Part> parts, View tapped, boolean back, float width, float height, Runnable end) {
        float pitch = 2f * Look.narrow / Look.units, low = 0;
        for (Part a : parts) low = Math.max(low, a.y + a.view.getHeight());
        float bottom = low, late = 0;
        // as long as the last of these takes, and no longer: ztMETRO counts the rows of a full screen
        for (Part a : parts) if (a.view != tapped) late = Math.max(late, start(a, bottom, pitch, width));
        float total = back ? late + LAST_LATE + IN_LIFE * 1.05f + 6 : late + OUT_LIFE + TAPPED_WAIT + TAPPED_LIFE;
        Random chance = new Random();
        for (Part a : parts) {
            a.jitStart = chance.nextFloat() * 2 - 1;
            a.jitSpeed = chance.nextFloat() * 2 - 1;
            a.jitTravel = chance.nextFloat() * 2 - 1;
        }
        ValueAnimator run = ValueAnimator.ofFloat(0, total);
        run.setDuration((long) total);
        run.setInterpolator(null);
        run.addUpdateListener(v -> {
            float ms = (float) v.getAnimatedValue();
            for (Part a : parts) {
                float start = start(a, bottom, pitch, width), life;
                if (back) {
                    life = IN_LIFE * (a.small ? 0.8f : 1) * (1 + 0.05f * a.jitSpeed);
                    start = Math.min(start + 6 * a.jitStart + (a.last ? LAST_LATE : 0), total - life);
                } else if (a.view == tapped) {
                    life = TAPPED_LIFE;
                    start = total - life;
                } else {
                    life = OUT_LIFE;
                    start = Math.min(start, total - TAPPED_WAIT - TAPPED_LIFE - life);
                }
                place(a, clamp((ms - Math.max(0, start)) / life), back, width, height);
            }
        });
        run.addListener(new AnimatorListenerAdapter() {
            private boolean stopped;
            @Override public void onAnimationCancel(Animator a) { stopped = true; }
            @Override public void onAnimationEnd(Animator a) {
                if (back) for (Part b : parts) rest(b.view);
                if (!stopped) end.run();
            }
        });
        run.start();
        return run;
    }

    /** Lower rows set off first, and the right of two neighbours before the left. */
    private static float start(Part a, float bottom, float pitch, float width) {
        float up = Math.max(0, (bottom - a.y - a.view.getHeight()) / pitch);
        float left = a.row ? 0.5f : clamp((0.75f - (a.x + a.view.getWidth() / 2f) / width) / 0.5f);
        return Math.max(0, ROW * up + LEFT * left - (a.small ? SMALL_EARLY : 0));
    }

    static void rest(View v) {
        v.setAnimationMatrix(null);
        v.setAlpha(1);
    }

    /** u: how far through its own swing the tile is, 0 to 1. */
    private static void place(Part a, float u, boolean back, float width, float height) {
        View v = a.view;
        float w = v.getWidth(), span = a.row ? 110 * Look.p : w;
        float eye = height / 2 / (float) Math.tan(Math.toRadians(17));
        double angle;
        float z, dx, alpha;
        boolean right = false;
        if (back) {
            float land = u <= 0.5f ? 1 : 1 - smooth((u - 0.5f) / 0.5f);
            angle = Math.toRadians(69.8 * Math.exp(-2.649 * u) * Math.pow(1 - Math.min(u, 0.5), 0.165) * land);
            z = -0.182f * eye * (float) Math.exp(-1.656 * u) * (1 - u) * (1 - u);
            dx = span * (float) (-0.476 * Math.exp(-7.157 * u) + (1 + 0.15 * a.jitTravel) * 0.193 * Math.exp(-0.849 * u)) * (1 - smooth(u));
            alpha = (0.7f + 0.3f * (float) Math.cos(angle)) * Math.min(1, u / 0.08f);
            right = !a.row && a.x + w / 2 < width / 2 - 1;
        } else {
            angle = -Math.toRadians(45) * u * u;
            z = 0.09f * eye * u * u;
            dx = -(0.047f + 0.051f * clamp((a.x + span / 2) / width)) * width * (float) Math.pow(u, 2.5);
            alpha = u < 0.7f ? 1 : (1 - u) / 0.3f;
        }
        // the tile turned round one of its edges and seen from the middle of the screen
        float sin = (float) Math.sin(angle), cos = (float) Math.cos(angle);
        float from = right ? -w : 0, hinge = a.x + (right ? w : 0) + dx, cx = width / 2 - a.x, cy = height / 2 - a.y;
        float depth = eye - z + from * sin;
        Matrix m = new Matrix();
        m.setValues(new float[] {
            cx * sin + eye * cos, 0, cx * depth + eye * (hinge + from * cos - width / 2),
            cy * sin, eye, cy * depth - eye * cy,
            sin, 0, depth });
        v.setAnimationMatrix(m);
        v.setAlpha(alpha);
    }

    private static float clamp(float x) { return x < 0 ? 0 : Math.min(x, 1); }

    private static float smooth(float x) { return x * x * (3 - 2 * x); }
}

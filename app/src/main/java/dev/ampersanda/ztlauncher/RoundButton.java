// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

/** The round buttons: into the app list, search, and the two on a tile being edited. */
@SuppressLint("ViewConstructor")
final class RoundButton extends MetroView {
    static final int ARROW = 0, SEARCH = 1, UNPIN = 2, RESIZE = 3;
    private final int kind;
    /** Which way the resize arrow points, in degrees. */
    float angle;

    RoundButton(Context c, int kind, int text) {
        super(c);
        this.kind = kind;
        setContentDescription(c.getString(text));
        setForeground(Look.outline(24, 4, 4, 4, 4));
    }

    @Override protected void onDraw(Canvas c) {
        float p = Look.p, m = getWidth() / 2f, r = (kind < UNPIN ? 14.7f : 15) * p, a = 6.5f * p;
        Paint q = PAINT;
        if (kind >= UNPIN) {
            q.setStyle(Paint.Style.FILL);
            q.setColor(Look.fore);
            c.drawCircle(m, m, r, q);
        }
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(1.7f * p);
        q.setColor(kind < UNPIN ? Look.fore : Look.back);
        if (kind < UNPIN) c.drawCircle(m, m, r, q);
        if (kind == SEARCH) {
            c.drawCircle(m + 1.5f * p, m - 1.5f * p, 4.7f * p, q);
            c.drawLine(m - 2 * p, m + 2 * p, m - 6.5f * p, m + 6.5f * p, q);
        } else if (kind == UNPIN) {
            c.drawLine(m - a * 0.8f, m - a * 0.8f, m + a * 0.8f, m + a * 0.8f, q);
            c.drawLine(m - a * 0.8f, m + a * 0.8f, m + a * 0.8f, m - a * 0.8f, q);
        } else {
            c.save();
            c.rotate(angle, m, m);
            c.drawLine(m - a, m, m + a, m, q);
            c.drawLine(m + a * 0.2f, m - a * 0.8f, m + a, m, q);
            c.drawLine(m + a * 0.2f, m + a * 0.8f, m + a, m, q);
            c.restore();
        }
        q.setStyle(Paint.Style.FILL);
    }
}

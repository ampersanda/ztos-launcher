// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/** The round buttons: into the app list, search, apps with widgets, the two on a tile being edited, and those of the music. */
@SuppressLint("ViewConstructor")
final class RoundButton extends MetroView {
    static final int ARROW = 0, SEARCH = 1, WIDGETS = 2, UNPIN = 3, RESIZE = 4, BACK = 5, PLAY = 6, NEXT = 7;
    private final int kind;
    /** Which way the resize arrow points, in degrees. */
    float angle;
    /** Turned on: filled. */
    boolean on;
    private final Path shape = new Path();

    RoundButton(Context c, int kind, int text) {
        super(c);
        this.kind = kind;
        setContentDescription(c.getString(text));
        setForeground(Look.outline(24, 4, 4, 4, 4));
    }

    @Override protected void onDraw(Canvas c) {
        float p = Look.p, m = getWidth() / 2f, r = kind >= BACK ? m - 5 * p : (kind < UNPIN ? 14.7f : 15) * p, a = 6.5f * p;
        Paint q = PAINT;
        boolean full = kind == UNPIN || kind == RESIZE || on && kind != PLAY;
        if (full) {
            q.setStyle(Paint.Style.FILL);
            q.setColor(Look.fore);
            c.drawCircle(m, m, r, q);
        }
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(1.7f * p);
        q.setColor(full ? Look.back : Look.fore);
        if (!full) c.drawCircle(m, m, r, q);
        if (kind == SEARCH) {
            c.drawCircle(m + 1.5f * p, m - 1.5f * p, 4.7f * p, q);
            c.drawLine(m - 2 * p, m + 2 * p, m - 6.5f * p, m + 6.5f * p, q);
        } else if (kind == WIDGETS) { // a wide tile over two small ones
            c.drawRect(m - a, m - a, m + a, m - 1.2f * p, q);
            c.drawRect(m - a, m + 1.8f * p, m - 1.5f * p, m + a, q);
            c.drawRect(m + 1.5f * p, m + 1.8f * p, m + a, m + a, q);
        } else if (kind >= BACK) {
            q.setStyle(Paint.Style.FILL);
            if (kind == PLAY && on) { // playing: it pauses
                c.drawRect(m - a * 0.8f, m - a, m - a * 0.2f, m + a, q);
                c.drawRect(m + a * 0.2f, m - a, m + a * 0.8f, m + a, q);
            } else {
                float way = kind == BACK ? -1 : 1, tip = kind == PLAY ? a : a * 0.7f;
                shape.rewind();
                shape.moveTo(m - way * a * 0.7f, m - a);
                shape.lineTo(m + way * tip, m);
                shape.lineTo(m - way * a * 0.7f, m + a);
                shape.close();
                c.drawPath(shape, q);
                if (kind != PLAY) c.drawRect(m + way * a * 0.85f - 0.9f * p, m - a, m + way * a * 0.85f + 0.9f * p, m + a, q);
            }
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

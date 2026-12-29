// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.DisplayMetrics;
import java.io.File;

/** Colours, fonts, sizes and what the user chose. */
final class Look {
    /** ztMETRO's palette, lime to taupe. */
    static final int[] ACCENTS = {
        0xffa4c400, 0xff60a917, 0xff008a00, 0xff00aba9, 0xff1ba1e2, 0xff0050ef, 0xff6a00ff, 0xffaa00ff, 0xfff472d0, 0xffd80073,
        0xffa20025, 0xffe51400, 0xfffa6800, 0xfff0a30a, 0xffe3c800, 0xff825a2c, 0xff6d8764, 0xff647687, 0xff76608a, 0xff87794e };

    static Typeface light, semilight, regular;
    /** One point: ztMETRO is laid out on a screen 360 points wide. */
    static float p;
    /** The screen's short side, in pixels. Tiles keep their size when the phone is turned. */
    static int narrow;
    static float text;
    static final int MAX_CORNER = 32;
    static int accent, back, fore, units;
    /** Widgets with square corners on a tile of their own, or as their apps draw them. */
    static boolean square;
    /** How round the corners of such a widget's tile are, in points. 0 is square. */
    static int corner;
    static BitmapShader photo;
    private static Bitmap picture;
    private static long pictureOf = -1;
    static int stamp;

    private Look() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("start", Context.MODE_PRIVATE); }

    static File photoFile(Context c) { return new File(c.getFilesDir(), "photo.jpg"); }

    static void read(Context c) {
        if (light == null) {
            light = c.getResources().getFont(R.font.light);
            semilight = c.getResources().getFont(R.font.semilight);
            regular = c.getResources().getFont(R.font.regular);
        }
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        p = Math.min(Math.min(m.widthPixels, m.heightPixels) / 360f, m.density * 1.4f);
        narrow = Math.min(m.widthPixels, m.heightPixels);
        text = p * Math.min(c.getResources().getConfiguration().fontScale, 1.3f);
        SharedPreferences s = prefs(c);
        accent = s.getInt("accent", 0xff0050ef);
        boolean dark = s.getBoolean("dark", true);
        back = dark ? Color.BLACK : Color.WHITE;
        fore = dark ? Color.WHITE : Color.BLACK;
        units = s.getInt("units", 6);
        square = s.getBoolean("square", false);
        corner = Math.max(0, Math.min(MAX_CORNER, s.getInt("corner", 0)));
        stamp = s.getInt("stamp", 0);
        photo = null;
        // decoded again only when it is another file: every choice in the settings reads all of this
        File file = photoFile(c);
        long now = mark(file);
        if (now != pictureOf) {
            pictureOf = now;
            picture = now == 0 ? null : BitmapFactory.decodeFile(file.getPath());
        }
        Bitmap b = picture;
        if (b != null) {
            photo = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float k = Math.max(m.widthPixels / (float) b.getWidth(), m.heightPixels / (float) b.getHeight());
            Matrix fit = new Matrix();
            fit.setScale(k, k);
            fit.postTranslate((m.widthPixels - b.getWidth() * k) / 2, (m.heightPixels - b.getHeight() * k) / 2);
            photo.setLocalMatrix(fit);
        }
    }

    private static long mark(File f) { return f.lastModified() + f.length(); }

    /** Another photo from now on: `made` becomes the launcher's file, and b is what is in it, so that it is not decoded here again. */
    static void photo(Context c, File made, Bitmap b) {
        File file = photoFile(c);
        if (!made.renameTo(file)) return;
        picture = b;
        pictureOf = mark(file);
        changed(c, prefs(c).edit());
    }

    /**
     * A foreground that shows which thing the keypad has selected; nothing is drawn while a finger is used.
     * A line in the theme's ink with one in its background inside it, so that it is seen on any colour.
     * corner is how round it is and the rest how far in from the view's edges it goes, in points.
     */
    static Drawable outline(int corner, float left, float top, float right, float bottom) { return outline(fore, back, corner, left, top, right, bottom); }

    static Drawable outline(int ink, int paper, int corner, float left, float top, float right, float bottom) {
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[] {android.R.attr.state_focused}, new InsetDrawable(
            new LayerDrawable(new Drawable[] {line(paper, 5, corner), line(ink, 3, corner)}),
            Math.round(left * p), Math.round(top * p), Math.round(right * p), Math.round(bottom * p)));
        return d;
    }

    private static Drawable line(int colour, int width, int corner) {
        GradientDrawable d = new GradientDrawable();
        d.setStroke(Math.round(width * p), colour);
        d.setCornerRadius(corner * p);
        return d;
    }

    /** How many small tiles go in a row this wide. */
    static int across(int width) { return width < narrow * 1.2f ? units : Math.min(24, Math.round(units * width / (2f * narrow)) * 2); }

    /** Saves a choice. Start reads everything again the next time it is shown. */
    static void changed(Context c, SharedPreferences.Editor e) {
        e.putInt("stamp", prefs(c).getInt("stamp", 0) + 1).apply();
        read(c);
    }
}

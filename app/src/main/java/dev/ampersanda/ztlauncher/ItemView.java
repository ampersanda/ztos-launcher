// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.annotation.SuppressLint;
import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.Uri;
import android.provider.ContactsContract;
import android.util.LruCache;
import android.util.Size;
import android.view.View;
import java.io.IOException;
import java.io.InputStream;

/** One thing in a hub: a row as in the app list, or a square with its picture. */
@SuppressLint("ViewConstructor")
final class ItemView extends MetroView {
    private static final Bitmap NONE = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
    private static final LruCache<String, Bitmap> SHOTS = new LruCache<>((int) Math.min(48 << 20, Runtime.getRuntime().maxMemory() / 6)) {
        @Override protected int sizeOf(String key, Bitmap b) { return b.getByteCount(); }
    };
    private static final Matrix PLACE = new Matrix();
    private static final Path PLAY = new Path();
    /** How wide the square is, in pixels. 0: a row. */
    final int side;
    private volatile Hub.Item item;
    private char letter;
    private Bitmap shot;

    ItemView(Context c, int side) {
        super(c);
        this.side = side;
    }

    void set(Hub.Item next) {
        item = next;
        shot = null;
        setVisibility(next == null ? View.INVISIBLE : View.VISIBLE);
        if (next == null) return;
        setContentDescription(next.spoken != null ? next.spoken.get() : next.sub.isEmpty() ? next.label : next.label + ", " + next.sub);
        if (next.open != null) setOnClickListener(v -> next.open.run());
        setClickable(next.open != null);
        if (next.image != null) load(next);
        invalidate();
    }

    /** A heading that opens the letters. The keypad goes past it. */
    void letter(char c, Runnable open) {
        letter = c;
        setFocusable(false);
        setContentDescription(getContext().getString(R.string.jump, c == Apps.OTHER ? getContext().getString(R.string.other_letters) : String.valueOf(c)));
        setOnClickListener(v -> open.run());
        invalidate();
    }

    private void load(Hub.Item of) {
        int size = side > 0 ? side : Math.round(AppList.ICON * Look.p);
        String key = size + " " + of.image;
        shot = SHOTS.get(key);
        if (shot != null) return;
        Context app = getContext().getApplicationContext();
        Hub.READ.execute(() -> {
            if (item != of) return; // scrolled past meanwhile
            Bitmap b = SHOTS.get(key);
            if (b == null) {
                b = read(app, of.image, size);
                if (b == null) b = NONE;
                SHOTS.put(key, b);
            }
            Bitmap found = b;
            Apps.MAIN.post(() -> {
                if (item != of) return;
                shot = found;
                invalidate();
            });
        });
    }

    /** Lets go of pictures until they take no more than this many bytes, those seen last kept. */
    static void trim(int to) { SHOTS.trimToSize(to); }

    /** Null if there is no picture to be had. */
    static Bitmap read(Context c, Uri uri, int size) {
        ContentResolver from = c.getContentResolver();
        try {
            if (!ContactsContract.AUTHORITY.equals(uri.getAuthority())) return from.loadThumbnail(uri, new Size(size, size), null);
            try (InputStream in = from.openInputStream(uri)) { // contacts have small ones of their own
                return BitmapFactory.decodeStream(in);
            }
        } catch (IOException | RuntimeException e) {
            return null; // deleted meanwhile, or it cannot be read
        }
    }

    @Override protected void onMeasure(int w, int h) {
        int high = side > 0 ? side : Math.round(AppList.ROW * Look.p);
        setMeasuredDimension(side > 0 ? side : MeasureSpec.getSize(w), high);
    }

    private boolean pictured() { return shot != null && shot != NONE; }

    /** The picture filling a square, or the accent colour with what stands for it. */
    private void square(Canvas c, float x, float y, float s) {
        PAINT.setStyle(Paint.Style.FILL);
        if (pictured()) {
            fill(c, shot, x, y, s, s);
        } else {
            // grey until the picture is there, and then the colour if there is none
            PAINT.setColor(item.image != null && shot == null ? 0xff3a3a3a : Look.accent);
            c.drawRect(x, y, x + s, y + s, PAINT);
            if (item.app != null) glyph(c, item.app, x + s / 2, y + s / 2, s * 0.55f);
            else if (item.mark != null && side == 0) words(c, item.mark, Look.semilight, 22, x + 7 * Look.p, y + s - 9 * Look.p, s, 0xffffffff);
        }
        if (!item.video) return;
        float m = x + s / 2, n = y + s / 2, a = s * 0.08f;
        PAINT.setColor(0x80000000);
        c.drawCircle(m, n, a * 2, PAINT);
        PLAY.rewind();
        PLAY.moveTo(m - a * 0.7f, n - a);
        PLAY.lineTo(m + a, n);
        PLAY.lineTo(m - a * 0.7f, n + a);
        PLAY.close();
        PAINT.setColor(0xffffffff);
        c.drawPath(PLAY, PAINT);
    }

    /** A picture filling a place, its middle in the middle. */
    static void fill(Canvas c, Bitmap b, float x, float y, float w, float h) {
        float k = Math.max(w / b.getWidth(), h / b.getHeight());
        PLACE.setScale(k, k);
        PLACE.postTranslate(x + (w - b.getWidth() * k) / 2, y + (h - b.getHeight() * k) / 2);
        PAINT.setColor(0xffffffff);
        c.save();
        c.clipRect(x, y, x + w, y + h);
        c.drawBitmap(b, PLACE, PAINT);
        c.restore();
    }

    @Override protected void onDraw(Canvas c) {
        float p = Look.p, x = Hub.SIDE * p, s = AppList.ICON * p;
        if (item == null && letter != 0) {
            float in = 0.75f * p;
            PAINT.setColor(Look.accent);
            PAINT.setStyle(Paint.Style.STROKE);
            PAINT.setStrokeWidth(1.5f * p);
            c.drawRect(x + in, in, x + s - in, s - in, PAINT);
            words(c, String.valueOf(letter), Look.semilight, 27, x + 5 * p, s - 9 * p, s, Look.accent);
            return;
        }
        if (item == null) return;
        if (side > 0) {
            square(c, 0, 0, side);
            if (item.label.isEmpty()) return;
            if (pictured()) { // darkened a little for the label
                PAINT.setColor(0x59000000);
                c.drawRect(0, side - 30 * p, side, side, PAINT);
            }
            words(c, item.label, Look.regular, 13, 8 * p, side - 10 * p, side - 16 * p, 0xffffffff);
            return;
        }
        if (item.image != null || item.mark != null || item.app != null) {
            square(c, x, 0, s);
            x += s + 13 * p;
        }
        float room = getWidth() - x - 8 * p;
        if (item.sub.isEmpty()) {
            words(c, item.label, Look.semilight, 22, x, 30 * p, room, Look.fore);
        } else {
            words(c, item.label, Look.semilight, 20, x, 21 * p, room, Look.fore);
            words(c, item.sub, Look.regular, 13, x, 40 * p, room, Look.fore & 0xffffff | 0xa6000000);
        }
    }
}

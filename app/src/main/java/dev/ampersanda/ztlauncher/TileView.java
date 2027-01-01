// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.appwidget.AppWidgetHostView;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import java.util.List;

/** A tile on Start: an app, which turns over to show its newest notification, or a widget. The gallery's tile goes through the newest photos, and the people hub's is made of faces. */
@SuppressLint("ViewConstructor")
final class TileView extends MetroView {
    private static final Paint WINDOW = new Paint(Paint.FILTER_BITMAP_FLAG);
    final Apps.App app;
    AppWidgetHostView widget;
    int size;
    int row, col, x, y, w, h;
    /** Where the tile is on the screen, for the photo seen through it. */
    float screenX, screenY;
    private Notes.Live live;
    private boolean playing, back;
    private ValueAnimator turning;
    private final Runnable flip = this::flip;

    TileView(Context c, Apps.App app, int size) {
        super(c);
        this.app = app;
        this.size = size;
        setContentDescription(app.label);
    }

    // ---- live

    void live(Notes.Live next) {
        if (widget != null || next == null && live == null) return;
        live = next;
        setContentDescription(live == null ? app.label
            : app.label + ", " + (live.count == 0 ? live.title : getResources().getQuantityString(R.plurals.notes, live.count, live.count)));
        if (!hasBack()) front();
        play(playing);
        invalidate();
    }

    private boolean hasBack() { return live != null && size != Grid.SMALL && !(live.title.isEmpty() && live.text.isEmpty()); }

    /** On while Start is being looked at. The times are ztMETRO's. */
    void play(boolean on) {
        playing = on;
        if (!on || !hasBack()) {
            removeCallbacks(flip);
            if (back) front();
        } else if (!isWaiting) {
            later(2000 + (long) (Math.random() * 4000));
        }
        cycle(on && (pictures() || faces()));
    }

    private boolean isWaiting;

    private void later(long ms) {
        isWaiting = true;
        postDelayed(flip, ms);
    }

    @Override public boolean removeCallbacks(Runnable r) {
        if (r == flip) isWaiting = false;
        return super.removeCallbacks(r);
    }

    /** At once back to the front. */
    private void front() {
        if (turning != null) turning.cancel();
        back = false;
        setRotationX(0);
        invalidate();
    }

    private void flip() {
        isWaiting = false;
        if (!playing || !hasBack()) return;
        boolean toBack = !back;
        setPivotX(w / 2f);
        setPivotY(h / 2f);
        setCameraDistance(getRootView().getHeight() * 1.64f);
        turning = ValueAnimator.ofFloat(0, 180);
        turning.setDuration(520);
        turning.setInterpolator(new OvershootInterpolator(0.8f));
        turning.addUpdateListener(a -> {
            float v = (float) a.getAnimatedValue();
            if (v > 90 && back != toBack) {
                back = toBack;
                invalidate();
            }
            setRotationX(v > 90 ? v - 180 : v);
        });
        turning.start();
        later(toBack ? 5000 + (long) (Math.random() * 3000) : 4000 + (long) (Math.random() * 6000));
    }

    // ---- the gallery's tile, as the Photos tile of Windows Phone 8: a photo drifts up, the next one comes in from below

    private static final Matrix PLACE = new Matrix();
    private int shot;
    private float pass;
    private boolean cycling;
    private ValueAnimator passing;
    private final Runnable next = this::next;

    private boolean pictures() {
        return widget == null && !Pins.is(app.key) && size != Grid.SMALL && !Photos.shots.isEmpty()
            && (Photos.galleries.contains(app.component.getPackageName()) || PhotosHub.class.getName().equals(app.component.getClassName()));
    }

    private void cycle(boolean on) {
        if (on == cycling) return;
        cycling = on;
        removeCallbacks(next);
        if (on) {
            postDelayed(next, pause());
        } else {
            if (passing != null) passing.cancel();
            pass = 0;
            invalidate();
        }
    }

    private long pause() { return faces() ? 1200 + (long) (Math.random() * 1800) : 3000 + (long) (Math.random() * 3000); }

    private void next() {
        boolean faces = faces();
        if (faces) turned = (int) (Math.random() * cells.length);
        else if (Photos.shots.size() < 2) return;
        passing = ValueAnimator.ofFloat(0, 1);
        passing.setDuration(faces ? 500 : 2600);
        passing.setInterpolator(new LinearInterpolator());
        passing.addUpdateListener(a -> {
            pass = (float) a.getAnimatedValue();
            invalidate();
        });
        passing.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (!cycling) return; // stopped, not finished
                if (faces) cells[turned]++;
                else shot++;
                pass = 0;
                invalidate();
                postDelayed(next, pause());
            }
        });
        passing.start();
    }

    private void picture(Canvas c, int at, float drift, float down) {
        Bitmap b = Photos.shots.get(at % Photos.shots.size());
        float[] fit = Grid.cover(b.getWidth(), b.getHeight(), w, h, drift);
        PLACE.setScale(fit[0], fit[0]);
        PLACE.postTranslate(fit[1], fit[2] + down);
        c.drawBitmap(b, PLACE, WINDOW);
    }

    /** The last 600 ms of a pass are the next photo coming in, slowing as it arrives. */
    private void pictures(Canvas c) {
        float in = Math.max(0, (pass - 1) * 2600 / 600 + 1), left = (1 - in) * (1 - in);
        WINDOW.setShader(null);
        c.save();
        c.clipRect(0, 0, w, h);
        picture(c, shot, pass, 0);
        if (in > 0) picture(c, shot + 1, 0, h * left);
        c.restore();
        PAINT.setColor(0x26000000); // darkened a little for the label
        c.drawRect(0, 0, w, h, PAINT);
    }

    // ---- the people hub's tile, as on Windows Phone 8: faces and colours in small squares, one of which turns now and then

    private int[] cells = {};
    private int turned;

    private boolean faces() { return widget == null && size != Grid.SMALL && PeopleHub.is(app) && !PeopleHub.faces.isEmpty(); }

    private void faces(Canvas c) {
        int across = size == Grid.WIDE ? 6 : 3, n = across * 3, all = PeopleHub.faces.size();
        if (cells.length != n) {
            cells = new int[n];
            for (int i = 0; i < n; i++) cells[i] = i * 5; // not in the order they come in
            turned = 0;
        }
        // with few faces there are plain squares between them
        int kinds = Math.max(all, 6);
        for (int i = 0; i < n; i++) {
            boolean turning = i == turned && pass > 0;
            int what = Math.floorMod(cells[i] + (turning && pass > 0.5f ? 1 : 0), kinds);
            float x = w * (i % across) / (float) across, y = h * (i / across) / 3f, cw = w / (float) across, ch = h / 3f;
            c.save();
            c.clipRect(x, y, x + cw, y + ch);
            if (turning) c.scale(1, Math.max(0.01f, Math.abs(1 - 2 * pass)), x + cw / 2, y + ch / 2);
            if (what < all) {
                ItemView.fill(c, PeopleHub.faces.get(what), x, y, cw + 1, ch + 1);
            } else {
                PAINT.setColor(Look.accent);
                c.drawRect(x, y, x + cw + 1, y + ch + 1, PAINT);
                PAINT.setColor(what % 2 == 0 ? 0x26000000 : 0x26ffffff);
                c.drawRect(x, y, x + cw + 1, y + ch + 1, PAINT);
            }
            c.restore();
        }
        PAINT.setColor(0x59000000);
        c.drawRect(0, h - 28 * Look.p, w, h, PAINT); // for the label
    }

    // ---- a widget

    void hold(AppWidgetHostView v) {
        widget = v;
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS); // the arrows go from tile to tile, past what is in it
        addView(v);
        if (!Look.square) return;
        setForeground(Look.outline(Look.corner, 0, 0, 0, 0));
        // the whole tile cut to the chosen corner, whatever the widget draws
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) { o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), Look.corner * Look.p); }
        });
        setClipToOutline(true);
    }

    /** The keypad is in the widget: the arrows go among its buttons and stay there until leave(). */
    boolean inside;
    private final Drawable ring = Look.outline(0, -2, -2, -2, -2);

    /** The middle key on a widget: presses the one thing in it, or goes in among them. */
    void enter() {
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        List<View> all = widget.getFocusables(FOCUS_FORWARD);
        inside = all.size() > 1;
        if (inside) all.get(0).requestFocus();
        else setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        if (all.size() == 1) all.get(0).performClick();
    }

    /** Back to choosing among the tiles. */
    void leave() {
        boolean had = widget.hasFocus();
        inside = false;
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        if (had) requestFocus();
        invalidate();
    }

    @Override public void requestChildFocus(View child, View focused) {
        super.requestChildFocus(child, focused);
        invalidate(); // the outline is at another button
    }

    /** Where the button is that the keypad is on, or null. */
    Rect button() {
        View on = inside ? widget.findFocus() : null;
        if (on == null) return null;
        Rect at = new Rect(0, 0, on.getWidth(), on.getHeight());
        offsetDescendantRectToMyCoords(on, at);
        return at;
    }

    /** The widget was drawn anew, perhaps with pause where play was: the keypad stays at that place. */
    void stay(Rect was) {
        if (!inside) return;
        View near = null;
        double least = Double.MAX_VALUE;
        for (View v : widget.getFocusables(FOCUS_FORWARD)) {
            Rect at = new Rect(0, 0, v.getWidth(), v.getHeight());
            offsetDescendantRectToMyCoords(v, at);
            double far = Math.hypot(at.centerX() - was.centerX(), at.centerY() - was.centerY());
            if (far >= least) continue;
            least = far;
            near = v;
        }
        if (near == null) leave();
        else near.requestFocus();
    }

    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        Rect at = button();
        if (at == null || isInTouchMode()) return;
        at.intersect(2, 2, getWidth() - 2, getHeight() - 2);
        ring.setState(FOCUSED_STATE_SET);
        ring.setBounds(at);
        ring.draw(c);
    }

    @SuppressWarnings("deprecation")
    @Override protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        super.onSizeChanged(nw, nh, ow, oh);
        if (widget == null) return;
        float d = getResources().getDisplayMetrics().density;
        int dw = Math.round(nw / d), dh = Math.round(nh / d);
        post(() -> widget.updateAppWidgetSize(null, dw, dh, dw, dh));
    }

    private float downX, downY;
    private final Runnable held = this::performLongClick;

    /** A widget takes the touches itself, so a long press on it is noticed on the way in. */
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (widget == null) return false;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            postDelayed(held, ViewConfiguration.getLongPressTimeout());
        } else if (action != MotionEvent.ACTION_MOVE
                || Math.hypot(e.getX() - downX, e.getY() - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
            removeCallbacks(held);
        }
        return false;
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(held);
        removeCallbacks(flip);
        cycle(false);
        super.onDetachedFromWindow();
    }

    // ---- drawing

    @Override protected void onDraw(Canvas c) {
        if (widget != null && !Look.square) return;
        float p = Look.p;
        PAINT.setStyle(Paint.Style.FILL);
        boolean faces = !back && faces(), pictures = !back && pictures();
        if (faces) {
            faces(c);
        } else if (pictures) {
            pictures(c);
        } else if (Look.photo != null) {
            // a window onto the photo, darkened a little for the label
            WINDOW.setShader(Look.photo);
            c.save();
            c.translate(-screenX, -screenY);
            c.drawRect(screenX, screenY, screenX + w, screenY + h, WINDOW);
            c.restore();
            PAINT.setColor(back ? 0x73000000 : 0x26000000);
            c.drawRect(0, 0, w, h, PAINT);
        } else {
            PAINT.setColor(Look.accent);
            c.drawRect(0, 0, w, h, PAINT);
        }
        if (widget != null) return; // the widget draws itself on the tile
        if (size == Grid.SMALL) {
            glyph(c, app, w / 2f, h / 2f, h * 0.48f);
        } else {
            if (back) words(c);
            else if (!pictures && !faces) glyph(c, app, w / 2f, h * 0.44f, h * 0.4f);
            words(c, app.label, Look.regular, 13, 8 * p, h - 10 * p, w - 16 * p, 0xffffffff);
        }
        if (live != null && live.count > 0 && !back) {
            String count = live.count > 99 ? "99+" : String.valueOf(live.count);
            float text = size == Grid.SMALL ? 16 : 22;
            PAINT.setTypeface(Look.light);
            PAINT.setTextSize(text * Look.text);
            float wide = PAINT.measureText(count) + 1;
            words(c, count, Look.light, text, w - 8 * p - wide, 4 * p + text * Look.text, wide, 0xffffffff);
        }
    }

    private void words(Canvas c) {
        float p = Look.p, y = 8 * p, text = (size == Grid.WIDE ? 17 : 14) * Look.text;
        PAINT.setColor(0xffffffff);
        PAINT.setTextSize(text);
        for (String s : new String[] {live.title, live.text}) {
            int lines = Math.min(s == live.title ? 1 : 5, (int) ((h - 27 * p - y) / (text * 1.3f)));
            if (s.isEmpty() || lines < 1) continue;
            PAINT.setTypeface(s == live.title ? Look.regular : Look.semilight);
            StaticLayout l = StaticLayout.Builder.obtain(s, 0, s.length(), PAINT, Math.max(1, Math.round(w - 16 * p)))
                .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build();
            c.save();
            c.translate(8 * p, y);
            l.draw(c);
            c.restore();
            y += l.getHeight() + 2 * p;
        }
    }
}

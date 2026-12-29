// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ScrollView;
import java.util.ArrayList;
import java.util.List;

/** Start: the tiles, and moving, resizing and unpinning them. */
@SuppressLint("ViewConstructor")
final class StartGrid extends ViewGroup {
    interface Host {
        void open(TileView t);
        void save();
        void toList();
        void gone(TileView t);
    }

    final List<TileView> tiles = new ArrayList<>();
    final RoundButton arrow, unpin, resize;
    private final Host host;
    private final int slop;
    private TileView edit;
    // One finger carries a tile. Every way that finger can go ends the drag, so a tile is never left hanging.
    private boolean dragging, moved, held, tapOutside, touching;
    private int pointer;
    private float gripX, gripY, lastX, lastY, downX, downY;
    private long reordered;

    StartGrid(Context c, Host host) {
        super(c);
        this.host = host;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setClipChildren(false);
        arrow = new RoundButton(c, RoundButton.ARROW, R.string.all_apps);
        arrow.setOnClickListener(v -> host.toList());
        unpin = new RoundButton(c, RoundButton.UNPIN, R.string.unpin);
        unpin.setOnClickListener(v -> remove(edit));
        resize = new RoundButton(c, RoundButton.RESIZE, R.string.resize);
        resize.setOnClickListener(v -> resize());
        addView(arrow);
        for (RoundButton b : new RoundButton[] {unpin, resize}) {
            b.setVisibility(GONE);
            b.setFocusable(false); // the keypad has keys for these while a tile is edited
            b.setTranslationZ(2);
            addView(b);
        }
    }

    boolean editing() { return edit != null; }

    /** Whether the keypad is in a widget. */
    boolean inside() {
        for (TileView t : tiles) if (t.inside) return true;
        return false;
    }

    /** The keypad leaves the widget it is in. False if it is in none. */
    boolean leave() {
        for (TileView t : tiles) if (t.inside) {
            t.leave();
            return true;
        }
        return false;
    }

    void set(List<TileView> next) {
        endEdit();
        leave();
        String had = getFocusedChild() instanceof TileView ? ((TileView) getFocusedChild()).app.key : null;
        for (TileView t : tiles) removeView(t);
        tiles.clear();
        for (TileView t : next) put(t);
        live();
        play(playing);
        requestLayout();
        if (!isInTouchMode()) for (TileView t : tiles) if (t.app.key.equals(had)) t.requestFocus();
    }

    private void put(TileView t) {
        tiles.add(t);
        t.setOnClickListener(v -> {
            if (edit != null) endEdit();
            else if (t.widget == null) host.open(t);
            else if (!isInTouchMode()) t.enter();
        });
        t.setOnLongClickListener(v -> {
            beginEdit(t);
            return true;
        });
        addView(t);
    }

    void pin(TileView t) {
        put(t);
        live();
        play(playing);
        requestLayout();
        host.save();
    }

    void remove(TileView t) {
        if (t == null) return;
        endEdit();
        tiles.remove(t);
        removeView(t);
        host.gone(t);
        slide();
        host.save();
    }

    private void resize() {
        if (edit == null) return;
        int most = edit.widget == null ? Grid.WIDE : Grid.LARGE;
        edit.size = edit.size < most ? edit.size + 1 : edit.widget == null ? Grid.SMALL : Grid.MEDIUM;
        arrive();
    }

    /** The edited tile is at its new place at once; the others slide to theirs. */
    private void arrive() {
        slide();
        edit.animate().cancel();
        edit.setScaleX(1.06f);
        edit.setScaleY(1.06f);
        edit.setTranslationX(0);
        edit.setTranslationY(0);
        edit.invalidate();
        placeBadges();
        host.save();
    }

    /** While a tile is edited the keypad is its: the arrows move it, the middle key resizes it and C unpins it. */
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (edit == null || e.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(e);
        boolean first = e.getRepeatCount() == 0; // the press that began the editing may still be held
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_LEFT: return move(FOCUS_LEFT);
            case KeyEvent.KEYCODE_DPAD_RIGHT: return move(FOCUS_RIGHT);
            case KeyEvent.KEYCODE_DPAD_UP: return move(FOCUS_UP);
            case KeyEvent.KEYCODE_DPAD_DOWN: return move(FOCUS_DOWN);
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (first) resize();
                return true;
            case KeyEvent.KEYCODE_DEL:
            case KeyEvent.KEYCODE_CLEAR:
                if (first) remove(edit);
                return true;
            default: return super.dispatchKeyEvent(e);
        }
    }

    /** The edited tile takes the place of the one next to it. */
    private boolean move(int way) {
        if (dragging) return true;
        edit.requestFocus();
        View next = edit.focusSearch(way);
        int from = tiles.indexOf(edit), to = next instanceof TileView ? tiles.indexOf(next) : way == FOCUS_DOWN ? tiles.size() - 1 : from;
        if (to < 0 || to == from) return true;
        tiles.add(to, tiles.remove(from));
        arrive();
        TileView t = edit;
        t.post(() -> t.requestRectangleOnScreen(new Rect(0, 0, t.w, t.h)));
        return true;
    }

    // ---- layout

    private int place(int width) {
        int n = tiles.size(), units = Look.across(width);
        int[] size = new int[n], row = new int[n], col = new int[n];
        for (int i = 0; i < n; i++) size[i] = tiles.get(i).size;
        int rows = Grid.place(size, units, row, col);
        float gap = Math.round(Math.min(width, Look.narrow) * 0.02f), unit = (width - 4 * gap - (units - 1) * gap) / units, top = 14 * Look.p;
        for (int i = 0; i < n; i++) {
            TileView t = tiles.get(i);
            t.row = row[i];
            t.col = col[i];
            t.x = Math.round(2 * gap + col[i] * (unit + gap));
            t.y = Math.round(top + row[i] * (unit + gap));
            t.w = Math.round(Grid.across(size[i]) * (unit + gap) - gap);
            t.h = Math.round(Grid.down(size[i]) * (unit + gap) - gap);
        }
        return Math.round(top + rows * (unit + gap) + 4 * Look.p);
    }

    private int arrowTop;

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        arrowTop = place(width);
        for (TileView t : tiles) exactly(t, t.w, t.h);
        int round = Math.round(48 * Look.p);
        exactly(arrow, round, round);
        exactly(unpin, round, round);
        exactly(resize, round, round);
        setMeasuredDimension(width, Math.max(arrowTop + round + Math.round(16 * Look.p),
            MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(heightSpec) : 0)); // all of the screen, for taps
    }

    private static void exactly(View v, int w, int h) {
        v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (TileView v : tiles) v.layout(v.x, v.y, v.x + v.w, v.y + v.h);
        int round = arrow.getMeasuredWidth(), left = r - l - round - Math.round(6 * Look.p);
        arrow.layout(left, arrowTop, left + round, arrowTop + round);
        unpin.layout(0, 0, round, round);
        resize.layout(0, 0, round, round);
        placeBadges();
        scrolled();
    }

    /** Lays the tiles out again. Each slides to its new place from where it was. */
    private void slide() {
        int n = tiles.size();
        float[] x = new float[n], y = new float[n];
        for (int i = 0; i < n; i++) {
            x[i] = tiles.get(i).getX();
            y[i] = tiles.get(i).getY();
        }
        place(getWidth());
        for (int i = 0; i < n; i++) {
            TileView t = tiles.get(i);
            exactly(t, t.w, t.h);
            t.layout(t.x, t.y, t.x + t.w, t.y + t.h);
            t.setX(x[i]);
            t.setY(y[i]);
            if (!(dragging && t == edit)) t.animate().translationX(0).translationY(0).setDuration(200);
        }
        requestLayout();
    }

    /** Start was scrolled or moved: the photo stays where it is behind the tiles. */
    void scrolled() {
        if (Look.photo == null) return;
        int[] at = new int[2];
        getLocationInWindow(at);
        for (TileView t : tiles) {
            t.screenX = t.x;
            t.screenY = at[1] + t.y;
            t.invalidate();
        }
    }

    private boolean playing;

    /** Live tiles turn over only while Start is being looked at. */
    void play(boolean on) {
        playing = on;
        for (TileView t : tiles) t.play(on && edit == null);
    }

    /** The newest photos are others than before. */
    void shots() {
        for (TileView t : tiles) {
            t.play(playing && edit == null);
            t.invalidate();
        }
    }

    void live() {
        for (TileView t : tiles) t.live(Notes.of(t.app));
    }

    // ---- editing

    private void beginEdit(TileView t) {
        if (edit != null) return;
        edit = t;
        t.release();
        t.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        for (TileView o : tiles) {
            o.play(false);
            look(o);
        }
        t.setTranslationZ(1);
        unpin.setVisibility(VISIBLE);
        resize.setVisibility(VISIBLE);
        placeBadges();
        if (touching) {
            // the finger is still down: from here it carries the tile
            MotionEvent cancel = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, 0, 0, 0);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            look(t); // the cancel let it down again
            startDrag(true);
        }
    }

    private void look(TileView t) {
        float k = edit == null ? 1 : t == edit ? 1.06f : 0.92f;
        t.setPivotX(t.w / 2f);
        t.setPivotY(t.h / 2f);
        t.animate().scaleX(k).scaleY(k).rotationX(0).rotationY(0).alpha(edit == null || t == edit ? 1 : 0.55f).setDuration(180);
    }

    void endEdit() {
        if (edit == null) return;
        boolean save = dragging && moved;
        TileView was = edit;
        dragging = false;
        edit = null;
        was.setTranslationZ(0);
        for (TileView t : tiles) {
            look(t);
            t.animate().translationX(0).translationY(0);
            t.play(playing);
        }
        unpin.setVisibility(GONE);
        resize.setVisibility(GONE);
        if (save) host.save();
    }

    private void placeBadges() {
        if (edit == null) return;
        float half = unpin.getMeasuredWidth() / 2f, in = 14 * Look.p;
        float x = Math.min(edit.getX() + edit.w * 1.03f - in, getWidth() - 18 * Look.p) - half;
        unpin.setX(x);
        unpin.setY(edit.getY() - edit.h * 0.03f + 4 * Look.p - half);
        resize.setX(x);
        resize.setY(edit.getY() + edit.h * 1.03f - 4 * Look.p - half);
        boolean last = edit.size == (edit.widget == null ? Grid.WIDE : Grid.LARGE);
        resize.angle = last ? 225 : edit.size == Grid.MEDIUM ? 0 : edit.size == Grid.WIDE ? 90 : 45;
        resize.invalidate();
    }

    private void startDrag(boolean fromLongPress) {
        dragging = true;
        moved = false;
        held = fromLongPress;
        gripX = lastX - edit.getX();
        gripY = lastY - edit.getY();
        downX = lastX;
        downY = lastY;
        getParent().requestDisallowInterceptTouchEvent(true);
    }

    private void endDrag(boolean cancelled) {
        dragging = false;
        getParent().requestDisallowInterceptTouchEvent(false);
        if (!moved && !held && !cancelled) {
            endEdit(); // a tap on the tile: done
            return;
        }
        edit.animate().translationX(0).translationY(0).setDuration(200).setUpdateListener(a -> placeBadges());
        if (moved) host.save();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) leave();
        int action = e.getActionMasked();
        touching = action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL;
        if (action == MotionEvent.ACTION_DOWN) {
            if (dragging) endDrag(true);
            pointer = e.getPointerId(0);
            tapOutside = false;
        }
        int at = e.findPointerIndex(pointer);
        if (at >= 0) {
            lastX = e.getX(at);
            lastY = e.getY(at);
        }
        if (action == MotionEvent.ACTION_DOWN && edit != null && !on(unpin) && !on(resize)) {
            if (on(edit)) {
                startDrag(false);
            } else {
                tapOutside = true;
                downX = lastX;
                downY = lastY;
            }
            return true;
        }
        if (tapOutside) {
            if (Math.hypot(lastX - downX, lastY - downY) > slop || action == MotionEvent.ACTION_CANCEL) tapOutside = false;
            else if (action == MotionEvent.ACTION_UP) endEdit();
            return true;
        }
        if (!dragging) return super.dispatchTouchEvent(e);
        boolean lifted = action == MotionEvent.ACTION_POINTER_UP && e.getPointerId(e.getActionIndex()) == pointer;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL || lifted || at < 0) {
            endDrag(action == MotionEvent.ACTION_CANCEL);
        } else if (moved || Math.hypot(lastX - downX, lastY - downY) > slop) {
            if (!moved) {
                moved = true;
                edit.animate().cancel();
                edit.setScaleX(1.06f);
                edit.setScaleY(1.06f);
                postOnAnimation(this::nearEdge);
            }
            drag();
        }
        return true;
    }

    private boolean on(View v) {
        return lastX >= v.getX() && lastX < v.getX() + v.getWidth() && lastY >= v.getY() && lastY < v.getY() + v.getHeight();
    }

    /** The tile goes where the finger is and takes the place of the one its middle comes over. */
    private void drag() {
        edit.setX(lastX - gripX);
        edit.setY(lastY - gripY);
        float mx = edit.getX() + edit.w / 2f, my = edit.getY() + edit.h / 2f;
        int from = tiles.indexOf(edit), over = -1, lowest = 0;
        for (int i = 0; i < tiles.size(); i++) {
            TileView t = tiles.get(i);
            lowest = Math.max(lowest, t.y + t.h);
            if (t != edit && mx >= t.x && mx < t.x + t.w && my >= t.y && my < t.y + t.h) over = i;
        }
        if (over < 0 && my > lowest) over = tiles.size() - 1;
        long now = android.os.SystemClock.uptimeMillis();
        if (over >= 0 && over != from && now - reordered > 220) {
            reordered = now;
            tiles.add(over, tiles.remove(from));
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            slide();
        }
        placeBadges();
    }

    /** A tile held near the top or the bottom takes Start along. */
    private void nearEdge() {
        if (!dragging) return;
        ScrollView scroll = (ScrollView) getParent();
        float y = lastY - scroll.getScrollY(), zone = 56 * Look.p;
        int before = scroll.getScrollY(), step = Math.round(7 * Look.p);
        if (y < zone) scroll.scrollBy(0, -step);
        else if (y > scroll.getHeight() - zone) scroll.scrollBy(0, step);
        if (scroll.getScrollY() != before) {
            lastY += scroll.getScrollY() - before;
            drag();
        }
        postOnAnimation(this::nearEdge);
    }
}

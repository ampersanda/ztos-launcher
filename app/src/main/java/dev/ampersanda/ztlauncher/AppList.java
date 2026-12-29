// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ListView;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Every app by name, under letters, with search. Sizes as on the Lumia (LIST_* in ztMETRO). */
@SuppressLint("ViewConstructor")
final class AppList extends FrameLayout {
    interface Host {
        void open(Apps.App app, View row);
        void menu(Apps.App app, View row);
        void letters();
        boolean hasWidget(Apps.App app);
        void addWidget(Apps.App app);
    }

    static final int ICON = 45, ROW = 55, LEFT = 80, TOP = 17;
    final ListView list;
    final RoundButton search, widgets;
    /** The apps shown while only those with widgets are, which are then chosen to add one. Null: all are shown. */
    private Set<Apps.App> only;
    /** The letter whose rows are passing, kept at the top as list_pinned() in ztMETRO. */
    final View pin;
    /** Rows above this (in the list) do not show nor take a tap: they are behind the pinned letter. 0: no letter is pinned. */
    private int pinBottom;
    /** The clear band behind the pinned letter, from the top of the list to under it: no row shows through. */
    private final View band;
    private Rubber rubber;
    private boolean thrown;
    /** How fast the list is going, in pixels a millisecond, and where it was when that was last worked out. */
    private float speed;
    private int scrollWas;
    private long scrollAt;
    private final EditText box;
    private final Host host;
    private List<Apps.App> apps = new ArrayList<>();
    /** An App, or a Character for a letter. */
    private final List<Object> rows = new ArrayList<>();
    /** Which rows are letters. */
    private int[] letters = {};
    private boolean searching;

    AppList(Context c, Host host) {
        super(c);
        this.host = host;
        float p = Look.p;
        list = new ListView(c) {
            { rubber = new Rubber(this, e -> super.onTouchEvent(e), () -> pin()); }
            private final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
            private float downX, downY;
            /** A finger went down on the pinned letter's band while the list was still. */
            private boolean band;
            @Override protected void onFocusChanged(boolean on, int way, android.graphics.Rect from) {
                super.onFocusChanged(on, way, from);
                if (on && !laying && !isInTouchMode()) post(AppList.this::enter);
            }
            /** Laying out its rows the list takes the focus for a moment, which is nobody coming in. */
            private boolean laying;
            @Override protected void layoutChildren() {
                laying = true;
                super.layoutChildren();
                laying = false;
            }
            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                // kept from the rows behind the pinned letter; the list itself still scrolls
                boolean behind = e.getActionMasked() == MotionEvent.ACTION_DOWN && e.getY() < pinBottom;
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    // a finger on a list that is coasting stops it and is not a tap; only a glide that can be seen
                    // counts, 400 points a second, as in ztMETRO
                    band = behind && !(thrown && speed > 0.4f * Look.p);
                    downX = e.getX();
                    downY = e.getY();
                }
                return rubber.touch(e) || super.onInterceptTouchEvent(e) || behind;
            }
            @Override public boolean onTouchEvent(MotionEvent e) {
                // the letter's square and 6 points either side of it, as header_at() in ztMETRO
                float x = e.getX(), y = e.getY(), q = Look.p;
                if (band && e.getActionMasked() == MotionEvent.ACTION_UP && Math.hypot(x - downX, y - downY) < slop
                        && x >= (LEFT - 6) * q && x < (LEFT + ICON + 6) * q && y >= pinBottom - ROW * q && y < pinBottom) {
                    playSoundEffect(SoundEffectConstants.CLICK);
                    host.letters();
                }
                return rubber.touch(e) || super.onTouchEvent(e);
            }
        };
        list.setDivider(null);
        list.setSelector(new ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        list.setClipChildren(false);
        list.setItemsCanFocus(true);
        list.setAdapter(adapter);
        addView(list);
        // over the list, but the list takes their touches: a finger on the letter scrolls the list, and it does not lean
        band = new View(c);
        band.setVisibility(GONE);
        addView(band, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round((TOP + ROW) * p)));
        pin = new RowView(c);
        pin.setVisibility(GONE);
        pin.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(pin, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(ROW * p)));
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int state) { thrown = state == SCROLL_STATE_FLING; }
            @Override public void onScroll(AbsListView v, int first, int shown, int total) { pin(); }
        });
        search = new RoundButton(c, RoundButton.SEARCH, R.string.search);
        search.setOnClickListener(v -> searchBegin());
        int round = Math.round(48 * p);
        LayoutParams at = new LayoutParams(round, round);
        at.leftMargin = Math.round(51 * p) - round / 2 - Math.round(8 * p);
        at.topMargin = Math.round((TOP + ICON / 2f) * p) - round / 2;
        addView(search, at);
        widgets = new RoundButton(c, RoundButton.WIDGETS, R.string.with_widgets);
        widgets.setOnClickListener(v -> filter(only == null));
        LayoutParams under = new LayoutParams(round, round);
        under.leftMargin = at.leftMargin;
        under.topMargin = at.topMargin + Math.round(ROW * p);
        addView(widgets, under);
        box = new EditText(c);
        box.setHint(R.string.search);
        box.setTypeface(Look.semilight);
        box.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * Look.text);
        box.setSingleLine();
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        box.setPadding(Math.round(10 * p), 0, Math.round(10 * p), 0);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setForeground(Look.outline(0, 0, 0, 0, 0));
        box.setVisibility(GONE);
        box.setOnEditorActionListener((v, action, e) -> {
            for (Object o : rows) if (o instanceof Apps.App) {
                choose((Apps.App) o, null);
                break;
            }
            return true;
        });
        box.setOnKeyListener((v, code, e) -> { // the middle key would bring up the keyboard
            if (code != KeyEvent.KEYCODE_DPAD_CENTER) return false;
            if (e.getAction() == KeyEvent.ACTION_UP) box.onEditorAction(EditorInfo.IME_ACTION_GO);
            return true;
        });
        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void afterTextChanged(Editable s) { fill(); }
        });
        LayoutParams wide = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(44 * p));
        wide.setMargins(Math.round(16 * p), Math.round(12 * p), Math.round(16 * p), 0);
        addView(box, wide);
        look();
    }

    void look() {
        list.setPadding(0, Math.round((searching ? 70 : TOP) * Look.p), 0, Math.round(24 * Look.p));
        box.setTextColor(0xff000000);
        box.setHintTextColor(0xff666666);
        box.setBackgroundColor(Look.back == 0xff000000 ? 0xffffffff : 0xffe0e0e0);
        band.setBackgroundColor(Look.back);
        search.invalidate();
        widgets.invalidate();
        adapter.notifyDataSetChanged();
    }

    void set(List<Apps.App> next) {
        apps = next;
        if (only != null) only = withWidgets();
        fill();
    }

    private Set<Apps.App> withWidgets() { return apps.stream().filter(host::hasWidget).collect(Collectors.toSet()); }

    private void choose(Apps.App app, View row) {
        if (only != null) host.addWidget(app);
        else host.open(app, row);
    }

    boolean filtered() { return only != null; }

    /** Only the apps that have widgets, or all again. */
    void filter(boolean on) {
        if (on == (only != null)) return;
        only = on ? withWidgets() : null;
        widgets.on = on;
        widgets.setSelected(on);
        widgets.invalidate();
        fill();
        list.setAdapter(adapter); // from the top
    }

    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.getDefault());
    }

    private void fill() {
        rows.clear();
        String q = searching ? plain(box.getText().toString().trim()) : "";
        char letter = 0;
        for (Apps.App a : apps) {
            if (only != null && !only.contains(a)) continue;
            if (searching) {
                String name = plain(a.label);
                if (name.contains(q) || Grid.spells(name, q)) rows.add(a);
                continue;
            }
            if (a.letter != letter) rows.add(letter = a.letter);
            rows.add(a);
        }
        letters = java.util.stream.IntStream.range(0, rows.size()).filter(i -> rows.get(i) instanceof Character).toArray();
        adapter.notifyDataSetChanged();
        // what is found is shown from its top, and so is the whole list afterwards: list_relayout() in ztMETRO
        // (set again, the adapter starts from the top; setSelection(0) loses to the list keeping its place among new rows)
        if (searching) list.setAdapter(adapter);
    }

    /**
     * Which letter is pinned and where: the next one pushes it up and off. None at the very top or searching.
     * Pulled past the bottom the rows move and the letter stays.
     */
    private void pin() {
        int top = Math.round(TOP * Look.p), row = Math.round(ROW * Look.p), ty = Math.round(list.getTranslationY());
        int scroll = list.getChildCount() == 0 ? 0 : list.getFirstVisiblePosition() * row + list.getPaddingTop() - list.getChildAt(0).getTop();
        long now = SystemClock.uptimeMillis();
        if (now > scrollAt) {
            speed = Math.abs(scroll - scrollWas) / (float) (now - scrollAt);
            scrollWas = scroll;
            scrollAt = now;
        }
        rubber.at(scroll);
        int[] at = searching || list.getChildCount() == 0 ? null : Grid.pin(letters, scroll - ty, top, row);
        pinBottom = at == null ? 0 : at[1] + row - ty;
        pin.setVisibility(at == null ? GONE : VISIBLE);
        band.setVisibility(pin.getVisibility());
        if (at == null) return;
        if (((RowView) pin).what != rows.get(at[0])) ((RowView) pin).set(rows.get(at[0]));
        pin.setTranslationY(at[1]);
        band.setTranslationY(at[1] - top);
    }

    boolean has(char letter) { return rows.contains(letter); }

    /** The letter goes to the top, and the keypad to the first app under it. */
    void jump(char letter) { list.setSelectionFromTop(rows.indexOf(letter) + 1, isInTouchMode() ? Math.round(ROW * Look.p) : least()); }

    // ---- the keypad

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        return e.getAction() == KeyEvent.ACTION_DOWN && !e.isAltPressed() && key(e.getKeyCode()) || super.dispatchKeyEvent(e);
    }

    private boolean key(int code) {
        boolean on = list.hasFocus();
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9 && !searching) {
            StringBuilder has = new StringBuilder();
            for (int i : letters) has.append(rows.get(i));
            Object now = on ? list.getSelectedItem() : null;
            char to = Grid.dial(code - KeyEvent.KEYCODE_0, has.toString(), now instanceof Apps.App ? ((Apps.App) now).letter : 0);
            if (to != 0) {
                jump(to);
                if (!on) list.requestFocus();
            }
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (on) step(1);
                else if (search.isFocused()) widgets.requestFocus();
                else list.requestFocus();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (on) step(-1);
                else if (widgets.isFocused()) search.requestFocus();
                else return false;
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return on && !searching && search.requestFocus();
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (on && !searching) host.letters();
                else if (search.isFocused() || widgets.isFocused()) list.requestFocus();
                else return false;
                return true;
            case KeyEvent.KEYCODE_STAR:
            case KeyEvent.KEYCODE_POUND:
                if (searching) return false;
                searchBegin();
                return true;
            default: return false;
        }
    }

    /** An app that can be seen, all of it: not behind the pinned letter. */
    private boolean shows(int at) {
        View v = list.getChildAt(at - list.getFirstVisiblePosition());
        return v != null && rows.get(at) instanceof Apps.App && v.getTop() >= Math.max(pinBottom, list.getPaddingTop()) && v.getBottom() <= list.getHeight();
    }

    /** The keypad comes into the list: to the app it was on, or the first that can be seen. */
    private void enter() {
        if (!list.hasFocus()) return;
        int first = list.getFirstVisiblePosition(), at = list.getSelectedItemPosition();
        for (int i = first; !shows(at) && i <= list.getLastVisiblePosition(); i++) if (shows(i)) at = i;
        if (shows(at)) list.setSelectionFromTop(at, Math.max(least(), list.getChildAt(at - first).getTop() - list.getPaddingTop()));
    }

    /** How near the top of the list the app selected can be: under the pinned letter, with room for its outline. */
    private int least() { return searching ? 0 : Math.round((ROW + 5) * Look.p); }

    /** To the next app up or down, past the letters, keeping clear of the pinned one. Up from the first is search. */
    private void step(int by) {
        int to = list.getSelectedItemPosition(), row = Math.round(ROW * Look.p);
        do to += by; while (to >= 0 && to < rows.size() && rows.get(to) instanceof Character);
        if (to < 0) (searching ? box : search).requestFocus();
        if (to < 0 || to >= rows.size() || list.getChildCount() == 0) return;
        int top = list.getChildAt(0).getTop() + (to - list.getFirstVisiblePosition()) * row;
        int most = list.getHeight() - list.getPaddingBottom() - row;
        list.setSelectionFromTop(to, Math.max(least(), Math.min(most, top) - list.getPaddingTop()));
    }

    boolean searching() { return searching; }

    private void searchBegin() {
        searching = true;
        box.setVisibility(VISIBLE);
        search.setVisibility(GONE);
        widgets.setVisibility(GONE);
        look();
        fill();
        box.requestFocus();
        // the number keys find apps too, so with them there is no keyboard over the list
        if (isInTouchMode() && !Keyboard.keypad()) getContext().getSystemService(InputMethodManager.class).showSoftInput(box, 0);
    }

    void searchEnd() {
        if (!searching) return;
        searching = false;
        getContext().getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
        box.setText("");
        box.setVisibility(GONE);
        search.setVisibility(VISIBLE);
        widgets.setVisibility(VISIBLE);
        look();
        fill();
        list.setAdapter(adapter);
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View old, ViewGroup parent) {
            RowView v = old instanceof RowView ? (RowView) old : new RowView(getContext());
            v.set(rows.get(i));
            return v;
        }
    };

    private final class RowView extends MetroView {
        private Object what;
        private float outlined = -1;

        RowView(Context c) {
            super(c);
            setOnClickListener(v -> {
                if (what instanceof Apps.App) choose((Apps.App) what, this);
                else host.letters();
            });
            setOnLongClickListener(v -> {
                if (!(what instanceof Apps.App)) return false;
                release();
                host.menu((Apps.App) what, this);
                return true;
            });
        }

        // the pinned letter is only shown: what is under it has the touch. Its band fades in and out with it
        @Override public boolean onTouchEvent(MotionEvent e) { return this != pin && super.onTouchEvent(e); }
        @Override public void setAlpha(float a) {
            super.setAlpha(a);
            if (this == pin) band.setAlpha(a);
        }

        void set(Object o) {
            what = o;
            Turn.rest(this);
            setFocusable(o instanceof Apps.App); // the keypad goes past the letters
            float x = searching ? 16 : LEFT;
            if (x != outlined) setForeground(Look.outline(0, (outlined = x) - 5, -5, 8, ROW - ICON - 5));
            setContentDescription(o instanceof Apps.App ? ((Apps.App) o).label
                : getContext().getString(R.string.jump, (char) o == Apps.OTHER ? getContext().getString(R.string.other_letters) : o.toString()));
            invalidate();
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), Math.round(ROW * Look.p));
        }

        @Override protected void onDraw(Canvas c) {
            float p = Look.p, x = (searching ? 16 : LEFT) * p, side = ICON * p;
            PAINT.setColor(Look.accent);
            if (what instanceof Apps.App) {
                Apps.App a = (Apps.App) what;
                PAINT.setStyle(Paint.Style.FILL);
                c.drawRect(x, 0, x + side, side, PAINT);
                glyph(c, a, x + side / 2, side / 2, 25 * p);
                words(c, a.label, Look.semilight, 22, x + side + 13 * p, 30 * p, getWidth() - x - side - 21 * p, Look.fore);
            } else {
                float in = 0.75f * p;
                PAINT.setStyle(Paint.Style.STROKE);
                PAINT.setStrokeWidth(1.5f * p);
                c.drawRect(x + in, in, x + side - in, side - in, PAINT);
                words(c, what.toString(), Look.semilight, 27, x + 5 * p, side - 9 * p, side, Look.accent);
            }
        }
    }
}

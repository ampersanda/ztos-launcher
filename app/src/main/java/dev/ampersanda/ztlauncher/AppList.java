// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ListView;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Every app by name, under letters, with search. Sizes as on the Lumia (LIST_* in ztMETRO). */
@SuppressLint("ViewConstructor")
final class AppList extends FrameLayout {
    interface Host {
        void open(Apps.App app, View row);
        void menu(Apps.App app, View row);
        void letters();
    }

    static final int ICON = 45, ROW = 55, LEFT = 80, TOP = 17;
    final ListView list;
    final RoundButton search;
    private final EditText box;
    private final Host host;
    private List<Apps.App> apps = new ArrayList<>();
    /** An App, or a Character for a letter. */
    private final List<Object> rows = new ArrayList<>();
    private boolean searching;

    AppList(Context c, Host host) {
        super(c);
        this.host = host;
        float p = Look.p;
        list = new ListView(c) {
            private final Rubber rubber = new Rubber(this, e -> super.onTouchEvent(e), () -> { });
            @Override public boolean onInterceptTouchEvent(MotionEvent e) { return rubber.touch(e) || super.onInterceptTouchEvent(e); }
            @Override public boolean onTouchEvent(MotionEvent e) { return rubber.touch(e) || super.onTouchEvent(e); }
        };
        list.setDivider(null);
        list.setSelector(new ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        list.setClipChildren(false);
        list.setItemsCanFocus(true);
        list.setAdapter(adapter);
        addView(list);
        search = new RoundButton(c, RoundButton.SEARCH, R.string.search);
        search.setOnClickListener(v -> searchBegin());
        int round = Math.round(48 * p);
        LayoutParams at = new LayoutParams(round, round);
        at.leftMargin = Math.round(51 * p) - round / 2 - Math.round(8 * p);
        at.topMargin = Math.round((TOP + ICON / 2f) * p) - round / 2;
        addView(search, at);
        box = new EditText(c);
        box.setHint(R.string.search);
        box.setTypeface(Look.semilight);
        box.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * Look.text);
        box.setSingleLine();
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        box.setPadding(Math.round(10 * p), 0, Math.round(10 * p), 0);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setVisibility(GONE);
        box.setOnEditorActionListener((v, action, e) -> {
            for (Object o : rows) if (o instanceof Apps.App) {
                host.open((Apps.App) o, null);
                break;
            }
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
        search.invalidate();
        adapter.notifyDataSetChanged();
    }

    void set(List<Apps.App> next) {
        apps = next;
        fill();
    }

    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.getDefault());
    }

    private void fill() {
        rows.clear();
        String q = searching ? plain(box.getText().toString().trim()) : "";
        char letter = 0;
        for (Apps.App a : apps) {
            if (searching) {
                if (plain(a.label).contains(q)) rows.add(a);
                continue;
            }
            if (a.letter != letter) rows.add(letter = a.letter);
            rows.add(a);
        }
        adapter.notifyDataSetChanged();
    }

    boolean has(char letter) { return rows.contains(letter); }

    void jump(char letter) { list.setSelection(rows.indexOf(letter)); }

    boolean searching() { return searching; }

    private void searchBegin() {
        searching = true;
        box.setVisibility(VISIBLE);
        search.setVisibility(GONE);
        look();
        fill();
        box.requestFocus();
        getContext().getSystemService(InputMethodManager.class).showSoftInput(box, 0);
    }

    void searchEnd() {
        if (!searching) return;
        searching = false;
        getContext().getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
        box.setText("");
        box.setVisibility(GONE);
        search.setVisibility(VISIBLE);
        look();
        fill();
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

        RowView(Context c) {
            super(c);
            setOnClickListener(v -> {
                if (what instanceof Apps.App) host.open((Apps.App) what, this);
                else host.letters();
            });
            setOnLongClickListener(v -> {
                if (!(what instanceof Apps.App)) return false;
                release();
                host.menu((Apps.App) what, this);
                return true;
            });
        }

        void set(Object o) {
            what = o;
            Turn.rest(this);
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

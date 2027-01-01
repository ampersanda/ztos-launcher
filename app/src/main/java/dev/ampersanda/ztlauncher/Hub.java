// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.text.CollationKey;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A hub as on Windows Phone 8: a title wider than the screen over sections side by side, the edge of the next one in
 * sight. What is in it is read on the phone, each time it is shown, and is not kept.
 */
@SuppressWarnings("deprecation")
abstract class Hub extends Activity {
    /** Reads what is in the sections, and the pictures. */
    static final ExecutorService READ = Executors.newFixedThreadPool(3);
    static final int SIDE = 16, GAP = 6;
    private static final int PEEK = 34;
    private FrameLayout root;
    private TextView title;
    Pager pager;
    private Letters letters;
    private final List<Section> sections = new ArrayList<>();
    /** What more than one section is made from, read once each time the hub is shown. */
    private volatile Map<String, Object> kept = new ConcurrentHashMap<>();

    /** Gives the hub its name and sections. */
    abstract void make();

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Look.read(this);
        float p = Look.p;
        root = new FrameLayout(this);
        root.setBackgroundColor(Look.back);
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });
        int bars = Look.back == 0xff000000 ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | bars);
        getWindow().setNavigationBarContrastEnforced(false);
        LinearLayout all = new LinearLayout(this);
        all.setOrientation(LinearLayout.VERTICAL);
        root.addView(all);
        FrameLayout band = new FrameLayout(this); // the title goes past its edge
        title = words("", 20, Look.light);
        title.setAccessibilityHeading(true);
        title.setSingleLine();
        band.addView(title, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        all.addView(band, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        pager = new Pager(this);
        all.addView(pager, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        make();
        if (isFinishing()) return;
        setContentView(root);
        boolean one = sections.size() == 1;
        pager.peek = one ? 0 : Math.round(PEEK * p);
        // a hub's own title is as large as the screen has room for; a page's can be long and is cut short
        float high = getResources().getDisplayMetrics().heightPixels;
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, one ? Math.min(44 * p, high * 0.1f) : Math.min(92 * p, high * 0.13f));
        title.setPadding(Math.round(SIDE * p), 0, Math.round(SIDE * p), 0);
        title.setIncludeFontPadding(false);
        if (one) {
            title.setEllipsize(TextUtils.TruncateAt.END);
        } else {
            // as wide as its words, so that the rest of it comes in as the sections go by
            title.measure(0, 0);
            title.getLayoutParams().width = title.getMeasuredWidth();
        }
        pager.locked = this::lettersOpen;
        pager.moved = () -> {
            int last = sections.size() - 1;
            if (last > 0) title.setTranslationX(-pager.page / last * Math.max(20 * p, title.getWidth() - pager.getWidth()));
        };
        pager.settled = () -> {
            settled();
            near();
        };
        pager.page = saved == null ? 0 : saved.getInt("page");
        settled();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("page", Math.round(pager.page));
    }

    @Override protected void onStart() {
        super.onStart();
        reload();
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_BACKGROUND) ItemView.trim(0);
    }

    @Override protected void onStop() {
        super.onStop();
        ItemView.trim(16 << 20); // the launcher stays in memory; a screenful is enough to come back to
    }

    private void reload() {
        kept = new ConcurrentHashMap<>();
        for (Section s : sections) s.fresh = false;
        near();
    }

    /** Reads the section in front and those beside it. The others wait until they are near. */
    private void near() {
        for (int i = 0; i < sections.size(); i++) {
            Section s = sections.get(i);
            if (s.fresh || Math.abs(i - pager.page) > 1) continue;
            s.fresh = true;
            s.load();
        }
    }

    /** The same list for every section that asks for it, so it is not to be changed. */
    @SuppressWarnings("unchecked")
    <T> List<T> once(String what, Supplier<List<T>> read) { return (List<T>) kept.computeIfAbsent(what, k -> read.get()); }

    void name(CharSequence name) {
        title.setText(name);
        setTitle(name);
    }

    TextView words(CharSequence text, float size, android.graphics.Typeface face) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Look.fore);
        t.setTypeface(face);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * Look.text);
        return t;
    }

    static boolean allowed(Context c, String... any) {
        for (String p : any) if (c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) return true;
        return any.length == 0;
    }

    // ---- what is in it

    /** Something to choose: a row with a square before it, or a square of its own. */
    static final class Item {
        String label = "", sub = "";
        /** What TalkBack says when it is not the label. Made only for what comes into sight. */
        Supplier<String> spoken;
        /** The picture, or the letter in its place. */
        Uri image;
        String mark;
        Apps.App app;
        boolean video;
        Runnable open;

        Item(String label, String sub, Runnable open) {
            this.label = label == null ? "" : label;
            this.sub = sub == null ? "" : sub;
            this.open = open;
        }

        Item image(Uri image, String mark) {
            this.image = image;
            this.mark = mark;
            return this;
        }
    }

    /** With a section's letters before the first of each. `label` names a thing; they come in the order of their names. */
    static <T> List<Object> lettered(List<T> things, Function<T, String> label, Function<T, Item> item) {
        List<Object> rows = new ArrayList<>();
        char letter = 0;
        for (T t : things) {
            char c = Apps.letter(label.apply(t));
            if (c != letter) rows.add(letter = c);
            rows.add(item.apply(t));
        }
        return rows;
    }

    static <T> void sort(List<T> things, Function<T, String> label) {
        record Named<T>(T thing, int rank, CollationKey key) { }
        Collator order = Collator.getInstance();
        List<Named<T>> named = new ArrayList<>(things.size());
        for (T t : things) {
            String s = label.apply(t);
            named.add(new Named<>(t, Apps.rank(Apps.letter(s)), order.getCollationKey(s)));
        }
        named.sort(Comparator.<Named<T>>comparingInt(n -> n.rank).thenComparing(n -> n.key));
        for (int i = 0; i < named.size(); i++) things.set(i, named.get(i).thing);
    }

    /**
     * One section. `side` is how wide its squares are in points, 0 for rows. `needs` is what Android asks the user
     * first, one of which is enough; `none` is said when there is nothing. read runs in the background.
     */
    Section add(int head, int none, int side, String[] needs, Supplier<List<Object>> read) {
        Section s = new Section(head, none, side, needs, read);
        sections.add(s);
        pager.addView(s);
        return s;
    }

    /** The apps on the phone that are of this hub's kind, by what they say they are or what they open for. */
    void apps(String[] opens, Integer... kinds) {
        Section s = add(R.string.hub_apps, R.string.hub_apps_none, 0, new String[0], null);
        s.fetch = () -> {
            Set<String> also = new HashSet<>();
            for (String o : opens) {
                for (ResolveInfo r : getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(o), 0)) also.add(r.activityInfo.packageName);
            }
            Set<Integer> of = new HashSet<>(java.util.Arrays.asList(kinds));
            Apps.load(getApplicationContext(), Collections.emptySet(), Math.round(72 * Look.p), (apps, pins) -> {
                List<Object> rows = new ArrayList<>();
                for (Apps.App a : apps) {
                    String pkg = a.component.getPackageName();
                    if (pkg.equals(getPackageName()) || !of.contains(a.category) && !also.contains(pkg)) continue;
                    Item i = new Item(a.label, "", () -> start(a));
                    i.app = a;
                    rows.add(i);
                }
                s.show(rows);
            }, s.list::invalidateViews);
        };
    }

    private void start(Apps.App a) {
        try {
            getSystemService(LauncherApps.class).startMainActivity(a.component, a.user, null, null);
        } catch (RuntimeException e) { // gone, or its profile is locked
            Toast.makeText(this, R.string.cannot_open, Toast.LENGTH_SHORT).show();
        }
    }

    void start(Intent i) {
        try {
            startActivity(i, ActivityOptions.makeCustomAnimation(this, R.anim.app_in, R.anim.stay).toBundle());
        } catch (RuntimeException e) { // no app for it
            Toast.makeText(this, R.string.hub_no_app, Toast.LENGTH_SHORT).show();
        }
    }

    /** A photo or video in the app the phone has for it. */
    void view(Uri uri, String type) {
        start(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    final class Section extends LinearLayout {
        final ListView list;
        private final TextView note;
        private final String[] needs;
        private final int none, side;
        private final Supplier<List<Object>> read;
        /** Reads and shows by itself, in place of `read`. */
        Runnable fetch;
        /** A String or Character as a heading, an Item, or an Item[] for a row of squares. */
        private final List<Object> rows = new ArrayList<>();
        private List<Object> found = new ArrayList<>();
        /** Read, or being read, since the hub was last shown. */
        boolean fresh;
        /** Squares in a row and how wide one is, in pixels. In a section of rows a picture can still stand by itself. */
        private int across = 1, cell = Math.round(150 * Look.p);

        Section(int head, int none, int side, String[] needs, Supplier<List<Object>> read) {
            super(Hub.this);
            this.none = none;
            this.side = side;
            this.needs = needs;
            this.read = read;
            float p = Look.p;
            setOrientation(VERTICAL);
            TextView name = words(getString(head), 34, Look.light);
            name.setAccessibilityHeading(true);
            name.setSingleLine();
            name.setPadding(Math.round(SIDE * p), 0, 0, Math.round(8 * p));
            addView(name);
            note = words("", 18, Look.semilight);
            note.setPadding(Math.round(SIDE * p), Math.round(4 * p), Math.round(SIDE * p), Math.round(12 * p));
            note.setVisibility(GONE);
            addView(note);
            list = new ListView(Hub.this) {
                private final Rubber rubber = new Rubber(this, e -> super.onTouchEvent(e), () -> { });
                @Override public boolean onInterceptTouchEvent(MotionEvent e) { return rubber.touch(e) || super.onInterceptTouchEvent(e); }
                @Override public boolean onTouchEvent(MotionEvent e) { return rubber.touch(e) || super.onTouchEvent(e); }
            };
            list.setDivider(null);
            list.setSelector(new ColorDrawable(0));
            list.setVerticalScrollBarEnabled(false);
            list.setItemsCanFocus(true);
            list.setClipToPadding(false);
            list.setPadding(0, Math.round(4 * p), 0, Math.round(24 * p));
            list.setAdapter(adapter);
            addView(list, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        }

        @Override protected void onMeasure(int w, int h) {
            // clear of the edge where the next section shows
            setPadding(0, 0, pager.peek, 0);
            if (side > 0) {
                int room = MeasureSpec.getSize(w) - pager.peek - Math.round((2 * SIDE - GAP) * Look.p), was = across;
                across = Math.max(2, Math.round(room / ((side + GAP) * Look.p)));
                cell = room / across - Math.round(GAP * Look.p);
                if (was != across && !rows.isEmpty()) post(() -> show(found));
            }
            super.onMeasure(w, h);
        }

        void load() {
            if (!allowed(Hub.this, needs)) {
                List<Object> ask = new ArrayList<>();
                ask.add(new Item(getString(R.string.shots_off), "", () -> requestPermissions(needs, 1)));
                show(ask);
                say(getString(R.string.hub_ask));
            } else if (fetch != null) {
                fetch.run();
            } else {
                READ.execute(() -> {
                    List<Object> found;
                    try {
                        found = read.get();
                    } catch (RuntimeException e) {
                        found = new ArrayList<>(); // it cannot be asked for now
                    }
                    List<Object> now = found;
                    Apps.MAIN.post(() -> show(now));
                });
            }
        }

        private void say(String what) {
            note.setText(what);
            note.setVisibility(what.isEmpty() ? GONE : VISIBLE);
        }

        void show(List<Object> found) {
            if (isDestroyed()) return;
            this.found = found;
            boolean had = list.hasFocus();
            rows.clear();
            boolean squares = side > 0 && across > 1;
            for (int i = 0; i < found.size(); ) {
                if (!squares || !(found.get(i) instanceof Item) || ((Item) found.get(i)).image == null) {
                    rows.add(found.get(i++));
                    continue;
                }
                Item[] row = new Item[across];
                for (int n = 0; n < across && i < found.size() && found.get(i) instanceof Item && ((Item) found.get(i)).image != null; n++) row[n] = (Item) found.get(i++);
                rows.add(row);
            }
            say(found.isEmpty() ? getString(none) : "");
            adapter.notifyDataSetChanged();
            if (!had && sections.indexOf(this) == Math.round(pager.page)) list.post(Hub.this::focus);
        }

        private boolean has(char letter) { return rows.contains(letter); }

        private void jump(char letter) {
            int at = rows.indexOf(letter);
            if (at < 0) return;
            list.setSelectionFromTop(at + 1, Math.round(AppList.ROW * Look.p)); // the keypad goes to the first under the letter
            if (!list.isInTouchMode() && !list.hasFocus()) list.requestFocus();
        }

        /** The letter the keypad is at. */
        private char letter() {
            View on = list.getFocusedChild();
            for (int i = on == null ? -1 : list.getPositionForView(on); i >= 0; i--) if (rows.get(i) instanceof Character) return (char) rows.get(i);
            return 0;
        }

        private final BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return rows.size(); }
            @Override public Object getItem(int i) { return rows.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public boolean areAllItemsEnabled() { return false; }
            @Override public boolean isEnabled(int i) { return rows.get(i) instanceof Item || rows.get(i) instanceof Item[]; } // the keypad goes past the headings
            @Override public int getViewTypeCount() { return 4; }
            @Override public int getItemViewType(int i) {
                Object o = rows.get(i);
                return o instanceof Item ? 0 : o instanceof Item[] ? 1 : o instanceof Character ? 2 : 3;
            }
            @Override public View getView(int i, View old, ViewGroup parent) {
                Object o = rows.get(i);
                float p = Look.p;
                if (o instanceof String) {
                    TextView t = old != null ? (TextView) old : words("", 17, Look.semilight);
                    t.setPadding(Math.round(SIDE * p), Math.round(10 * p), 0, Math.round(6 * p));
                    t.setText((String) o);
                    return t;
                }
                if (!(o instanceof Item[])) {
                    ItemView v = old != null ? (ItemView) old : new ItemView(Hub.this, 0);
                    if (o instanceof Character) v.letter((char) o, Hub.this::letters);
                    else v.set((Item) o);
                    return v;
                }
                Item[] of = (Item[]) o;
                LinearLayout row = (LinearLayout) old;
                if (row == null || row.getChildCount() != of.length || ((ItemView) row.getChildAt(0)).side != cell) {
                    row = new LinearLayout(Hub.this);
                    row.setPadding(Math.round(SIDE * p), 0, 0, Math.round(GAP * p));
                    for (int n = 0; n < of.length; n++) {
                        LayoutParams at = new LayoutParams(cell, cell);
                        at.rightMargin = Math.round(GAP * p);
                        row.addView(new ItemView(Hub.this, cell), at);
                    }
                }
                for (int n = 0; n < of.length; n++) ((ItemView) row.getChildAt(n)).set(of[n]);
                return row;
            }
        };
    }

    // ---- letters, the keypad, Back

    private Section now() { return sections.get(Math.round(pager.page)); }

    private boolean lettersOpen() { return letters != null && letters.getParent() != null; }

    private void letters() {
        if (lettersOpen()) return;
        Section s = now();
        letters = new Letters(this, s::has, s::jump);
        root.addView(letters);
        letters.open();
    }

    /** Only the section in front has the keypad; the edge of the next is there to be seen. */
    private void settled() {
        for (Section s : sections) s.setDescendantFocusability(s == now() ? ViewGroup.FOCUS_AFTER_DESCENDANTS : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        focus();
    }

    private void focus() {
        if (!root.isInTouchMode() && !lettersOpen() && !now().hasFocus()) now().requestFocus();
    }

    @Override public void onBackPressed() {
        if (lettersOpen()) letters.close();
        else super.onBackPressed();
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_CLEAR) {
            if (e.getRepeatCount() == 0) onBackPressed();
            return true;
        }
        if (lettersOpen()) return super.onKeyDown(code, e);
        int way = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0, to = Math.round(pager.page) + way;
        if (way != 0) {
            View on = getCurrentFocus(), next = on == null ? null : on.focusSearch(way < 0 ? View.FOCUS_LEFT : View.FOCUS_RIGHT);
            if (next != null && next != on && next.getParent() == on.getParent() && !(on.getParent() instanceof ListView)) next.requestFocus(); // buttons side by side
            else if (to >= 0 && to < sections.size()) pager.go(to, true);
            return true;
        }
        if (code < KeyEvent.KEYCODE_0 || code > KeyEvent.KEYCODE_9) return super.onKeyDown(code, e);
        StringBuilder has = new StringBuilder();
        for (Object o : now().rows) if (o instanceof Character) has.append(o);
        char letter = Grid.dial(code - KeyEvent.KEYCODE_0, has.toString(), now().letter());
        if (letter != 0) now().jump(letter);
        return true;
    }

    /** Refused for good, Android asks no more: the choice is in its settings. */
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (permissions.length > 0 && !allowed(this, permissions) && !shouldShowRequestPermissionRationale(permissions[0])) {
            start(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); // or the hub's tile would open there next time
        }
        reload();
    }
}

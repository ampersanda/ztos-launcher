// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.provider.MediaStore;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The home screen: Start on the left, the app list on the right. */
public final class Home extends Activity implements StartGrid.Host, AppList.Host {
    private final Handler main = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private Pager pager;
    private ScrollView scroll;
    private Rubber rubber;
    private StartGrid grid;
    private AppList list;
    private Letters letters;
    private LauncherApps launcher;
    private Widgets widgets;
    private ValueAnimator turn;
    private RowMenu menu;
    private int stamp = -1;
    /** The tiles have swung away and nothing is to be seen until we are back. */
    private boolean away;
    private boolean loaded;
    /** Not the home app when the tiles were made: Android said nothing about shortcuts on them. */
    private boolean guest;
    /** An app asks to place a shortcut on Start. Kept until the tiles are there. */
    private LauncherApps.PinItemRequest asked;
    private boolean wide;
    private int narrow;
    /** What the keypad had selected on Start when the list was opened. */
    private View left;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(null);
        launcher = getSystemService(LauncherApps.class);
        launcher.registerCallback(packages, main);
        widgets = new Widgets(this, id -> pin(widgets.tile(Widgets.key(id), -1)));
        Notes.changed = () -> grid.live();
        if (saved == null) asked = launcher.getPinItemRequest(getIntent()); // made again, it has been answered
        build();
    }

    @Override protected void onDestroy() {
        launcher.unregisterCallback(packages);
        Notes.changed = () -> { };
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void build() {
        Look.read(this);
        stamp = Look.stamp;
        wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        narrow = getResources().getConfiguration().smallestScreenWidthDp;
        if (turn != null) turn.cancel();
        away = false;
        letters = null;
        loaded = false;
        root = new FrameLayout(this);
        root.setBackgroundColor(Look.back);
        root.setClipChildren(false);
        // the bars are the system's: nothing of ours goes under them, or under the keyboard
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });
        int bars = Look.back == 0xff000000 ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | bars);
        getWindow().setNavigationBarContrastEnforced(false);
        grid = new StartGrid(this, this);
        scroll = new ScrollView(this) {
            { rubber = new Rubber(this, e -> super.onTouchEvent(e), () -> grid.scrolled()); }
            @Override public boolean onInterceptTouchEvent(MotionEvent e) { return rubber.touch(e) || super.onInterceptTouchEvent(e); }
            @Override public boolean onTouchEvent(MotionEvent e) { return rubber.touch(e) || super.onTouchEvent(e); }
            /** With more tiles than fit, it would itself take up and down to the next tile, out of a widget the keypad is in. */
            @Override public boolean executeKeyEvent(KeyEvent e) { return !grid.inside() && super.executeKeyEvent(e); }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setFocusable(false); // the keypad is for the tiles on it
        scroll.addView(grid);
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            grid.scrolled();
            rubber.at(y);
        });
        list = new AppList(this, this);
        pager = new Pager(this);
        pager.addView(scroll);
        pager.addView(list);
        pager.locked = () -> grid.editing() || list.searching() || lettersOpen() || menuOpen() || turning();
        pager.settled = () -> {
            if (root.isInTouchMode()) return;
            if (pager.page == 0 && left != null && left.isAttachedToWindow()) left.requestFocus();
            else if (!pager.getChildAt((int) pager.page).hasFocus()) pager.getChildAt((int) pager.page).requestFocus();
            left = null;
        };
        root.addView(pager);
        setContentView(root);
        load();
    }

    private boolean menuOpen() { return menu != null && menu.open(); }

    private boolean lettersOpen() { return letters != null && letters.getParent() != null; }

    private boolean turning() { return away || turn != null && turn.isRunning(); }

    // ---- apps and tiles

    private final LauncherApps.Callback packages = new LauncherApps.Callback() {
        @Override public void onPackageRemoved(String p, UserHandle u) { changed(p); }
        @Override public void onPackageAdded(String p, UserHandle u) { changed(p); }
        @Override public void onPackageChanged(String p, UserHandle u) { changed(p); }
        @Override public void onPackagesAvailable(String[] ps, UserHandle u, boolean replacing) { for (String p : ps) changed(p); }
        @Override public void onShortcutsChanged(String p, List<ShortcutInfo> all, UserHandle u) {
            for (TileView t : grid.tiles) if (Pins.is(t.app.key) && t.app.component.getPackageName().equals(p)) {
                changed(p);
                return;
            }
        }
        @Override public void onPackagesUnavailable(String[] ps, UserHandle u, boolean replacing) { }
    };

    private final Runnable reload = this::load;

    private void changed(String pkg) {
        Apps.forget(pkg);
        main.removeCallbacks(reload);
        main.postDelayed(reload, 400);
    }

    private void load() {
        SharedPreferences prefs = Look.prefs(this);
        String saved = prefs.getString("tiles", null);
        Set<String> first = new HashSet<>();
        List<String[]> want = new ArrayList<>();
        if (saved != null) for (String line : saved.split("[;\n]")) {
            if (!line.trim().matches("[0-3] \\S+")) continue;
            String[] f = line.trim().split(" ", 2);
            want.add(f);
            first.add(f[1]);
        }
        StartGrid into = grid;
        AppList rows = list;
        Apps.load(getApplicationContext(), first, Math.round(72 * Look.p), (apps, pins) -> {
            if (into != grid || isDestroyed()) return;
            guest = !launcher.hasShortcutHostPermission();
            Map<String, Apps.App> by = new HashMap<>();
            for (Apps.App a : apps) by.put(a.key, a);
            List<TileView> tiles = new ArrayList<>();
            if (saved == null) usual(apps, tiles);
            for (String[] f : want) {
                int size = Math.max(0, Math.min(Grid.LARGE, f[0].charAt(0) - '0'));
                Apps.App a = Pins.is(f[1]) ? pins.of(f[1], apps) : by.get(f[1]);
                TileView t = Widgets.is(f[1]) ? widgets.tile(f[1], size) : a == null ? null : new TileView(this, a, Math.min(size, Grid.WIDE));
                if (t != null) tiles.add(t);
            }
            widgets.keepOnly(first);
            into.set(tiles);
            rows.set(apps);
            if (!loaded) first();
            loaded = true;
            ask();
        }, () -> {
            for (TileView t : into.tiles) t.invalidate();
            rows.look();
        });
    }

    /** The first Start: what a phone usually has, as far as this one has it. */
    private void usual(List<Apps.App> apps, List<TileView> tiles) {
        Intent[] ask = {
            new Intent(Intent.ACTION_DIAL), new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")), new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            new Intent(this, PeopleHub.class), category(Intent.CATEGORY_APP_CALENDAR), new Intent(this, PhotosHub.class),
            new Intent(this, MusicHub.class), category(Intent.CATEGORY_APP_MARKET), new Intent(android.provider.Settings.ACTION_SETTINGS),
            new Intent(this, Settings.class) };
        int[] size = {1, 1, 1, 0, 1, 0, 2, 1, 1, 1, 1}; // people and photos not small: a small tile shows no pictures
        Set<String> done = new HashSet<>();
        for (int i = 0; i < ask.length; i++) {
            ResolveInfo r = getPackageManager().resolveActivity(ask[i], 0);
            if (r == null) continue;
            for (Apps.App a : apps) {
                if (a.user.equals(android.os.Process.myUserHandle()) && a.component.getPackageName().equals(r.activityInfo.packageName)
                        && (ask[i].getComponent() == null || ask[i].getComponent().equals(a.component)) && done.add(a.key)) {
                    tiles.add(new TileView(this, a, size[i]));
                    break;
                }
            }
        }
    }

    private static Intent category(String c) { return new Intent(Intent.ACTION_MAIN).addCategory(c); }

    @Override public void save() {
        StringBuilder s = new StringBuilder();
        for (TileView t : grid.tiles) s.append(t.size).append(' ').append(t.app.key).append(';'); // no line breaks: Android pads them when it writes the file
        Look.prefs(this).edit().putString("tiles", s.toString()).apply();
    }

    // ---- opening and coming back

    @Override public void open(TileView t) { open(t.app, t); }

    @Override public void open(Apps.App app, View from) {
        if (turning()) return;
        away = true;
        turn = Turn.run(parts(), from, false, root.getWidth(), root.getHeight(), () -> {
            try {
                Bundle in = ActivityOptions.makeCustomAnimation(this, R.anim.app_in, R.anim.stay).toBundle();
                if (Pins.is(app.key)) launcher.startShortcut(app.component.getPackageName(), Pins.id(app), null, in, app.user);
                else launcher.startMainActivity(app.component, app.user, null, in);
            } catch (RuntimeException e) { // gone, or its profile is locked
                Toast.makeText(this, R.string.cannot_open, Toast.LENGTH_SHORT).show();
                comeBack();
            }
        });
    }

    /** What is on the screen and swings: tiles, or rows of the list. */
    private List<Turn.Part> parts() {
        List<Turn.Part> parts = new ArrayList<>();
        int[] at = new int[2];
        if (pager.page < 0.5f) {
            grid.getLocationInWindow(at);
            for (TileView t : grid.tiles) {
                if (at[1] + t.y + t.h > 0 && at[1] + t.y < root.getHeight()) parts.add(new Turn.Part(t, at[0] + t.x, at[1] + t.y, t.size == Grid.SMALL, false, t.row == 0 && t.col == 0));
            }
            parts.add(new Turn.Part(grid.arrow, at[0] + grid.arrow.getLeft(), at[1] + grid.arrow.getTop(), true, false, false));
        } else {
            ListView rows = list.list;
            rows.getLocationInWindow(at);
            for (int i = 0; i < rows.getChildCount(); i++) {
                View v = rows.getChildAt(i);
                parts.add(new Turn.Part(v, at[0], at[1] + v.getTop(), true, true, false));
            }
            if (!list.searching()) for (View v : new View[] {list.search, list.widgets}) parts.add(new Turn.Part(v, at[0] + v.getLeft(), at[1] + v.getTop(), true, true, false));
            if (list.pin.getVisibility() == View.VISIBLE) {
                list.pin.getLocationInWindow(at);
                parts.add(new Turn.Part(list.pin, at[0], at[1], true, true, false));
            }
        }
        return parts;
    }

    private void comeBack() {
        if (turn != null) turn.cancel();
        away = false;
        // whatever swung out may not be what comes in: Home goes to Start
        for (TileView t : grid.tiles) Turn.rest(t);
        Turn.rest(grid.arrow);
        for (int i = 0; i < list.list.getChildCount(); i++) Turn.rest(list.list.getChildAt(i));
        Turn.rest(list.search);
        Turn.rest(list.widgets);
        Turn.rest(list.pin);
        if (!loaded || root.getWidth() == 0) return;
        turn = Turn.run(parts(), null, true, root.getWidth(), root.getHeight(), () -> { });
    }

    /** A photo chosen in the settings can be ready after we are back here. */
    private final SharedPreferences.OnSharedPreferenceChangeListener chosen = (s, key) -> {
        if ("stamp".equals(key) && stamp != s.getInt("stamp", 0)) build();
    };

    @Override protected void onResume() {
        super.onResume();
        Look.prefs(this).registerOnSharedPreferenceChangeListener(chosen);
        if (stamp != Look.prefs(this).getInt("stamp", 0)) build();
        else if (away) comeBack();
        if (guest && loaded && launcher.hasShortcutHostPermission()) load();
        grid.play(true);
        Photos.load(getApplicationContext(), Look.narrow / 2, () -> grid.shots());
        PeopleHub.load(getApplicationContext(), () -> grid.shots());
        Update.daily(this);
    }

    @Override protected void onPause() {
        super.onPause();
        Look.prefs(this).unregisterOnSharedPreferenceChangeListener(chosen);
        grid.play(false);
    }

    @Override protected void onStart() {
        super.onStart();
        widgets.host.startListening();
    }

    /** Turned, or on another screen: laid out anew, on the same page. */
    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (root.getWidth() == 0 || (c.orientation == Configuration.ORIENTATION_LANDSCAPE) == wide && Math.abs(c.smallestScreenWidthDp - narrow) < 2) return;
        int page = Math.round(pager.page);
        dropAll();
        build();
        pager.go(page, false);
        grid.play(hasWindowFocus());
    }

    @Override protected void onStop() {
        super.onStop();
        Update.left(this);
        widgets.host.stopListening();
        dropAll();
        // so that the next time Start is shown the tiles come in, however it was left
        if (!away && loaded) {
            if (turn != null) turn.cancel();
            away = true;
            for (Turn.Part p : parts()) p.view.setAlpha(0);
        }
    }

    /** The Home gesture or button. */
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        boolean here = !away && hasWindowFocus();
        dropAll();
        pager.go(0, here);
        left = null;
        first();
        if (here) scroll.smoothScrollTo(0, 0);
        else scroll.scrollTo(0, 0);
        asked = launcher.getPinItemRequest(i);
        if (loaded) ask();
    }

    /** What an app wants on Start goes there only if the user says so. */
    private void ask() {
        LauncherApps.PinItemRequest r = asked;
        asked = null;
        ShortcutInfo s = r == null || !r.isValid() ? null : r.getShortcutInfo();
        if (s == null) return;
        Apps.App a = Pins.app(this, s);
        CharSequence from = s.getPackage();
        try {
            from = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(s.getPackage(), 0));
        } catch (PackageManager.NameNotFoundException e) { /* in another profile: its package name does */ }
        new Panel(this, a.label).text(getString(R.string.pin_asked, from)).button(R.string.pin, () -> {
            try {
                if (!r.isValid() || !r.accept()) return;
            } catch (RuntimeException e) { // the app took it back
                return;
            }
            for (TileView t : grid.tiles) if (t.app.key.equals(a.key)) return; // it is there already
            pin(new TileView(this, a, Grid.MEDIUM));
            load(); // its icon
        }).button(R.string.cancel, () -> { }).show();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (menuOpen()) menu.close();
        else if (lettersOpen()) letters.close();
        else if (list.searching()) list.searchEnd();
        else if (list.filtered() && pager.page > 0.5f) list.filter(false);
        else if (grid.editing()) grid.endEdit();
        else if (grid.leave()) return;
        else if (pager.page > 0) pager.go(0, true);
    }

    // ---- the keypad: what the thing selected has not taken itself

    /** The keypad starts at the first tile. */
    private void first() {
        if (!root.isInTouchMode() && !grid.tiles.isEmpty()) grid.tiles.get(0).requestFocus();
    }

    /** To the other page, as a swipe does. */
    private void turnPage(int to) {
        if (to == 1) left = grid.findFocus();
        pager.go(to, true);
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        return !e.isSystem() && !turning() && key(code, e.getRepeatCount() == 0) || super.onKeyDown(code, e);
    }

    private boolean key(int code, boolean once) {
        boolean start = pager.page < 0.5f;
        View on = getCurrentFocus();
        if (code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_CLEAR) {
            if (!once) return true; // held to clear the search: it does not go on to close it
            if (menuOpen() || lettersOpen() || list.searching()) onBackPressed();
            else if (!grid.leave()) turnPage(start ? 1 : 0);
            return true;
        }
        if (menuOpen() || lettersOpen() || list.searching() || grid.editing()) return false;
        if (code == KeyEvent.KEYCODE_DPAD_LEFT && !start) {
            turnPage(0);
            return true;
        }
        if (!start) return false;
        if (code == KeyEvent.KEYCODE_DPAD_RIGHT && on != null) {
            View next = on.focusSearch(View.FOCUS_RIGHT);
            if (next != null && next != grid.arrow) return false;
            turnPage(1);
            return true;
        }
        String dial = code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9 ? String.valueOf(code - KeyEvent.KEYCODE_0)
            : code == KeyEvent.KEYCODE_STAR ? "*" : code == KeyEvent.KEYCODE_POUND ? "#" : null;
        if (dial == null || !once) return false;
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", dial, null)));
        } catch (RuntimeException none) {
            Toast.makeText(this, R.string.cannot_open, Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    // ---- the list

    @Override public void gone(TileView t) {
        if (t.widget != null) widgets.delete(t.app.key);
        if (!Pins.is(t.app.key)) return;
        List<String> stay = new ArrayList<>();
        for (TileView o : grid.tiles) {
            if (Pins.is(o.app.key) && o.app.component.equals(t.app.component) && o.app.user.equals(t.app.user)) stay.add(Pins.id(o.app));
        }
        try {
            launcher.pinShortcuts(t.app.component.getPackageName(), stay, t.app.user); // the app is told which are left
        } catch (RuntimeException e) { /* not the home app now, or the profile is locked */ }
    }

    private void pin(TileView t) {
        if (t == null) return;
        grid.pin(t);
        list.searchEnd();
        list.filter(false);
        pager.go(0, true);
        scroll.post(() -> scroll.smoothScrollTo(0, grid.getHeight()));
    }

    @Override protected void onActivityResult(int request, int result, Intent data) { widgets.result(request, result); }

    @Override public void toList() { turnPage(1); }

    /** Whatever is open over Start or the list. */
    private void dropAll() {
        if (menu != null) menu.close();
        grid.endEdit();
        list.searchEnd();
        list.filter(false);
        dropLetters();
    }

    private void dropLetters() {
        if (letters != null && letters.getParent() != null) root.removeView(letters);
        letters = null;
    }

    @Override public void letters() {
        dropLetters();
        letters = new Letters(this, list::has, list::jump);
        root.addView(letters);
        letters.open();
    }

    /** What the app offers to do at once, four at most. Android tells only the home app. */
    private List<ShortcutInfo> shortcuts(Apps.App app) {
        try {
            if (!launcher.hasShortcutHostPermission()) return new ArrayList<>();
            List<ShortcutInfo> all = launcher.getShortcuts(new LauncherApps.ShortcutQuery().setActivity(app.component)
                .setPackage(app.component.getPackageName())
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST | LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC), app.user);
            if (all == null) return new ArrayList<>();
            all = new ArrayList<>(all);
            all.removeIf(s -> !s.isEnabled() || s.getShortLabel() == null);
            all.sort((a, b) -> a.isDeclaredInManifest() != b.isDeclaredInManifest() ? (a.isDeclaredInManifest() ? -1 : 1) : a.getRank() - b.getRank());
            return all.subList(0, Math.min(4, all.size()));
        } catch (RuntimeException e) {
            return new ArrayList<>(); // the profile is locked
        }
    }

    /** In small letters, as ztMETRO writes its menus. */
    private String low(int words) { return getString(words).toLowerCase(java.util.Locale.getDefault()); }

    @Override public boolean hasWidget(Apps.App app) { return !widgets.of(app).isEmpty(); }

    @Override public void addWidget(Apps.App app) {
        List<AppWidgetProviderInfo> found = widgets.of(app);
        if (found.size() == 1) widgets.add(found.get(0));
        else if (!found.isEmpty()) widgets.choose(found);
    }

    @Override public void menu(Apps.App app, View row) {
        if (menuOpen()) return;
        RowMenu m = menu = new RowMenu(this, row);
        for (ShortcutInfo s : shortcuts(app)) {
            m.add(s.getShortLabel(), () -> {
                try {
                    launcher.startShortcut(s, null, null);
                } catch (RuntimeException e) {
                    Toast.makeText(this, R.string.cannot_open, Toast.LENGTH_SHORT).show();
                }
            });
        }
        TileView pinned = null;
        for (TileView t : grid.tiles) if (t.app.key.equals(app.key)) pinned = t;
        TileView on = pinned;
        m.add(low(on == null ? R.string.pin : R.string.unpin), () -> {
            if (on != null) grid.remove(on);
            else pin(new TileView(this, app, Grid.MEDIUM));
        });
        if (hasWidget(app)) m.add(low(R.string.add_widget), () -> addWidget(app));
        m.add(low(R.string.app_info), () -> launcher.startAppDetailsActivity(app.component, app.user, null, null));
        // a hub goes only with the whole launcher, which is uninstalled by its settings' row
        boolean hub = app.component.getPackageName().equals(getPackageName()) && !app.component.getClassName().equals(Settings.class.getName());
        if (!app.system && !hub) m.add(low(R.string.uninstall), () ->
            startActivity(new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.component.getPackageName(), null))
                .putExtra(Intent.EXTRA_USER, app.user)));
        root.addView(m);
    }
}

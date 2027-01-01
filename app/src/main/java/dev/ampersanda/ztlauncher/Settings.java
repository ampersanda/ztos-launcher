// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The launcher's own settings. An app like any other: in the list, and it can be pinned. */
@SuppressWarnings("deprecation")
public final class Settings extends Activity {
    private static final int PHOTO = 1, ROLE = 2, SHOTS = 3;
    /** One photo after the other, and not among the apps: Start would be empty until it is done. */
    private static final ExecutorService READ = Executors.newSingleThreadExecutor();
    private LinearLayout page;
    private int scrolled;
    /** The settings as they are open now: turned while a photo is read, they are not the ones that asked for it. */
    private static Settings open;

    @Override protected void onDestroy() {
        if (open == this) open = null;
        super.onDestroy();
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        open = this;
        Look.read(this);
        build();
    }

    @Override protected void onRestart() {
        super.onRestart();
        build(); // back from Android's settings, perhaps with something changed there
    }

    private void build() {
        float p = Look.p;
        // built anew after every choice: the keypad stays where it was
        View on = getCurrentFocus();
        int at = on == null || on.isInTouchMode() || page == null ? -1 : page.getFocusables(View.FOCUS_FORWARD).indexOf(on);
        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false); // the keypad is for the options on it
        scroll.setVerticalFadingEdgeEnabled(true); // which also keeps what the keypad is on that far from the edge, with its outline
        scroll.setFadingEdgeLength(Math.round(8 * p));
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Look.back);
        root.addView(scroll);
        // the bars are the system's: nothing scrolls under them
        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(0, in.getSystemWindowInsetTop(), 0, in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });
        int bars = Look.back == 0xff000000 ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | bars);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int side = Math.round(18 * p);
        page.setPadding(side, Math.round(10 * p), side, Math.round(30 * p));
        scroll.addView(page);
        words(R.string.settings_title, 46, true).setAccessibilityHeading(true);

        head(R.string.home_app);
        if (getSystemService(RoleManager.class).isRoleHeld(RoleManager.ROLE_HOME)) words(R.string.is_home, 18, false);
        else choice(R.string.set_home, false, () -> startActivityForResult(getSystemService(RoleManager.class).createRequestRoleIntent(RoleManager.ROLE_HOME), ROLE));

        head(R.string.live);
        choice(Notes.allowed(this) ? R.string.live_on : R.string.live_off, false,
            () -> startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));

        head(R.string.shots);
        if (Photos.allowed(this)) choice(R.string.live_on, false, this::appSettings);
        else choice(R.string.shots_off, false, () -> requestPermissions(Photos.permissions(), SHOTS));

        head(R.string.keyboard);
        InputMethodManager methods = getSystemService(InputMethodManager.class);
        boolean typing = false;
        for (InputMethodInfo m : methods.getEnabledInputMethodList()) typing |= m.getPackageName().equals(getPackageName());
        if (typing) choice(R.string.keyboard_pick, false, methods::showInputMethodPicker);
        else choice(R.string.live_off, false, () -> startActivity(new Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS)));
        boolean sounds = Look.prefs(this).getBoolean("sounds", true);
        choice(R.string.keyboard_sounds, sounds, () -> set(edit().putBoolean("sounds", true)));
        choice(R.string.keyboard_quiet, !sounds, () -> set(edit().putBoolean("sounds", false)));
        bar(R.string.keyboard_high, "keys", Keys.LEAST, Keys.MOST, Keys.high(Look.prefs(this).getInt("keys", Keys.HIGH)));

        head(R.string.background);
        boolean dark = Look.back == 0xff000000;
        choice(R.string.dark, dark, () -> set(edit().putBoolean("dark", true)));
        choice(R.string.light, !dark, () -> set(edit().putBoolean("dark", false)));

        head(R.string.accent);
        GridLayout colours = new GridLayout(this);
        colours.setColumnCount(5);
        colours.setClipChildren(false);
        page.setClipChildren(false);
        page.setClipToPadding(false);
        int cell = (Math.min(getResources().getDisplayMetrics().widthPixels, Math.round(500 * p)) - 2 * side) / 5, gap = Math.round(5 * p);
        for (int i = 0; i < Look.ACCENTS.length; i++) {
            int colour = Look.ACCENTS[i];
            View v = new View(this);
            GradientDrawable d = new GradientDrawable();
            d.setColor(colour);
            if (colour == Look.accent) d.setStroke(Math.round(3 * p), Look.fore);
            v.setBackground(d);
            v.setContentDescription(getString(R.string.accent_n, i + 1));
            v.setSelected(colour == Look.accent);
            v.setForeground(Look.outline(0, -4, -4, -4, -4)); // around it: the line inside is the colour in use
            v.setOnClickListener(x -> set(edit().putInt("accent", colour)));
            GridLayout.LayoutParams place = new GridLayout.LayoutParams();
            place.width = place.height = cell - gap;
            place.setMargins(0, 0, gap, gap);
            colours.addView(v, place);
        }
        page.addView(colours);

        head(R.string.widgets);
        choice(R.string.widgets_own, !Look.square, () -> set(edit().putBoolean("square", false)));
        choice(R.string.widgets_square, Look.square, () -> set(edit().putBoolean("square", true)));
        if (Look.square) {
            bar(R.string.widgets_corner, "corner", 0, Look.MAX_CORNER, Look.corner);
        }

        head(R.string.photo);
        choice(R.string.choose_photo, false, () -> startActivityForResult(
            new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PHOTO));
        if (Look.photo != null) choice(R.string.remove_photo, false, () -> {
            Look.photoFile(this).delete();
            set(edit());
        });

        head(R.string.more_tiles);
        for (int units = 4; units <= 8; units += 2) {
            int n = units;
            choice(String.valueOf(n / 2), Look.units == n, () -> set(edit().putInt("units", n)));
        }
        head(R.string.updates);
        choice(R.string.updates_on, Update.on(this), () -> set(edit().putBoolean("updates", true)));
        choice(R.string.updates_off, !Update.on(this), () -> set(edit().putBoolean("updates", false)));
        choice(Update.button(this), false, () -> Update.now(this, this::build));
        words(getString(R.string.version, Update.version(this)), 14, false);

        TextView about = words(R.string.about, 14, false);
        ((ViewGroup.MarginLayoutParams) about.getLayoutParams()).topMargin = Math.round(28 * p);
        setContentView(root);
        java.util.List<View> all = page.getFocusables(View.FOCUS_FORWARD);
        if (at >= 0 && !all.isEmpty()) all.get(Math.min(at, all.size() - 1)).requestFocus();
        scroll.post(() -> scroll.scrollTo(0, scrolled));
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> scrolled = y);
    }

    private SharedPreferences.Editor edit() { return Look.prefs(this).edit(); }

    private void set(SharedPreferences.Editor e) {
        int keep = scrolled;
        Look.changed(this, e);
        build();
        scrolled = keep;
    }

    private TextView words(int text, float size, boolean light) { return words(getString(text), size, light); }

    private TextView words(String text, float size, boolean light) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Look.fore);
        t.setTypeface(light ? Look.light : Look.semilight);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * Look.text);
        page.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return t;
    }

    private void head(int text) {
        TextView t = words(text, 15, false);
        t.setAlpha(0.65f);
        t.setAccessibilityHeading(true);
        t.setPadding(0, Math.round(22 * Look.p), 0, Math.round(4 * Look.p));
    }

    /** A number to choose by sliding, kept under `key` when the finger lets go. */
    private void bar(int text, String key, int least, int most, int now) {
        TextView size = words(getString(text, now), 15, false);
        SeekBar bar = new SeekBar(this);
        bar.setMin(least);
        bar.setMax(most);
        bar.setProgress(now);
        bar.setKeyProgressIncrement(1);
        bar.setForeground(Look.outline(0, 0, 0, 0, 0));
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Look.accent));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Look.fore));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(Look.accent));
        bar.setContentDescription(getString(text, now));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean finger;
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) {
                size.setText(getString(text, v));
                if (user && !finger) Look.changed(Settings.this, edit().putInt(key, v)); // by the keypad, which does not let go
            }
            @Override public void onStartTrackingTouch(SeekBar b) { finger = true; }
            @Override public void onStopTrackingTouch(SeekBar b) { set(edit().putInt(key, b.getProgress())); }
        });
        page.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(48 * getResources().getDisplayMetrics().density)));
    }

    private void choice(int text, boolean on, Runnable then) { choice(getString(text), on, then); }

    private void choice(String text, boolean on, Runnable then) {
        TextView t = words(text, 22, false);
        t.setMinHeight(Math.round(48 * getResources().getDisplayMetrics().density));
        t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        t.setSelected(on);
        t.setForeground(Look.outline(0, -8, 0, -8, 0));
        if (on) t.setTextColor(Look.accent);
        t.setOnClickListener(v -> then.run());
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (request == ROLE) build();
        if (request != PHOTO || result != RESULT_OK || data == null || data.getData() == null) return;
        Context app = getApplicationContext();
        Uri uri = data.getData();
        READ.execute(() -> { // a large photo takes a while
            try {
                File made = new File(app.getFilesDir(), "photo.new");
                Bitmap b = keep(app, uri, made);
                Apps.MAIN.post(() -> {
                    Look.photo(app, made, b);
                    if (open != null) open.build();
                });
            } catch (IOException | RuntimeException e) {
                Apps.MAIN.post(() -> Toast.makeText(app, R.string.cannot_read, Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void appSettings() {
        startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
    }

    /** Refused for good, Android asks no more: the choice is in its settings. */
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (request != SHOTS) return;
        if (Photos.allowed(this)) build();
        else if (permissions.length > 0 && !shouldShowRequestPermissionRationale(permissions[0])) appSettings();
    }

    /** Our own copy, no larger than the screen needs, and what is in it. */
    private static Bitmap keep(Context c, Uri uri, File made) throws IOException {
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        int most = Math.max(m.widthPixels, m.heightPixels);
        Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.getContentResolver(), uri), (d, info, source) -> {
            d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            float k = most / (float) Math.min(info.getSize().getWidth(), info.getSize().getHeight());
            if (k < 1) d.setTargetSize(Math.max(1, Math.round(info.getSize().getWidth() * k)), Math.max(1, Math.round(info.getSize().getHeight() * k)));
        });
        try (OutputStream out = new FileOutputStream(made)) {
            if (!b.compress(Bitmap.CompressFormat.JPEG, 90, out)) throw new IOException("not saved");
        }
        b = BitmapFactory.decodeFile(made.getPath());
        if (b == null) throw new IOException("not saved");
        return b;
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.Bitmap;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.os.UserManager;
import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;

/** Every app that can be opened, in all of the user's profiles. */
final class Apps {
    static final char OTHER = '\u25cb';

    static final class App {
        ComponentName component;
        UserHandle user;
        String key, label;
        char letter;
        boolean system;
        /** What kind of app it says it is, as in ApplicationInfo. */
        int category;
        volatile Bitmap glyph;
    }

    private static final Map<String, Bitmap> GLYPHS = new ConcurrentHashMap<>();
    static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Apps() {}

    static String key(ComponentName c, long user) { return user + "/" + c.flattenToString(); }

    /** An app was changed: its icon is made again. */
    static void forget(String pkg) { GLYPHS.keySet().removeIf(k -> k.contains("/" + pkg + "/")); }

    /** Names first, then icons, those on Start before the others. */
    static void load(Context c, Set<String> first, int size, BiConsumer<List<App>, Pins> named, Runnable drawn) {
        WORK.execute(() -> {
            LauncherApps launcher = c.getSystemService(LauncherApps.class);
            UserManager users = c.getSystemService(UserManager.class);
            List<App> apps = new ArrayList<>();
            Map<App, LauncherActivityInfo> infos = new HashMap<>();
            for (UserHandle user : launcher.getProfiles()) {
                for (LauncherActivityInfo info : launcher.getActivityList(null, user)) {
                    App a = new App();
                    a.component = info.getComponentName();
                    a.user = user;
                    a.key = key(a.component, users.getSerialNumberForUser(user));
                    a.label = info.getLabel().toString().trim();
                    a.letter = letter(a.label);
                    a.system = (info.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
                    a.category = info.getApplicationInfo().category;
                    a.glyph = GLYPHS.get(a.key);
                    apps.add(a);
                    infos.put(a, info);
                }
            }
            Collator order = Collator.getInstance();
            apps.sort((a, b) -> a.letter != b.letter ? rank(a.letter) - rank(b.letter) : order.compare(a.label, b.label));
            Pins pins = new Pins(c);
            for (App a : pins.all()) a.glyph = GLYPHS.get(a.key);
            MAIN.post(() -> named.accept(apps, pins));
            List<App> all = new ArrayList<>(pins.all());
            all.addAll(apps);
            for (int pass = 0; pass < 2; pass++) {
                boolean any = false;
                for (App a : all) {
                    if (a.glyph != null || (pass == 0 && !first.contains(a.key))) continue;
                    try {
                        LauncherActivityInfo info = infos.get(a);
                        Drawable icon = info != null ? info.getIcon(0) : pins.icon(a, 0);
                        if (icon == null) continue;
                        a.glyph = draw(icon, info != null ? info.getBadgedIcon(0) : icon, size);
                    } catch (RuntimeException e) {
                        continue; // uninstalled meanwhile, or an icon that cannot be drawn
                    }
                    GLYPHS.put(a.key, a.glyph);
                    any = true;
                }
                if (any) MAIN.post(drawn);
            }
        });
    }

    static int rank(char letter) { return letter == '#' ? 0 : letter == OTHER ? 27 : letter - 'a' + 1; }

    static char letter(String label) {
        if (label.isEmpty()) return '#';
        String s = label.charAt(0) < 128 ? label : Normalizer.normalize(label, Normalizer.Form.NFD);
        char c = Character.toLowerCase(s.charAt(0));
        return c >= 'a' && c <= 'z' ? c : Character.isLetter(s.codePointAt(0)) ? OTHER : '#';
    }

    /** The app's one-colour icon in white if it has one, cut to its edges. Otherwise its own icon. */
    private static Bitmap draw(Drawable icon, Drawable own, int size) {
        if (Build.VERSION.SDK_INT >= 33 && icon instanceof AdaptiveIconDrawable) {
            Drawable mono = ((AdaptiveIconDrawable) icon).getMonochrome();
            if (mono != null) {
                mono = mono.mutate();
                mono.setTint(0xffffffff);
                mono.setTintBlendMode(BlendMode.SRC_IN);
                Bitmap cut = trim(paint(mono, size * 3 / 2));
                if (cut != null) return cut;
            }
        }
        Bitmap flat = flat(icon, size);
        return flat != null ? flat : paint(own, size);
    }

    /** A white shape made from an icon that has none of its own. */
    private static Bitmap flat(Drawable icon, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        if (icon instanceof AdaptiveIconDrawable) {
            // both layers uncut: the middle two thirds are what is seen of them
            AdaptiveIconDrawable a = (AdaptiveIconDrawable) icon;
            for (Drawable d : new Drawable[] {a.getBackground(), a.getForeground()}) {
                if (d == null) continue;
                d.setBounds(-size / 4, -size / 4, size + size / 4, size + size / 4);
                d.draw(c);
            }
        } else {
            icon.setBounds(0, 0, size, size);
            icon.draw(c);
        }
        int[] px = new int[size * size];
        b.getPixels(px, 0, size, 0, 0, size, size);
        px = Glyph.make(px, size);
        return px == null ? null : trim(Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888));
    }

    private static Bitmap paint(Drawable d, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, size, size);
        d.draw(new Canvas(b));
        return b;
    }

    private static Bitmap trim(Bitmap b) {
        int n = b.getWidth(), left = n, top = n, right = -1, bottom = -1;
        int[] px = new int[n * n];
        b.getPixels(px, 0, n, 0, 0, n, n);
        for (int i = 0; i < px.length; i++) {
            if (px[i] >>> 24 < 24) continue;
            left = Math.min(left, i % n);
            right = Math.max(right, i % n);
            top = Math.min(top, i / n);
            bottom = Math.max(bottom, i / n);
        }
        return right < left ? null : Bitmap.createBitmap(b, left, top, right - left + 1, bottom - top + 1);
    }
}

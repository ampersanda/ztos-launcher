// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.UserHandle;
import android.os.UserManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Shortcuts that apps asked to place on Start, such as a website from a browser. Android keeps them, and tells only the home app. */
final class Pins {
    private static final String KEY = "s/";
    private final LauncherApps launcher;
    private final Map<String, Apps.App> found = new HashMap<>();
    private final Map<Apps.App, ShortcutInfo> infos = new HashMap<>();
    /** Users whose shortcuts Android does not tell now: we are not the home app, or the profile is locked. */
    private final Set<String> closed = new HashSet<>();

    Pins(Context c) {
        launcher = c.getSystemService(LauncherApps.class);
        for (UserHandle user : launcher.getProfiles()) {
            try {
                List<ShortcutInfo> all = launcher.getShortcuts(new LauncherApps.ShortcutQuery().setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED), user);
                if (all == null) throw new IllegalStateException();
                for (ShortcutInfo s : all) {
                    Apps.App a = app(c, s);
                    found.put(a.key, a);
                    infos.put(a, s);
                }
            } catch (RuntimeException e) {
                closed.add(KEY + serial(c, user) + "/");
            }
        }
    }

    private static long serial(Context c, UserHandle user) { return c.getSystemService(UserManager.class).getSerialNumberForUser(user); }

    static boolean is(String key) { return key.startsWith(KEY); }

    static Apps.App app(Context c, ShortcutInfo s) {
        Apps.App a = new Apps.App();
        a.key = KEY + serial(c, s.getUserHandle()) + "/" + s.getPackage() + "/" + Uri.encode(s.getId()); // no spaces or semicolons: see Home.save()
        a.component = new ComponentName(s.getPackage(), "");
        a.user = s.getUserHandle();
        CharSequence label = s.getShortLabel() != null ? s.getShortLabel() : s.getLongLabel();
        a.label = label == null ? "" : label.toString().substring(0, Math.min(label.length(), 100)).trim();
        return a;
    }

    static String id(Apps.App a) { return Uri.decode(a.key.substring(a.key.lastIndexOf('/') + 1)); }

    List<Apps.App> all() { return new ArrayList<>(found.values()); }

    Drawable icon(Apps.App a, int density) { return launcher.getShortcutIconDrawable(infos.get(a), density); }

    /** Null if it is gone. One that Android does not tell about now keeps its place on Start, with the name and icon of its app. */
    Apps.App of(String key, List<Apps.App> apps) {
        if (found.containsKey(key)) return found.get(key);
        String[] part = key.split("/");
        if (part.length != 4 || !closed.contains(KEY + part[1] + "/")) return null;
        for (Apps.App of : apps) {
            if (!of.component.getPackageName().equals(part[2]) || !of.key.startsWith(part[1] + "/")) continue;
            Apps.App a = new Apps.App();
            a.key = key;
            a.component = new ComponentName(part[2], "");
            a.user = of.user;
            a.label = of.label;
            a.glyph = of.glyph;
            return a;
        }
        return null;
    }
}

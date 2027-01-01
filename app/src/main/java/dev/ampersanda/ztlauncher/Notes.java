// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.app.NotificationManager;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.HashMap;
import java.util.Map;

/**
 * What the tiles show of an app's notifications: how many, and the newest one's words. Runs only once the user has
 * allowed it. Kept in memory while the notifications are there, never written down or sent anywhere.
 */
public final class Notes extends NotificationListenerService {
    static final class Live {
        int count;
        String title = "", text = "";
        private long when;
    }

    private static Map<String, Live> live = new HashMap<>();
    /** Called on the main thread when something changed. */
    static Runnable changed = () -> { };
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable read = this::read;

    static boolean allowed(Context c) {
        return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(new ComponentName(c, Notes.class));
    }

    static Live of(Apps.App a) {
        String name = a.component.getClassName();
        if (MusicHub.class.getName().equals(name)) return Player.live;
        // the hubs are in the launcher's package, whose own notifications are not theirs
        if (Pins.is(a.key) || PeopleHub.is(a) || PhotosHub.class.getName().equals(name)) return null;
        return live.get(key(a.component.getPackageName(), a.user));
    }

    private static String key(String pkg, UserHandle user) { return user.hashCode() + "/" + pkg; }

    private void soon() {
        main.removeCallbacks(read);
        main.postDelayed(read, 200);
    }

    private void read() {
        Map<String, Live> next = new HashMap<>();
        try {
            RankingMap ranks = getCurrentRanking();
            Ranking rank = new Ranking();
            for (StatusBarNotification s : getActiveNotifications()) {
                Notification n = s.getNotification();
                if (!s.isClearable() || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                if (ranks.getRanking(s.getKey(), rank) && !rank.canShowBadge()) continue;
                Live l = next.computeIfAbsent(key(s.getPackageName(), s.getUser()), k -> new Live());
                l.count++;
                if (s.getPostTime() < l.when || n.visibility == Notification.VISIBILITY_SECRET) continue;
                l.when = s.getPostTime();
                l.title = words(n, Notification.EXTRA_TITLE);
                l.text = words(n, Notification.EXTRA_TEXT);
            }
        } catch (RuntimeException e) {
            return; // just turned off
        }
        live = next;
        changed.run();
    }

    private static String words(Notification n, String extra) {
        CharSequence s = n.extras.getCharSequence(extra);
        // a tile has room for a few lines, whatever an app sends
        return s == null ? "" : s.toString().substring(0, Math.min(s.length(), 300)).trim();
    }

    @Override public void onListenerConnected() { soon(); }
    @Override public void onNotificationPosted(StatusBarNotification s) { soon(); }
    @Override public void onNotificationRemoved(StatusBarNotification s) { soon(); }
    @Override public void onNotificationRankingUpdate(RankingMap r) { soon(); }

    @Override public void onListenerDisconnected() {
        main.removeCallbacks(read);
        live = new HashMap<>();
        changed.run();
    }
}

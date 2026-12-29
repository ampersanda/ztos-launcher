// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * New versions of the launcher, from its releases on GitHub. Android itself refuses one that is not signed with
 * the same key as this one. As a receiver it hears from Android how an installation went.
 */
public final class Update extends BroadcastReceiver {
    private static final String LATEST = "https://api.github.com/repos/ampersanda/ztos-launcher/releases/latest";
    private static final String FILES = "https://github.com/ampersanda/ztos-launcher/releases/download/";
    private static final long HOUR = 60 * 60 * 1000L, DAY = 24 * HOUR;
    private static final int MOST = 50 << 20;
    private static final String QUIET = "quiet";

    private record Release(String version, String url, String sha256) { }

    /** Found, and put in once the user has gone from Start to an app, because the launcher closes for it. */
    private static Release waiting;
    /** The newest one, once it has been seen. */
    private static Release newest;
    private static volatile boolean busy;

    static boolean on(Context c) { return Look.prefs(c).getBoolean("updates", true); }

    static String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    /** From Android 12 an app may update itself without asking, once the user has let it install apps. */
    private static boolean quietly(Context c) {
        return Build.VERSION.SDK_INT >= 31 && c.getPackageManager().canRequestPackageInstalls() && !version(c).equals(Look.prefs(c).getString("updateAsks", ""));
    }

    /** The next look is this long from now, at the earliest. */
    private static void again(Context c, long in) { Look.prefs(c).edit().putLong("updateSeen", System.currentTimeMillis() - DAY + in).apply(); }

    /** Start is shown: once a day, or an hour after one that failed, see whether there is a new version. One the user has said no to is not offered again. */
    static void daily(Activity a) {
        SharedPreferences s = Look.prefs(a);
        long now = System.currentTimeMillis();
        if (!on(a) || busy || Math.abs(now - s.getLong("updateSeen", 0)) < DAY) return;
        again(a, HOUR); // unless it works
        look(a, r -> {
            again(a, DAY);
            if (r == null) return;
            if (quietly(a)) waiting = r;
            else if (!r.version.equals(s.getString("updateOffered", ""))) offer(a, r);
        }, () -> { });
    }

    /** What the button in the settings says. */
    static String button(Context c) { return newest == null ? c.getString(R.string.updates_now) : c.getString(R.string.updates_to, newest.version); }

    /** The button in the settings. */
    static void now(Activity a, Runnable seen) {
        if (busy) return;
        toast(a, R.string.update_looking);
        look(a, r -> {
            seen.run();
            if (r == null) toast(a, R.string.update_none);
            else offer(a, r);
        }, () -> toast(a, R.string.update_failed));
    }

    /** Start is no longer shown. */
    static void left(Context c) {
        Release r = waiting;
        waiting = null;
        if (r != null && on(c)) install(c.getApplicationContext(), r, true);
    }

    private static void offer(Activity a, Release r) {
        if (a.isFinishing() || a.isDestroyed()) return;
        new Panel(a, a.getString(R.string.update_new, r.version)).text(a.getString(R.string.update_about))
            .button(R.string.update_install, () -> {
                toast(a, R.string.update_loading);
                install(a.getApplicationContext(), r, false);
            })
            .button(R.string.update_later, () -> Look.prefs(a).edit().putString("updateOffered", r.version).apply()).show();
    }

    private static void toast(Context c, int text) { Toast.makeText(c, text, Toast.LENGTH_SHORT).show(); }

    private interface Found { void release(Release newer); }

    private static void look(Activity a, Found found, Runnable failed) {
        busy = true;
        String now = version(a);
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            Runnable then;
            try {
                Release r = latest(now);
                then = () -> {
                    newest = r;
                    found.release(r);
                };
            } catch (IOException | JSONException | RuntimeException e) {
                then = failed;
            }
            Runnable last = then;
            main.post(() -> {
                busy = false;
                if (!a.isDestroyed()) last.run();
            });
        }, "update").start();
    }

    private static HttpURLConnection connect(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(); // follows no redirect from https to http
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "ztos-launcher"); // Android's own would name the phone
        if (c.getResponseCode() != 200) {
            c.disconnect();
            throw new IOException("http " + c.getResponseCode());
        }
        return c;
    }

    /** The newest release, or null if it is not newer than this version or has no APK we can check. */
    private static Release latest(String now) throws IOException, JSONException {
        HttpURLConnection c = connect(LATEST);
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) {
            copy(in, all, 1 << 20);
        } finally {
            c.disconnect();
        }
        JSONObject r = new JSONObject(all.toString("UTF-8"));
        String tag = r.getString("tag_name");
        if (!Version.newer(tag, now)) return null;
        JSONArray files = r.getJSONArray("assets");
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.getJSONObject(i);
            String url = f.getString("browser_download_url"), digest = f.optString("digest");
            if (url.startsWith(FILES) && url.endsWith(".apk") && digest.matches("sha256:[0-9a-f]{64}")) return new Release(tag.replace("v", ""), url, digest.substring(7));
        }
        return null;
    }

    private static void copy(InputStream in, OutputStream out, int most) throws IOException {
        byte[] some = new byte[1 << 16];
        int all = 0;
        for (int n; (n = in.read(some)) > 0; out.write(some, 0, n)) if ((all += n) > most) throw new IOException("too large");
    }

    private static void install(Context c, Release r, boolean quiet) {
        if (busy) return;
        busy = true;
        new Thread(() -> {
            PackageInstaller installer = c.getPackageManager().getPackageInstaller();
            int id = -1;
            try {
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setAppPackageName(c.getPackageName()); // Android refuses any other app
                if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                id = installer.createSession(p);
                try (PackageInstaller.Session s = installer.openSession(id)) {
                    MessageDigest sum = MessageDigest.getInstance("SHA-256");
                    HttpURLConnection from = connect(r.url);
                    try (InputStream in = new java.security.DigestInputStream(from.getInputStream(), sum); OutputStream out = s.openWrite("apk", 0, -1)) {
                        copy(in, out, MOST);
                        s.fsync(out);
                    } finally {
                        from.disconnect();
                    }
                    StringBuilder hex = new StringBuilder();
                    for (byte b : sum.digest()) hex.append(String.format("%02x", b));
                    if (!hex.toString().equals(r.sha256)) throw new IOException("not the file of the release");
                    Intent back = new Intent(c, Update.class).putExtra(QUIET, quiet);
                    s.commit(PendingIntent.getBroadcast(c, id, back, // Android adds the outcome to it
                        PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
                }
            } catch (IOException | GeneralSecurityException | RuntimeException e) {
                if (id >= 0) try {
                    installer.abandonSession(id);
                } catch (RuntimeException gone) { /* it had ended already */ }
                if (quiet) again(c, HOUR);
                else new Handler(Looper.getMainLooper()).post(() -> toast(c, R.string.update_failed));
            } finally {
                busy = false;
            }
        }, "update").start();
    }

    @SuppressWarnings("deprecation")
    @Override public void onReceive(Context c, Intent i) {
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        boolean quiet = i.getBooleanExtra(QUIET, false);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            if (quiet) { // Android asks after all: for this update so do we, first
                Look.prefs(c).edit().putString("updateAsks", version(c)).remove("updateSeen").apply();
                try {
                    c.getPackageManager().getPackageInstaller().abandonSession(i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1));
                } catch (RuntimeException gone) { /* it had ended already */ }
                return;
            }
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (ask != null) c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED && !quiet) {
            toast(c, R.string.update_failed);
        }
    }
}

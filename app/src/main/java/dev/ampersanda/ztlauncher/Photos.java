// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Size;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The newest photos on the phone, for the gallery's tile. */
final class Photos {
    /** As many as the Photos tile of Windows Phone 8 went through. */
    private static final int MOST = 9;
    /** Changed on the main thread only. */
    static List<Bitmap> shots = new ArrayList<>();
    static volatile Set<String> galleries = new HashSet<>();
    private static volatile long[] shown = {};

    private Photos() {}

    /** What is asked for. Android 14 and later may give only the photos the user picks. */
    static String[] permissions() {
        if (Build.VERSION.SDK_INT >= 34) return new String[] {Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED};
        return new String[] {Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    static boolean allowed(Context c) {
        for (String p : permissions()) if (c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) return true;
        return false;
    }

    /** Looks for the newest photos. Calls back only if they are not the ones already shown. */
    static void load(Context c, int size, Runnable changed) {
        boolean allowed = allowed(c);
        Apps.WORK.execute(() -> {
            Set<String> apps = new HashSet<>();
            long[] ids = {};
            List<Bitmap> found = new ArrayList<>();
            try {
                if (allowed) {
                    for (ResolveInfo r : c.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY), 0)) {
                        apps.add(r.activityInfo.packageName);
                    }
                    ids = newest(c);
                }
                if (Arrays.equals(ids, shown) && apps.equals(galleries)) return;
                for (long id : ids) {
                    try {
                        found.add(c.getContentResolver().loadThumbnail(
                            ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), new Size(size, size), null));
                    } catch (IOException | RuntimeException e) {
                        // deleted meanwhile, or a picture that cannot be read: the others are shown
                    }
                }
            } catch (RuntimeException e) {
                return; // the photos cannot be asked for now: what is shown stays
            }
            long[] now = ids;
            Apps.MAIN.post(() -> {
                shown = now;
                galleries = apps;
                shots = found;
                changed.run();
            });
        });
    }

    private static long[] newest(Context c) {
        long[] ids = new long[MOST];
        int n = 0;
        Bundle how = new Bundle();
        how.putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, new String[] {MediaStore.Images.Media.DATE_ADDED});
        how.putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING);
        how.putInt(ContentResolver.QUERY_ARG_LIMIT, MOST); // Android 10 does not heed it, and reads on as far as the ninth row
        try (Cursor rows = c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[] {MediaStore.Images.Media._ID}, how, null)) {
            while (rows != null && n < MOST && rows.moveToNext()) ids[n++] = rows.getLong(0);
        }
        return Arrays.copyOf(ids, n);
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.text.format.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Every photo by month, the albums they are in and the favourites. With an album, only what is in it. */
public final class PhotosHub extends Hub {
    private static final String ALBUM = "album", NAME = "name";

    private static final class Photo {
        Uri uri;
        String type, album;
        long when, in;
    }

    @Override void make() {
        String[] needs = Photos.permissions();
        if (getIntent().hasExtra(ALBUM)) {
            name(getIntent().getStringExtra(NAME));
            String album = String.valueOf(getIntent().getLongExtra(ALBUM, 0));
            add(R.string.photos_all, R.string.photos_none, 104, needs, () -> months(photos(MediaStore.Images.Media.BUCKET_ID + "=?", album)));
            return;
        }
        name(getString(R.string.photos_title));
        add(R.string.photos_all, R.string.photos_none, 104, needs, () -> months(everything()));
        add(R.string.photos_albums, R.string.photos_none, 150, needs, this::albums);
        if (Build.VERSION.SDK_INT >= 30) {
            add(R.string.favourites, R.string.photos_favourites_none, 104, needs, () -> months(photos(MediaStore.Images.Media.IS_FAVORITE + "=?", "1")));
        }
        apps(new String[] {Intent.CATEGORY_APP_GALLERY}, ApplicationInfo.CATEGORY_IMAGE);
    }

    private List<Photo> everything() { return once("photos", () -> photos(null)); }

    /** Newest first. */
    private List<Photo> photos(String which, String... of) {
        List<Photo> all = new ArrayList<>();
        try (Cursor c = getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[] {
                MediaStore.Images.Media._ID, MediaStore.Images.Media.MIME_TYPE, MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.BUCKET_ID, MediaStore.Images.Media.BUCKET_DISPLAY_NAME}, which, of, null)) {
            while (c != null && c.moveToNext()) {
                Photo p = new Photo();
                p.uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0));
                p.type = c.isNull(1) ? "image/*" : c.getString(1);
                p.when = c.getLong(2) > 0 ? c.getLong(2) : c.getLong(3) * 1000;
                p.in = c.getLong(4);
                p.album = c.isNull(5) ? getString(R.string.photos_title) : c.getString(5);
                all.add(p);
            }
        }
        all.sort((a, b) -> Long.compare(b.when, a.when));
        return all;
    }

    private List<Object> months(List<Photo> photos) {
        List<Object> rows = new ArrayList<>();
        SimpleDateFormat month = new SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMMyyyy"), Locale.getDefault());
        java.text.DateFormat day = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.LONG, java.text.DateFormat.SHORT);
        Calendar first = Calendar.getInstance();
        long from = Long.MAX_VALUE; // when the month began that the last photo is in
        for (Photo p : photos) {
            if (p.when < from) {
                first.setTimeInMillis(p.when);
                first.set(first.get(Calendar.YEAR), first.get(Calendar.MONTH), 1, 0, 0, 0);
                first.set(Calendar.MILLISECOND, 0);
                from = first.getTimeInMillis();
                rows.add(month.format(new Date(p.when)));
            }
            Item i = new Item("", "", () -> view(p.uri, p.type)).image(p.uri, null);
            i.spoken = () -> getString(R.string.photo_of, day.format(new Date(p.when)));
            rows.add(i);
        }
        return rows;
    }

    /** Each with its newest photo, the one added to last before the others. */
    private List<Object> albums() {
        Map<Long, Photo> first = new LinkedHashMap<>();
        for (Photo p : everything()) first.putIfAbsent(p.in, p);
        List<Object> rows = new ArrayList<>();
        for (Photo p : first.values()) {
            rows.add(new Item(p.album, "", () -> start(new Intent(this, PhotosHub.class).putExtra(ALBUM, p.in).putExtra(NAME, p.album))).image(p.uri, null));
        }
        return rows;
    }
}

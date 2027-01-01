// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Email;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal;
import android.provider.ContactsContract.CommonDataKinds.Website;
import android.provider.ContactsContract.Contacts;
import android.provider.ContactsContract.Data;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Everyone in the phone's contacts, and the favourites. With someone's address in the contacts, the ways to reach them. */
public final class PeopleHub extends Hub {
    private static final String[] NEEDS = {Manifest.permission.READ_CONTACTS};

    private static final class Person {
        Uri uri, photo;
        String name;
    }

    @Override void make() {
        Uri who = getIntent().getData();
        if (who == null) {
            name(getString(R.string.people_title));
            add(R.string.people_all, R.string.people_none, 0, NEEDS, this::everyone);
            add(R.string.favourites, R.string.people_favourites_none, 104, NEEDS, this::favourites);
            apps(new String[] {Intent.CATEGORY_APP_CONTACTS, Intent.CATEGORY_APP_MESSAGING}, ApplicationInfo.CATEGORY_SOCIAL);
            return;
        }
        // any app can start this: nothing but a contact is looked up
        if (!"content".equals(who.getScheme()) || !ContactsContract.AUTHORITY.equals(who.getAuthority())
                || !who.getPath().startsWith(Contacts.CONTENT_LOOKUP_URI.getPath() + "/")) {
            finish();
            return;
        }
        name("");
        add(R.string.people_profile, R.string.people_gone, 0, NEEDS, () -> profile(who));
    }

    private static List<Person> people(Context c, String which) {
        List<Person> all = read(c, Contacts.CONTENT_URI, which, null);
        sort(all, p -> p.name);
        return all;
    }

    private static List<Person> read(Context c, Uri from, String which, String order) {
        List<Person> all = new ArrayList<>();
        try (Cursor r = c.getContentResolver().query(from, new String[] {
                Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY, Contacts.PHOTO_THUMBNAIL_URI}, which, null, order)) {
            while (r != null && r.moveToNext()) {
                Person p = new Person();
                p.uri = Contacts.getLookupUri(r.getLong(0), r.getString(1));
                p.name = r.isNull(2) ? "" : r.getString(2).trim();
                p.photo = r.isNull(3) ? null : Uri.parse(r.getString(3));
                if (!p.name.isEmpty() && p.uri != null) all.add(p);
            }
        }
        return all;
    }

    private Item item(Person p) {
        return new Item(p.name, "", () -> start(new Intent(this, PeopleHub.class).setData(p.uri)))
            .image(p.photo, p.name.substring(0, p.name.offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.getDefault()));
    }

    private List<Object> everyone() {
        List<Object> rows = lettered(people(this, null), p -> p.name, this::item);
        rows.add(0, new Item(getString(R.string.people_add), "", () -> start(new Intent(Intent.ACTION_INSERT, Contacts.CONTENT_URI))));
        return rows;
    }

    private List<Object> favourites() {
        List<Object> rows = new ArrayList<>();
        for (Person p : people(this, Contacts.STARRED + "=1")) {
            Item i = item(p);
            if (i.image == null) i.image = Uri.EMPTY; // a square all the same, in the accent colour
            rows.add(i);
        }
        return rows;
    }

    /** What to do with each number and address, in the order the contact has them, and what other apps offer for this person. */
    private List<Object> profile(Uri who) {
        List<Object> rows = new ArrayList<>();
        Uri now = Contacts.lookupContact(getContentResolver(), who); // it moves when contacts are joined
        if (now == null) return rows;
        try (Cursor c = getContentResolver().query(now, new String[] {Contacts.DISPLAY_NAME_PRIMARY, Contacts.PHOTO_URI}, null, null, null)) {
            if (c == null || !c.moveToFirst()) return rows;
            String name = c.isNull(0) ? "" : c.getString(0);
            Apps.MAIN.post(() -> name(name));
            if (!c.isNull(1)) rows.add(new Item[] {new Item("", "", null).image(Uri.parse(c.getString(1)), null)});
        }
        Set<String> seen = new HashSet<>(); // the same number from two accounts
        try (Cursor c = getContentResolver().query(Uri.withAppendedPath(now, Contacts.Data.CONTENT_DIRECTORY), new String[] {
                Data._ID, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3}, null, null, Data.IS_SUPER_PRIMARY + " DESC, " + Data._ID)) {
            while (c != null && c.moveToNext()) {
                String type = c.getString(1), value = c.isNull(2) ? "" : c.getString(2).trim(), custom = c.isNull(4) ? "" : c.getString(4);
                if (type == null) continue;
                int kind = c.getType(3) == Cursor.FIELD_TYPE_INTEGER || Phone.CONTENT_ITEM_TYPE.equals(type) || Email.CONTENT_ITEM_TYPE.equals(type) ? c.getInt(3) : 0;
                if (type.startsWith("vnd.android.cursor.item/vnd.com.") && !type.startsWith("vnd.android.cursor.item/vnd.com.google.")) {
                    // another app's own, such as a chat with this person: the app says what it does in its third column
                    Uri row = ContentUris.withAppendedId(Data.CONTENT_URI, c.getLong(0));
                    if (!custom.isEmpty() && seen.add(custom)) rows.add(new Item(custom, c.getString(3), () -> start(new Intent(Intent.ACTION_VIEW).setDataAndType(row, type))));
                    continue;
                }
                if (value.isEmpty() || !seen.add(type + value.replaceAll("[\\s()-]", ""))) continue;
                switch (type) {
                    case Phone.CONTENT_ITEM_TYPE:
                        String line = Phone.getTypeLabel(getResources(), kind, custom).toString().toLowerCase(java.util.Locale.getDefault());
                        rows.add(new Item(getString(R.string.people_call, line), value, () -> start(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", value, null)))));
                        rows.add(new Item(getString(R.string.people_text, line), value, () -> start(new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", value, null)))));
                        break;
                    case Email.CONTENT_ITEM_TYPE:
                        rows.add(new Item(getString(R.string.people_email), value, () -> start(new Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", value, null)))));
                        break;
                    case StructuredPostal.CONTENT_ITEM_TYPE:
                        rows.add(new Item(getString(R.string.people_map), value.replace('\n', ' '), () -> start(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(value))))));
                        break;
                    case Website.CONTENT_ITEM_TYPE:
                        Uri site = Uri.parse(value.matches("(?i)https?://.*") ? value : "http://" + value);
                        rows.add(new Item(getString(R.string.people_site), value, () -> start(new Intent(Intent.ACTION_VIEW, site))));
                        break;
                    default: // names, notes and the like
                }
            }
        }
        rows.add(new Item(getString(R.string.people_edit), "", () -> start(new Intent(Intent.ACTION_VIEW, now))));
        return rows;
    }

    // ---- faces for the tile on Start

    private static final int MOST = 18;
    /** Changed on the main thread only. */
    static List<Bitmap> faces = new ArrayList<>();
    private static List<Uri> shown = new ArrayList<>();

    static boolean is(Apps.App a) { return PeopleHub.class.getName().equals(a.component.getClassName()); }

    /** Calls back only if they are not the ones already shown. */
    static void load(Context c, Runnable changed) {
        boolean allowed = allowed(c, NEEDS);
        if (!allowed && faces.isEmpty()) return;
        READ.execute(() -> {
            List<Uri> uris = new ArrayList<>();
            List<Bitmap> found = new ArrayList<>();
            try {
                // favourites first, and no more than are shown: this runs each time Start is come back to
                Uri few = Contacts.CONTENT_URI.buildUpon().appendQueryParameter("limit", String.valueOf(MOST)).build();
                if (allowed) for (Person p : read(c, few, Contacts.PHOTO_THUMBNAIL_URI + " IS NOT NULL", Contacts.STARRED + " DESC, " + Contacts.DISPLAY_NAME_PRIMARY)) uris.add(p.photo);
                if (uris.equals(shown)) return;
                for (Uri u : uris) {
                    Bitmap b = ItemView.read(c, u, 0);
                    if (b != null) found.add(b);
                }
            } catch (RuntimeException e) {
                return; // the contacts cannot be asked for now: what is shown stays
            }
            Apps.MAIN.post(() -> {
                shown = uris;
                faces = found;
                changed.run();
            });
        });
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.Manifest;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What is playing, the music and the videos on the phone. With an album or an artist, only their songs. */
public final class MusicHub extends Hub {
    private static final String ALBUM = "album", ARTIST = "artist", NAME = "name";
    private static final String[] AUDIO = {Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE};
    private static final String[] VIDEO = Build.VERSION.SDK_INT >= 34
        ? new String[] {Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}
        : new String[] {Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_EXTERNAL_STORAGE};
    private Playing playing;

    @Override void make() {
        Intent i = getIntent();
        if (i.hasExtra(ALBUM) || i.hasExtra(ARTIST)) {
            boolean album = i.hasExtra(ALBUM);
            String id = String.valueOf(i.getLongExtra(album ? ALBUM : ARTIST, 0));
            name(i.getStringExtra(NAME));
            add(R.string.music_songs, R.string.music_none, 0, AUDIO, () -> {
                List<Player.Song> songs = songs((album ? MediaStore.Audio.Media.ALBUM_ID : MediaStore.Audio.Media.ARTIST_ID) + "=?", id);
                List<Object> rows = new ArrayList<>();
                for (Player.Song s : songs) rows.add(item(songs, s, album ? s.artist : s.album));
                return rows;
            }).addView(playing = new Playing(false), 1);
            return;
        }
        name(getString(R.string.music_title));
        Section now = add(R.string.music_playing, R.string.music_none, 0, AUDIO, () -> {
            List<Player.Song> all = everything();
            List<Object> rows = new ArrayList<>();
            if (!all.isEmpty()) rows.add(new Item(getString(R.string.music_shuffle), "", () -> {
                List<Player.Song> mixed = new ArrayList<>(all);
                Collections.shuffle(mixed);
                hear(mixed, 0);
            }));
            return rows;
        });
        now.addView(playing = new Playing(true), 1);
        add(R.string.photos_albums, R.string.music_none, 150, AUDIO, this::albums);
        add(R.string.music_artists, R.string.music_none, 0, AUDIO, this::artists);
        add(R.string.music_songs, R.string.music_none, 0, AUDIO, () -> {
            List<Player.Song> all = new ArrayList<>(everything());
            sort(all, s -> s.title);
            return lettered(all, s -> s.title, s -> item(all, s, s.artist));
        });
        add(R.string.music_videos, R.string.music_videos_none, 150, VIDEO, this::videos);
        apps(new String[] {Intent.CATEGORY_APP_MUSIC}, ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO);
    }

    private Item item(List<Player.Song> in, Player.Song s, String sub) { return new Item(s.title, sub, () -> hear(in, in.indexOf(s))); }

    private void hear(List<Player.Song> songs, int from) {
        Player.play(this, songs, from);
        pager.go(0, true); // where what is playing is shown
    }

    private List<Player.Song> everything() { return once("songs", () -> songs(null)); }

    /** Album by album, each in the order of its songs. */
    private List<Player.Song> songs(String which, String... of) {
        List<Player.Song> all = new ArrayList<>();
        String unknown = getString(R.string.music_unknown);
        try (Cursor c = getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, new String[] {
                MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.ARTIST_ID},
                MediaStore.Audio.Media.IS_MUSIC + "!=0" + (which == null ? "" : " AND " + which), of,
                MediaStore.Audio.Media.ALBUM + "," + MediaStore.Audio.Media.ALBUM_ID + "," + MediaStore.Audio.Media.TRACK + "," + MediaStore.Audio.Media.TITLE)) {
            while (c != null && c.moveToNext()) {
                Player.Song s = new Player.Song();
                s.uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, c.getLong(0));
                s.title = known(c.getString(1), unknown);
                s.artist = known(c.getString(2), unknown);
                s.album = known(c.getString(3), unknown);
                s.albumId = c.getLong(4);
                s.artistId = c.getLong(5);
                all.add(s);
            }
        }
        return all;
    }

    private static String known(String s, String unknown) { return s == null || s.trim().isEmpty() || s.equals(MediaStore.UNKNOWN_STRING) ? unknown : s.trim(); }

    private List<Object> albums() {
        Map<Long, Player.Song> first = new LinkedHashMap<>();
        for (Player.Song s : everything()) first.putIfAbsent(s.albumId, s);
        List<Object> rows = new ArrayList<>();
        for (Player.Song s : first.values()) {
            rows.add(new Item(s.album, s.artist, () -> start(new Intent(this, MusicHub.class).putExtra(ALBUM, s.albumId).putExtra(NAME, s.album))).image(s.art(), null));
        }
        return rows;
    }

    private List<Object> artists() {
        Map<Long, Player.Song> first = new LinkedHashMap<>();
        for (Player.Song s : everything()) first.putIfAbsent(s.artistId, s);
        List<Player.Song> all = new ArrayList<>(first.values());
        sort(all, s -> s.artist);
        return lettered(all, s -> s.artist, s ->
            new Item(s.artist, "", () -> start(new Intent(this, MusicHub.class).putExtra(ARTIST, s.artistId).putExtra(NAME, s.artist))));
    }

    /** Newest first. */
    private List<Object> videos() {
        List<Object> rows = new ArrayList<>();
        try (Cursor c = getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, new String[] {
                MediaStore.Video.Media._ID, MediaStore.Video.Media.MIME_TYPE, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.DISPLAY_NAME},
                null, null, MediaStore.Video.Media.DATE_ADDED + " DESC")) {
            while (c != null && c.moveToNext()) {
                Uri uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(0));
                String type = c.isNull(1) ? "video/*" : c.getString(1);
                Item i = new Item(c.getLong(2) > 0 ? DateUtils.formatElapsedTime(c.getLong(2) / 1000) : "", "", () -> view(uri, type)).image(uri, null);
                String name = c.isNull(3) ? i.label : c.getString(3) + ", " + i.label;
                i.spoken = () -> name;
                i.video = true;
                rows.add(i);
            }
        }
        return rows;
    }

    @Override protected void onResume() {
        super.onResume();
        if (playing != null) playing.follow(true);
    }

    @Override protected void onPause() {
        super.onPause();
        if (playing != null) playing.follow(false);
    }

    /**
     * The song that is playing with its picture and buttons. Android tells what other apps play only to those who may
     * read the notifications; without that it is our own player.
     */
    private final class Playing extends LinearLayout {
        private final View art;
        private final TextView title, artist;
        private final RoundButton back, play, next;
        private final SeekBar bar;
        private MediaController now;
        private Bitmap picture;
        private boolean following, sliding;

        private final MediaController.Callback heard = new MediaController.Callback() {
            @Override public void onPlaybackStateChanged(PlaybackState s) { look(); }
            @Override public void onMetadataChanged(MediaMetadata m) { look(); }
            @Override public void onSessionDestroyed() { find(); }
        };
        private final MediaSessionManager.OnActiveSessionsChangedListener others = all -> find();

        /** large: with the picture. */
        Playing(boolean large) {
            super(MusicHub.this);
            float p = Look.p;
            setOrientation(VERTICAL);
            setPadding(Math.round(SIDE * p), 0, Math.round(SIDE * p), Math.round(12 * p));
            // no larger than leaves room for the buttons on a short screen
            int side = Math.max(0, Math.round(Math.min(200 * p, getResources().getDisplayMetrics().heightPixels - 400 * p)));
            art = new View(MusicHub.this) {
                @Override protected void onDraw(Canvas c) {
                    if (picture != null) {
                        ItemView.fill(c, picture, 0, 0, getWidth(), getHeight());
                        return;
                    }
                    Paint q = new Paint();
                    q.setColor(Look.accent);
                    c.drawPaint(q);
                }
            };
            if (large) addView(art, new LayoutParams(side, side));
            title = words("", 22, Look.semilight);
            artist = words("", 15, Look.regular);
            artist.setAlpha(0.65f);
            for (TextView t : new TextView[] {title, artist}) {
                t.setSingleLine();
                t.setEllipsize(TextUtils.TruncateAt.END);
                addView(t);
            }
            title.setPadding(0, Math.round(8 * p), 0, 0);
            bar = new SeekBar(MusicHub.this) {
                @Override public boolean onTouchEvent(MotionEvent e) {
                    getParent().requestDisallowInterceptTouchEvent(true); // the sections stay where they are
                    return super.onTouchEvent(e);
                }
            };
            bar.setContentDescription(getString(R.string.music_position));
            bar.setProgressTintList(ColorStateList.valueOf(Look.accent));
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(Look.fore));
            bar.setThumbTintList(ColorStateList.valueOf(Look.accent));
            bar.setFocusable(false); // left and right go from section to section
            bar.setPadding(Math.round(8 * p), 0, Math.round(8 * p), 0);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar b, int v, boolean user) { }
                @Override public void onStartTrackingTouch(SeekBar b) { sliding = true; }
                @Override public void onStopTrackingTouch(SeekBar b) {
                    sliding = false;
                    if (now != null) now.getTransportControls().seekTo(b.getProgress());
                }
            });
            addView(bar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(36 * p)));
            LinearLayout keys = new LinearLayout(MusicHub.this);
            keys.setGravity(Gravity.CENTER_VERTICAL);
            back = key(keys, RoundButton.BACK, R.string.music_back, () -> now.getTransportControls().skipToPrevious());
            play = key(keys, RoundButton.PLAY, R.string.music_play, () -> {
                if (Player.sounding(now.getPlaybackState())) now.getTransportControls().pause();
                else now.getTransportControls().play();
            });
            next = key(keys, RoundButton.NEXT, R.string.music_next, () -> now.getTransportControls().skipToNext());
            addView(keys);
            setVisibility(GONE);
        }

        private RoundButton key(LinearLayout in, int kind, int text, Runnable then) {
            RoundButton b = new RoundButton(MusicHub.this, kind, text);
            b.setOnClickListener(v -> { if (now != null) then.run(); });
            int side = Math.round(56 * Look.p);
            LayoutParams at = new LayoutParams(side, side);
            at.rightMargin = Math.round(8 * Look.p);
            in.addView(b, at);
            return b;
        }

        void follow(boolean on) {
            following = on;
            MediaSessionManager all = getSystemService(MediaSessionManager.class);
            all.removeOnActiveSessionsChangedListener(others);
            if (on && Notes.allowed(MusicHub.this)) {
                try {
                    all.addOnActiveSessionsChangedListener(others, new ComponentName(MusicHub.this, Notes.class));
                } catch (SecurityException e) { /* just turned off */ }
            }
            Player.changed = on ? this::find : () -> { };
            find();
        }

        private void find() {
            MediaController found = null;
            if (following) {
                if (Notes.allowed(MusicHub.this)) {
                    try {
                        List<MediaController> all = getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(MusicHub.this, Notes.class));
                        for (MediaController m : all) if (found == null && m.getMetadata() != null) found = m;
                        for (MediaController m : all) if (m.getMetadata() != null && Player.sounding(m.getPlaybackState())) {
                            found = m;
                            break;
                        }
                    } catch (SecurityException e) { /* just turned off */ }
                }
                if (found == null && Player.token != null) found = new MediaController(MusicHub.this, Player.token);
            }
            if (now != null) now.unregisterCallback(heard);
            now = found;
            if (now != null) now.registerCallback(heard, Apps.MAIN);
            if (following) look();
        }

        private void look() {
            MediaMetadata m = now == null ? null : now.getMetadata();
            boolean had = hasFocus();
            setVisibility(m == null ? GONE : VISIBLE);
            if (m == null) {
                picture = null;
                if (had) pager.settled.run();
                return;
            }
            title.setText(m.getString(MediaMetadata.METADATA_KEY_TITLE));
            artist.setText(m.getString(MediaMetadata.METADATA_KEY_ARTIST));
            picture = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (picture == null) picture = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
            art.invalidate();
            PlaybackState s = now.getPlaybackState();
            long can = s == null ? 0 : s.getActions(), length = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
            play.on = Player.sounding(s);
            play.setContentDescription(getString(play.on ? R.string.music_pause : R.string.music_play));
            play.invalidate();
            back.setAlpha((can & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0 ? 1 : 0.4f);
            next.setAlpha((can & PlaybackState.ACTION_SKIP_TO_NEXT) != 0 ? 1 : 0.4f);
            bar.setVisibility(length > 0 && (can & PlaybackState.ACTION_SEEK_TO) != 0 ? VISIBLE : GONE);
            bar.setMax((int) length);
            removeCallbacks(tick);
            tick.run();
        }

        private void place() {
            PlaybackState s = now == null ? null : now.getPlaybackState();
            if (s != null && !sliding) bar.setProgress((int) Player.at(s));
        }

        private final Runnable tick = new Runnable() {
            @Override public void run() {
                place();
                if (now != null && Player.sounding(now.getPlaybackState())) postDelayed(this, 500); // it stands still while paused
            }
        };

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(tick);
            super.onDetachedFromWindow();
        }
    }
}

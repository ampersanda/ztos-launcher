// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.MediaStore;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Plays the songs chosen in the music hub, also while other apps are used. */
public final class Player extends Service {
    static final class Song {
        Uri uri;
        String title, artist, album;
        long albumId, artistId;

        Uri art() { return ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, albumId); }
    }

    private static final String CHANNEL = "music";
    private static final int NOTE = 7;
    /** Paused this long it goes, and its notification with it. */
    private static final long REST_MS = 10 * 60 * 1000;
    private static final AudioAttributes MUSIC = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();

    /** All of these on the main thread only. */
    static MediaSession.Token token;
    /** Called when another song is begun, and when the player is gone. */
    static Runnable changed = () -> { };
    /** What the music hub's tile shows. Null: nothing plays. */
    static Notes.Live live;
    private static List<Song> queue = new ArrayList<>();
    private static int at;

    private MediaSession session;
    private MediaPlayer player;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private Bitmap art;
    /** ready: the song can be started. wanted: it should be sounding. resume: it was when something else took the sound. */
    private boolean ready, wanted, resume;
    /** Songs in a row that could not be played. */
    private int failed;
    private final Runnable rest = this::stopSelf;

    static void play(Context c, List<Song> songs, int from) {
        queue = new ArrayList<>(songs);
        at = Math.max(0, from);
        c.startForegroundService(new Intent(c, Player.class));
    }

    static boolean sounding(PlaybackState s) { return s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING); }

    /** Where in the song it is now, in milliseconds. */
    static long at(PlaybackState s) {
        long since = s.getState() == PlaybackState.STATE_PLAYING ? SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime() : 0;
        return Math.max(0, s.getPosition() + (long) (since * s.getPlaybackSpeed()));
    }

    /** Headphones were pulled out: it does not go on aloud. */
    private final BroadcastReceiver unplugged = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pause(); }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        audio = getSystemService(AudioManager.class);
        NotificationChannel quiet = new NotificationChannel(CHANNEL, getString(R.string.music_name), NotificationManager.IMPORTANCE_LOW);
        quiet.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(quiet);
        session = new MediaSession(this, "ztOS");
        session.setSessionActivity(PendingIntent.getActivity(this, 0, new Intent(this, MusicHub.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE));
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pause(); }
            @Override public void onStop() { stopSelf(); }
            @Override public void onSkipToNext() { skip(1); }
            @Override public void onSkipToPrevious() {
                // back to the song's beginning first, as players do
                if (ready && player.getCurrentPosition() > 3000) onSeekTo(0);
                else skip(-1);
            }
            @Override public void onSeekTo(long ms) {
                if (!ready) return;
                player.seekTo((int) ms);
                tell();
            }
        }, Apps.MAIN);
        player = new MediaPlayer();
        player.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        player.setOnPreparedListener(m -> {
            ready = true;
            failed = 0;
            describe();
            if (wanted) m.start();
            tell();
        });
        player.setOnCompletionListener(m -> {
            if (ready) skip(1);
        });
        player.setOnErrorListener((m, what, extra) -> {
            fail();
            return true; // and it is not complete
        });
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(MUSIC).setOnAudioFocusChangeListener(change -> {
            if (change == AudioManager.AUDIOFOCUS_GAIN) {
                if (resume) resume();
            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                boolean was = wanted;
                pause();
                resume = was;
            } else if (change == AudioManager.AUDIOFOCUS_LOSS) {
                pause();
            } // for a short sound Android turns it down itself
        }, Apps.MAIN).build();
        registerReceiver(unplugged, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)); // only the system sends it
        session.setActive(true);
        token = session.getSessionToken();
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (queue.isEmpty()) { // nothing to play after all, but Android wants to see the notification first
            startForeground(NOTE, note());
            stopSelf();
            return START_NOT_STICKY;
        }
        wanted = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        resume = false;
        failed = 0;
        open();
        return START_NOT_STICKY;
    }

    private Song song() { return queue.get(Math.min(at, queue.size() - 1)); }

    private void open() {
        ready = false;
        art = null;
        Song s = song();
        describe();
        tell();
        changed.run();
        int side = Math.round(200 * getResources().getDisplayMetrics().density);
        Hub.READ.execute(() -> {
            Bitmap b = ItemView.read(getApplicationContext(), s.art(), side);
            Apps.MAIN.post(() -> {
                if (b == null || token == null || queue.isEmpty() || song() != s) return;
                art = b;
                describe();
                tell();
            });
        });
        try {
            player.reset();
            player.setAudioAttributes(MUSIC);
            player.setDataSource(this, s.uri);
            player.prepareAsync();
        } catch (IOException | RuntimeException e) { // deleted, or not to be read
            fail();
        }
    }

    /** On to the next one, unless none of them can be played. */
    private void fail() {
        ready = false;
        if (++failed >= queue.size()) stopSelf();
        else Apps.MAIN.post(() -> {
            if (token != null) skip(1);
        });
    }

    /** After the last song it stops at the first. */
    private void skip(int by) {
        int to = at + by;
        if (to >= queue.size()) {
            wanted = false;
            audio.abandonAudioFocusRequest(focus);
        }
        at = Math.floorMod(to, queue.size());
        open();
    }

    private void resume() {
        resume = false;
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        wanted = true;
        if (ready) player.start();
        tell();
    }

    private void pause() {
        wanted = resume = false;
        if (ready && player.isPlaying()) player.pause();
        tell();
    }

    /** What is playing, for Android's own controls, the lock screen and the hub. */
    private void describe() {
        Song s = song();
        MediaMetadata.Builder m = new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, s.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, s.artist).putString(MediaMetadata.METADATA_KEY_ALBUM, s.album);
        if (ready) m.putLong(MediaMetadata.METADATA_KEY_DURATION, player.getDuration());
        if (art != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
        session.setMetadata(m.build());
    }

    private void tell() {
        int state = !wanted ? PlaybackState.STATE_PAUSED : ready ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_BUFFERING;
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO)
            .setState(state, ready ? player.getCurrentPosition() : 0, wanted ? 1 : 0).build());
        // in front also while paused, so that it can go on from the lock screen; it does not stay for ever
        startForeground(NOTE, note());
        Apps.MAIN.removeCallbacks(rest);
        if (!wanted) Apps.MAIN.postDelayed(rest, REST_MS);
        Notes.Live now = null;
        if (wanted) {
            now = new Notes.Live();
            now.title = song().title;
            now.text = song().artist;
        }
        live = now;
        Notes.changed.run();
    }

    /** Before Android 13 its buttons are these; from then on they come from the session. */
    private Notification note() {
        Notification.Builder n = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_music)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setShowWhen(false)
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2))
            .setContentIntent(session.getController().getSessionActivity());
        if (!queue.isEmpty()) n.setContentTitle(song().title).setContentText(song().artist).setLargeIcon(art);
        act(n, android.R.drawable.ic_media_previous, R.string.music_back, "back");
        act(n, wanted ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, wanted ? R.string.music_pause : R.string.music_play, wanted ? "pause" : "play");
        act(n, android.R.drawable.ic_media_next, R.string.music_next, "next");
        return n.build();
    }

    private void act(Notification.Builder n, int icon, int text, String what) {
        PendingIntent then = PendingIntent.getBroadcast(this, 0, new Intent(this, Press.class).setAction(what), PendingIntent.FLAG_IMMUTABLE);
        n.addAction(new Notification.Action.Builder(Icon.createWithResource(this, icon), getString(text), then).build());
    }

    /** A button of the notification. */
    public static final class Press extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (token == null || i.getAction() == null) return;
            android.media.session.MediaController.TransportControls to = new android.media.session.MediaController(c, token).getTransportControls();
            switch (i.getAction()) {
                case "back": to.skipToPrevious(); break;
                case "next": to.skipToNext(); break;
                case "play": to.play(); break;
                default: to.pause();
            }
        }
    }

    /** The hub was swiped away: paused music has nothing left to wait for. */
    @Override public void onTaskRemoved(Intent i) { if (!wanted) stopSelf(); }

    @Override public void onDestroy() {
        Apps.MAIN.removeCallbacks(rest);
        unregisterReceiver(unplugged);
        audio.abandonAudioFocusRequest(focus);
        player.release();
        session.release();
        token = null;
        live = null;
        ready = false;
        Notes.changed.run();
        changed.run();
        super.onDestroy();
    }
}

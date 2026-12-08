package pl.nbaclutch.belka;

import android.content.ComponentName;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;

import java.util.List;

/** Śledzi sesję mediów League Pass (startuje sama z systemem, gdy ma dostęp do powiadomień). */
public class BelkaService extends NotificationListenerService
        implements MediaSessionManager.OnActiveSessionsChangedListener {

    static final String NBA = "com.nbaimd.gametime.nba2011";
    static volatile boolean connected;
    private static volatile MediaController live;

    /** Pozycja w nagraniu (ms) wyliczona ze stanu odtwarzacza; −1 gdy brak. */
    static long positionMs() {
        MediaController c = live;
        if (c == null) return -1;
        PlaybackState s = c.getPlaybackState();
        if (s == null || s.getPosition() < 0) return -1;
        long p = s.getPosition();
        if (s.getState() == PlaybackState.STATE_PLAYING) {
            long dt = android.os.SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime();
            if (dt > 0) p += (long) (dt * (s.getPlaybackSpeed() == 0 ? 1f : s.getPlaybackSpeed()));
        }
        return p;
    }

    /** Przewinięcie nagrania przez sesję odtwarzacza (bez pilota). */
    static volatile BelkaService inst;

    /** Skok do pozycji (ms) w nagraniu. */
    static boolean seekTo(long posMs) {
        MediaController c = live;
        if (c == null) return false;
        c.getTransportControls().seekTo(Math.max(0, posMs));
        return true;
    }

    static String seekBy(long deltaMs) {
        MediaController c = live;
        if (c == null && inst != null && inst.msm != null) {
            try {
                for (MediaController m : inst.msm.getActiveSessions(inst.me()))
                    if (NBA.equals(m.getPackageName())) { c = m; break; }
            } catch (Throwable ignored) { }
        }
        if (c == null) return "brak odtwarzacza NBA";
        PlaybackState s = c.getPlaybackState();
        long actions = s == null ? 0 : s.getActions();
        long p = positionMs();
        if (p < 0) return "brak pozycji";
        c.getTransportControls().seekTo(Math.max(0, p + deltaMs));
        return "seekTo " + (p + deltaMs) / 1000 + " s, SEEK_TO " + ((actions & PlaybackState.ACTION_SEEK_TO) != 0 ? "TAK" : "NIE");
    }

    static boolean isPlaying() {
        MediaController c = live;
        PlaybackState s = c == null ? null : c.getPlaybackState();
        return s != null && s.getState() == PlaybackState.STATE_PLAYING;
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private MediaSessionManager msm;
    private MediaController current;
    private MediaSession.Token currentToken;

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { push(); }
        @Override public void onPlaybackStateChanged(PlaybackState s) { push(); }
        @Override public void onSessionDestroyed() { drop(); }
    };

    private ComponentName me() { return new ComponentName(this, BelkaService.class); }

    @Override public void onListenerConnected() {
        connected = true;
        inst = this;
        Live.get(this).start();
        handler.postDelayed(() -> A11yFix.ensure(this), 5000);
        try {
            msm = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            msm.addOnActiveSessionsChangedListener(this, me(), handler);
            onActiveSessionsChanged(msm.getActiveSessions(me()));
        } catch (Throwable ignored) { }
    }

    @Override public void onListenerDisconnected() {
        connected = false;
        try { if (msm != null) msm.removeOnActiveSessionsChangedListener(this); } catch (Throwable ignored) { }
        drop();
        try { requestRebind(me()); } catch (Throwable ignored) { }
    }

    @Override public void onActiveSessionsChanged(List<MediaController> list) {
        MediaController nba = null;
        if (list != null) for (MediaController c : list) if (NBA.equals(c.getPackageName())) { nba = c; break; }
        if (nba == null) { drop(); return; }
        if (currentToken != null && currentToken.equals(nba.getSessionToken())) return;
        drop();
        current = nba;
        live = nba;
        currentToken = nba.getSessionToken();
        current.registerCallback(cb, handler);
        push();
    }

    private void push() {
        MediaController c = current;
        if (c == null) return;
        String title = null, subtitle = null, feed = null;
        MediaMetadata md = c.getMetadata();
        if (md != null) {
            MediaDescription d = md.getDescription();
            if (d != null) {
                if (d.getTitle() != null) title = d.getTitle().toString();
                if (d.getSubtitle() != null) subtitle = d.getSubtitle().toString();
                if (d.getDescription() != null) feed = d.getDescription().toString().trim();
            }
            if (title == null) title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
        }
        PlaybackState ps = c.getPlaybackState();
        Belka.get(this).onSession(title, subtitle, feed, ps == null ? PlaybackState.STATE_NONE : ps.getState());
    }

    private void drop() {
        if (current != null) {
            try { current.unregisterCallback(cb); } catch (Throwable ignored) { }
            current = null;
            live = null;
            currentToken = null;
            Belka.get(this).onSessionEnded();
        }
    }
}

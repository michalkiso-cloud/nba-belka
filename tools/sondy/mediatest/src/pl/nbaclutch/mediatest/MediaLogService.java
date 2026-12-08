package pl.nbaclutch.mediatest;

import android.content.ComponentName;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Działa w tle, gdy ma dostęp do powiadomień. Śledzi sesje mediów wszystkich aplikacji,
 * powiadomienia i aplikację na pierwszym planie – wszystko zapisuje do EventLog.
 */
public class MediaLogService extends NotificationListenerService
        implements MediaSessionManager.OnActiveSessionsChangedListener {

    static volatile MediaLogService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<MediaSession.Token, MediaController> controllers = new HashMap<>();
    private final Map<MediaSession.Token, MediaController.Callback> callbacks = new HashMap<>();
    private final Map<String, String> lastContent = new HashMap<>();
    private MediaSessionManager msm;
    private String lastFg = null;

    private final Runnable fgPoll = new Runnable() {
        @Override public void run() {
            try {
                String fg = Foreground.current(MediaLogService.this);
                if (fg != null && !fg.equals(lastFg)) {
                    lastFg = fg;
                    EventLog.add(MediaLogService.this, "PIERWSZY PLAN", fg);
                }
            } catch (Throwable ignored) { }
            handler.postDelayed(this, 3000);
        }
    };

    private ComponentName me() { return new ComponentName(this, MediaLogService.class); }

    @Override public void onListenerConnected() {
        instance = this;
        EventLog.add(this, "SYSTEM", "Usługa podłączona (dostęp do powiadomień działa)");
        try {
            msm = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            msm.addOnActiveSessionsChangedListener(this, me(), handler);
            onActiveSessionsChanged(msm.getActiveSessions(me()));
        } catch (Throwable t) {
            EventLog.add(this, "BŁĄD", "MediaSessionManager: " + t);
        }
        handler.removeCallbacks(fgPoll);
        handler.post(fgPoll);
    }

    @Override public void onListenerDisconnected() {
        EventLog.add(this, "SYSTEM", "Usługa odłączona");
        handler.removeCallbacks(fgPoll);
        try { if (msm != null) msm.removeOnActiveSessionsChangedListener(this); } catch (Throwable ignored) { }
        for (Map.Entry<MediaSession.Token, MediaController> e : controllers.entrySet()) {
            try { e.getValue().unregisterCallback(callbacks.get(e.getKey())); } catch (Throwable ignored) { }
        }
        controllers.clear();
        callbacks.clear();
        instance = null;
        try { requestRebind(me()); } catch (Throwable ignored) { }
    }

    List<MediaController> activeSessions() {
        try { return msm.getActiveSessions(me()); } catch (Throwable t) { return new ArrayList<>(); }
    }

    /** Ręczna migawka – wywoływana z ekranu aplikacji. */
    void snapshot() {
        List<MediaController> list = activeSessions();
        StringBuilder sb = new StringBuilder("Aktywnych sesji: " + list.size() + "\n");
        for (MediaController c : list) sb.append("\n").append(Describe.controller(c, true));
        EventLog.add(this, "MIGAWKA", sb.toString());
    }

    @Override public void onActiveSessionsChanged(List<MediaController> list) {
        if (list == null) list = new ArrayList<>();
        StringBuilder names = new StringBuilder();
        Set<MediaSession.Token> now = new HashSet<>();
        for (MediaController c : list) {
            names.append(c.getPackageName()).append('\n');
            MediaSession.Token tok = c.getSessionToken();
            now.add(tok);
            if (!controllers.containsKey(tok)) {
                MediaController.Callback cb = makeCallback(c);
                c.registerCallback(cb, handler);
                controllers.put(tok, c);
                callbacks.put(tok, cb);
                logController(c, "NOWA SESJA", true);
            }
        }
        for (MediaSession.Token tok : new ArrayList<>(controllers.keySet())) {
            if (!now.contains(tok)) {
                MediaController c = controllers.remove(tok);
                MediaController.Callback cb = callbacks.remove(tok);
                try { c.unregisterCallback(cb); } catch (Throwable ignored) { }
            }
        }
        logOnce("sessions", "LISTA SESJI", list.isEmpty() ? "(brak aktywnych sesji)" : names.toString());
    }

    private MediaController.Callback makeCallback(final MediaController c) {
        return new MediaController.Callback() {
            @Override public void onMetadataChanged(MediaMetadata m) { logController(c, "METADANE", false); }
            @Override public void onPlaybackStateChanged(PlaybackState s) {
                if (s != null) logOnce("state:" + c.getPackageName(), "STAN ODTWARZANIA",
                        c.getPackageName() + ": " + Describe.stateName(s.getState()));
            }
            @Override public void onQueueTitleChanged(CharSequence t) { logController(c, "TYTUŁ KOLEJKI", false); }
            @Override public void onQueueChanged(List<MediaSession.QueueItem> q) { logController(c, "KOLEJKA", false); }
            @Override public void onExtrasChanged(Bundle e) { logController(c, "EXTRAS SESJI", false); }
            @Override public void onSessionDestroyed() {
                EventLog.add(MediaLogService.this, "KONIEC SESJI", c.getPackageName());
            }
        };
    }

    private void logController(MediaController c, String why, boolean force) {
        String body = Describe.controller(c, false); // bez pozycji, żeby nie dublować wpisów
        String key = "ctl:" + c.getPackageName() + ":" + System.identityHashCode(c.getSessionToken());
        if (!force && body.equals(lastContent.get(key))) return;
        lastContent.put(key, body);
        EventLog.add(this, why, body);
    }

    private void logOnce(String key, String type, String body) {
        if (body.equals(lastContent.get(key))) return;
        lastContent.put(key, body);
        EventLog.add(this, type, body);
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (getPackageName().equals(sbn.getPackageName())) return;
        logOnce("n:" + sbn.getKey(), "POWIADOMIENIE", Describe.notification(sbn));
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        lastContent.remove("n:" + sbn.getKey());
    }
}

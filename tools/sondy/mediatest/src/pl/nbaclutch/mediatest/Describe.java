package pl.nbaclutch.mediatest;

import android.app.Notification;
import android.app.PendingIntent;
import android.graphics.Bitmap;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.Rating;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Zamiana obiektów mediów / powiadomień na czytelny tekst – ze wszystkimi polami. */
final class Describe {
    private Describe() {}

    static String controller(MediaController c, boolean withPosition) {
        StringBuilder sb = new StringBuilder();
        sb.append("pakiet: ").append(c.getPackageName()).append('\n');
        if (Build.VERSION.SDK_INT >= 29) {
            try { sb.append("tag sesji: ").append(c.getTag()).append('\n'); } catch (Throwable ignored) { }
        }
        try {
            PendingIntent pi = c.getSessionActivity();
            if (pi != null) sb.append("sessionActivity: ").append(pi.getCreatorPackage()).append('\n');
        } catch (Throwable ignored) { }

        MediaMetadata md = c.getMetadata();
        if (md == null) {
            sb.append("METADANE: brak\n");
        } else {
            sb.append("METADANE (").append(md.size()).append(" pól):\n");
            List<String> keys = new ArrayList<>(md.keySet());
            Collections.sort(keys);
            for (String k : keys) {
                sb.append("  ").append(shortKey(k)).append(" = ").append(metaValue(md, k)).append('\n');
            }
            MediaDescription d = md.getDescription();
            if (d != null) {
                sb.append("OPIS (MediaDescription):\n");
                sb.append("  title = ").append(d.getTitle()).append('\n');
                sb.append("  subtitle = ").append(d.getSubtitle()).append('\n');
                sb.append("  description = ").append(d.getDescription()).append('\n');
                sb.append("  mediaId = ").append(d.getMediaId()).append('\n');
                if (d.getIconUri() != null) sb.append("  iconUri = ").append(d.getIconUri()).append('\n');
                if (d.getMediaUri() != null) sb.append("  mediaUri = ").append(d.getMediaUri()).append('\n');
                if (d.getExtras() != null) sb.append("  extras = ").append(bundle(d.getExtras(), "    ")).append('\n');
            }
        }

        PlaybackState ps = c.getPlaybackState();
        if (ps != null) {
            sb.append("STAN: ").append(stateName(ps.getState()));
            if (withPosition) sb.append(", pozycja ").append(ps.getPosition() / 1000).append(" s");
            sb.append(", prędkość ").append(ps.getPlaybackSpeed()).append('\n');
            if (ps.getErrorMessage() != null) sb.append("  błąd: ").append(ps.getErrorMessage()).append('\n');
            if (ps.getExtras() != null) sb.append("  extras stanu = ").append(bundle(ps.getExtras(), "    ")).append('\n');
            if (ps.getCustomActions() != null && !ps.getCustomActions().isEmpty()) {
                sb.append("  akcje własne: ");
                for (PlaybackState.CustomAction a : ps.getCustomActions()) sb.append(a.getName()).append(" | ");
                sb.append('\n');
            }
        } else {
            sb.append("STAN: brak\n");
        }

        CharSequence qt = c.getQueueTitle();
        if (qt != null) sb.append("tytuł kolejki: ").append(qt).append('\n');
        List<MediaSession.QueueItem> q = c.getQueue();
        if (q != null && !q.isEmpty()) {
            sb.append("KOLEJKA (").append(q.size()).append("):\n");
            for (int i = 0; i < Math.min(5, q.size()); i++) {
                MediaDescription d = q.get(i).getDescription();
                sb.append("  #").append(i).append(": ").append(d.getTitle()).append(" / ")
                        .append(d.getSubtitle()).append(" / ").append(d.getDescription()).append('\n');
            }
        }
        Bundle ex = c.getExtras();
        if (ex != null && !ex.isEmpty()) sb.append("extras sesji = ").append(bundle(ex, "  ")).append('\n');
        try {
            MediaController.PlaybackInfo pinfo = c.getPlaybackInfo();
            if (pinfo != null) sb.append("typ odtwarzania: ")
                    .append(pinfo.getPlaybackType() == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE ? "zdalny" : "lokalny")
                    .append('\n');
        } catch (Throwable ignored) { }
        return sb.toString();
    }

    /** Krótka linijka do nagłówka. */
    static String controllerShort(MediaController c) {
        MediaMetadata md = c.getMetadata();
        String t = "-", s = "-";
        if (md != null && md.getDescription() != null) {
            t = String.valueOf(md.getDescription().getTitle());
            s = String.valueOf(md.getDescription().getSubtitle());
        }
        PlaybackState ps = c.getPlaybackState();
        return c.getPackageName() + "  [" + (ps == null ? "?" : stateName(ps.getState())) + "]  " + t + "  |  " + s;
    }

    static String notification(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        StringBuilder sb = new StringBuilder();
        sb.append("pakiet: ").append(sbn.getPackageName()).append("  id=").append(sbn.getId());
        if (sbn.getTag() != null) sb.append("  tag=").append(sbn.getTag());
        sb.append('\n');
        if (n.category != null) sb.append("kategoria: ").append(n.category).append('\n');
        if (Build.VERSION.SDK_INT >= 26 && n.getChannelId() != null) sb.append("kanał: ").append(n.getChannelId()).append('\n');
        sb.append("ciągłe: ").append((n.flags & Notification.FLAG_ONGOING_EVENT) != 0).append('\n');
        if (n.tickerText != null) sb.append("ticker: ").append(n.tickerText).append('\n');
        if (n.extras != null) sb.append("extras: ").append(bundle(n.extras, "  ")).append('\n');
        return sb.toString();
    }

    static String bundle(Bundle b, String indent) {
        StringBuilder sb = new StringBuilder();
        try {
            List<String> keys = new ArrayList<>(b.keySet());
            Collections.sort(keys);
            for (String k : keys) {
                Object v;
                try { v = b.get(k); } catch (Throwable t) { v = "<nieczytelne: " + t.getClass().getSimpleName() + ">"; }
                sb.append('\n').append(indent).append(k).append(" = ").append(value(v));
            }
        } catch (Throwable t) {
            sb.append("<błąd: ").append(t.getClass().getSimpleName()).append('>');
        }
        return sb.length() == 0 ? "{}" : sb.toString();
    }

    private static String value(Object v) {
        if (v == null) return "null";
        if (v instanceof Bitmap) return "obraz " + ((Bitmap) v).getWidth() + "x" + ((Bitmap) v).getHeight();
        if (v instanceof Bundle) return "{" + bundle((Bundle) v, "      ") + "}";
        if (v instanceof CharSequence[]) {
            StringBuilder sb = new StringBuilder("[");
            for (CharSequence cs : (CharSequence[]) v) sb.append(cs).append(" | ");
            return cut(sb.append(']').toString());
        }
        if (v instanceof Parcelable[]) return "tablica " + ((Parcelable[]) v).length + " elem.";
        if (v instanceof MediaSession.Token) return "MediaSession.Token";
        return cut(String.valueOf(v));
    }

    private static String metaValue(MediaMetadata md, String key) {
        try {
            if (key.contains("ART") || key.contains("ICON")) {
                if (key.endsWith("_URI")) return String.valueOf(md.getString(key));
                Bitmap b = md.getBitmap(key);
                if (b != null) return "obraz " + b.getWidth() + "x" + b.getHeight();
            }
            if (key.contains("RATING")) {
                Rating r = md.getRating(key);
                if (r != null) return String.valueOf(r);
            }
            CharSequence t = md.getText(key);
            if (t != null) return cut(t.toString());
            return String.valueOf(md.getLong(key));
        } catch (Throwable t) {
            return "<" + t.getClass().getSimpleName() + ">";
        }
    }

    private static String shortKey(String k) {
        return k.startsWith("android.media.metadata.") ? k.substring("android.media.metadata.".length()) : k;
    }

    private static String cut(String s) {
        return s.length() > 400 ? s.substring(0, 400) + "…" : s;
    }

    static String stateName(int s) {
        switch (s) {
            case PlaybackState.STATE_NONE: return "NONE";
            case PlaybackState.STATE_STOPPED: return "STOPPED";
            case PlaybackState.STATE_PAUSED: return "PAUSED";
            case PlaybackState.STATE_PLAYING: return "PLAYING";
            case PlaybackState.STATE_FAST_FORWARDING: return "FFWD";
            case PlaybackState.STATE_REWINDING: return "REWIND";
            case PlaybackState.STATE_BUFFERING: return "BUFFERING";
            case PlaybackState.STATE_ERROR: return "ERROR";
            case PlaybackState.STATE_CONNECTING: return "CONNECTING";
            case PlaybackState.STATE_SKIPPING_TO_PREVIOUS: return "PREV";
            case PlaybackState.STATE_SKIPPING_TO_NEXT: return "NEXT";
            case PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM: return "QUEUE_ITEM";
            default: return "?" + s;
        }
    }
}

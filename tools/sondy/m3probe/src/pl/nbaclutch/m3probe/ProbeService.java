package pl.nbaclutch.m3probe;

import android.app.PendingIntent;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.Process;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Łączy się bezpośrednio z sesją Media3 (Bitmovin) w League Pass – tak jak robi to
 * kontroler Media3 – i zapisuje wszystko, co sesja odeśle (PlayerInfo, oś czasu, pozycje…).
 */
public class ProbeService extends NotificationListenerService {
    static final String NBA = "com.nbaimd.gametime.nba2011";
    static volatile ProbeService instance;

    private final Handler main = new Handler(Looper.getMainLooper());
    private IBinder sessionBinder;
    private Stub stub;
    private int seq = 1;
    private final Map<Integer, Integer> counts = new HashMap<>();
    private final Map<String, String> last = new HashMap<>();

    @Override public void onListenerConnected() {
        instance = this;
        EventLog.add(this, "SYSTEM", "Usługa podłączona");
        scan();
    }

    @Override public void onListenerDisconnected() { instance = null; }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (NBA.equals(sbn.getPackageName())) tryConnect(sbn, false);
    }

    void scan() {
        try {
            boolean found = false;
            for (StatusBarNotification sbn : getActiveNotifications()) {
                if (NBA.equals(sbn.getPackageName())) { tryConnect(sbn, true); found = true; }
            }
            if (!found) EventLog.add(this, "INFO", "Brak powiadomienia League Pass – włącz mecz i spróbuj ponownie");
        } catch (Throwable t) {
            EventLog.add(this, "BŁĄD", "scan: " + t);
        }
    }

    private void tryConnect(StatusBarNotification sbn, boolean force) {
        try {
            Bundle ex = sbn.getNotification().extras;
            Bundle tokenWrap = null;
            for (String k : ex.keySet()) {
                if (k.contains("media3.session")) {
                    Object o = ex.get(k);
                    if (o instanceof Bundle) tokenWrap = (Bundle) o;
                }
            }
            if (tokenWrap == null) return;
            Bundle token = tokenWrap.getBundle("1");
            if (token == null) token = tokenWrap;
            IBinder b = token.getBinder("6");
            if (b == null) { EventLog.add(this, "BŁĄD", "Brak bindera sesji w tokenie: " + Dump.bundle(token, 0)); return; }
            if (!force && b == sessionBinder) return;
            sessionBinder = b;
            String desc = b.getInterfaceDescriptor();
            int libVer = token.getInt("2");
            int ifVer = token.getInt("8");
            EventLog.add(this, "TOKEN", "deskryptor sesji: " + desc + "\nlibraryVersion=" + libVer + " interfaceVersion=" + ifVer
                    + "\ntoken: " + Dump.bundle(token, 0));
            connect(b, desc, libVer, ifVer);
        } catch (Throwable t) {
            EventLog.add(this, "BŁĄD", "tryConnect: " + t);
        }
    }

    private void connect(IBinder session, String sessionDesc, int libVer, int ifVer) throws Exception {
        String ctlDesc = sessionDesc.replace("IMediaSession", "IMediaController");
        stub = new Stub(ctlDesc);
        counts.clear();
        last.clear();

        Bundle req = new Bundle();
        req.putInt("0", libVer);                 // libraryVersion
        req.putString("1", getPackageName());    // packageName
        req.putInt("2", Process.myPid());        // pid
        req.putBundle("3", new Bundle());        // connectionHints
        req.putInt("4", Math.max(1, ifVer));     // controllerInterfaceVersion
        req.putInt("5", 20);                     // maxCommandsForMediaItems

        Parcel data = Parcel.obtain();
        try {
            data.writeInterfaceToken(sessionDesc);
            data.writeStrongBinder(stub);
            data.writeInt(seq++);
            data.writeInt(1);
            req.writeToParcel(data, 0);
            boolean ok = session.transact(IBinder.FIRST_CALL_TRANSACTION + 3014, data, null, IBinder.FLAG_ONEWAY);
            EventLog.add(this, "CONNECT", "Wysłano żądanie połączenia (" + ok + "), kontroler: " + ctlDesc);
        } finally {
            data.recycle();
        }
    }

    /** Wywołania od sesji (IMediaController). */
    private final class Stub extends Binder {
        private final String desc;

        Stub(String desc) {
            this.desc = desc;
            attachInterface(null, desc);
        }

        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (code == INTERFACE_TRANSACTION) {
                if (reply != null) reply.writeString(desc);
                return true;
            }
            code -= IBinder.FIRST_CALL_TRANSACTION; // AIDL: kod = FIRST_CALL_TRANSACTION + id metody
            final StringBuilder sb = new StringBuilder();
            String name = name(code);
            try {
                data.enforceInterface(desc);
                int s = data.readInt();
                sb.append("seq=").append(s).append('\n');
                switch (code) {
                    case 3000: case 3001: case 3002: case 3007: case 3008: case 3011: case 3014:
                        sb.append(Dump.bundle(readBundle(data), 0));
                        break;
                    case 3004: case 3009: case 3012:
                        sb.append("A: ").append(Dump.bundle(readBundle(data), 0)).append("\nB: ").append(Dump.bundle(readBundle(data), 0));
                        break;
                    case 3016:
                        for (int i = 0; i < 3; i++) sb.append(Dump.bundle(readBundle(data), 0)).append('\n');
                        break;
                    case 3006:
                        sb.append(Dump.bundle(readBundle(data), 0)).append("\ntimelineExcluded=").append(data.readInt());
                        break;
                    case 3003: case 3015: {
                        ArrayList<Bundle> list = data.createTypedArrayList(Bundle.CREATOR);
                        sb.append("lista ").append(list == null ? 0 : list.size()).append('\n');
                        if (list != null) for (Bundle b : list) sb.append(Dump.bundle(b, 1)).append('\n');
                        break;
                    }
                    case 3017:
                        sb.append("video ").append(data.readInt()).append("x").append(data.readInt());
                        break;
                    case 3013:
                        if (data.readInt() != 0) {
                            PendingIntent pi = PendingIntent.CREATOR.createFromParcel(data);
                            sb.append("PendingIntent od ").append(pi.getCreatorPackage());
                        }
                        break;
                    default:
                        sb.append("(nieobsługiwany kod, ").append(data.dataAvail()).append(" bajtów)");
                }
            } catch (Throwable t) {
                sb.append("\n<błąd odczytu: ").append(t).append('>');
            }
            final String text = sb.toString();
            int n = counts.containsKey(code) ? counts.get(code) + 1 : 1;
            counts.put(code, n);
            // pozycje przychodzą często – zapisuj pierwsze 5, potem co 20.
            if (code == 3007 && n > 5 && n % 20 != 0) return true;
            String body = text.replaceFirst("seq=\\d+\\n", "");
            if (body.equals(last.get(name))) return true;
            last.put(name, body);
            EventLog.add(ProbeService.this, name + " (" + code + ", #" + n + ")", text);
            if (code == 3000) {
                // po połączeniu – poproś o pełne info (flushCommandQueue nie jest potrzebny)
                main.post(() -> EventLog.add(ProbeService.this, "INFO", "Połączono z sesją Media3 League Pass"));
            }
            return true;
        }
    }

    private static Bundle readBundle(Parcel p) {
        if (p.readInt() == 0) return null;
        return Bundle.CREATOR.createFromParcel(p);
    }

    private static String name(int code) {
        switch (code) {
            case 3000: return "onConnected";
            case 3001: return "onSessionResult";
            case 3003: return "onSetCustomLayout";
            case 3004: return "onCustomCommand";
            case 3005: return "onDisconnected";
            case 3006: return "onPlayerInfoChanged";
            case 3007: return "onPeriodicSessionPositionInfoChanged";
            case 3008: return "onAvailableCommandsChangedFromPlayer";
            case 3009: return "onAvailableCommandsChangedFromSession";
            case 3010: return "onRenderedFirstFrame";
            case 3011: return "onExtrasChanged";
            case 3012: return "onPlayerInfoChangedWithExclusions";
            case 3013: return "onSessionActivityChanged";
            case 3014: return "onError";
            case 3015: return "onSetMediaButtonPreferences";
            case 3016: return "onCustomCommandProgressUpdate";
            case 3017: return "onVideoSizeChanged";
            default: return "kod " + code;
        }
    }

    /** Wypisanie Bundle z rozwinięciem list z BundleListRetriever (np. oś czasu). */
    static final class Dump {
        static String bundle(Bundle b, int depth) {
            if (b == null) return "null";
            StringBuilder sb = new StringBuilder("{");
            List<String> keys;
            try { keys = new ArrayList<>(b.keySet()); } catch (Throwable t) { return "<" + t.getClass().getSimpleName() + ">"; }
            Collections.sort(keys);
            String ind = "\n" + repeat("  ", depth + 1);
            for (String k : keys) {
                Object v;
                try { v = b.get(k); } catch (Throwable t) { v = "<" + t.getClass().getSimpleName() + ">"; }
                sb.append(ind).append(k).append(" = ").append(value(v, depth + 1));
            }
            return sb.append('\n').append(repeat("  ", depth)).append('}').toString();
        }

        static String value(Object v, int depth) {
            if (v == null) return "null";
            if (v instanceof Bundle) return depth > 8 ? "{…}" : bundle((Bundle) v, depth);
            if (v instanceof IBinder) return binder((IBinder) v, depth);
            if (v instanceof int[]) return java.util.Arrays.toString((int[]) v);
            if (v instanceof long[]) return java.util.Arrays.toString((long[]) v);
            if (v instanceof boolean[]) return java.util.Arrays.toString((boolean[]) v);
            if (v instanceof String[]) return java.util.Arrays.toString((String[]) v);
            if (v instanceof List) {
                List<?> l = (List<?>) v;
                StringBuilder sb = new StringBuilder("[lista " + l.size() + "]");
                for (int i = 0; i < Math.min(l.size(), 40); i++) sb.append("\n").append(repeat("  ", depth + 1)).append("#").append(i).append(" ").append(value(l.get(i), depth + 1));
                return sb.toString();
            }
            String s = String.valueOf(v);
            return s.length() > 600 ? s.substring(0, 600) + "…" : s;
        }

        /** BundleListRetriever: transact(FIRST_CALL, index) → [1, bundle]* + 0/2. */
        static String binder(IBinder b, int depth) {
            try {
                String d = b.getInterfaceDescriptor();
                if (d != null && !d.isEmpty()) return "<binder " + d + ">";
            } catch (Throwable t) {
                return "<binder, błąd: " + t + ">";
            }
            List<Bundle> out = new ArrayList<>();
            try {
                int index = 0;
                while (true) {
                    Parcel data = Parcel.obtain(), reply = Parcel.obtain();
                    try {
                        data.writeInt(index);
                        b.transact(IBinder.FIRST_CALL_TRANSACTION, data, reply, 0);
                        int r;
                        while ((r = reply.readInt()) == 1) { out.add(reply.readBundle(ProbeService.class.getClassLoader())); index++; }
                        if (r != 2) break;
                    } finally { data.recycle(); reply.recycle(); }
                    if (out.size() > 500) break;
                }
            } catch (Throwable t) {
                return "<binder, błąd: " + t + ">";
            }
            StringBuilder sb = new StringBuilder("[BundleList " + out.size() + "]");
            for (int i = 0; i < Math.min(out.size(), 40); i++) sb.append("\n").append(repeat("  ", depth + 1)).append("#").append(i).append(" ").append(bundle(out.get(i), depth + 1));
            return sb.toString();
        }

        static String repeat(String s, int n) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < n; i++) sb.append(s);
            return sb.toString();
        }
    }
}

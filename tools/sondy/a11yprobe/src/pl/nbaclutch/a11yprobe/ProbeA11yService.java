package pl.nbaclutch.a11yprobe;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.List;

/**
 * Testowa usługa ułatwień dostępu: co 3 s (i przy zdarzeniach) zapisuje cały tekst,
 * jaki wyświetla aplikacja NBA – także zawartość WebView (nakładka EaseLive).
 * Zapis tylko przy zmianie, do pliku log.txt.
 */
public class ProbeA11yService extends AccessibilityService {
    static final String NBA = "com.nbaimd.gametime.nba2011";
    private final Handler h = new Handler(Looper.getMainLooper());
    private String last = "";
    private long lastScan;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            scan("co 3 s");
            h.postDelayed(this, 3000);
        }
    };

    private final BroadcastReceiver cmd = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String what = i.getStringExtra("text");
            String mode = i.getStringExtra("mode");
            h.post(() -> command(mode == null ? "click" : mode, what));
        }
    };

    @Override protected void onServiceConnected() {
        EventLog.add(this, "SYSTEM", "Usługa ułatwień dostępu podłączona");
        registerReceiver(cmd, new IntentFilter("pl.nbaclutch.a11yprobe.CMD"));
        h.post(tick);
    }

    /** Polecenia testowe: click <tekst>, focusclick, dump. */
    private void command(String mode, String what) {
        StringBuilder sb = new StringBuilder("polecenie: " + mode + (what != null ? " \"" + what + "\"" : "") + "\n");
        try {
            if ("dump".equals(mode)) { last = ""; scan("polecenie dump"); return; }
            if ("tap".equals(mode)) {
                String[] xy = (what == null ? "960 540" : what).trim().split("[ ,]+");
                float x = Float.parseFloat(xy[0]), y = Float.parseFloat(xy[1]);
                Path p = new Path();
                p.moveTo(x, y);
                GestureDescription g = new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build();
                boolean ok = dispatchGesture(g, null, null);
                sb.append("dotknięcie ").append(x).append(",").append(y).append(" -> ").append(ok).append('\n');
                EventLog.add(this, "POLECENIE", sb.toString());
                h.postDelayed(() -> { last = ""; scan("po poleceniu"); }, 1500);
                return;
            }
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null || root.getPackageName() == null || !NBA.contentEquals(root.getPackageName())) continue;
                if ("focusclick".equals(mode)) {
                    AccessibilityNodeInfo f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
                    sb.append("fokus: ").append(f == null ? "brak" : f.getClassName() + " " + f.getText()).append('\n');
                    if (f != null) sb.append("ACTION_CLICK -> ").append(f.performAction(AccessibilityNodeInfo.ACTION_CLICK)).append('\n');
                    continue;
                }
                java.util.ArrayList<AccessibilityNodeInfo> found = new java.util.ArrayList<>();
                find(root, what.toLowerCase(), found, 0);
                sb.append("znaleziono: ").append(found.size()).append('\n');
                for (AccessibilityNodeInfo n : found) {
                    AccessibilityNodeInfo t = n;
                    for (int up = 0; t != null && up < 8; up++, t = t.getParent()) {
                        sb.append("  [").append(up).append("] ").append(t.getClassName())
                          .append(" klikalny=").append(t.isClickable())
                          .append(" akcje=").append(t.getActionList()).append('\n');
                        boolean hasClick = false;
                        for (AccessibilityNodeInfo.AccessibilityAction a : t.getActionList())
                            if (a.getId() == AccessibilityNodeInfo.ACTION_CLICK) hasClick = true;
                        if (hasClick || t.isClickable()) {
                            boolean ok = t.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                            sb.append("  ACTION_CLICK na poziomie ").append(up).append(" -> ").append(ok).append('\n');
                            if (ok) break;
                        }
                    }
                    break;
                }
            }
        } catch (Throwable t) {
            sb.append("<błąd: ").append(t).append(">");
        }
        EventLog.add(this, "POLECENIE", sb.toString());
        h.postDelayed(() -> { last = ""; scan("po poleceniu"); }, 1500);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getPackageName() != null && NBA.contentEquals(e.getPackageName())
                && System.currentTimeMillis() - lastScan > 1000) {
            scan("zdarzenie " + AccessibilityEvent.eventTypeToString(e.getEventType()));
        }
    }

    @Override public void onInterrupt() { }

    private void scan(String why) {
        lastScan = System.currentTimeMillis();
        StringBuilder sb = new StringBuilder();
        int[] stats = new int[3]; // węzły, z tekstem, webview
        try {
            List<AccessibilityWindowInfo> wins = getWindows();
            for (AccessibilityWindowInfo w : wins) {
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null) continue;
                if (root.getPackageName() == null || !NBA.contentEquals(root.getPackageName())) continue;
                sb.append("== okno: ").append(w.getTitle()).append(" typ=").append(w.getType()).append('\n');
                walk(root, 0, sb, stats);
            }
        } catch (Throwable t) {
            sb.append("<błąd: ").append(t).append(">\n");
        }
        if (sb.length() == 0) return; // NBA nie na ekranie
        String body = "węzłów: " + stats[0] + ", z tekstem: " + stats[1] + ", WebView: " + stats[2] + "\n" + sb;
        if (body.equals(last)) return;
        last = body;
        EventLog.add(this, "EKRAN NBA (" + why + ")", body);
    }

    private void find(AccessibilityNodeInfo n, String q, List<AccessibilityNodeInfo> out, int depth) {
        if (n == null || depth > 60) return;
        CharSequence t = n.getText(), d = n.getContentDescription();
        if ((t != null && t.toString().toLowerCase().equals(q)) || (d != null && d.toString().toLowerCase().equals(q))) out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) find(n.getChild(i), q, out, depth + 1);
    }

    private void walk(AccessibilityNodeInfo n, int depth, StringBuilder sb, int[] stats) {
        if (n == null || depth > 60) return;
        stats[0]++;
        CharSequence cls = n.getClassName();
        if (cls != null && cls.toString().contains("WebView")) stats[2]++;
        CharSequence t = n.getText(), d = n.getContentDescription();
        String id = n.getViewIdResourceName();
        boolean has = (t != null && t.length() > 0) || (d != null && d.length() > 0);
        if (has || (cls != null && cls.toString().contains("WebView"))) {
            if (has) stats[1]++;
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            sb.append(indent(depth)).append(shortCls(cls));
            if (t != null && t.length() > 0) sb.append(" text=\"").append(t).append('"');
            if (d != null && d.length() > 0) sb.append(" desc=\"").append(d).append('"');
            if (id != null) sb.append(" id=").append(id);
            sb.append(" ").append(r.toShortString());
            if (!n.isVisibleToUser()) sb.append(" [niewidoczny]");
            sb.append('\n');
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            walk(c, depth + 1, sb, stats);
        }
    }

    private static String shortCls(CharSequence c) {
        if (c == null) return "?";
        String s = c.toString();
        int i = s.lastIndexOf('.');
        return i >= 0 ? s.substring(i + 1) : s;
    }

    private static String indent(int d) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < Math.min(d, 20); i++) s.append(' ');
        return s.toString();
    }
}

package pl.nbaclutch.belka;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Usługa ułatwień dostępu: czyta panel statystyk League Pass (nakładka EaseLive)
 * i klika jego przyciski (Stats, zakładki drużyn, CLOSE).
 */
public class PanelA11y extends AccessibilityService {
    static volatile PanelA11y instance;

    @Override protected void onServiceConnected() { instance = this; }
    @Override public void onDestroy() { instance = null; super.onDestroy(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        // zmiana treści w aplikacji NBA (np. panel statystyk) – NBA Belka sprawdza panel od razu
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                && e.getPackageName() != null && BelkaService.NBA.contentEquals(e.getPackageName())) {
            Live.get(this).kick();
        }
    }
    @Override public void onInterrupt() { }

    /** Kiedy użytkownik ostatnio nacisnął klawisz pilota (naciśnięcia NBA Belki są pomijane). */
    static volatile long lastUserKeyT;

    @Override protected boolean onKeyEvent(android.view.KeyEvent e) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - Keys.lastPressT > 2500) lastUserKeyT = now; // to nie nasze „naciśnięcie”
        return false; // nie przechwytujemy – klawisz działa normalnie
    }

    private List<AccessibilityNodeInfo> roots() {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && r.getPackageName() != null && BelkaService.NBA.contentEquals(r.getPackageName())) out.add(r);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    private static void collect(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out, int depth, boolean withDesc) {
        if (n == null || depth > 60) return;
        CharSequence t = n.getText();
        if (t != null && t.length() > 0) out.add(n);
        else if (withDesc) {
            CharSequence d = n.getContentDescription();
            if (d != null && d.length() > 0) out.add(n);
        }
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), out, depth + 1, withDesc);
    }

    private List<AccessibilityNodeInfo> texts() {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots()) collect(r, out, 0, false);
        return out;
    }

    private static String label(AccessibilityNodeInfo n) {
        CharSequence t = n.getText();
        if (t == null || t.length() == 0) t = n.getContentDescription();
        return t == null ? "" : t.toString().trim();
    }

    AccessibilityNodeInfo findText(String q) {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        for (AccessibilityNodeInfo r : roots()) collect(r, out, 0, true);
        for (AccessibilityNodeInfo n : out) if (q.equalsIgnoreCase(label(n))) return n;
        return null;
    }

    boolean isPanelOpen() { return findText("ON COURT") != null || findText("CLOSE") != null; }
    boolean controlsVisible() { return findText("Stats") != null; }
    boolean nbaVisible() { return !roots().isEmpty(); }

    /** Kliknięcie konkretnym sposobem: 0..5 = ACTION_CLICK na danym poziomie przodka, 6 = dotknięcie środka. */
    boolean clickVariant(String q, int v) {
        AccessibilityNodeInfo n = findText(q);
        if (n == null) return false;
        if (v == 6) {
            android.graphics.Rect r = new android.graphics.Rect();
            n.getBoundsInScreen(r);
            android.graphics.Path p = new android.graphics.Path();
            p.moveTo(r.exactCenterX(), r.exactCenterY());
            return dispatchGesture(new android.accessibilityservice.GestureDescription.Builder()
                    .addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(p, 0, 60)).build(), null, null);
        }
        for (int up = 0; n != null && up < v; up++) n = n.getParent();
        return n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    /** Prostokąt elementu z napisem q (z klikalnym przodkiem, jeśli jest). */
    android.graphics.Rect rectOf(String q) {
        AccessibilityNodeInfo n = findText(q);
        if (n == null) return null;
        android.graphics.Rect r = new android.graphics.Rect();
        n.getBoundsInScreen(r);
        return r;
    }

    /** Prostokąt elementu z fokusem pilota w aplikacji NBA. */
    android.graphics.Rect focusedRect() {
        for (AccessibilityNodeInfo r : roots()) {
            AccessibilityNodeInfo f = r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (f != null) {
                android.graphics.Rect b = new android.graphics.Rect();
                f.getBoundsInScreen(b);
                return b;
            }
        }
        return null;
    }

    boolean click(String q) {
        AccessibilityNodeInfo n = findText(q);
        for (int up = 0; n != null && up < 8; up++, n = n.getParent()) {
            boolean can = n.isClickable();
            for (AccessibilityNodeInfo.AccessibilityAction a : n.getActionList())
                if (a.getId() == AccessibilityNodeInfo.ACTION_CLICK) can = true;
            if (can && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        }
        return false;
    }

    /** Nazwy zakładek drużyn w panelu (tekst między CLOSE a ON COURT). */
    List<String> tabs() {
        List<String> t = new ArrayList<>();
        List<AccessibilityNodeInfo> all = texts();
        boolean afterClose = false;
        for (AccessibilityNodeInfo n : all) {
            String s = n.getText().toString().trim();
            if ("CLOSE".equals(s)) { afterClose = true; continue; }
            if ("ON COURT".equals(s)) break;
            if (afterClose) t.add(s);
        }
        return t;
    }

    /** Odczyt aktualnie wybranej drużyny z panelu (bez ustalonej drużyny). */
    Pbp.TeamSnap read() {
        List<String> s = new ArrayList<>();
        for (AccessibilityNodeInfo n : texts()) s.add(n.getText().toString().trim());
        int i = s.indexOf("ON COURT");
        if (i < 0) return null;
        Pbp.TeamSnap snap = new Pbp.TeamSnap();
        boolean onCourt = true;
        int k = i + 1;
        while (k < s.size()) {
            String x = s.get(k);
            if ("OFF COURT".equals(x)) { onCourt = false; k++; continue; }
            if (x.startsWith("#") && k + 5 < s.size()) {
                String jersey = x.substring(1);
                String name = s.get(k + 1);
                int[] v = new int[4];
                boolean ok = true;
                for (int q = 0; q < 4; q++) {
                    try { v[q] = Integer.parseInt(s.get(k + 2 + q)); } catch (Exception e) { ok = false; }
                }
                if (ok) {
                    snap.stats.put(jersey, v);
                    snap.names.put(jersey, name);
                    if (onCourt) snap.onJerseys.add(jersey);
                    k += 6;
                    continue;
                }
            }
            k++;
        }
        return snap.stats.isEmpty() ? null : snap;
    }
}

package pl.nbaclutch.belka;

import android.accessibilityservice.AccessibilityService;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Osobna usługa ułatwień dostępu tylko do przycisku Guide (KEYCODE_GUIDE, KEY_PROGRAM 362).
 * Osobna, żeby ewentualny problem z przechwytywaniem klawiszy nie wyłączał odczytu panelu.
 * Krótko = gra wznowiona; przytrzymanie (≥ 0,8 s) = cofnij.
 */
public class GuideKeys extends AccessibilityService {
    static volatile boolean connected;
    private long downT;
    private boolean longFired;

    @Override protected void onServiceConnected() { connected = true; }
    @Override public void onDestroy() { connected = false; super.onDestroy(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    @Override protected boolean onKeyEvent(KeyEvent e) {
        if (e.getKeyCode() != KeyEvent.KEYCODE_GUIDE) {
            // każdy inny klawisz: zapamiętaj, że używasz pilota (NBA Belka wtedy nie otwiera panelu)
            long now = SystemClock.elapsedRealtime();
            if (e.getAction() == KeyEvent.ACTION_DOWN && now - Keys.lastPressT > 4000 && now > Keys.busyUntil) {
                Keys.lastUserKeyT = now;
                int k = e.getKeyCode();
                if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                        || k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || k == KeyEvent.KEYCODE_MEDIA_REWIND
                        || k == KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD || k == KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD)
                    Keys.lastSeekKeyT = now;
                Recorder.log("key", "code", e.getKeyCode());
            }
            return false; // klawisz działa normalnie
        }
        // tylko gdy w League Pass trwa mecz – poza tym Guide działa normalnie (przewodnik Sony)
        if (!Belka.get(this).sessionAlive() || !Prefs.enabled(this)) return false; // 4.24: ani przy wyłączonej belce
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) { downT = SystemClock.elapsedRealtime(); longFired = false; }
            else if (!longFired && SystemClock.elapsedRealtime() - downT >= 800) {
                longFired = true;
                Live.get(this).guideLong();
            }
        } else if (e.getAction() == KeyEvent.ACTION_UP) {
            if (!longFired) {
                if (SystemClock.elapsedRealtime() - downT >= 800) Live.get(this).guideLong();
                else Live.get(this).guideShort();
            }
        }
        return true; // przejmujemy klawisz – przewodnik Sony się nie otworzy
    }
}

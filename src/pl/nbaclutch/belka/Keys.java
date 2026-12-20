package pl.nbaclutch.belka;

import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * „Naciśnięcie” klawisza pilota przez Termux (RUN_COMMAND → adb shell input keyevent).
 * Wymaga: allow-external-apps = true w ~/.termux/termux.properties
 * oraz zgody com.termux.permission.RUN_COMMAND dla tej aplikacji.
 */
final class Keys {
    private Keys() {}

    static final String ADB = "/data/data/com.termux/files/usr/bin/adb";
    static String lastError;
    static volatile long lastPressT; // kiedy NBA Belka ostatnio „nacisnęła” klawisz
    /** Kiedy użytkownik ostatnio nacisnął klawisz pilota (zgłasza GuideKeys; naciśnięcia NBA Belki pomijane). */
    static volatile long lastUserKeyT;
    /** Kiedy użytkownik ostatnio nacisnął klawisz, którym mógł przewinąć (strzałki ◀ ▶, przewijanie). */
    static volatile long lastSeekKeyT;
    /** Do kiedy NBA Belka sama naciska serię klawiszy (np. cofanie transmisji na żywo) – nie traktować ich jako pilota. */
    static volatile long busyUntil;

    static boolean press(Context c, int keyCode) {
        Recorder.log("press", "code", keyCode);
        return shell(c, "input keyevent " + keyCode);
    }

    /** Polecenie w powłoce ADB telewizora (przez Termux). */
    static boolean shell(Context c, String remote) {
        lastPressT = android.os.SystemClock.elapsedRealtime();
        String cmd = ADB + " connect 127.0.0.1:5555 >/dev/null 2>&1; "
                + ADB + " -s 127.0.0.1:5555 shell \"" + remote.replace("\"", "\\\"") + "\"";
        try {
            Intent i = new Intent("com.termux.RUN_COMMAND");
            i.setClassName("com.termux", "com.termux.app.RunCommandService");
            i.putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/sh");
            i.putExtra("com.termux.RUN_COMMAND_ARGUMENTS", new String[]{"-c", cmd});
            i.putExtra("com.termux.RUN_COMMAND_BACKGROUND", true);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
            lastError = null;
            return true;
        } catch (Throwable t) {
            lastError = t.getClass().getSimpleName() + ": " + t.getMessage();
            return false;
        }
    }
}

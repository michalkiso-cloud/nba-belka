package pl.nbaclutch.belka;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

/**
 * Po restarcie TV system potrafi wyłączyć usługę ułatwień dostępu.
 * NBA Belka włącza ją z powrotem sama: przez WRITE_SECURE_SETTINGS (gdy nadane przez ADB),
 * a w razie braku – przez Termux (adb shell settings put …).
 */
final class A11yFix {
    private A11yFix() {}

    private static long lastTry;
    private static long firstSeenListed;
    static String last = "";

    static String me(Context c) {
        return new ComponentName(c, PanelA11y.class).flattenToString();
    }

    static void ensure(Context c) {
        if (PanelA11y.instance != null) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastTry < 45000) return; // daj systemowi czas na podłączenie usługi
        lastTry = now;
        final Context ctx = c.getApplicationContext();
        final String me = me(ctx);
        if (ctx.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED) {
            try {
                String cur = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
                String without = remove(cur, me);
                boolean listed = cur != null && !cur.equals(without);
                if (listed && firstSeenListed == 0) {
                    // wpis jest – najpierw tylko upewnij się, że ułatwienia są włączone, i daj systemowi czas
                    firstSeenListed = now;
                    Settings.Secure.putInt(ctx.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
                    last = "czekam, aż system uruchomi usługę";
                    return;
                }
                firstSeenListed = 0;
                // wpis bywa zostawiony, a usługa nie działa – zdejmij i dodaj ponownie
                Settings.Secure.putString(ctx.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, without);
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    try {
                        String add = without == null || without.isEmpty() ? me : without + ":" + me;
                        String guide = new ComponentName(ctx, GuideKeys.class).flattenToString();
                        if (!add.contains(guide)) add += ":" + guide; // usługa przycisku Guide też wraca
                        Settings.Secure.putString(ctx.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, add);
                        Settings.Secure.putInt(ctx.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
                        last = "włączono ponownie (uprawnienie systemowe)";
                    } catch (Throwable t) {
                        last = "błąd: " + t.getMessage();
                    }
                }, 800);
                return;
            } catch (Throwable t) {
                last = "błąd: " + t.getMessage();
            }
        }
        // zapas: Termux + adb
        String q = "pl.nbaclutch.belka/pl.nbaclutch.belka.PanelA11y:pl.nbaclutch.belka/pl.nbaclutch.belka.GuideKeys";
        Keys.shell(ctx, "settings put secure enabled_accessibility_services '' ; sleep 1; "
                + "settings put secure enabled_accessibility_services " + q + " ; settings put secure accessibility_enabled 1");
        last = "włączam przez Termux";
    }

    private static String remove(String list, String me) {
        if (list == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String p : list.split(":")) {
            if (p.isEmpty() || p.equalsIgnoreCase(me)) continue;
            if (sb.length() > 0) sb.append(':');
            sb.append(p);
        }
        return sb.toString();
    }
}

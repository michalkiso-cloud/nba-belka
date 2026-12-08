package pl.nbaclutch.mediatest;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Process;
import android.provider.Settings;

/** Która aplikacja (i aktywność) jest na pierwszym planie – przez UsageStatsManager. */
final class Foreground {
    private static long lastQuery = 0;
    private static String last = null;

    private Foreground() {}

    static boolean hasUsageAccess(Context ctx) {
        AppOpsManager ao = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
        int mode = ao.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    static boolean hasListenerAccess(Context ctx) {
        String s = Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
        if (s == null) return false;
        String me = new ComponentName(ctx, MediaLogService.class).flattenToString();
        for (String part : s.split(":")) if (part.equals(me)) return true;
        return false;
    }

    /** Zwraca "pakiet/aktywność" ostatnio wznowionej aktywności albo null. */
    static synchronized String current(Context ctx) {
        UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm == null) return last;
        long now = System.currentTimeMillis();
        long from = lastQuery == 0 ? now - 3 * 3600_000L : lastQuery - 2000;
        UsageEvents ev = usm.queryEvents(from, now);
        UsageEvents.Event e = new UsageEvents.Event();
        while (ev != null && ev.hasNextEvent()) {
            ev.getNextEvent(e);
            if (e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) { // = ACTIVITY_RESUMED
                last = e.getPackageName() + "/" + e.getClassName();
            }
        }
        lastQuery = now;
        return last;
    }
}

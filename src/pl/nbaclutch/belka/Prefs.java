package pl.nbaclutch.belka;

import android.content.Context;
import android.content.SharedPreferences;

/** Ustawienia aplikacji. */
final class Prefs {
    static final String[] MODE_LABELS = {"cały czas", "15 s po starcie i wznowieniu", "30 s po starcie i wznowieniu",
            "1 min po starcie i wznowieniu", "3 min po starcie i wznowieniu"};
    static final int[] MODE_SECONDS = {0, 15, 30, 60, 180};
    static final String[] SIZE_LABELS = {"mała", "średnia", "duża"};
    static final float[] SIZE_SCALE = {0.85f, 1.0f, 1.15f};
    /** W pionie „mała” jest odrobinę większa niż na belce. */
    static final float[] SIZE_SCALE_V = {0.92f, 1.0f, 1.15f};
    static final String[] SPEED_LABELS = {"3 s", "4 s", "6 s", "8 s"};
    static final int[] SPEED_MS = {3000, 4000, 6000, 8000};

    private Prefs() {}

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("belka", Context.MODE_PRIVATE); }

    static boolean enabled(Context c) { return sp(c).getBoolean("enabled", true); }
    static void setEnabled(Context c, boolean v) { sp(c).edit().putBoolean("enabled", v).apply(); }

    static final String[] POS_LABELS = {"na dole", "na górze", "w pionie"};
    static int pos(Context c) { return Math.min(sp(c).getInt("pos", 0), POS_LABELS.length - 1); }

    /** Położenie dla danej transmisji: -1 = jak domyślne, 0 = dół, 1 = góra. */
    static int feedPos(Context c, String feed) {
        return feed == null ? -1 : sp(c).getInt("pos:" + feed, -1);
    }
    static int cycleFeedPos(Context c, String feed) {
        int v = feedPos(c, feed) + 1;
        if (v > POS_LABELS.length - 1) v = -1;
        sp(c).edit().putInt("pos:" + feed, v).apply();
        return v;
    }
    /** 0 = dół, 1 = góra, 2 = w pionie. */
    static int posFor(Context c, String feed) {
        int v = feedPos(c, feed);
        return v == -1 ? pos(c) : v;
    }
    static String lastFeed(Context c) { return sp(c).getString("lastFeed", null); }
    static void setLastFeed(Context c, String f) { sp(c).edit().putString("lastFeed", f).apply(); }

    static final String[] ALIGN_LABELS = {"bez (cała szerokość)", "do lewej", "do prawej"};
    static int align(Context c) { return sp(c).getInt("align", 0); }

    static final int[] ANCHOR_N = {1, 2, 3};
    static int anchorN(Context c) { return Math.min(sp(c).getInt("anchorN", 1), 2); }
    static final int[] OFFSET_S = {-4, -3, -2, -1, 0, 1, 2, 3, 4};
    static int offset(Context c) { return Math.min(sp(c).getInt("offset2", 4), OFFSET_S.length - 1); }
    /** Transmisja na żywo: ile ms cofa jedno naciśnięcie (mierzone po każdym cofnięciu) i którym klawiszem (21 ◀, 89 przewijanie). */
    static long liveStepMs(Context c) { return sp(c).getLong("liveStepMs", 10000); }
    static boolean liveStepKnown(Context c) { return sp(c).contains("liveStepMs"); }
    static void setLiveStepMs(Context c, long v) { sp(c).edit().putLong("liveStepMs", v).apply(); }
    static int liveKey(Context c) { return sp(c).getInt("liveKey", 21); }
    static void setLiveKey(Context c, int v) { sp(c).edit().putInt("liveKey", v).apply(); }
    static int clickVariant(Context c) { return sp(c).getInt("clickVariant", -1); }
    static void setClickVariant(Context c, int v) { sp(c).edit().putInt("clickVariant", v).apply(); }
    static final String[] TWEIGHT_LABELS = {"zwykła", "półgruba", "gruba"};
    static int tWeight(Context c) { return Math.min(sp(c).getInt("tWeight", 1), 2); }
    static final String[] TSIZE_LABELS = {"85%", "90%", "95%", "100%", "105%", "110%", "115%", "120%", "125%", "130%"};
    static final float[] TSIZE_SCALE = {0.85f, 0.9f, 0.95f, 1.0f, 1.05f, 1.1f, 1.15f, 1.2f, 1.25f, 1.3f};
    static int tSize(Context c) { return Math.min(sp(c).getInt("tSize2", 0), TSIZE_SCALE.length - 1); }
    static boolean breakStats(Context c) { return sp(c).getBoolean("breakStats", true); }
    static void setBreakStats(Context c, boolean v) { sp(c).edit().putBoolean("breakStats", v).apply(); }
    static boolean showMisses(Context c) { return sp(c).getBoolean("misses", false); }
    static void setShowMisses(Context c, boolean v) { sp(c).edit().putBoolean("misses", v).apply(); }
    static boolean anchorPtsOnly(Context c) { return sp(c).getBoolean("ptsOnly", false); }
    static void setAnchorPtsOnly(Context c, boolean v) { sp(c).edit().putBoolean("ptsOnly", v).apply(); }
    static final String[] UNI_BRIGHT_LABELS = {"−20%", "−10%", "0", "+15%", "+30%", "+50%"};
    static final float[] UNI_BRIGHT = {0.8f, 0.9f, 1f, 1.15f, 1.3f, 1.5f};
    static int uniBright(Context c) { return Math.min(sp(c).getInt("uniBright", 2), UNI_BRIGHT.length - 1); }
    static boolean record(Context c) { return sp(c).getBoolean("record", false); }
    static void setRecord(Context c, boolean v) { sp(c).edit().putBoolean("record", v).apply(); }
    static boolean skipStudio(Context c) { return sp(c).getBoolean("skipStudio", true); }
    static void setSkipStudio(Context c, boolean v) { sp(c).edit().putBoolean("skipStudio", v).apply(); }
    static boolean live(Context c) { return sp(c).getBoolean("live", true); }
    static void setLive(Context c, boolean v) { sp(c).edit().putBoolean("live", v).apply(); }
    static boolean split(Context c) { return sp(c).getBoolean("split", true); }
    static void setSplit(Context c, boolean v) { sp(c).edit().putBoolean("split", v).apply(); }

    /** Wygląd „telewizyjny” (od 3.79): 0 = bez animacji, 1 = A, 2 = B (patrz Tv.java). */
    static final String[] ANIM_LABELS = {"bez animacji (jak dotychczas)", "A – wsuwanie + wąska czcionka", "B – jak A + linia w kolorze stroju, cień"};
    static int anim(Context c) { return Math.min(sp(c).getInt("anim", 0), ANIM_LABELS.length - 1); }

    /** Styl belki i paska (od 3.93, podgląd trendy-3.92): 0 = dotychczasowy, 1 = Material, 2 = kontrast. */
    static final String[] STYLE_LABELS = {"dotychczasowy (fazowany)", "Material (zaokrąglony)", "kontrast (czarny)",
            "Material z lustrem", "szkło (półprzezroczyste)"}; // od 4.00: 3 = Material + lustro, 4 = szkło
    static int style(Context c) { return Math.min(sp(c).getInt("style", 0), STYLE_LABELS.length - 1); }

    /** Lustro (jaśniejsza góra / ciemniejszy dół) na plakietkach drużyn, od 3.99: 0 = jak w stylu (tylko dotychczasowy), 1 = zawsze, 2 = nigdy. */
    static final String[] MIRROR_LABELS = {"jak w stylu", "tak (w każdym stylu)", "nie (płaskie)"};
    /** Material: krycie tła składów i paska, od 3.99 – 50…100% co 5, domyślnie 85%. */
    static final int[] MALPHA = {50, 55, 60, 65, 70, 75, 80, 85, 90, 95, 100};
    static int mAlpha(Context c) { return Math.min(sp(c).getInt("mAlpha", 7), MALPHA.length - 1); }
    static int mirror(Context c) { return Math.min(sp(c).getInt("mirror", 0), MIRROR_LABELS.length - 1); }

    static int mode(Context c) { return sp(c).getInt("mode", 0); }
    static int size(Context c) { return sp(c).getInt("size", 1); }
    static int speed(Context c) { return Math.min(sp(c).getInt("speed", 1), SPEED_MS.length - 1); }

    static int cycle(Context c, String key, int max) {
        int def = (key.equals("mode") || key.equals("pos") || key.equals("align") || key.equals("tSize2") || key.equals("anim") || key.equals("style") || key.equals("mirror")) ? 0 : key.equals("offset2") ? 4 : key.equals("mAlpha") ? 7 : key.equals("uniBright") ? 2 : 1; // anchorN: domyślnie 1 = 2 akcje
        int v = (sp(c).getInt(key, def) + 1) % max;
        sp(c).edit().putInt(key, v).apply();
        return v;
    }
}

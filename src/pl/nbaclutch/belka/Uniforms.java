package pl.nbaclutch.belka;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

/**
 * Kolory strojów z LockerVision (plik assets/uniforms.txt, stan na 7.12.2026):
 * data ET | goście | gospodarze | tło, tekst, obwódka gości | tło, tekst, obwódka gospodarzy | stroje.
 */
final class Uniforms {
    private Uniforms() {}

    private static Map<String, String[]> map;

    private static synchronized void load(Context c) {
        if (map != null) return;
        map = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("uniforms.txt"), "UTF-8"))) {
            String l;
            while ((l = r.readLine()) != null) {
                String[] p = l.split("\\|", -1);
                if (p.length >= 9) map.put(p[0] + "|" + p[1] + "|" + p[2], p);
            }
        } catch (Exception ignored) { }
    }

    private static int col(String hex, int def) {
        try { return hex == null || hex.isEmpty() ? def : 0xFF000000 | Integer.parseInt(hex, 16); } catch (Exception e) { return def; }
    }

    /** Ustawia kolory obu drużyn według strojów w tym meczu (jeśli są w pliku). Zwraca nazwy strojów albo null. */
    static String apply(Context c, Espn.Game g) {
        if (g == null || g.away == null || g.home == null) return null;
        load(c);
        String date = Instant.ofEpochMilli(g.startMs).atZone(ZoneId.of("America/New_York")).toLocalDate().toString();
        String[] p = map.get(date + "|" + g.away.abbr + "|" + g.home.abbr);
        if (p == null) return null;
        float k = Prefs.UNI_BRIGHT[Prefs.uniBright(c)];
        g.away.color = bright(col(p[3], g.away.color), k); g.away.textColor = textFor(g.away.color, col(p[4], 0xFFFFFFFF)); g.away.borderColor = col(p[5], 0);
        g.home.color = bright(col(p[6], g.home.color), k); g.home.textColor = textFor(g.home.color, col(p[7], 0xFFFFFFFF)); g.home.borderColor = col(p[8], 0);
        return p.length >= 11 ? p[9] + " / " + p[10] : "";
    }

    /** Intensywność (nasycenie) koloru stroju wg ustawienia; jasność bez zmian; białe i czarne stroje bez zmian. */
    static int bright(int argb, float k) {
        if (k == 1f) return argb;
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(argb, hsv);
        if (hsv[1] < 0.12f || hsv[2] < 0.16f) return argb;
        hsv[1] = Math.max(0f, Math.min(1f, hsv[1] * k));
        return android.graphics.Color.HSVToColor(0xFF, hsv);
    }

    /** Po zmianie jasności: ciemny napis na jasnym tle, biały na ciemnym. */
    private static int textFor(int bg, int def) {
        double l = android.graphics.Color.luminance(bg);
        return l > 0.4 ? 0xFF10223A : (def == 0xFF10223A ? 0xFFFFFFFF : def);
    }

    /** Tło skrótu drużyny: kolor stroju, przy bardzo ciemnych z cienką obwódką. */
    static android.graphics.drawable.Drawable badge(Espn.Team t, float density) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(t.color);
        if (t.borderColor != 0) d.setStroke(Math.max(1, Math.round(density)), t.borderColor);
        return d;
    }
}

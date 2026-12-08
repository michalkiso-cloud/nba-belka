package pl.nbaclutch.belka;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

/**
 * Kolory strojów z LockerVision (pobrany z GitHuba uniforms.txt, a bez niego assets/uniforms.txt):
 * data ET | goście | gospodarze | tło, tekst, obwódka gości | tło, tekst, obwódka gospodarzy | stroje.
 */
final class Uniforms {
    private Uniforms() {}

    private static Map<String, String[]> map;

    /** Aktualizowany co tydzień przez GitHub Actions (tools/stroje/aktualizuj_lv.py). */
    static final String REMOTE = "https://raw.githubusercontent.com/michalkiso-cloud/nba-belka/main/assets/uniforms.txt";

    private static File local(Context c) { return new File(c.getFilesDir(), "uniforms.txt"); }

    private static synchronized void load(Context c) {
        if (map != null) return;
        Map<String, String[]> m = new HashMap<>();
        File f = local(c);
        try (InputStream in = f.exists() ? new FileInputStream(f) : c.getAssets().open("uniforms.txt")) {
            read(in, m);
        } catch (Exception ignored) { }
        if (m.size() < 100) { // uszkodzony pobrany plik – wersja wbudowana
            m.clear();
            try (InputStream in = c.getAssets().open("uniforms.txt")) { read(in, m); } catch (Exception ignored) { }
        }
        map = m;
    }

    private static void read(InputStream in, Map<String, String[]> m) throws Exception {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String l;
        while ((l = r.readLine()) != null) {
            String[] p = l.split("\\|", -1);
            if (p.length >= 9) m.put(p[0] + "|" + p[1] + "|" + p[2], p);
        }
    }

    /** Raz na dobę: pobierz aktualny plik z GitHuba (w tle). */
    static void refresh(Context c) {
        final Context app = c.getApplicationContext();
        long last = Prefs.sp(app).getLong("uniFetch", 0);
        if (System.currentTimeMillis() - last < 20 * 3600_000L) return;
        Prefs.sp(app).edit().putLong("uniFetch", System.currentTimeMillis()).apply();
        new Thread(() -> {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(REMOTE).openConnection();
                h.setConnectTimeout(15000); h.setReadTimeout(20000);
                if (h.getResponseCode() != 200) return;
                Map<String, String[]> m = new HashMap<>();
                java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                try (InputStream in = h.getInputStream()) {
                    byte[] b = new byte[16384]; int n;
                    while ((n = in.read(b)) > 0) buf.write(b, 0, n);
                }
                read(new java.io.ByteArrayInputStream(buf.toByteArray()), m);
                if (m.size() < 100) return;
                File tmp = new File(app.getFilesDir(), "uniforms.tmp");
                try (FileOutputStream o = new FileOutputStream(tmp)) { buf.writeTo(o); }
                if (tmp.renameTo(local(app))) synchronized (Uniforms.class) { map = m; }
            } catch (Exception ignored) { }
        }, "uniforms").start();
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

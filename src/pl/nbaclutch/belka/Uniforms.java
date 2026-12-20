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
    /** Nagłówek „#info;…” wczytanego pliku (data, ile strojów ma kolor ze sklepu NBA). */
    private static String info = "";

    /** Aktualizowany codziennie przez GitHub Actions (tools/stroje/aktualizuj_lv.py); aplikacja pobiera go najwyżej raz na 20 h. */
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
            if (l.startsWith("#info;")) { info = l; continue; }
            String[] p = l.split("\\|", -1);
            if (p.length >= 9) m.put(p[0] + "|" + p[1] + "|" + p[2], p);
        }
    }

    private static void status(Context c, String s) {
        String t = new java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.ROOT).format(new java.util.Date());
        Prefs.sp(c).edit().putString("uniStatus", t + " " + s).apply();
    }

    /** Linia do ekranu ustawień: stan pobierania strojów i pokrycie kolorami ze sklepu NBA. */
    static String summary(Context c) {
        load(c);
        StringBuilder b = new StringBuilder("Stroje: ").append(map.size()).append(" meczów");
        String st = Prefs.sp(c).getString("uniStatus", null);
        b.append(" – ").append(st != null ? "ostatnio " + st : "jeszcze nie pobierano (wersja wbudowana)");
        String w = warning(c);
        if (w != null) b.insert(0, "⚠ " + w + "\n");
        String d = field("data"), sk = field("sklep"), mz = field("mierzyc"), pm = field("pomiar"), c3 = field("c3");
        int a, n;
        try { a = Integer.parseInt(sk); n = Integer.parseInt(mz); } catch (Exception e) { a = -1; n = 0; }
        if (a >= 0) {
            b.append("\nKolory ze sklepu NBA: ").append(a).append(" z ").append(n).append(" kolorowych strojów");
            if (n > a) b.append(", ").append(n - a).append(" z korektą ×1,5");
            if (!pm.isEmpty()) b.append("\nOstatni pomiar sklepu: ").append(pm);
            if (!d.isEmpty()) b.append(" (plik z ").append(d).append(")");
        }
        if (!c3.isEmpty()) b.append("\nChannel3: ").append(c3);
        return b.toString();
    }

    private static String field(String key) {
        for (String kv : info.split(";")) {
            int i = kv.indexOf('=');
            if (i > 0 && kv.substring(0, i).equals(key)) return kv.substring(i + 1);
        }
        return "";
    }

    /** Ostrzeżenie o strojach (null = wszystko dobrze): aplikacja nie pobiera pliku od 3 dni albo Channel3
     *  zgłosił błąd / nie odświeżał kolorów od 45 dni w sezonie (XI–VI). */
    static String warning(Context c) {
        load(c);
        long ok = Prefs.sp(c).getLong("uniOk", 0);
        String st = Prefs.sp(c).getString("uniStatus", "");
        long now = System.currentTimeMillis();
        if (st.contains("błąd") && (ok == 0 || now - ok > 3 * 86400_000L))
            return "Nie udało się pobrać strojów (" + st + ")" + (ok > 0 ? " – kolory z " + fmt(ok) : "");
        String c3 = field("c3");
        if (c3.startsWith("BŁĄD")) return "Channel3 nie działa: " + c3.substring(4).trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d\\d)\\.(\\d\\d)\\.(\\d{4})").matcher(c3);
        if (m.find()) {
            java.time.LocalDate d = java.time.LocalDate.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
            java.time.LocalDate t = java.time.LocalDate.now();
            int mo = t.getMonthValue();
            if ((mo >= 11 || mo <= 6) && d.plusDays(45).isBefore(t)) return "Channel3 nie odświeżał kolorów strojów od " + m.group() + " – sprawdź GitHub Actions";
        }
        return null;
    }

    private static String fmt(long ms) {
        return new java.text.SimpleDateFormat("dd.MM", java.util.Locale.ROOT).format(new java.util.Date(ms));
    }

    /** Raz na dobę przy starcie meczu: ostrzeżenie jako komunikat na ekranie TV. */
    static void notifyIfNeeded(Context c) {
        String w = warning(c);
        if (w == null) return;
        String today = java.time.LocalDate.now().toString();
        if (today.equals(Prefs.sp(c).getString("uniWarnDay", ""))) return;
        Prefs.sp(c).edit().putString("uniWarnDay", today).apply();
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                android.widget.Toast.makeText(c.getApplicationContext(), "Belka – stroje: " + w, android.widget.Toast.LENGTH_LONG).show());
    }

    /** Raz na dobę: pobierz aktualny plik z GitHuba (w tle). */
    static void refresh(Context c) { refresh(c, false); }

    /** force = przycisk „Pobierz stroje teraz” na ekranie ustawień (bez czekania 20 h). */
    static void refresh(Context c, boolean force) {
        final Context app = c.getApplicationContext();
        long last = Prefs.sp(app).getLong("uniFetch", 0);
        if (!force && System.currentTimeMillis() - last < 20 * 3600_000L) return;
        Prefs.sp(app).edit().putLong("uniFetch", System.currentTimeMillis()).apply();
        if (force) status(app, "pobieram…");
        new Thread(() -> {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(REMOTE).openConnection();
                h.setConnectTimeout(15000); h.setReadTimeout(20000);
                int code = h.getResponseCode();
                if (code != 200) { status(app, "błąd pobierania: HTTP " + code); return; }
                Map<String, String[]> m = new HashMap<>();
                java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                try (InputStream in = h.getInputStream()) {
                    byte[] b = new byte[16384]; int n;
                    while ((n = in.read(b)) > 0) buf.write(b, 0, n);
                }
                read(new java.io.ByteArrayInputStream(buf.toByteArray()), m);
                if (m.size() < 100) { status(app, "błąd: pobrany plik niepełny (" + m.size() + " meczów)"); return; }
                File tmp = new File(app.getFilesDir(), "uniforms.tmp");
                try (FileOutputStream o = new FileOutputStream(tmp)) { buf.writeTo(o); }
                if (tmp.renameTo(local(app))) {
                    synchronized (Uniforms.class) { map = m; }
                    status(app, "pobrano " + m.size() + " meczów");
                    Prefs.sp(app).edit().putLong("uniOk", System.currentTimeMillis()).apply();
                } else status(app, "błąd zapisu pliku");
            } catch (Exception e) {
                status(app, "błąd pobierania: " + e.getClass().getSimpleName() + (e.getMessage() != null ? " – " + e.getMessage() : ""));
            }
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

    // ---------- wygląd „fazowanej tabliczki” (od 3.78): jaśniejsza góra, ciemniejszy dół; od 3.90 słabsze lustro 25%/15%, jasna/ciemna krawędź ----------

    /** Plakietka drużyny w kolorze stroju na ten mecz, z fazowaniem. corners: {lewy-górny, prawy-górny, prawy-dolny, lewy-dolny} w px. */
    static android.graphics.drawable.Drawable bevelBadge(Espn.Team t, float density, float[] corners) {
        int c = t.color;
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{mix(c, 0xFFFFFFFF, 0.25f), c, mix(c, 0xFF000000, 0.15f)});
        if (corners != null) g.setCornerRadii(radii(corners));
        if (t.borderColor != 0) g.setStroke(Math.max(1, Math.round(density)), t.borderColor);
        return withEdges(g, 0x00000000, 0x59000000, density, corners); // od 3.91 bez jasnej linii u góry
    }

    /** Ciemne tło tekstu z fazowaniem; alpha = krycie (np. 0xE6). */
    static android.graphics.drawable.Drawable bevelDark(int alpha, float density, float[] corners) {
        int a = alpha << 24;
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{a | 0x2C3854, a | 0x141C2F, a | 0x070B14});
        if (corners != null) g.setCornerRadii(radii(corners));
        return withEdges(g, 0x4DFFFFFF, 0xB3000000, density, corners);
    }

    /** Linia światła na górnej krawędzi i cienia na dolnej (wcięte o promień zaokrąglenia). */
    private static android.graphics.drawable.Drawable withEdges(android.graphics.drawable.Drawable base,
                                                                int hi, int lo, float density, float[] corners) {
        int px = Math.max(1, Math.round(density));
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                base, new android.graphics.drawable.ColorDrawable(hi), new android.graphics.drawable.ColorDrawable(lo)});
        float[] r = corners == null ? new float[4] : corners;
        ld.setLayerGravity(1, android.view.Gravity.TOP | android.view.Gravity.FILL_HORIZONTAL);
        ld.setLayerHeight(1, px);
        ld.setLayerInsetLeft(1, (int) r[0]); ld.setLayerInsetRight(1, (int) r[1]);
        ld.setLayerGravity(2, android.view.Gravity.BOTTOM | android.view.Gravity.FILL_HORIZONTAL);
        ld.setLayerHeight(2, px);
        ld.setLayerInsetLeft(2, (int) r[3]); ld.setLayerInsetRight(2, (int) r[2]);
        return ld;
    }

    /** Zestaw B (od 3.79): linia akcentu w kolorze stroju na górnej lub dolnej krawędzi tła. */
    static android.graphics.drawable.Drawable withAccent(android.graphics.drawable.Drawable base, int color,
                                                         float density, boolean top, int insetL, int insetR) {
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                base, new android.graphics.drawable.ColorDrawable(color | 0xFF000000)});
        ld.setLayerGravity(1, (top ? android.view.Gravity.TOP : android.view.Gravity.BOTTOM) | android.view.Gravity.FILL_HORIZONTAL);
        ld.setLayerHeight(1, Math.max(2, Math.round(2 * density)));
        ld.setLayerInsetLeft(1, insetL);
        ld.setLayerInsetRight(1, insetR);
        return ld;
    }

    private static float[] radii(float[] c) {
        return new float[]{c[0], c[0], c[1], c[1], c[2], c[2], c[3], c[3]};
    }

    /** Mieszanie dwóch kolorów (k = udział drugiego). */
    static int mix(int a, int b, float k) {
        int r = Math.round(((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
        int g = Math.round(((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
        int bl = Math.round((a & 255) * (1 - k) + (b & 255) * k);
        return (a & 0xFF000000) | (r << 16) | (g << 8) | bl;
    }
}

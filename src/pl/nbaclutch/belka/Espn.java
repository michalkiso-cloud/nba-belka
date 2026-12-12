package pl.nbaclutch.belka;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dane z ESPN. Celowo czytamy wyłącznie drużyny, godziny i składy –
 * wyniki, statystyki i statusy meczów są ignorowane (bez spoilerów).
 */
final class Espn {
    private static final String BASE = "https://site.api.espn.com/apis/site/v2/sports/basketball/nba/";
    private static final ZoneId ET = ZoneId.of("America/New_York");
    private static final Map<String, List<Game>> boardCache = new HashMap<>();
    private static final Map<String, Long> boardTime = new HashMap<>();

    private Espn() {}

    static final class Team {
        String id, abbr, shortName, name, display, location;
        int color;
        int textColor = 0xFFFFFFFF; // napis na tle koloru drużyny
        int borderColor;            // obwódka przy bardzo ciemnych strojach (0 = brak)
    }

    static final class Game {
        String id;
        long startMs;
        Team away, home;
        String label() { return away.shortName + " @ " + home.shortName; }
        String localTime() {
            return Instant.ofEpochMilli(startMs).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("dd.MM HH:mm"));
        }
        LocalDate localDate() { return Instant.ofEpochMilli(startMs).atZone(ZoneId.systemDefault()).toLocalDate(); }
    }

    static final class Player {
        String jersey, name, shortName;
        boolean starter;
        int pts = -1, pf = -1; // tryb na żywo (−1 = brak)
        long subAt; // od 3.79: chwila wejścia na boisko (podświetlenie zmiany w A/B), 0 = brak

        String ptsText() { return pts >= 0 ? " " + pts : ""; }
        String pfText() { return pf > 0 ? " " + pf + "F" : ""; }
        static int pfColor(int pf) { return pf >= 5 ? 0xFFFF4D4D : pf == 4 ? 0xFFFFA040 : 0xFF9FB4C8; }
    }

    static final class Lineup {
        Game game;
        List<Player> away = new ArrayList<>(), home = new ArrayList<>();
        boolean fromRoster;
        boolean live;
    }

    // ---------- HTTP ----------

    static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "NBA-Belka/1.0 (Android TV)");
        c.setRequestProperty("Accept", "application/json");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                return new String(bo.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    // ---------- Terminarz ----------

    /** Mecze z dnia ESPN (data amerykańska, format yyyyMMdd). Cache 10 min. */
    static synchronized List<Game> scoreboard(LocalDate etDate) throws Exception {
        String key = etDate.format(DateTimeFormatter.BASIC_ISO_DATE);
        Long t = boardTime.get(key);
        if (t != null && System.currentTimeMillis() - t < 600_000) return boardCache.get(key);
        JSONObject j = new JSONObject(get(BASE + "scoreboard?dates=" + key));
        List<Game> out = new ArrayList<>();
        JSONArray events = j.optJSONArray("events");
        for (int i = 0; events != null && i < events.length(); i++) {
            JSONObject e = events.getJSONObject(i);
            Game g = new Game();
            g.id = e.getString("id");
            g.startMs = parseIso(e.optString("date"));
            JSONArray comp = e.getJSONArray("competitions").getJSONObject(0).getJSONArray("competitors");
            for (int k = 0; k < comp.length(); k++) {
                JSONObject c = comp.getJSONObject(k);
                Team tm = team(c.getJSONObject("team"));
                if ("home".equals(c.optString("homeAway"))) g.home = tm; else g.away = tm;
            }
            if (g.home != null && g.away != null) out.add(g);
        }
        Collections.sort(out, (a, b) -> Long.compare(a.startMs, b.startMs));
        boardCache.put(key, out);
        boardTime.put(key, System.currentTimeMillis());
        return out;
    }

    /** Mecze, które w lokalnej strefie (Polska) wypadają danego dnia; gdy brak – wszystkie z okolicy. */
    static List<Game> gamesForLocalDate(LocalDate d) throws Exception {
        List<Game> all = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (LocalDate et : new LocalDate[]{d.minusDays(1), d}) {
            for (Game g : scoreboard(et)) if (seen.add(g.id)) all.add(g);
        }
        List<Game> exact = new ArrayList<>();
        for (Game g : all) if (g.localDate().equals(d)) exact.add(g);
        return exact.isEmpty() ? all : exact;
    }

    /** Dopasowanie „Jazz @ Trail Blazers” do meczu ESPN. */
    static Game match(String away, String home, LocalDate d) throws Exception {
        List<Game> candidates = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (LocalDate et : new LocalDate[]{d.minusDays(1), d, d.plusDays(1), d.minusDays(2)}) {
            for (Game g : scoreboard(et)) if (seen.add(g.id)) candidates.add(g);
        }
        Game best = null;
        long bestDist = Long.MAX_VALUE;
        long target = d.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        for (Game g : candidates) {
            boolean ok = (teamMatches(g.away, away) && teamMatches(g.home, home))
                    || (teamMatches(g.away, home) && teamMatches(g.home, away));
            if (!ok) continue;
            long dist = g.localDate().equals(d) ? 0 : Math.abs(g.startMs - target);
            if (dist < bestDist) { best = g; bestDist = dist; }
        }
        return best;
    }

    static boolean teamMatches(Team t, String text) {
        String n = norm(text);
        if (n.isEmpty()) return false;
        for (String s : new String[]{t.shortName, t.name, t.display, t.abbr, t.location}) {
            if (s != null && norm(s).equals(n)) return true;
        }
        // np. „LA Clippers” vs „Clippers”
        return n.endsWith(norm(t.name)) || (t.display != null && norm(t.display).endsWith(n) && n.length() >= 4);
    }

    private static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    // ---------- Składy ----------

    static Lineup lineup(Game g) throws Exception {
        Lineup l = new Lineup();
        l.game = g;
        try {
            JSONObject j = new JSONObject(get(BASE + "summary?event=" + g.id));
            JSONObject box = j.optJSONObject("boxscore");
            JSONArray teams = box == null ? null : box.optJSONArray("players");
            for (int i = 0; teams != null && i < teams.length(); i++) {
                JSONObject t = teams.getJSONObject(i);
                String teamId = t.getJSONObject("team").optString("id");
                JSONArray stats = t.optJSONArray("statistics");
                if (stats == null || stats.length() == 0) continue;
                JSONArray ath = stats.getJSONObject(0).optJSONArray("athletes");
                List<Player> list = teamId.equals(g.home.id) ? l.home : teamId.equals(g.away.id) ? l.away : null;
                if (list == null || ath == null) continue;
                for (int k = 0; k < ath.length(); k++) {
                    JSONObject a = ath.getJSONObject(k);
                    if (a.optBoolean("didNotPlay") && !a.optBoolean("starter")) continue; // tylko ci, co zagrali
                    JSONObject p = a.getJSONObject("athlete");
                    list.add(player(p, a.optBoolean("starter")));
                }
            }
        } catch (Exception ignored) { }
        if (l.away.isEmpty()) { l.away = roster(g.away.id); l.fromRoster = true; }
        if (l.home.isEmpty()) { l.home = roster(g.home.id); l.fromRoster = true; }
        tidy(l.away);
        tidy(l.home);
        return l;
    }

    private static List<Player> roster(String teamId) throws Exception {
        JSONObject j = new JSONObject(get(BASE + "teams/" + teamId + "/roster"));
        List<Player> out = new ArrayList<>();
        JSONArray a = j.optJSONArray("athletes");
        for (int i = 0; a != null && i < a.length(); i++) out.add(player(a.getJSONObject(i), false));
        return out;
    }

    private static Player player(JSONObject p, boolean starter) {
        Player pl = new Player();
        pl.jersey = p.optString("jersey", "");
        String display = p.optString("displayName", "");
        String shortN = p.optString("shortName", display);
        pl.shortName = shortN;
        String last = p.optString("lastName", "");
        if (last.isEmpty()) {
            int dot = shortN.indexOf(". ");
            last = dot >= 0 ? shortN.substring(dot + 2) : (display.contains(" ") ? display.substring(display.indexOf(' ') + 1) : display);
        }
        pl.name = last;
        pl.starter = starter;
        return pl;
    }

    /** Pierwsza piątka w kolejności ESPN, reszta po numerach (kolejność ławki z boxscore zdradzałaby minuty). */
    private static void tidy(List<Player> list) {
        Map<String, Integer> count = new HashMap<>();
        for (Player p : list) count.put(p.name, count.containsKey(p.name) ? count.get(p.name) + 1 : 1);
        for (Player p : list) if (count.get(p.name) > 1) p.name = p.shortName;
        List<Player> starters = new ArrayList<>(), bench = new ArrayList<>();
        for (Player p : list) (p.starter ? starters : bench).add(p);
        Collections.sort(starters, (a, b) -> Integer.compare(num(a.jersey), num(b.jersey)));
        Collections.sort(bench, (a, b) -> Integer.compare(num(a.jersey), num(b.jersey)));
        list.clear();
        list.addAll(starters);
        list.addAll(bench);
    }

    static int num(String j) {
        if ("00".equals(j)) return -1;
        try { return Integer.parseInt(j); } catch (Exception e) { return 999; }
    }

    // ---------- Pomocnicze ----------

    private static Team team(JSONObject t) {
        Team tm = new Team();
        tm.id = t.optString("id");
        tm.abbr = t.optString("abbreviation");
        tm.shortName = t.optString("shortDisplayName", t.optString("name"));
        tm.name = t.optString("name");
        tm.display = t.optString("displayName");
        tm.location = t.optString("location");
        tm.color = 0xFF3A4A6A;
        try {
            String c = t.optString("color", "");
            if (c.length() == 6) tm.color = vivid(0xFF000000 | Integer.parseInt(c, 16));
        } catch (Exception ignored) { }
        return tm;
    }

    private static long parseIso(String s) {
        try {
            if (s.matches(".*T\\d\\d:\\d\\dZ$")) s = s.replace("Z", ":00Z");
            return Instant.parse(s).toEpochMilli();
        } catch (Exception e) {
            return 0;
        }
    }

    private static final String[] PL = {"sty", "lut", "mar", "kwi", "maj", "cze", "lip", "sie", "wrz", "paz", "lis", "gru"};
    private static final String[] EN = {"jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"};

    /** „4 gru 2026”, „4 grudnia 2026”, „Dec 4, 2026”, „04.12.2026” → data; null gdy się nie da. */
    static LocalDate parseDate(String s) {
        if (s == null) return null;
        String t = s.toLowerCase(Locale.ROOT).replace("ź", "z").replace("ż", "z");
        try {
            Matcher m = Pattern.compile("(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})").matcher(t);
            if (m.find()) return LocalDate.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
            m = Pattern.compile("(\\d{1,2})\\s+([a-z]{3})[a-z]*\\.?,?\\s+(\\d{4})").matcher(t);
            if (m.find()) {
                int mon = month(m.group(2));
                if (mon > 0) return LocalDate.of(Integer.parseInt(m.group(3)), mon, Integer.parseInt(m.group(1)));
            }
            m = Pattern.compile("([a-z]{3})[a-z]*\\.?\\s+(\\d{1,2}),?\\s+(\\d{4})").matcher(t);
            if (m.find()) {
                int mon = month(m.group(1));
                if (mon > 0) return LocalDate.of(Integer.parseInt(m.group(3)), mon, Integer.parseInt(m.group(2)));
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static int month(String m3) {
        for (int i = 0; i < 12; i++) if (PL[i].equals(m3) || EN[i].equals(m3)) return i + 1;
        return 0;
    }

    /** Trochę bardziej wyrazisty kolor drużyny (więcej nasycenia i jasności; czerń i szarość bez zmian). */
    static int vivid(int argb) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(argb, hsv);
        if (hsv[1] < 0.15f || hsv[2] < 0.12f) return argb;
        hsv[1] = Math.min(1f, hsv[1] * 1.2f);
        hsv[2] = Math.min(1f, hsv[2] * 1.15f);
        return android.graphics.Color.HSVToColor(0xFF, hsv);
    }
}

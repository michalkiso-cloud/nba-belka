package pl.nbaclutch.belka;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Od 4.09: średnie zawodnika z sezonu sprzed oglądanego meczu – z dziennika meczów ESPN (jak Records).
 * Sezon zasadniczy (też NBA Cup) albo – w play-off – tylko mecze play-off. Play-in nie liczy się do żadnej z nich.
 * Średnia punktów/zbiórek/asyst = suma / liczba meczów; skuteczność = celne / oddane z wszystkich meczów (jak NBA i ESPN).
 * Zawodnik z mniej niż 5 meczami – brak średnich (Michał, 21.12.2026).
 */
final class Averages {
    private Averages() {}

    static final int MIN_GAMES = 5;
    private static final ExecutorService io = Executors.newSingleThreadExecutor();
    /** klucz: idMeczu|idZawodnika → {mecze, PTS, REB, AST, FGM, FGA, 3PM, 3PA, FTM, FTA} (sumy); mecze −1 = w trakcie pobierania */
    private static final Map<String, double[]> cache = new ConcurrentHashMap<>();

    /** Sumy z sezonu (null, gdy brak danych albo mniej niż 5 meczów). */
    static double[] get(String gameId, String athleteId) {
        double[] a = cache.get(gameId + "|" + athleteId);
        return a == null || a[0] < MIN_GAMES ? null : a;
    }

    static void prefetch(String gameId, String athleteId, int seasonYear, boolean playoff, long gameStartMs) {
        String key = gameId + "|" + athleteId;
        if (cache.containsKey(key)) return;
        cache.put(key, new double[]{-1});
        io.execute(() -> {
            try {
                String url = "https://site.web.api.espn.com/apis/common/v3/sports/basketball/nba/athletes/" + athleteId + "/gamelog"
                        + (seasonYear > 0 ? "?season=" + seasonYear : "");
                cache.put(key, scan(new JSONObject(Espn.get(url)), gameId, playoff, gameStartMs));
            } catch (Exception e) {
                cache.remove(key); // spróbujemy przy następnym wczytaniu meczu
            }
        });
    }

    private static double[] scan(JSONObject gl, String gameId, boolean playoff, long gameStartMs) throws Exception {
        JSONArray labels = gl.optJSONArray("labels");
        int iFg = -1, i3 = -1, iFt = -1, iReb = -1, iAst = -1, iPts = -1;
        for (int i = 0; labels != null && i < labels.length(); i++) {
            String l = labels.getString(i);
            if ("FG".equals(l)) iFg = i; else if ("3PT".equals(l)) i3 = i; else if ("FT".equals(l)) iFt = i;
            else if ("REB".equals(l)) iReb = i; else if ("AST".equals(l)) iAst = i; else if ("PTS".equals(l)) iPts = i;
        }
        double[] sum = new double[10];
        if (iFg < 0 || i3 < 0 || iFt < 0 || iReb < 0 || iAst < 0 || iPts < 0) return sum;
        JSONObject evs = gl.optJSONObject("events");
        JSONArray types = gl.optJSONArray("seasonTypes");
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int t = 0; types != null && t < types.length(); t++) {
            JSONObject st = types.getJSONObject(t);
            String name = st.optString("displayName").toLowerCase(Locale.ROOT);
            boolean isPost = name.contains("postseason") || name.contains("playoff");
            boolean isReg = name.contains("regular season");
            if (playoff ? !isPost : !isReg) continue;
            JSONArray cats = st.optJSONArray("categories");
            for (int c = 0; cats != null && c < cats.length(); c++) {
                JSONArray es = cats.getJSONObject(c).optJSONArray("events");
                for (int k = 0; es != null && k < es.length(); k++) {
                    JSONObject e = es.getJSONObject(k);
                    String id = e.optString("eventId");
                    if (id.equals(gameId) || !seen.add(id)) continue;
                    long when = 0;
                    try { when = Instant.parse(evs.getJSONObject(id).optString("gameDate").replace("+00:00", "Z")).toEpochMilli(); } catch (Exception ignored) { }
                    if (when == 0 || when >= gameStartMs) continue; // tylko mecze sprzed oglądanego
                    JSONArray s = e.optJSONArray("stats");
                    if (s == null) continue;
                    try {
                        double[] r = new double[10];
                        r[0] = 1;
                        r[1] = Double.parseDouble(s.getString(iPts));
                        r[2] = Double.parseDouble(s.getString(iReb));
                        r[3] = Double.parseDouble(s.getString(iAst));
                        madeAtt(s.getString(iFg), r, 4);
                        madeAtt(s.getString(i3), r, 6);
                        madeAtt(s.getString(iFt), r, 8);
                        for (int q = 0; q < 10; q++) sum[q] += r[q];
                    } catch (Exception ignored) { }
                }
            }
        }
        return sum;
    }

    private static void madeAtt(String v, double[] r, int at) {
        String[] p = v.split("-");
        r[at] = Double.parseDouble(p[0].trim());
        r[at + 1] = Double.parseDouble(p[1].trim());
    }

    static double perGame(double[] a, int i) { return a[i] / a[0]; }
    /** Skuteczność w % (NaN, gdy brak prób). */
    static double pct(double[] a, int made) { return a[made + 1] > 0 ? 100.0 * a[made] / a[made + 1] : Double.NaN; }

    static String f1(double v) { return String.format(Locale.US, "%.1f", v); }
}

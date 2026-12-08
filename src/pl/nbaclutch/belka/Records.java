package pl.nbaclutch.belka;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Rekordy punktowe zawodników sprzed oglądanego meczu (z dziennika meczów ESPN):
 * rekord sezonu i rekord kariery (sezon zasadniczy).
 */
final class Records {
    private Records() {}

    private static final ExecutorService io = Executors.newSingleThreadExecutor();
    /** klucz: idMeczu|idZawodnika → {rekord sezonu, rekord kariery}, −1 = nieznany */
    private static final Map<String, int[]> cache = new ConcurrentHashMap<>();

    static int[] get(String gameId, String athleteId) {
        return cache.get(gameId + "|" + athleteId);
    }

    /** Pobiera w tle rekordy zawodnika sprzed meczu (gameStartMs). */
    static void prefetch(String gameId, String athleteId, long gameStartMs) {
        String key = gameId + "|" + athleteId;
        if (cache.containsKey(key)) return;
        cache.put(key, new int[]{-1, -1});
        io.execute(() -> {
            try {
                String base = "https://site.web.api.espn.com/apis/common/v3/sports/basketball/nba/athletes/" + athleteId + "/gamelog";
                JSONObject cur = new JSONObject(Espn.get(base));
                JSONArray seasons = new JSONArray();
                JSONArray filters = cur.optJSONArray("filters");
                for (int i = 0; filters != null && i < filters.length(); i++) {
                    JSONObject f = filters.getJSONObject(i);
                    if ("season".equals(f.optString("name"))) seasons = f.optJSONArray("options");
                }
                int seasonHigh = -1, careerHigh = -1;
                for (int i = 0; seasons != null && i < seasons.length(); i++) {
                    String y = seasons.getJSONObject(i).optString("value");
                    JSONObject gl = i == 0 ? cur : new JSONObject(Espn.get(base + "?season=" + y));
                    int[] r = scan(gl, gameId, gameStartMs);
                    if (r[1] == 1) careerHigh = Math.max(careerHigh, r[0]); // r[1]==1: są mecze przed tym meczem
                    if (r[2] == 1) seasonHigh = Math.max(seasonHigh, r[0]); // sezon oglądanego meczu
                }
                cache.put(key, new int[]{seasonHigh, careerHigh});
            } catch (Exception e) {
                cache.remove(key);
            }
        });
    }

    /** {najwięcej PTS przed meczem, czy były mecze (1/0), czy to sezon oglądanego meczu (1/0)} */
    private static int[] scan(JSONObject gl, String gameId, long gameStartMs) throws Exception {
        JSONArray labels = gl.optJSONArray("labels");
        int pi = -1;
        for (int i = 0; labels != null && i < labels.length(); i++) if ("PTS".equals(labels.getString(i))) pi = i;
        JSONObject evs = gl.optJSONObject("events");
        int best = -1, any = 0, thisSeason = evs != null && evs.has(gameId) ? 1 : 0;
        JSONArray types = gl.optJSONArray("seasonTypes");
        for (int t = 0; pi >= 0 && types != null && t < types.length(); t++) {
            JSONObject st = types.getJSONObject(t);
            if (!st.optString("displayName").contains("Regular Season")) continue;
            JSONArray cats = st.optJSONArray("categories");
            for (int c = 0; cats != null && c < cats.length(); c++) {
                JSONArray es = cats.getJSONObject(c).optJSONArray("events");
                for (int k = 0; es != null && k < es.length(); k++) {
                    JSONObject e = es.getJSONObject(k);
                    String id = e.optString("eventId");
                    if (id.equals(gameId)) continue;
                    long when = 0;
                    try { when = Instant.parse(evs.getJSONObject(id).optString("gameDate").replace("+00:00", "Z")).toEpochMilli(); } catch (Exception ignored) { }
                    if (when == 0 || when >= gameStartMs) continue; // tylko mecze sprzed oglądanego
                    JSONArray s = e.optJSONArray("stats");
                    if (s == null || pi >= s.length()) continue;
                    try { best = Math.max(best, Integer.parseInt(s.getString(pi))); any = 1; } catch (Exception ignored) { }
                }
            }
        }
        return new int[]{best, any, thisSeason};
    }

    /** Dopisek do paska po zdobyciu punktów (pusty, gdy brak rekordu lub danych). */
    static String suffix(String gameId, String athleteId, int pts) {
        int[] r = get(gameId, athleteId);
        if (r == null) return "";
        if (r[1] > 0 && pts > r[1]) return "  |  REKORD KARIERY";
        if (r[1] > 0 && pts == r[1]) return "  |  WYRÓWNANY REKORD KARIERY";
        if (r[0] > 0 && pts > r[0]) return "  |  REKORD SEZONU";
        if (r[0] > 0 && pts == r[0]) return "  |  WYRÓWNANY REKORD SEZONU";
        return "";
    }
}

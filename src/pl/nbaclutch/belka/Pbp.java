package pl.nbaclutch.belka;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Przebieg meczu z ESPN (play-by-play) przeliczony na stan po każdej akcji:
 * kto jest na boisku oraz PTS/REB/AST/PF każdego zawodnika.
 */
final class Pbp {
    // Długa przerwa (wycięta w nagraniu League Pass, trzeba złapać wznowienie z panelu):
    // bloki reklamowe (1. i 2. przerwa w kwarcie) trwają w ESPN zwykle 3:05–4:00, zwykłe przerwy na żądanie
    // (3. i kolejne, końcówki) do ok. 2:40 i NIE są wycinane – próg 2:55 (186 meczów, XI–XII 2026).
    // Końce kwart (zwykle 2:30–3:05) zawsze traktujemy jako długą przerwę.
    static final long LONG_GAP_MS = 175_000;
    static final long PERIOD_GAP_MS = 90_000;

    final String gameId;
    boolean completed = true; // mecz zakończony (nagranie); false = trwa (na żywo)
    int seasonYear, seasonType; // od 4.09: sezon ESPN (rok końca sezonu) i typ (2 zasadniczy, 3 play-off, 5 play-in)
    final int nPlayers, nPlays;
    final String[] pid, pTeam, pJersey, pShort, pLast, pFull;
    /** Zdarzenia do paska (po angielsku): dla akcji i lista {idDrużyny, tekst}. */
    /**
     * Analiza wideo (challenge albo sprawdzenie przez sędziów): ESPN wpisuje sprawdzaną sytuację (np. faul)
     * z czasem gwizdka, a werdykt zapada 1–3 min później. Zdarzenia z tego samego momentu meczu nie mogą
     * pojawić się na pasku przed werdyktem: faule i pudła znikają z paska, kosze z gry pokazują się dopiero przy
     * wznowieniu gry (pierwszy wpis ≥ 20 s po werdykcie), rzuty wolne zostają (to już wznowienie).
     * Statystyki i składy bez zmian.
     */
    private static void holdForReviews(Pbp b, boolean[] isReview) {
        for (int r = 0; r < b.nPlays; r++) {
            if (!isReview[r]) continue;
            String moment = b.period[r];
            int k = r + 1;
            while (k < b.nPlays && b.wall[k] - b.wall[r] < 20000) k++;
            if (k >= b.nPlays) k = b.nPlays - 1;
            List<String[]> moved = new ArrayList<>();
            for (int j = Math.max(0, r - 10); j < k; j++) {
                if (b.events[j] == null || !moment.equals(b.period[j])) continue;
                List<String[]> keep = new ArrayList<>();
                for (String[] e : b.events[j]) {
                    boolean miss = e.length >= 3 && "M".equals(e[2]);
                    boolean foulEv = e.length == 3 && "F".equals(e[2]);
                    if (miss || foulEv) continue;          // faul / pudło – nie pokazujemy wcale
                    if (b.ft[j]) keep.add(e);              // rzut wolny = gra już wznowiona po werdykcie
                    else moved.add(e);                     // kosz z gry – dopiero przy wznowieniu
                }
                b.events[j] = keep.isEmpty() ? null : keep;
            }
            if (moved.isEmpty()) continue;
            if (b.events[k] != null) moved.addAll(b.events[k]);
            b.events[k] = moved;
        }
    }

    /**
     * Wpisy przy zatrzymaniu gry (przerwa na żądanie, challenge, zmiany) ESPN potrafi zapisać dopiero
     * przy werdykcie / wznowieniu, co dzieli przerwę na dwie krótsze. Ustaw ich czas na chwilę gwizdka:
     * czas ostatniej akcji + upływ zegara meczowego do momentu zatrzymania (najwyżej 60 s).
     */
    private static void whistleTimes(Pbp b, boolean[] stop) {
        for (int i = 0; i + 1 < b.nPlays; i++) {
            if (stop[i] || !stop[i + 1]) continue;
            String[] a = b.period[i].split(" "), c = b.period[i + 1].split(" ");
            if (a.length < 2 || c.length < 2 || !a[0].equals(c[0])) continue;
            double dc = clockSec(a[1]) - clockSec(c[1]);
            if (Double.isNaN(dc)) continue;
            long wh = b.wall[i] + (long) (Math.max(0, Math.min(60, dc)) * 1000);
            for (int k = i + 1; k < b.nPlays && stop[k]; k++) b.wall[k] = Math.min(b.wall[k], wh);
        }
    }

    private static double clockSec(String s) {
        try {
            int c = s.indexOf(':');
            return c < 0 ? Double.parseDouble(s) : Integer.parseInt(s.substring(0, c)) * 60 + Double.parseDouble(s.substring(c + 1));
        } catch (Exception e) { return Double.NaN; }
    }

    final List<String[]>[] events; // {drużyna, tekst[, idZawodnika, punkty]}
    int[] finalPts;
    /** Końcowe statystyki zespołów z ESPN: idDrużyny → (nazwa statystyki → wartość). */
    final Map<String, Map<String, String>> finalTeam = new HashMap<>();
    /** Wynik kwartami: idDrużyny → [Q1, Q2, …, razem]. */
    final Map<String, List<String>> lineScore = new HashMap<>(); // punkty zawodników na koniec meczu (do pobrania rekordów)
    /** Statystyki zespołów po akcji: [akcja][drużyna*TS + k]; drużyna 0/1 wg teamIds. */
    static final int TS = 21; // FGM FGA 3PM 3PA FTM FTA REB AST STL BLK TOV PF OREB DREB PAINT TOVPTS BENCH TECH LEAD LCHG PTS
    final String[] teamIds = new String[2];
    int[][] tstat;
    final String[] playId; // identyfikator akcji ESPN (do nagrań)
    final boolean[] tech; // od 4.02: faul techniczny (bez 3 s obrony) – przy przerwie blokuje tablicę statystyk
    final boolean[] ft; // rzut wolny (godziny w ESPN niepewne – nie nadaje się na punkt odniesienia)
    final long[] wall;           // prawdziwa godzina akcji (ms)
    final int[][] stats;         // [akcja][gracz*4 + 0..3] = PTS, REB, AST, PF (narastająco)
    final boolean[][] on;        // [akcja][gracz] na boisku
    final boolean[][] played;    // [akcja][gracz] był już na boisku
    final String[] period;       // do statusu (kwarta)
    final int[][] qScore;        // od 3.92: [akcja] = {kwarty, d0 q1, d1 q1, d0 q2, d1 q2, …} – wynik kwartami do tej akcji
    final List<Integer> gaps = new ArrayList<>(); // indeksy akcji, po których jest długa przerwa
    private final Map<String, Integer> idx = new HashMap<>();

    static final class TeamSnap {
        String teamId;
        Set<String> onJerseys = new java.util.HashSet<>();
        Map<String, int[]> stats = new HashMap<>(); // numer → PTS,REB,AST,PF
        Map<String, String> names = new HashMap<>(); // numer → „J. Murray”
    }

    private Pbp(String gameId, int nPlayers, int nPlays) {
        this.gameId = gameId;
        this.nPlayers = nPlayers;
        this.nPlays = nPlays;
        pid = new String[nPlayers]; pTeam = new String[nPlayers]; pJersey = new String[nPlayers];
        pShort = new String[nPlayers]; pLast = new String[nPlayers]; pFull = new String[nPlayers];
        events = new List[nPlays];
        ft = new boolean[nPlays];
        tech = new boolean[nPlays];
        playId = new String[nPlays];
        tstat = new int[nPlays][];
        wall = new long[nPlays];
        stats = new int[nPlays][nPlayers * 4];
        on = new boolean[nPlays][nPlayers];
        played = new boolean[nPlays][nPlayers];
        period = new String[nPlays];
        qScore = new int[nPlays][];
    }

    static Pbp load(String gameId) throws Exception {
        JSONObject j = new JSONObject(Espn.get("https://site.api.espn.com/apis/site/v2/sports/basketball/nba/summary?event=" + gameId));
        JSONArray teams = j.getJSONObject("boxscore").getJSONArray("players");
        List<String[]> pl = new ArrayList<>();
        String[] teamOrder = new String[2];
        List<String> starters = new ArrayList<>();
        for (int t = 0; t < teams.length(); t++) {
            JSONObject team = teams.getJSONObject(t);
            String tid = team.getJSONObject("team").optString("id");
            if (t < 2) teamOrder[t] = tid;
            JSONArray ath = team.getJSONArray("statistics").getJSONObject(0).getJSONArray("athletes");
            for (int k = 0; k < ath.length(); k++) {
                JSONObject a = ath.getJSONObject(k);
                JSONObject p = a.getJSONObject("athlete");
                String shortN = p.optString("shortName", p.optString("displayName"));
                pl.add(new String[]{p.optString("id"), tid, p.optString("jersey", ""), shortN, p.optString("displayName", shortN)});
                if (a.optBoolean("starter")) starters.add(p.optString("id"));
            }
        }
        boolean done = true;
        int sYear = 0, sType = 0;
        try {
            JSONObject se = j.getJSONObject("header").optJSONObject("season");
            if (se != null) { sYear = se.optInt("year"); sType = se.optInt("type"); }
        } catch (Exception ignored) { }
        try {
            done = j.getJSONObject("header").getJSONArray("competitions").getJSONObject(0)
                    .getJSONObject("status").getJSONObject("type").optBoolean("completed", true);
        } catch (Exception ignored) { }
        // mecz w trakcie: przebieg do tej chwili (NBA Belka odświeża go co kilkanaście sekund)
        Map<String, Map<String, String>> ft0 = new HashMap<>();
        Map<String, List<String>> ls0 = new HashMap<>();
        Map<String, String> abbr0 = new HashMap<>(); // id drużyny → skrót (do „SAS: BONUS”)
        try {
            JSONArray bt = j.getJSONObject("boxscore").getJSONArray("teams");
            for (int t = 0; t < bt.length(); t++) {
                JSONObject o = bt.getJSONObject(t);
                Map<String, String> m = new HashMap<>();
                JSONArray st = o.getJSONArray("statistics");
                for (int k = 0; k < st.length(); k++) m.put(st.getJSONObject(k).optString("name"), st.getJSONObject(k).optString("displayValue"));
                ft0.put(o.getJSONObject("team").optString("id"), m);
            }
            JSONArray cs = j.getJSONObject("header").getJSONArray("competitions").getJSONObject(0).getJSONArray("competitors");
            for (int t = 0; t < cs.length(); t++) {
                JSONObject c = cs.getJSONObject(t);
                List<String> q = new ArrayList<>();
                JSONArray ls = c.optJSONArray("linescores");
                for (int k = 0; ls != null && k < ls.length(); k++) q.add(ls.getJSONObject(k).optString("displayValue"));
                q.add(c.optString("score"));
                ls0.put(c.optString("id"), q);
                JSONObject ct = c.optJSONObject("team");
                if (ct != null) abbr0.put(c.optString("id"), ct.optString("abbreviation"));
            }
        } catch (Exception ignored) { }
        JSONArray plays = j.optJSONArray("plays");
        if (plays == null || plays.length() == 0) throw new Exception("brak przebiegu meczu w ESPN");
        Pbp b = new Pbp(gameId, pl.size(), plays.length());
        for (int i = 0; i < pl.size(); i++) {
            String[] s = pl.get(i);
            b.pid[i] = s[0]; b.pTeam[i] = s[1]; b.pJersey[i] = s[2]; b.pShort[i] = s[3]; b.pFull[i] = s[4];
            int dot = s[3].indexOf(". ");
            b.pLast[i] = norm(dot >= 0 ? s[3].substring(dot + 2) : s[3]);
            b.idx.put(s[0], i);
        }
        int[] cur = new int[b.nPlayers * 4];
        boolean[] curOn = new boolean[b.nPlayers];
        boolean[] curPlayed = new boolean[b.nPlayers];
        for (String s : starters) { Integer i = b.idx.get(s); if (i != null) { curOn[i] = true; curPlayed[i] = true; } }
        boolean[] isFt = new boolean[plays.length()], isFoulPlay = new boolean[plays.length()], isReview = new boolean[plays.length()], isEnd = new boolean[plays.length()], isStop = new boolean[plays.length()];
        Map<String, Integer> teamFoulsL2 = new HashMap<>(), techN = new HashMap<>(); // faule drużyny w ostatnich 2 min kwarty; TF zawodnika
        java.util.Set<String> bonusTeams = new java.util.HashSet<>();                // drużyny w karze (bonus rywala) w tej kwarcie
        Map<String, Integer> teamFouls = new HashMap<>(), teamTov = new HashMap<>(), teamStl = new HashMap<>(), teamBlk = new HashMap<>();
        int curPeriod = -1;
        int[] shots = new int[b.nPlayers * 6]; // FTM, FTA, 2PM, 2PA, 3PM, 3PA
        Map<String, String[]> lastScore = new HashMap<>(); // od 4.16: zawodnik → ostatnia akcja z punktami w meczu
        Map<String, String[]> lastMake = new HashMap<>(); // od 4.09: zawodnik|rodzaj → ostatni celny rzut (zdarzenie paska)
        int[] blkN = new int[b.nPlayers], stlN = new int[b.nPlayers];
        Map<String, Integer> teamBlkN = new HashMap<>(), teamStlN = new HashMap<>(); // cały mecz
        b.teamIds[0] = teamOrder[0]; b.teamIds[1] = teamOrder[1];
        int[] ts = new int[2 * TS];
        java.util.Set<Integer> starterIdx = new java.util.HashSet<>();
        for (String st : starters) { Integer si = b.idx.get(st); if (si != null) starterIdx.add(si); }
        int offTovTeam = -1; // drużyna (0/1) w posiadaniu po stracie rywala
        int[] qs = new int[1];   // wynik kwartami narastająco (jak qScore)
        int lastLeader = 0;  // ostatnie prowadzenie: 1 drużyna 0, −1 drużyna 1 (remis nie zeruje)
        for (int i = 0; i < plays.length(); i++) {
            JSONObject p = plays.getJSONObject(i);
            String type = p.optJSONObject("type") == null ? "" : p.getJSONObject("type").optString("text");
            String text = p.optString("text", "").toLowerCase(Locale.ROOT);
            JSONArray parts = p.optJSONArray("participants");
            List<Integer> who = new ArrayList<>();
            for (int k = 0; parts != null && k < parts.length(); k++) {
                Integer x = b.idx.get(parts.getJSONObject(k).getJSONObject("athlete").optString("id"));
                who.add(x == null ? -1 : x);
            }
            if (p.optBoolean("scoringPlay") && !who.isEmpty() && who.get(0) >= 0) {
                cur[who.get(0) * 4] += p.optInt("scoreValue");
                if (who.size() > 1 && who.get(1) >= 0 && text.contains("assist")) cur[who.get(1) * 4 + 2]++;
            }
            if (type.contains("Rebound") && !who.isEmpty() && who.get(0) >= 0) cur[who.get(0) * 4 + 1]++;
            // faul osobisty: ESPN zapisuje szarżę jako „Offensive Charge” (bez słowa Foul) – też faul zawodnika
            boolean foul = (type.contains("Foul") || type.equals("Offensive Charge")) && !type.contains("Technical") && !type.contains("Turnover");
            // podwójny faul osobisty: PF obu zawodnikom, bez fauli drużyny (Rule 12-B VI)
            boolean dblFoul = foul && type.startsWith("Double");
            int nFoulers = dblFoul ? Math.min(2, who.size()) : Math.min(1, who.size());
            for (int k = 0; foul && k < nFoulers; k++) if (who.get(k) >= 0) cur[who.get(k) * 4 + 3]++;
            int shotK = -1;
            if (p.optBoolean("shootingPlay") && !who.isEmpty() && who.get(0) >= 0) {
                int pa = p.optInt("pointsAttempted", 0);
                shotK = pa == 1 ? 0 : pa == 2 ? 2 : pa == 3 ? 4 : -1;
                if (shotK >= 0) {
                    int sh = who.get(0) * 6 + shotK;
                    if (p.optBoolean("scoringPlay")) shots[sh]++;
                    shots[sh + 1]++;
                }
            }
            List<String[]> ev = new ArrayList<>();
            JSONObject pt = p.optJSONObject("team");
            String playTeam = pt == null ? null : pt.optString("id", null);
            // statystyki zespołów
            if (shotK >= 0) {
                int tt = b.tIdx(b.pTeam[who.get(0)]);
                if (tt >= 0) {
                    boolean made = p.optBoolean("scoringPlay");
                    if (shotK == 0) { ts[tt * TS + 5]++; if (made) ts[tt * TS + 4]++; }
                    else {
                        ts[tt * TS + 1]++; if (made) ts[tt * TS]++;
                        if (shotK == 4) { ts[tt * TS + 3]++; if (made) ts[tt * TS + 2]++; }
                    }
                }
            }
            if (type.contains("Rebound") && !who.isEmpty() && who.get(0) >= 0) { int tt = b.tIdx(b.pTeam[who.get(0)]); if (tt >= 0) ts[tt * TS + 6]++; }
            if (p.optBoolean("scoringPlay") && who.size() > 1 && who.get(1) >= 0 && text.contains("assist")) { int tt = b.tIdx(b.pTeam[who.get(1)]); if (tt >= 0) ts[tt * TS + 7]++; }
            if ((type.contains("Turnover") || text.contains("turnover")) && playTeam != null) {
                int tt = b.tIdx(playTeam); if (tt >= 0) ts[tt * TS + 10]++;
                if (text.contains("steals") && who.size() > 1 && who.get(1) >= 0) { int st = b.tIdx(b.pTeam[who.get(1)]); if (st >= 0) ts[st * TS + 8]++; }
            }
            if (text.contains(" blocks ") && who.size() > 1 && who.get(1) >= 0) { int tt = b.tIdx(b.pTeam[who.get(1)]); if (tt >= 0) ts[tt * TS + 9]++; }
            for (int k = 0; foul && k < nFoulers; k++) if (who.get(k) >= 0) { int tt = b.tIdx(b.pTeam[who.get(k)]); if (tt >= 0) ts[tt * TS + 11]++; }
            if (type.equals("Offensive Rebound") && !who.isEmpty() && who.get(0) >= 0) { int tt = b.tIdx(b.pTeam[who.get(0)]); if (tt >= 0) ts[tt * TS + 12]++; }
            if (type.equals("Defensive Rebound") && !who.isEmpty() && who.get(0) >= 0) { int tt = b.tIdx(b.pTeam[who.get(0)]); if (tt >= 0) ts[tt * TS + 13]++; }
            if (p.optBoolean("scoringPlay") && !who.isEmpty() && who.get(0) >= 0) {
                int tt = b.tIdx(b.pTeam[who.get(0)]);
                int v = p.optInt("scoreValue");
                if (tt >= 0) {
                    if (!starterIdx.contains(who.get(0))) ts[tt * TS + 16] += v;           // rezerwowi
                    if (p.optInt("pointsAttempted") == 2) {                                 // spod kosza (z położenia rzutu)
                        JSONObject co = p.optJSONObject("coordinate");
                        if (co != null && Math.abs(co.optInt("x", -99) - 25) <= 8 && co.optInt("y", 99) <= 19) ts[tt * TS + 14] += v;
                    }
                    if (tt == offTovTeam) ts[tt * TS + 15] += v;                             // po stratach rywala
                }
            }
            // posiadanie po stracie: kończy je kosz z gry, ostatni rzut wolny, zbiórka rywala, kolejna strata, koniec kwarty
            boolean tovPlay = type.contains("Turnover") || text.contains("turnover");
            if (tovPlay && playTeam != null) {
                int lost = b.tIdx(playTeam);
                offTovTeam = lost < 0 ? -1 : 1 - lost;
            } else if (offTovTeam >= 0) {
                int actor = who.isEmpty() || who.get(0) < 0 ? -1 : b.tIdx(b.pTeam[who.get(0)]);
                if (type.equals("Defensive Rebound") && actor >= 0 && actor != offTovTeam) offTovTeam = -1;
                else if (p.optBoolean("scoringPlay") && actor == offTovTeam && p.optInt("pointsAttempted") >= 2) offTovTeam = -1;
                else if (type.startsWith("Free Throw") && actor == offTovTeam && text.matches(".*(1 of 1|2 of 2|3 of 3).*")) offTovTeam = -1;
                else if (type.equals("End Period")) offTovTeam = -1;
            }
            // od 3.91 (tablica w przerwie jak na koniec meczu): faule techniczne, najwyższe prowadzenie, zmiany prowadzenia
            boolean techT = (type.contains("Technical") || type.contains("Techfoul")) && !type.startsWith("Free Throw") && !type.contains("3-Second");
            for (int k = 0; techT && k < Math.min(type.startsWith("Double") ? 2 : 1, who.size()); k++)
                if (who.get(k) >= 0) { int tt = b.tIdx(b.pTeam[who.get(k)]); if (tt >= 0) ts[tt * TS + 17]++; }
            if (p.optBoolean("scoringPlay") && !who.isEmpty() && who.get(0) >= 0) {
                int tt = b.tIdx(b.pTeam[who.get(0)]);
                if (tt >= 0) {
                    ts[tt * TS + 20] += p.optInt("scoreValue");
                    int d = ts[20] - ts[TS + 20], after = Integer.signum(d);
                    if (after != 0) {
                        if (lastLeader != 0 && after != lastLeader) { ts[19]++; ts[TS + 19]++; }
                        lastLeader = after;
                    }
                    if (d > ts[18]) ts[18] = d;
                    if (-d > ts[TS + 18]) ts[TS + 18] = -d;
                }
            }
            {
                JSONObject pq = p.optJSONObject("period");
                int pn = pq == null ? 0 : pq.optInt("number");
                if (pn > qs[0]) { int[] n = new int[1 + 2 * pn]; System.arraycopy(qs, 0, n, 0, qs.length); n[0] = pn; qs = n; }
                if (pn > 0 && p.optBoolean("scoringPlay") && !who.isEmpty() && who.get(0) >= 0) {
                    int tt = b.tIdx(b.pTeam[who.get(0)]);
                    if (tt >= 0) qs[1 + 2 * (pn - 1) + tt] += p.optInt("scoreValue");
                }
                b.qScore[i] = qs.clone();
            }
            b.tstat[i] = ts.clone();
            JSONObject perO = p.optJSONObject("period");
            int perNo = perO == null ? 0 : perO.optInt("number");
            if (perNo != curPeriod) { curPeriod = perNo; teamFouls.clear(); teamFoulsL2.clear(); bonusTeams.clear(); }
            if (p.optBoolean("scoringPlay") && !who.isEmpty() && who.get(0) >= 0) {
                int sc = who.get(0);
                String[] se = new String[]{b.pTeam[sc], b.pShort[sc] + "  +" + p.optInt("scoreValue")
                        + "  |  " + cur[sc * 4] + " PTS"
                        + (cur[sc * 4 + 2] >= 5 ? "  |  " + cur[sc * 4 + 2] + " AST" : "")   // asysty i zbiórki dopiero od 5
                        + (cur[sc * 4 + 1] >= 5 ? "  |  " + cur[sc * 4 + 1] + " REB" : "")
                        + (shotK >= 0 ? "  |  " + shotLine(shots, sc, shotK) : ""),
                        b.pid[sc], String.valueOf(cur[sc * 4]), "", "", ""};
                // od 4.09 (średnie z sezonu): rodzaj rzutu, pierwszy/ostatni celny tego rodzaju w meczu, stan zawodnika w tej chwili
                if (shotK >= 0) {
                    String kind = shotK == 0 ? "1" : shotK == 2 ? "2" : "3";
                    se[4] = kind;
                    String mk = b.pid[sc] + "|" + kind;
                    if (!lastMake.containsKey(mk)) se[5] = "F";
                    lastMake.put(mk, se);
                    lastScore.put(b.pid[sc], se);
                    int fgm = shots[sc * 6 + 2] + shots[sc * 6 + 4], fga = shots[sc * 6 + 3] + shots[sc * 6 + 5];
                    se[6] = cur[sc * 4] + "," + cur[sc * 4 + 1] + "," + cur[sc * 4 + 2] + "," + fgm + "," + fga + ","
                            + shots[sc * 6 + 4] + "," + shots[sc * 6 + 5] + "," + shots[sc * 6] + "," + shots[sc * 6 + 1];
                }
                ev.add(se);
            }
            if (shotK >= 0 && !p.optBoolean("scoringPlay") && !who.isEmpty() && who.get(0) >= 0) {
                // pudło (tak jak w ESPN: kto spudłował i ewentualnie kto zablokował – bez miejsca rzutu)
                int ms = who.get(0);
                String typ = shotK == 0 ? "FT" : shotK == 2 ? "2P" : "3P";
                String blk = text.contains(" blocks ") && who.size() > 1 && who.get(1) >= 0 ? " (BLOCK: " + b.pShort[who.get(1)] + ")" : "";
                ev.add(new String[]{b.pTeam[ms], b.pShort[ms] + "  MISS " + typ + blk + "  |  " + shotLine(shots, ms, shotK), "M", b.pid[ms], typ}); // 4.16: zawodnik i rodzaj (średnia 3P/FT na końcu)
            }
            // faul osobisty (liczy się do 6 fauli zawodnika: także w ataku, szarża, flagrant, podwójny)
            for (int k = 0; foul && k < nFoulers; k++) {
                int f = who.get(k);
                if (f < 0) continue;
                String tid = b.pTeam[f];
                String line = b.pShort[f] + "  " + foulLabel(type) + "  |  " + cur[f * 4 + 3] + " PF";
                // faule drużyny wg Rule 12-B: bez fauli w ataku (także szarży) i podwójnych fauli osobistych
                if (!type.contains("Offensive") && !dblFoul) {
                    int tf = inc(teamFouls, tid);
                    JSONObject fc = p.optJSONObject("clock");
                    double sec = fc == null ? Double.NaN : clockSec(fc.optString("displayValue"));
                    int last2 = !Double.isNaN(sec) && sec <= 120 ? inc(teamFoulsL2, tid) : 0;
                    int limit = perNo <= 4 ? 4 : 3;   // kwarta 4, dogrywka 3
                    // kara (rzuty wolne): ponad limit albo 2. faul drużyny w ostatnich 2 minutach
                    boolean pen = tf > limit || last2 >= 2;
                    if (pen) bonusTeams.add(tid);
                    if (bonusTeams.contains(tid)) {
                        // w karze: zamiast liczby fauli – skrót drużyny przeciwnej, która rzuca wolne („SAS: BONUS”)
                        int tt = b.tIdx(tid);
                        String opp = tt < 0 ? null : abbr0.get(b.teamIds[1 - tt]);
                        line += "  |  " + (opp == null || opp.isEmpty() ? "OPP" : opp) + ": BONUS";
                    } else line += "  |  TEAM: " + tf;
                }
                ev.add(new String[]{tid, line, "F"});
            }
            // faul techniczny: nie liczy się do PF ani fauli drużyny; licznik TF (2 = wykluczenie), bez 3 s w obronie
            boolean tech = (type.contains("Technical") || type.contains("Techfoul")) && !type.startsWith("Free Throw");
            int nTech = tech ? Math.min(type.startsWith("Double") ? 2 : 1, who.size()) : 0;
            for (int k = 0; k < nTech; k++) {
                int f = who.get(k);
                if (f < 0) continue;
                String line;
                if (type.contains("3-Second")) line = b.pShort[f] + "  TECHNICAL (DEF. 3 SEC)";
                else if (type.equals("Technical Foul") || type.equals("Double Technical Foul")) line = b.pShort[f] + "  TECHNICAL  |  " + inc(techN, b.pid[f]) + " TF";
                else line = b.pShort[f] + "  " + type.toUpperCase(Locale.ROOT);
                ev.add(new String[]{b.pTeam[f], line, "F"});
            }
            // blok / przechwyt – osobny pasek w chwili akcji (tylko licznik BLK / STL z ESPN)
            if (text.contains(" blocks ") && who.size() > 1 && who.get(1) >= 0) {
                int bl = who.get(1);
                blkN[bl]++;
                int tb = inc(teamBlkN, b.pTeam[bl]);
                ev.add(new String[]{b.pTeam[bl], b.pShort[bl] + "  BLOCK  |  " + blkN[bl] + " BLK  |  TEAM: " + tb});
            }
            if ((type.contains("Turnover") || text.contains("turnover")) && text.contains("steals") && who.size() > 1 && who.get(1) >= 0) {
                int st = who.get(1);
                stlN[st]++;
                int tsN = inc(teamStlN, b.pTeam[st]);
                ev.add(new String[]{b.pTeam[st], b.pShort[st] + "  STEAL  |  " + stlN[st] + " STL  |  TEAM: " + tsN});
            }
            if (!ev.isEmpty()) b.events[i] = ev;
            if ("Substitution".equals(type) && who.size() > 1 && who.get(0) >= 0 && who.get(1) >= 0) {
                curOn[who.get(1)] = false;
                curOn[who.get(0)] = true;
                curPlayed[who.get(0)] = true;
            }
            b.wall[i] = parseWall(p.optString("wallclock"), i > 0 ? b.wall[i - 1] : 0);
            b.playId[i] = p.optString("id");
            isFt[i] = type.startsWith("Free Throw");
            b.tech[i] = (type.contains("Technical") || type.contains("Techfoul")) && !type.startsWith("Free Throw") && !type.contains("3-Second");
            isFoulPlay[i] = foul;
            isReview[i] = type.contains("Challenge") || type.contains("Review");
            isEnd[i] = type.startsWith("End Period") || type.startsWith("End of");
            isStop[i] = type.contains("Timeout") || type.contains("Challenge") || type.contains("Review") || type.contains("Substitution");
            b.stats[i] = cur.clone();
            b.on[i] = curOn.clone();
            b.played[i] = curPlayed.clone();
            JSONObject per = p.optJSONObject("period");
            JSONObject clk = p.optJSONObject("clock");
            b.period[i] = (per == null ? "?" : per.optInt("number") + "Q") + " " + (clk == null ? "" : clk.optString("displayValue"));
        }
        System.arraycopy(isFt, 0, b.ft, 0, b.nPlays);
        b.finalTeam.putAll(ft0);
        b.lineScore.putAll(ls0);
        b.finalPts = new int[b.nPlayers];
        for (int q = 0; q < b.nPlayers; q++) b.finalPts[q] = cur[q * 4];
        for (int i = 1; i < b.nPlays; i++) if (b.wall[i] < b.wall[i - 1]) b.wall[i] = b.wall[i - 1]; // czas nie cofa się
        whistleTimes(b, isStop);
        holdForReviews(b, isReview);
        for (int i = 0; i + 1 < b.nPlays; i++) {
            long d = b.wall[i + 1] - b.wall[i];
            boolean periodEnd = isEnd[i] || i > 0 && isEnd[i - 1] || i > 1 && isEnd[i - 2];
            if (d >= LONG_GAP_MS || periodEnd && d >= PERIOD_GAP_MS) b.gaps.add(i);
        }
        b.completed = done;
        b.seasonYear = sYear;
        b.seasonType = sType;
        // od 4.09: ostatnie celne rzuty danego rodzaju – wiadomo tylko w zakończonym meczu
        if (done) for (String[] e : lastMake.values()) e[5] = e[5] + "L";
        if (done) for (String[] e : lastScore.values()) e[5] = e[5] + "Z"; // 4.16: ostatnia akcja z punktami zawodnika
        return b;
    }

    int tIdx(String teamId) {
        return teamId == null ? -1 : teamId.equals(teamIds[0]) ? 0 : teamId.equals(teamIds[1]) ? 1 : -1;
    }

    /**
     * Wiersze tablicy na przerwie: {etykieta, goście, gospodarze, lepszy (−1 goście, 1 gospodarze, 0), wcięcie (Boolean)}.
     */
    List<Object[]> boardRows(int i, String awayId, String homeId) {
        // od 3.91 ten sam układ co tablica na koniec meczu (finalRows); bez „Punktów z kontry” – nie da się ich policzyć z przebiegu
        List<Object[]> r = new ArrayList<>();
        int ta = tIdx(awayId), th = tIdx(homeId);
        if (ta < 0 || th < 0 || i < 0) return r;
        int[] v = tstat[i];
        int A = ta * TS, H = th * TS;
        shot(r, "Rzuty z gry", v[A], v[A + 1], v[H], v[H + 1]);
        shot(r, "Za trzy", v[A + 2], v[A + 3], v[H + 2], v[H + 3]);
        shot(r, "Rzuty wolne", v[A + 4], v[A + 5], v[H + 4], v[H + 5]);
        cnt(r, "Zbiórki", v[A + 6], v[H + 6], true, false);
        cnt(r, "w ataku", v[A + 12], v[H + 12], true, true);
        cnt(r, "w obronie", v[A + 13], v[H + 13], true, true);
        cnt(r, "Asysty", v[A + 7], v[H + 7], true, false);
        cnt(r, "Przechwyty", v[A + 8], v[H + 8], true, false);
        cnt(r, "Bloki", v[A + 9], v[H + 9], true, false);
        cnt(r, "Straty", v[A + 10], v[H + 10], false, false);
        cnt(r, "Faule", v[A + 11], v[H + 11], false, false);
        cnt(r, "Faule techniczne", v[A + 17], v[H + 17], false, true);
        cnt(r, "Punkty spod kosza", v[A + 14], v[H + 14], true, false);
        cnt(r, "Punkty po stratach", v[A + 15], v[H + 15], true, false);
        cnt(r, "Najwyższe prowadzenie", v[A + 18], v[H + 18], true, false);
        r.add(new Object[]{"Zmiany prowadzenia", String.valueOf(v[A + 19]), String.valueOf(v[H + 19]), 0, false});
        return r;
    }

    /** Od 3.92: wynik kwartami do akcji i (kwarty rozegrane i bieżąca, na końcu suma) – jak lineScore na koniec meczu. */
    List<String> lineAt(int i, String teamId) {
        int t = tIdx(teamId);
        if (t < 0 || i < 0 || i >= nPlays || qScore[i] == null || qScore[i][0] == 0) return null;
        int[] q = qScore[i];
        List<String> r = new ArrayList<>();
        int sum = 0;
        for (int k = 0; k < q[0]; k++) { int v = q[1 + 2 * k + t]; sum += v; r.add(String.valueOf(v)); }
        r.add(String.valueOf(sum));
        return r;
    }

    /** Pełne statystyki ESPN na koniec meczu (wiersze jak w boardRows). */
    List<Object[]> finalRows(String awayId, String homeId) {
        List<Object[]> r = new ArrayList<>();
        Map<String, String> a = finalTeam.get(awayId), h = finalTeam.get(homeId);
        if (a == null || h == null) return r;
        fr(r, "Rzuty z gry", a, h, "fieldGoalsMade-fieldGoalsAttempted", 1, false, false);
        fr(r, "skuteczność", a, h, "fieldGoalPct", 1, true, true);
        fr(r, "Za trzy", a, h, "threePointFieldGoalsMade-threePointFieldGoalsAttempted", 1, false, false);
        fr(r, "skuteczność", a, h, "threePointFieldGoalPct", 1, true, true);
        fr(r, "Rzuty wolne", a, h, "freeThrowsMade-freeThrowsAttempted", 1, false, false);
        fr(r, "skuteczność", a, h, "freeThrowPct", 1, true, true);
        fr(r, "Zbiórki", a, h, "totalRebounds", 1, false, false);
        fr(r, "w ataku", a, h, "offensiveRebounds", 1, false, true);
        fr(r, "w obronie", a, h, "defensiveRebounds", 1, false, true);
        fr(r, "Asysty", a, h, "assists", 1, false, false);
        fr(r, "Przechwyty", a, h, "steals", 1, false, false);
        fr(r, "Bloki", a, h, "blocks", 1, false, false);
        fr(r, "Straty", a, h, "totalTurnovers", -1, false, false);
        fr(r, "Faule", a, h, "fouls", -1, false, false);
        fr(r, "Faule techniczne", a, h, "technicalFouls", -1, false, true);
        fr(r, "Punkty spod kosza", a, h, "pointsInPaint", 1, false, false);
        fr(r, "Punkty z kontry", a, h, "fastBreakPoints", 1, false, false);
        // ESPN podaje punkty STRACONE po własnych stratach – zdobyte po stratach rywala to wartość przeciwnika
        fr(r, "Punkty po stratach", h, a, "turnoverPoints", 1, false, false);
        fr(r, "Najwyższe prowadzenie", a, h, "largestLead", 1, false, false);
        String lc = a.get("leadChanges");
        if (lc != null) r.add(new Object[]{"Zmiany prowadzenia", lc, lc, 0, false});
        return r;
    }

    private static void fr(List<Object[]> r, String l, Map<String, String> a, Map<String, String> h, String k,
                           int dir, boolean pct, boolean sub) {
        String va = a.get(k), vh = h.get(k);
        if (va == null || vh == null) return;
        double na = num(va), nh = num(vh);
        int b = na == nh ? 0 : ((na > nh) == (dir > 0) ? -1 : 1);
        r.add(new Object[]{l, pct ? va.replace('.', ',') + "%" : va, pct ? vh.replace('.', ',') + "%" : vh, b, sub});
    }

    private static double num(String v) {
        try { return Double.parseDouble(v.contains("-") ? v.substring(0, v.indexOf('-')) : v); } catch (Exception e) { return 0; }
    }

    private static void cnt(List<Object[]> r, String l, int a, int h, boolean moreBetter, boolean sub) {
        int b = a == h ? 0 : ((a > h) == moreBetter ? -1 : 1);
        r.add(new Object[]{l, String.valueOf(a), String.valueOf(h), b, sub});
    }

    private static void shot(List<Object[]> r, String l, int am, int aa, int hm, int ha) {
        r.add(new Object[]{l, am + "-" + aa, hm + "-" + ha, am == hm ? 0 : (am > hm ? -1 : 1), false});
        double pa = aa == 0 ? 0 : 100.0 * am / aa, ph = ha == 0 ? 0 : 100.0 * hm / ha;
        r.add(new Object[]{"skuteczność", fmtPct(pa, aa), fmtPct(ph, ha),
                Math.abs(pa - ph) < 0.05 ? 0 : (pa > ph ? -1 : 1), true});
    }

    private static String fmtPct(double p, int att) {
        return att == 0 ? "–" : String.format(new Locale("pl", "PL"), "%.1f%%", p);
    }

    private static String pct(int m, int a) {
        return a == 0 ? "" : "  (" + Math.round(100.0 * m / a) + "%)";
    }

    /** FT a-b (x%) dla rzutów wolnych, 3P … dla trójek, FG … (wszystkie rzuty z gry) dla rzutów za 2. */
    private static String shotLine(int[] sh, int p, int k) {
        int m, a; String lab;
        if (k == 0) { m = sh[p * 6]; a = sh[p * 6 + 1]; lab = "FT"; }
        else if (k == 4) { m = sh[p * 6 + 4]; a = sh[p * 6 + 5]; lab = "3P"; }
        else { m = sh[p * 6 + 2] + sh[p * 6 + 4]; a = sh[p * 6 + 3] + sh[p * 6 + 5]; lab = "FG"; }
        return lab + " " + m + "-" + a + " (" + Math.round(100.0 * m / Math.max(1, a)) + "%)";
    }

    /** Napis faulu osobistego na pasku: zwykłe faule (osobisty, przy rzucie, loose ball, take foul…) = FOUL. */
    private static String foulLabel(String type) {
        if (type.startsWith("Offensive")) return "OFFENSIVE FOUL";   // także szarża („Offensive Charge”)
        if (type.equals("Flagrant Foul Type 1")) return "FLAGRANT 1";
        if (type.equals("Flagrant Foul Type 2")) return "FLAGRANT 2";
        if (type.startsWith("Double")) return "DOUBLE FOUL";
        return "FOUL";
    }

    private static int inc(Map<String, Integer> m, String k) {
        int v = (m.containsKey(k) ? m.get(k) : 0) + 1;
        m.put(k, v);
        return v;
    }

    private static long parseWall(String s, long fallback) {
        try {
            if (s.matches(".*T\\d\\d:\\d\\dZ$")) s = s.replace("Z", ":00Z");
            return Instant.parse(s).toEpochMilli();
        } catch (Exception e) {
            return fallback;
        }
    }

    static String norm(String s) {
        if (s == null) return "";
        s = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace("ł", "l").replace("Ł", "L");
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }

    /** Ostatnia akcja z godziną ≤ w (−1 gdy przed pierwszą). */
    int indexAt(long w) {
        int lo = 0, hi = nPlays - 1, ans = -1;
        while (lo <= hi) {
            int m = (lo + hi) >>> 1;
            if (wall[m] <= w) { ans = m; lo = m + 1; } else hi = m - 1;
        }
        return ans;
    }

    /**
     * Od 4.02: faule techniczne przy przerwie g (w tym samym zatrzymaniu gry – przed przerwą albo tuż po niej,
     * przy niezmienionym zegarze meczu). Wtedy na ekranie zwykle trwa przepychanka/rozmowy z sędziami,
     * a nie blok reklamowy, więc tablica statystyk nie wjeżdża. Logika przerwy (panel) bez zmian.
     */
    boolean techAtGap(int g) {
        if (g < 0 || g >= nPlays) return false;
        for (int k = g; k >= 0 && period[k].equals(period[g]); k--) if (tech[k]) return true;
        if (g + 1 < nPlays)
            for (int k = g + 1; k < nPlays && period[k].equals(period[g + 1]); k++) if (tech[k]) return true;
        return false;
    }

    /** Pierwsza długa przerwa zaczynająca się na akcji ≥ from (−1 gdy brak). */
    int nextGap(int from) {
        for (int g : gaps) if (g >= from) return g;
        return -1;
    }

    /** Indeks gracza z panelu: drużyna + numer, a gdy brak – nazwisko. */
    int find(String teamId, String jersey, String name) {
        String last = name;
        int dot = name.indexOf(". ");
        if (dot >= 0) last = name.substring(dot + 2);
        last = norm(last);
        for (int i = 0; i < nPlayers; i++) {
            if (teamId != null && !teamId.equals(pTeam[i])) continue;
            if (pJersey[i].equals(jersey) && (last.isEmpty() || pLast[i].equals(last))) return i;
        }
        for (int i = 0; i < nPlayers; i++) {
            if (teamId != null && !teamId.equals(pTeam[i])) continue;
            if (pLast[i].equals(last)) return i;
        }
        return -1;
    }

    /** Ustala drużynę odczytu z panelu po numerach i nazwiskach. */
    String resolveTeam(TeamSnap s) {
        Map<String, Integer> votes = new HashMap<>();
        for (Map.Entry<String, String> e : s.names.entrySet()) {
            int i = find(null, e.getKey(), e.getValue());
            if (i >= 0) votes.put(pTeam[i], votes.containsKey(pTeam[i]) ? votes.get(pTeam[i]) + 1 : 1);
        }
        String best = null;
        int bv = 0;
        for (Map.Entry<String, Integer> e : votes.entrySet()) if (e.getValue() > bv) { bv = e.getValue(); best = e.getKey(); }
        return best;
    }

    /** Błąd dopasowania odczytu jednej drużyny do stanu po akcji i. */
    int error(int i, TeamSnap s) {
        int err = 0;
        for (Map.Entry<String, int[]> e : s.stats.entrySet()) {
            int p = find(s.teamId, e.getKey(), s.names.get(e.getKey()));
            if (p < 0) continue;
            int[] v = e.getValue();
            for (int k = 0; k < 4; k++) err += Math.abs(stats[i][p * 4 + k] - v[k]);
            boolean shouldOn = s.onJerseys.contains(e.getKey());
            if (on[i][p] != shouldOn) err += 2;
        }
        return err;
    }

    /**
     * Najwcześniejsza akcja z zakresu [from, to], której stan najlepiej pasuje do odczytu.
     * Zwraca {indeks, błąd} albo null.
     */
    int[] match(List<TeamSnap> snaps, int from, int to) {
        // Punkty decydują: zbiórki, asysty i faule bywają po meczu poprawiane w ESPN (inny zawodnik,
        // dopisana asysta), więc panel z transmisji może się od nich różnić przez resztę meczu.
        // Wybór: najmniejszy błąd punktów, potem pozostałych statystyk. Zwracany błąd:
        // 3 × błąd punktów + min(pozostałe, 2) → zgodne punkty i inne drobne różnice = 1–2 (akceptowalne),
        // 0 tylko przy pełnej zgodności.
        long bestKey = Long.MAX_VALUE;
        int bestI = -1, bestErr = 0;
        for (int i = Math.max(0, from); i <= Math.min(to, nPlays - 1); i++) {
            int pe = 0, oe = 0;
            for (TeamSnap s : snaps) {
                for (Map.Entry<String, int[]> e : s.stats.entrySet()) {
                    int p = find(s.teamId, e.getKey(), s.names.get(e.getKey()));
                    if (p < 0) continue;
                    int[] v = e.getValue();
                    pe += Math.abs(stats[i][p * 4] - v[0]);
                    for (int k = 1; k < 4; k++) oe += Math.abs(stats[i][p * 4 + k] - v[k]);
                    if (on[i][p] != s.onJerseys.contains(e.getKey())) oe += 2;
                }
            }
            long key = pe * 1000L + oe;
            if (key < bestKey) { bestKey = key; bestI = i; bestErr = pe * 3 + Math.min(oe, 2); }
        }
        return bestI < 0 ? null : new int[]{bestI, bestErr};
    }

    /** Drużyna, której statystyki/skład zmienią się najpierw po akcji idx (null gdy brak). */
    String nextChangeTeam(int idx) {
        for (int j = idx + 1; j < nPlays; j++) {
            for (int p = 0; p < nPlayers; p++) {
                if (on[j][p] != on[idx][p]) return pTeam[p];
                for (int k = 0; k < 4; k++) if (stats[j][p * 4 + k] != stats[idx][p * 4 + k]) return pTeam[p];
            }
        }
        return null;
    }

}

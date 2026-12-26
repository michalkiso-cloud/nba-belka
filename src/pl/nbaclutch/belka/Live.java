package pl.nbaclutch.belka;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tryb na żywo: synchronizacja z panelem statystyk League Pass + prowadzenie meczu według ESPN.
 * Belka nigdy nie wyprzedza nagrania – w razie wątpliwości zostaje w tyle.
 */
final class Live {
    private static Live inst;
    static synchronized Live get(Context c) { if (inst == null) inst = new Live(c.getApplicationContext()); return inst; }

    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private enum Mode { TRACK, SYNC, BREAK }
    private Mode mode = Mode.TRACK;
    private Pbp pbp;
    private String loadingFor;
    // od 4.24: po błędzie ESPN coraz rzadsze próby (wcześniej nawet co sekundę)
    static final long[] LOAD_RETRY_MS = {5000, 15000, 30000, 60000};
    private String loadFailedFor;
    private int loadFails;
    private long loadRetryAt;
    private long anchorPos = -1, anchorWall;
    private int anchorIdx;
    private long lastPos = -1, lastPosT;
    private long nextSyncAt;
    private int shownIdx = -2;
    private int breakIdx = -1;
    private boolean openedByUs;
    private long breakStartT;
    private int polls;
    private String status = "wyłączony";
    private boolean running;
    private boolean preGame;
    private boolean lastPosJump;
    private boolean userAbort;

    private static boolean userBusy() { return SystemClock.elapsedRealtime() - Keys.lastUserKeyT < 1500; }
    private long stableSince; // od kiedy nagranie leci spokojnie (bez przewijania, pauzy i pilota)
    static final long STABLE_MS = 10000;
    private long liveCheckAt;
    private boolean refining; // dokładna synchronizacja po pierwszym odczycie
    private long lastTabClick;
    private int predictedFor = -9;
    private long holdUntil;
    private int fails;

    /** Po nieudanej próbie: coraz dłuższa przerwa, po 3 porażkach stop do przewinięcia/nowego meczu. */
    private long retryDelay() {
        fails++;
        if (fails >= 4) return Long.MAX_VALUE / 4;
        return fails == 1 ? 15000 : fails == 2 ? 60000 : 180000; // szybka 1. ponowna próba (przerwa trwa)
    }

    private Live(Context c) { ctx = c; }

    String status() { return status; }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            try { step(); } catch (Throwable t) { status = "błąd: " + t; }
            h.postDelayed(this, 1000);
        }
    };

    void start() { if (!running) { running = true; h.post(tick); } }

    // od 4.24: numer bieżącej operacji na panelu – kroki zaplanowane przed cancelOps() już się nie wykonają
    private int opGen;

    private void later(Runnable r, long ms) {
        final int g = opGen;
        h.postDelayed(() -> { if (g == opGen) r.run(); }, ms);
    }

    /** Przerwij zaplanowane kroki (otwieranie panelu, klawisze, odczyty) – od 4.24. */
    private void cancelOps() {
        opGen++;
        if (pollR != null) h.removeCallbacks(pollR);
        pending.clear();
        refining = false;
        preGame = false;
        userAbort = false;
        switching = false;
        panelGoneSince = 0;
    }

    /** Po przewinięciu: pasek, kolejka i tablica dotyczą innego miejsca nagrania – ukryj od razu (od 4.24). */
    private void clearScreenInfo() {
        boardUntil = 0;
        finalShown = false;
        Belka.get(ctx).clearInfo();
    }

    /** Koniec sesji / zmiana meczu. */
    void reset() {
        cancelOps();
        closePanel();
        undoIdx = null; undoPos = null; // Guide nie może cofnąć do stanu poprzedniego meczu (4.24)
        boardUntil = 0; boardShownFor = -9;
        anchorPos = -1; mode = Mode.TRACK; shownIdx = -2; breakIdx = -1; lastPos = -1;
        nextSyncAt = 0;
        fails = 0;
        finalShown = false;
        rwPending = false; rwGaveUp = false;
        stableSince = SystemClock.elapsedRealtime();
        Belka.get(ctx).setLive(null);
    }

    private void step() {
        Belka b = Belka.get(ctx);
        if (!Prefs.live(ctx) || !Prefs.enabled(ctx)) { // od 4.24 także główny przełącznik „Belka”
            if (!"wyłączony".equals(status)) {
                status = "wyłączony";
                reset();
                if (Recorder.active()) { Recorder.log("disabled"); Recorder.stop(); }
            }
            return;
        }
        Espn.Lineup lineup = b.lineup();
        if (lineup == null || !b.sessionAlive()) {
            if (Recorder.active()) { Recorder.log("sessionEnd"); Recorder.stop(); }
            status = "czekam na mecz";
            if (anchorPos >= 0 || pbp != null) reset();
            if (liveSession) { liveSession = false; pbp = null; loadingFor = null; } // następnym razem sprawdź od nowa (może już „Full game”)
            if (BelkaService.virtual) BelkaService.setVirtual(false);
            rawZeroSince = 0;
            return;
        }
        if (pbp == null || !pbp.gameId.equals(lineup.game.id)) {
            boolean waitRetry = lineup.game.id.equals(loadFailedFor) && SystemClock.elapsedRealtime() < loadRetryAt;
            if (!lineup.game.id.equals(loadingFor) && !waitRetry) {
                loadingFor = lineup.game.id;
                pbp = null;
                reset();
                status = "pobieram przebieg meczu z ESPN…";
                final String gid = lineup.game.id;
                io.execute(() -> {
                    try {
                        Pbp p = Pbp.load(gid);
                        // rekordy pobieramy tylko dla zawodników, którzy w tym meczu zdobędą 20+ pkt (nic nie widać na ekranie)
                        final Espn.Lineup lu = Belka.get(ctx).lineup();
                        if (p.completed && p.finalPts != null && lu != null)
                            for (int q = 0; q < p.nPlayers; q++) if (p.finalPts[q] >= 20) Records.prefetch(gid, p.pid[q], lu.game.startMs);
                        // od 4.09: średnie z sezonu sprzed meczu – dla wszystkich zawodników meczu (pasek przy pierwszych/ostatnich punktach)
                        if (lu != null)
                            for (int q = 0; q < p.nPlayers; q++) Averages.prefetch(gid, p.pid[q], p.seasonYear, p.seasonType == 3, lu.game.startMs);
                        h.post(() -> {
                            if (!gid.equals(loadingFor)) return;
                            pbp = p;
                            loadFailedFor = null; loadFails = 0;
                            // bez wyciętych przerw: mecz trwa albo odtwarzacz ma pełną transmisję (dostępną
                            // do ok. 30 min po meczu, zanim pojawi się „Full game” z wyciętymi przerwami)
                            long dur = BelkaService.durationMs();
                            long span = p.nPlays > 1 ? p.wall[p.nPlays - 1] - p.wall[0] : 0;
                            boolean uncut = p.completed && dur > 0 && span > 0 && dur >= span - 5 * 60000;
                            liveSession = !p.completed || uncut;
                            liveRefreshAt = SystemClock.elapsedRealtime() + LIVE_REFRESH_MS;
                            status = (liveSession ? "mecz trwa – oglądanie z opóźnieniem, " : "przebieg meczu: ") + p.nPlays + " akcji";
                            startRecording();
                            Recorder.log("streamKind", "durationMs", dur, "gameSpanMs", span, "completed", p.completed, "uncut", liveSession);
                        });
                    } catch (Exception e) {
                        h.post(() -> {
                            if (!gid.equals(loadingFor)) return; // spóźniony błąd innego meczu
                            if (!gid.equals(loadFailedFor)) { loadFailedFor = gid; loadFails = 0; }
                            long d = LOAD_RETRY_MS[Math.min(loadFails++, LOAD_RETRY_MS.length - 1)];
                            loadRetryAt = SystemClock.elapsedRealtime() + d;
                            loadingFor = null;
                            status = "brak przebiegu meczu: " + e.getMessage() + " – ponowię za " + d / 1000 + " s";
                        });
                    }
                });
            }
            return;
        }
        // nagrywanie wznawia się także po chwilowym końcu sesji (np. Wstecz i powrót do tego samego meczu)
        if (Prefs.record(ctx) && !Recorder.active()) startRecording();
        if (liveSession) {
            // mecz w trakcie (transmisja z pełnymi przerwami): co kilkanaście sekund nowe akcje z ESPN
            liveRefresh();
            if (pbp.nPlays == 0) { status = "mecz trwa – czekam na pierwsze akcje w ESPN"; return; }
        }
        PanelA11y a = PanelA11y.instance;
        if (a == null) { A11yFix.ensure(ctx); status = "brak usługi ułatwień dostępu – " + A11yFix.last; return; }

        long now = SystemClock.elapsedRealtime();
        boolean playing = BelkaService.isPlaying();
        // transmisja na żywo: odtwarzacz stoi na pozycji 0 → własny zegar odtwarzania
        if (liveSession && !BelkaService.virtual) {
            long raw = BelkaService.rawPositionMs();
            if (playing && raw >= 0 && raw <= 2000) {
                if (rawZeroSince == 0) rawZeroSince = now;
                else if (now - rawZeroSince > 6000) {
                    BelkaService.setVirtual(true);
                    Recorder.log("virtualClock");
                    lastPos = -1; anchorPos = -1; nextSyncAt = 0;
                    if (mode != Mode.TRACK) { cancelOps(); closePanel(); mode = Mode.TRACK; }
                    handledSeekKeyT = Keys.lastSeekKeyT;
                }
            } else rawZeroSince = 0;
        }
        long pos = BelkaService.positionMs();
        if (pos < 0) return;
        // na własnym zegarze przewinięcia pilotem nie widać – po strzałkach / przewijaniu synchronizuj od nowa
        if (BelkaService.virtual && Keys.lastSeekKeyT > handledSeekKeyT && mode == Mode.TRACK) {
            handledSeekKeyT = Keys.lastSeekKeyT;
            if (rwPending) { rwPending = false; Recorder.log("liveRewindCancel"); } // przewijasz sam – pomiar kroku nieważny
            if (anchorPos >= 0) {
                anchorPos = -1; fails = 0; nextSyncAt = now + 2500;
                status = "przewinięto – ponowna synchronizacja";
                Recorder.log("virtualSeek");
                clearScreenInfo();
            }
        }

        // wykrycie przewinięcia
        if (lastPos >= 0) {
            long expected = lastPos + (playing ? now - lastPosT : 0);
            long jump = pos - expected;
            if (Math.abs(jump) > 4000 && now - ownSeekT < 6000) {
                // to przewinięcie zrobiła NBA Belka – nie reaguj
            } else if (Math.abs(jump) > 4000) {
                lastPosJump = true;
                Recorder.log("jump", "ms", jump, "mode", String.valueOf(mode));
                clearScreenInfo();
                if (mode == Mode.SYNC && !preGame) {
                    // trwa otwieranie panelu – dokończy się samo, potem ewentualnie ponowimy
                } else if (mode == Mode.BREAK || mode == Mode.SYNC) {
                    // przewinięto w trakcie przerwy/synchronizacji/czekania na rzut sędziowski – od nowa
                    cancelOps();
                    closePanel();
                    mode = Mode.TRACK;
                    anchorPos = -1;
                    fails = 0;
                    nextSyncAt = now + 2500;
                    status = "przewinięto – ponowna synchronizacja";
                } else if (anchorPos >= 0) {
                    // w obrębie tego samego fragmentu meczu (bez wyciętej przerwy) wystarczy przeliczyć czas
                    long np = anchorWall + (pos - anchorPos);
                    int g0 = pbp.nextGap(anchorIdx);
                    int seg = segmentStart(anchorIdx);
                    boolean inside = liveSession // w transmisji na żywo nic nie jest wycięte
                            || np >= pbp.wall[seg] - 3000 && (g0 < 0 || np < pbp.wall[g0] + 5000);
                    if (!inside) {
                        anchorPos = -1;
                        fails = 0;
                        nextSyncAt = now + 2500;
                        status = "przewinięto – ponowna synchronizacja";
                    } else {
                        status = "przewinięto o " + Math.round(jump / 1000.0) + " s";
                    }
                } else if (preGame || fails > 0) {
                    fails = 0;
                    nextSyncAt = now + 2500;
                }
            }
        }
        lastPos = pos; lastPosT = now;

        // „spokój”: nagranie gra, nikt nie przewija i nie używa pilota (przyciski odtwarzacza
        // widoczne, a nie wywołała ich NBA Belka) – dopiero wtedy wolno otwierać panel
        if (lastPosJump || !playing) stableSince = now;
        lastPosJump = false;
        if (now - Keys.lastUserKeyT < 1000) stableSince = now; // używasz pilota
        if (mode == Mode.TRACK && a.controlsVisible() && now - Keys.lastPressT > 6000) stableSince = now;
        boolean stable = now - stableSince >= STABLE_MS;
        if (!status.equals(lastLoggedStatus) || now - lastTickLog >= 5000) {
            lastTickLog = now;
            lastLoggedStatus = status;
            Recorder.log("tick", "playing", playing, "mode", String.valueOf(mode), "status", status, "stable", stable,
                    "shown", shownIdx, "anchorIdx", anchorPos >= 0 ? anchorIdx : -1);
        }

        if (mode != Mode.TRACK) return; // trwa synchronizacja/przerwa (kroki w osobnych zadaniach)

        // bezpiecznik: panel Stats otwarty ręcznie (nie przez NBA Belkę) = wymuszona synchronizacja.
        // Dwa kolejne odczyty, żeby nie złapać panelu, który właśnie zamykamy.
        // Jedna synchronizacja na jedno otwarcie; po niej panel zamyka się sam jak przy automacie.
        boolean open = a.isPanelOpen();
        if (!open) manualLatched = false;
        if (!openedByUs && !manualLatched && now - closedByUsT > 3000 && open) {
            if (++manualSeen >= 2) {
                manualSeen = 0;
                manualLatched = true;
                Recorder.log("manualSync");
                openedByUs = true; // po synchronizacji zamknij go jak własny
                fails = 0; nextSyncAt = 0;
                startSync(-1);
                return;
            }
        } else manualSeen = 0;

        if (anchorPos < 0) {
            if (now >= nextSyncAt && stable) startSync(-1);
            else if (!stable && now >= nextSyncAt) status = "czekam, aż nagranie poleci bez przewijania…";
            return;
        }
        // przesunięcie z ustawień nie dotyczy synchronizacji na rzucie sędziowskim (składy pojawiają się od razu)
        long pred = anchorWall + (pos - anchorPos) - (tipAnchor ? 0 : Prefs.OFFSET_S[Prefs.offset(ctx)] * 1000L);
        // mecz w trakcie: pilnuj zapasu względem transmisji na żywo (ESPN wpisuje akcje z opóźnieniem,
        // analizy wideo nawet 1–3 min) – za blisko → cofnij nagranie
        if (liveSession && !pbp.completed && stable && now - ownSeekT > 15000) {
            long lag = System.currentTimeMillis() - pred; // ile jesteś za rzeczywistym przebiegiem meczu
            if (lag < LIVE_MIN_LAG_MS && BelkaService.virtual) {
                // od 4.06: odtwarzacz nie przyjmuje skoku do pozycji – „naciskamy” ◀ i mierzymy efekt po synchronizacji
                if (rwGaveUp) status = "za blisko transmisji na żywo – cofnij ręcznie o 2–3 minuty";
                else { liveRewind(lag, now); return; }
            } else if (lag < LIVE_MIN_LAG_MS) {
                long back = LIVE_TARGET_LAG_MS - lag;
                ownSeekT = now;
                BelkaService.seekTo(pos - back);
                Recorder.log("liveBuffer", "lagMs", lag, "backMs", back);
                status = "za blisko transmisji na żywo – cofnięto o " + Math.round(back / 1000.0) + " s";
                return;
            }
        }
        // na żywo przerwy nie są wycięte: kolejna przerwa liczona od bieżącej akcji, bez panelu
        int g = pbp.nextGap(liveSession ? Math.max(anchorIdx, shownIdx) : anchorIdx);
        if (g >= 0 && pred >= pbp.wall[g] + 3000 && boardShownFor != g && Prefs.breakStats(ctx)) {
            // początek przerwy: tablica statystyk zespołów na 20 s, potem panel
            boardShownFor = g;
            show(g);
            Espn.Lineup bl = Belka.get(ctx).lineup();
            boolean techSkip = pbp.techAtGap(g); // od 4.02: faule techniczne w tym zatrzymaniu – bez tablicy
            if (techSkip) Recorder.log("boardSkipTech", "gap", g);
            if (bl != null && !techSkip) {
                Belka.get(ctx).showBreakStats(breakTitle(g), bl.game.away, bl.game.home,
                        pbp.boardRows(g, bl.game.away.id, bl.game.home.id),
                        pbp.lineAt(g, bl.game.away.id), pbp.lineAt(g, bl.game.home.id), BOARD_MS);
                boardUntil = now + BOARD_MS;
            }
        }
        if (now < boardUntil) { status = "przerwa – statystyki zespołów"; return; }
        if (g >= 0 && pred >= pbp.wall[g] + 15000 && !liveSession) {
            show(g);
            if (stable) startBreak(g);
            else status = "przerwa – czekam, aż skończysz przewijać";
            return;
        }
        // dolna granica: ostatnia akcja przed fragmentem (stan z chwili przerwy) – inaczej pierwsza akcja
        // po przerwie pokazywałaby się od razu po zaczepieniu (np. po naciśnięciu Guide)
        int idx = Math.max(segmentStart(anchorIdx) - 1, pbp.indexAt(pred)); // cofnięcie też działa
        if (g >= 0 && !liveSession) idx = Math.min(idx, g);
        show(idx);
        // koniec meczu: pełne statystyki ESPN do końca transmisji
        int last = pbp.nPlays - 1;
        // zapas: ESPN potrafi wpisać koniec meczu zanim w nagraniu padnie syrena, a synchronizacja
        // w 4. kwarcie mogła się trochę rozjechać – tablica dopiero FINAL_DELAY po wpisie „End Game”
        if (idx == last && pred >= pbp.wall[last] + FINAL_DELAY && !finalShown && pbp.completed) {
            finalShown = true;
            Espn.Lineup fl = Belka.get(ctx).lineup();
            if (fl != null) Belka.get(ctx).showBoard("KONIEC MECZU", fl.game.away, fl.game.home,
                    pbp.finalRows(fl.game.away.id, fl.game.home.id),
                    pbp.lineScore.get(fl.game.away.id), pbp.lineScore.get(fl.game.home.id), 0, true);
        } else if (finalShown && idx < last) {
            finalShown = false; // cofnięto nagranie przed koniec
            Belka.get(ctx).hideBreakStats();
        }
        status = "na żywo: " + pbp.period[Math.max(0, idx)];
        if (liveSession && !pbp.completed && pred > pbp.wall[last] + 30000)
            status = "na żywo: " + pbp.period[Math.max(0, idx)] + " – czekam na dane ESPN (blisko transmisji na żywo)";
    }

    // ---------------- mecz w trakcie (oglądanie z opóźnieniem) ----------------

    static final long LIVE_REFRESH_MS = 15000;
    static final long LIVE_MIN_LAG_MS = 100_000;    // bliżej niż 100 s za meczem → cofnięcie (4.07: przy ~50 s ESPN nie nadążał)
    static final long LIVE_TARGET_LAG_MS = 180_000; // …do 3 minut za meczem
    private boolean liveSession, liveLoading;
    // cofanie transmisji na żywo klawiszami (4.06)
    private boolean rwPending, rwGaveUp;
    private long rwLagBefore;
    private int rwPresses, rwKey;
    static final int RW_MAX_PRESSES = 24;
    static final long RW_GAP_MS = 400;

    /** Transmisja na żywo, za blisko meczu: naciśnij klawisz cofania tyle razy, by zapas wyniósł ok. 3 min, potem synchronizuj od nowa. */
    private void liveRewind(long lag, long now) {
        int key = Prefs.liveKey(ctx);
        long step = Prefs.liveStepMs(ctx);
        long back = LIVE_TARGET_LAG_MS - lag;
        int n = (int) Math.max(1, Math.min(RW_MAX_PRESSES, (back + step / 2) / step));
        // Michał (20.12): krótkie ◀ = 10 s; przytrzymanie = przewijanie 2x/4x/8x – dlatego tylko krótkie naciśnięcia
        StringBuilder cmd = new StringBuilder();
        for (int i = 0; i < n; i++) cmd.append("input keyevent ").append(key).append("; sleep 0.4; ");
        long dur = n * (RW_GAP_MS + 150) + 3000; // adb connect + naciśnięcia
        Keys.busyUntil = now + dur + 2000;
        if (!Keys.shell(ctx, cmd.toString())) {
            rwGaveUp = true;
            status = "za blisko transmisji na żywo – cofnij ręcznie o 2–3 minuty (Termux: " + Keys.lastError + ")";
            return;
        }
        ownSeekT = now;
        rwPending = true; rwLagBefore = lag; rwPresses = n; rwKey = key;
        anchorPos = -1; fails = 0; nextSyncAt = now + dur + 2000;
        stableSince = now + dur;
        clearScreenInfo();
        Recorder.log("liveRewind", "lagMs", lag, "backMs", back, "presses", n, "key", key, "stepMs", step);
        status = "za blisko transmisji na żywo – cofam o ok. " + Math.round(n * step / 1000.0) + " s";
    }

    /** Po synchronizacji: ile naprawdę cofnęło – zapamiętaj krok jednego naciśnięcia (albo zmień klawisz / poddaj się). */
    private void liveRewindMeasured(long lagNow) {
        rwPending = false;
        long got = lagNow - rwLagBefore;
        Recorder.log("liveRewindResult", "gotMs", got, "presses", rwPresses, "key", rwKey);
        if (got < 5000) {
            if (rwKey == 21) { Prefs.setLiveKey(ctx, 89); return; } // strzałka nie cofa – spróbuj klawisza przewijania
            Prefs.setLiveKey(ctx, 21);
            rwGaveUp = true;
            h.post(() -> android.widget.Toast.makeText(ctx, "NBA Belka: nie umiem cofnąć transmisji na żywo – cofnij ręcznie o 2–3 minuty",
                    android.widget.Toast.LENGTH_LONG).show());
            return;
        }
        long step = Math.max(2000, Math.min(120000, got / Math.max(1, rwPresses)));
        Prefs.setLiveStepMs(ctx, step);
    }
    private long rawZeroSince, handledSeekKeyT;
    private long liveRefreshAt;

    /** Pobierz świeży przebieg meczu i podmień go, zachowując punkt odniesienia (po numerze akcji ESPN). */
    private void liveRefresh() {
        long t = SystemClock.elapsedRealtime();
        if (liveLoading || t < liveRefreshAt || pbp == null || pbp.completed) return;
        liveLoading = true;
        liveRefreshAt = t + LIVE_REFRESH_MS;
        final String gid = pbp.gameId;
        io.execute(() -> {
            Pbp p = null;
            try { p = Pbp.load(gid); } catch (Exception ignored) { }
            final Pbp np = p;
            h.post(() -> {
                liveLoading = false;
                if (np == null || pbp == null || !gid.equals(pbp.gameId) || !liveSession) return;
                Pbp old = pbp;
                if (np.nPlays < old.nPlays - 5) return; // podejrzanie krótszy – pomiń
                int a2 = remap(old, np, anchorIdx), s2 = remap(old, np, shownIdx);
                if (anchorPos >= 0 && anchorIdx >= 0 && a2 < 0) { anchorPos = -1; nextSyncAt = 0; } // akcja zniknęła – od nowa
                anchorIdx = Math.max(0, a2);
                if (shownIdx >= 0) shownIdx = s2 >= 0 ? s2 : Math.min(shownIdx, np.nPlays - 1);
                if (boardShownFor >= 0) boardShownFor = remap(old, np, boardShownFor);
                pbp = np;
                Recorder.log("liveRefresh", "plays", np.nPlays, "completed", np.completed);
            });
        });
    }

    private static int remap(Pbp from, Pbp to, int idx) {
        if (idx < 0 || idx >= from.nPlays) return idx;
        String id = from.playId[idx];
        for (int k = Math.min(idx + 5, to.nPlays - 1); k >= 0; k--) if (id.equals(to.playId[k])) return k;
        for (int k = idx + 6; k < to.nPlays; k++) if (id.equals(to.playId[k])) return k;
        return -1;
    }

    // ---------------- wyświetlanie ----------------

    private void show(int idx) {
        if (idx != shownIdx) Recorder.log("show", "idx", idx, "playId", idx >= 0 && pbp != null ? pbp.playId[idx] : null);
        if (idx == shownIdx) return;
        int prev = shownIdx;
        shownIdx = idx;
        Belka b = Belka.get(ctx);
        Espn.Lineup base = b.lineup();
        if (base == null || idx < 0) return;
        // pasek zdarzeń: tylko przy zwykłym biegu meczu (nie po synchronizacji/przeskoku)
        if (prev >= 0 && idx > prev && idx - prev <= 12) {
            for (int i = prev + 1; i <= idx; i++) {
                for (String[] e : pbp.events[i] == null ? new java.util.ArrayList<String[]>() : pbp.events[i]) {
                    boolean miss = e.length >= 3 && "M".equals(e[2]);
                    if (miss && !Prefs.showMisses(ctx)) continue; // pudła – opcja
                    Espn.Team t = base.game.away.id.equals(e[0]) ? base.game.away : base.game.home;
                    String txt = e[1];
                    if (miss) {
                        Object[] mc = e.length >= 5 ? missCells(txt, e[3], e[4]) : null;
                        if (mc != null) b.event(t, cellsLog((String) mc[0], (java.util.List<String[]>) mc[1]), mc, null, null);
                        else b.event(t, txt);
                        continue;
                    }
                    if (e.length >= 7 && !e[4].isEmpty()) { avgEvent(b, t, e); continue; }
                    if (e.length >= 4) txt += Records.suffix(pbp.gameId, e[2], Integer.parseInt(e[3]));
                    b.event(t, txt);
                }
                if (i > 0) avgCross(b, base, i); // od 4.15: zbiórki/asysty przebijające średnią z sezonu (po pasku akcji)
            }
        }
        Espn.Lineup l = new Espn.Lineup();
        l.game = base.game;
        l.live = true;
        l.away = players(idx, base.game.away.id, base.away);
        l.home = players(idx, base.game.home.id, base.home);
        b.setLive(l, prev >= 0 && idx > prev && idx - prev <= 12);
    }

    // ---------------- od 4.09: średnie zawodnika z sezonu ----------------

    // 4.12: bez limitu „raz na 90 s” (Michał, 21.12.2026) – pasek średnich przy każdych pierwszych/ostatnich punktach

    /**
     * Kosz z rodzajem rzutu (e[4] = 1/2/3, e[5] = F pierwszy / L ostatni celny tego rodzaju w meczu, e[6] = stan zawodnika).
     * Pierwszy i ostatni celny (ostatni tylko w meczu zakończonym): od 4.14 jedna belka F1 – wartości z meczu (do tej chwili)
     * i pod nimi średnie z sezonu; przy ostatnim po chwili na zielono to, co powyżej średniej. Gdy punkty pierwszy raz przebijają średnią – błysk.
     */
    private void avgEvent(Belka b, Espn.Team t, String[] e) {
        String kind = e[4], fl = e[5];
        int[] v = new int[9];
        String[] parts = e[6].split(",");
        for (int i = 0; i < 9 && i < parts.length; i++) v[i] = Integer.parseInt(parts[i]);
        int pts = v[0], reb = v[1], ast = v[2];
        int scored = "1".equals(kind) ? 1 : "2".equals(kind) ? 2 : 3;
        String rec = Records.suffix(pbp.gameId, e[2], pts);
        double[] a = Averages.get(pbp.gameId, e[2]);
        if (a == null) { b.event(t, e[1] + rec); return; }
        double avgPts = Averages.perGame(a, 1);
        // błysk: te punkty pierwszy raz przebijają średnią (bez napisu – Michał, 21.12.2026)
        String flash = pts > avgPts && pts - scored <= avgPts ? pts + " PTS" : null;
        // od 4.20 (Michał): jedna belka – u góry wartości z meczu, pod cienką przezroczystą linią średnie z sezonu pod swoją kolumną.
        // Przebicie średniej punktów (raz na mecz): PTS/REB/AST/FG (albo PTS i 3P/FT) ze średnimi, PTS świeci, 10 s.
        // Każdy rzut za 3 / wolny: średnia 3P%/FT%; po przebiciu średniej punktów każdy kosz: średnia punktów pod PTS.
        if (flash != null && !crossed.add(pbp.gameId + "|" + e[2] + "|PTS")) flash = null;
        boolean crossedPts = crossed.contains(pbp.gameId + "|" + e[2] + "|PTS");
        boolean shot31 = !"2".equals(kind);
        double pc = shot31 ? Averages.pct(a, "3".equals(kind) ? 6 : 8) : Double.NaN;
        if (flash == null && !crossedPts && Double.isNaN(pc)) { b.event(t, e[1] + rec); return; }
        String name = e[1].substring(0, e[1].indexOf("  |"));      // „J. Collins  +2”
        java.util.List<String[]> cells = new java.util.ArrayList<>();
        String fg = "FG " + v[3] + "-" + v[4] + " (" + Math.round(100.0 * v[3] / Math.max(1, v[4])) + "%)";
        int m = "3".equals(kind) ? v[5] : v[7], at = "3".equals(kind) ? v[6] : v[8];
        String sl = shot31 ? ("3".equals(kind) ? "3P " : "FT ") + m + "-" + at + " (" + Math.round(100.0 * m / Math.max(1, at)) + "%)" : fg;
        String slAvg = shot31 ? (Double.isNaN(pc) ? "" : Averages.f1(pc) + "%") : "";
        if (flash != null && !shot31) {
            double fgPct = Averages.pct(a, 4);
            cells.add(new String[]{pts + " PTS", Averages.f1(avgPts), ""});
            cells.add(new String[]{reb + " REB", Averages.f1(Averages.perGame(a, 2)), ""});
            cells.add(new String[]{ast + " AST", Averages.f1(Averages.perGame(a, 3)), ""});
            cells.add(new String[]{fg, Double.isNaN(fgPct) ? "" : Averages.f1(fgPct) + "%", ""});
        } else {
            cells.add(new String[]{pts + " PTS", crossedPts ? Averages.f1(avgPts) : "", ""});
            if (flash == null) { // zwykły kosz: jak dotąd asysty i zbiórki od 5 (bez średnich)
                if (ast >= 5) cells.add(new String[]{ast + " AST", "", ""});
                if (reb >= 5) cells.add(new String[]{reb + " REB", "", ""});
            }
            cells.add(new String[]{sl, slAvg, ""});
        }
        if (!rec.isEmpty()) cells.add(new String[]{rec.replace("  |  ", ""), "", ""});
        Recorder.log("avgBar", "pid", e[2], "kind", kind, "flags", fl, "cross", flash != null);
        b.event(t, cellsLog(name, cells), new Object[]{name, cells, 0, avgLabel(), flash != null}, null, flash);
    }

    private String avgLabel() { return pbp.seasonType == 3 ? "PLAYOFF AVG" : "SEASON AVG"; }

    private static String cellsLog(String name, java.util.List<String[]> cells) {
        StringBuilder log = new StringBuilder(name);
        for (String[] c : cells) log.append("  |  ").append(c[0]).append(c[1].isEmpty() ? "" : " (AVG " + c[1] + ")");
        return log.toString();
    }

    /** Od 4.20: pudło za 3 / z wolnego – w belce z kolumnami ze średnią skutecznością z sezonu (null = zwykły pasek). */
    private Object[] missCells(String text, String pid, String typ) {
        if (!"3P".equals(typ) && !"FT".equals(typ)) return null;
        double[] a = Averages.get(pbp.gameId, pid);
        if (a == null) return null;
        double pc = Averages.pct(a, "3P".equals(typ) ? 6 : 8);
        int cut = text.indexOf("  |  ");
        if (Double.isNaN(pc) || cut < 0) return null;
        java.util.List<String[]> cells = new java.util.ArrayList<>();
        cells.add(new String[]{text.substring(cut + 5), Averages.f1(pc) + "%", ""});
        return new Object[]{text.substring(0, cut), cells, -1, avgLabel(), false};
    }

    /** Od 4.16: „  |  AVG 37.6%” – skuteczność za 3 / z wolnych z sezonu na końcu paska (pusty, gdy brak średnich). */
    private String pctAvg(String pid, String typ) {
        if (!"3P".equals(typ) && !"FT".equals(typ)) return "";
        double[] a = Averages.get(pbp.gameId, pid);
        if (a == null) return "";
        double pc = Averages.pct(a, "3P".equals(typ) ? 6 : 8);
        return Double.isNaN(pc) ? "" : "  |  AVG " + Averages.f1(pc) + "%";
    }

    /** Od 4.15: kto już przebił średnią w meczu (idMeczu|idZawodnika|PTS/REB/AST) – każda statystyka najwyżej raz na mecz. */
    private final java.util.Set<String> crossed = new java.util.HashSet<>();

    /**
     * Od 4.15 (Michał, 21.12.2026): zbiórka albo asysta, która pierwszy raz w meczu przebija średnią zawodnika z sezonu –
     * belka F1 (PTS, REB, AST z meczu do tej chwili i średnie), przebita liczba błyska w kolorze piłki. Procentów nie liczymy.
     */
    private void avgCross(Belka b, Espn.Lineup base, int i) {
        int[] was = pbp.stats[i - 1], now = pbp.stats[i];
        for (int p = 0; p < pbp.nPlayers; p++) {
            for (int k = 1; k <= 2; k++) {
                int before = was[p * 4 + k], after = now[p * 4 + k];
                if (after <= before) continue;
                double[] a = Averages.get(pbp.gameId, pbp.pid[p]);
                if (a == null) continue;
                double avg = Averages.perGame(a, k + 1);
                if (!(after > avg && before <= avg)) continue;
                String key = pbp.gameId + "|" + pbp.pid[p] + "|" + (k == 1 ? "REB" : "AST");
                if (!crossed.add(key)) continue;
                Espn.Team t = base.game.away.id.equals(pbp.pTeam[p]) ? base.game.away : base.game.home;
                int pts = now[p * 4], reb = now[p * 4 + 1], ast = now[p * 4 + 2];
                java.util.List<String[]> cells = new java.util.ArrayList<>();
                cells.add(new String[]{pts + " PTS", Averages.f1(Averages.perGame(a, 1)), ""});
                cells.add(new String[]{reb + " REB", Averages.f1(Averages.perGame(a, 2)), ""});
                cells.add(new String[]{ast + " AST", Averages.f1(Averages.perGame(a, 3)), ""});
                String name = pbp.pShort[p] + "  " + (k == 1 ? "REBOUND" : "ASSIST");
                Recorder.log("avgCross", "pid", pbp.pid[p], "stat", k == 1 ? "REB" : "AST");
                b.event(t, name + "  |  " + pts + " PTS  |  " + reb + " REB  |  " + ast + " AST", new Object[]{name, cells, k, avgLabel(), true},
                        null, cells.get(k)[0]);
            }
        }
    }

    /** Skład jak dotąd, ale w górnej części aktualna piątka na boisku (bez statystyk). */
    private List<Espn.Player> players(int idx, String teamId, List<Espn.Player> baseList) {
        List<Espn.Player> out = new ArrayList<>();
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (Espn.Player bp : baseList) {
            Espn.Player pl = new Espn.Player();
            pl.jersey = bp.jersey; pl.name = bp.name; pl.shortName = bp.shortName;
            int p = pbp.find(teamId, bp.jersey == null ? "" : bp.jersey, bp.shortName == null ? bp.name : bp.shortName);
            if (p >= 0) seen.add(p);
            pl.starter = p >= 0 && pbp.on[idx][p];
            if (pl.starter) out.add(pl); // tylko aktualna piątka
        }
        // ktoś na boisku, kogo nie było w składzie (rzadkie)
        for (int p = 0; p < pbp.nPlayers; p++) {
            if (!teamId.equals(pbp.pTeam[p]) || seen.contains(p) || !pbp.on[idx][p]) continue;
            Espn.Player pl = new Espn.Player();
            pl.jersey = pbp.pJersey[p];
            String sn = pbp.pShort[p];
            int dot = sn.indexOf(". ");
            pl.name = dot >= 0 ? sn.substring(dot + 2) : sn;
            pl.shortName = sn;
            pl.starter = true;
            out.add(pl);
        }
        Collections.sort(out, (x, y) -> Integer.compare(Espn.num(x.jersey), Espn.num(y.jersey)));
        return out;
    }

    // ---------------- otwieranie panelu ----------------

    private interface Done { void run(boolean ok); }

    // kolejność sposobów kliknięcia „Stats” (najpierw ten, który zadziałał ostatnio)
    // 7 = jak człowiek: strzałkami na „Stats” i OK
    private static final int[] VARIANTS = {7, 2, 1, 3, 0, 4, 5, 6};

    /** Ile razy z rzędu pokazujemy przyciski odtwarzacza bez skutku, zanim uznamy próbę za nieudaną (4.24; wcześniej bez końca). */
    static final int MAX_REVEALS = 3;
    private int reveals;

    private void openPanel(int attempt, Done done) {
        reveals = 0;
        PanelA11y a = PanelA11y.instance;
        if (a == null) { done.run(false); return; }
        if (a.isPanelOpen()) { done.run(true); return; } // np. otwarty ręcznie – czytamy od razu
        if (userBusy()) { userAbort = true; done.run(false); return; }
        if (a.controlsVisible()) { tryVariants(0, attempt, done); return; }
        if (!Keys.press(ctx, 19)) { status = "Termux nie przyjął polecenia: " + Keys.lastError; done.run(false); return; }
        waitControls(0, attempt, done);
    }

    private void waitControls(int n, int attempt, Done done) {
        later(() -> {
            PanelA11y b = PanelA11y.instance;
            if (b != null && b.controlsVisible()) tryVariants(0, attempt, done);
            else if (n < 6) waitControls(n + 1, attempt, done);
            else if (attempt < 2) openPanel(attempt + 1, done);
            else { status = "przyciski odtwarzacza widoczne na ekranie, ale nie widzę „Stats”"; done.run(false); }
        }, 500);
    }

    private void tryVariants(int k, int attempt, Done done) {
        PanelA11y a = PanelA11y.instance;
        if (a == null) { done.run(false); return; }
        if (userBusy()) { userAbort = true; done.run(false); return; }
        int best = Prefs.clickVariant(ctx);
        // kolejność: najpierw ostatnio skuteczny sposób, potem wszystkie pozostałe
        java.util.List<Integer> order = new java.util.ArrayList<>();
        if (best >= 0) order.add(best);
        for (int x : VARIANTS) if (x != best) order.add(x);
        if (k >= order.size()) { status = "nie udało się otworzyć „Stats” żadnym sposobem"; done.run(false); return; }
        int v = order.get(k);
        if (!a.controlsVisible()) {
            if (a.isPanelOpen()) { done.run(true); return; } // panel otworzył się z opóźnieniem
            if (reveals >= MAX_REVEALS) { status = "przyciski odtwarzacza się nie pokazują"; done.run(false); return; }
            reveals++;
            // przyciski schowały się – pokaż je ponownie i kontynuuj od tego samego sposobu
            Keys.press(ctx, 19);
            later(() -> tryVariants(k, attempt, done), 1500);
            return;
        }
        reveals = 0;
        if (v == 7) {
            final int vv7 = v;
            status = "otwieram panel (pilotem)";
            navigate(0, ok -> {
                if (!ok) { tryVariants(k + 1, attempt, done); return; }
                openedByUs = true;
                waitOpen(0, () -> { Prefs.setClickVariant(ctx, vv7); done.run(true); },
                        () -> tryVariants(k + 1, attempt, done));
            });
            return;
        }
        boolean sent = a.clickVariant("Stats", v);
        status = "otwieram panel (sposób " + v + (sent ? "" : ", odrzucony") + ")";
        openedByUs = true;
        final int vv = v;
        waitOpen(0, () -> { Prefs.setClickVariant(ctx, vv); done.run(true); },
                () -> tryVariants(k + 1, attempt, done));
    }

    /** Przesuwa fokus strzałkami na „Stats” i naciska OK (tylko gdy fokus jest dokładnie na „Stats”). */
    private void navigate(int step, Done done) { navigateTo("Stats", step, done); }

    /** Przesuwa fokus strzałkami na element z napisem label i naciska OK (tylko gdy fokus jest dokładnie na nim). */
    private void navigateTo(String label, int step, Done done) {
        PanelA11y a = PanelA11y.instance;
        if (a == null || step > 12) { done.run(false); return; }
        if (userBusy()) { userAbort = true; done.run(false); return; } // nie walczymy z pilotem
        android.graphics.Rect st = a.rectOf(label), f = a.focusedRect();
        if (st == null) { done.run(false); return; }
        if (f == null) { Keys.press(ctx, 19); later(() -> navigateTo(label, step + 1, done), 900); return; }
        boolean small = f.width() < 900 && f.height() < 500; // nie cały ekran / cały panel
        if (small && f.contains(st.centerX(), st.centerY())) {
            Keys.press(ctx, 23);
            done.run(true);
            return;
        }
        int key;
        if (!small) key = 19;                         // fokus na dużym obszarze – spróbuj wejść w elementy
        else if (f.bottom <= st.top) key = 20;        // fokus wyżej → w dół
        else if (f.top >= st.bottom) key = 19;        // fokus niżej → w górę
        else if (f.centerX() < st.centerX()) key = 22; // w prawo
        else key = 21;                                // w lewo
        Keys.press(ctx, key);
        later(() -> navigateTo(label, step + 1, done), 900);
    }

    /** Przełącza zakładkę drużyny: najpierw kliknięciem, a gdy nie zadziała – pilotem. Sprawdza efekt. */
    private void switchTab(String tab, String fromTeam, Done done) {
        PanelA11y a = PanelA11y.instance;
        if (a == null) { done.run(false); return; }
        a.click(tab);
        later(() -> {
            if (switched(fromTeam)) { done.run(true); return; }
            later(() -> {
            if (switched(fromTeam)) { done.run(true); return; }
            navigateTo(tab, 0, ok -> {
                if (!ok) { done.run(false); return; }
                later(() -> done.run(switched(fromTeam)), 1200);
            });
            }, 700);
        }, 600);
    }

    private boolean switched(String fromTeam) {
        PanelA11y a = PanelA11y.instance;
        Pbp.TeamSnap s = a == null ? null : a.read();
        if (s == null) return false;
        String t = pbp.resolveTeam(s);
        return t != null && !t.equals(fromTeam);
    }

    private void waitOpen(int n, Runnable ok, Runnable fail) {
        later(() -> {
            PanelA11y a = PanelA11y.instance;
            if (a != null && a.isPanelOpen()) ok.run(); // pusty panel (przed meczem) też się liczy
            else if (n < 5) waitOpen(n + 1, ok, fail);
            else fail.run();
        }, 500);
    }

    private long closedByUsT;
    private int manualSeen;
    private boolean manualLatched;

    private void closePanel() {
        if (openedByUs) Recorder.log("panelClose");
        PanelA11y a = PanelA11y.instance;
        if (a != null && openedByUs && a.isPanelOpen()) { a.click("CLOSE"); closedByUsT = SystemClock.elapsedRealtime(); }
        openedByUs = false;
    }

    /** Odczyt obu drużyn: bieżąca zakładka, przełączenie, druga zakładka. */
    private void readBoth(Done done, List<Pbp.TeamSnap> out) {
        PanelA11y a = PanelA11y.instance;
        if (a == null) { done.run(false); return; }
        Pbp.TeamSnap s1 = a.read();
        if (s1 == null) { done.run(false); return; }
        s1.teamId = pbp.resolveTeam(s1);
        out.add(s1);
        List<String> tabs = a.tabs();
        if (tabs.size() < 2) { done.run(true); return; }
        String other = null;
        for (String t : tabs) {
            String tid = teamIdForTab(t);
            if (tid != null && !tid.equals(s1.teamId)) other = t;
        }
        if (other == null) other = tabs.get(1);
        switchTab(other, s1.teamId, sw -> {
            PanelA11y b = PanelA11y.instance;
            Pbp.TeamSnap s2 = b == null ? null : b.read();
            if (s2 != null) {
                s2.teamId = pbp.resolveTeam(s2);
                if (s2.teamId != null && !s2.teamId.equals(s1.teamId)) out.add(s2);
            }
            done.run(true);
        });
    }

    private String teamIdForTab(String tab) {
        Espn.Lineup l = Belka.get(ctx).lineup();
        if (l == null) return null;
        for (Espn.Team t : new Espn.Team[]{l.game.away, l.game.home}) {
            if (Espn.teamMatches(t, tab)) return t.id;
        }
        return null;
    }

    // ---------------- synchronizacja ----------------

    /** gap = −1: pełna synchronizacja; inaczej szukamy tylko za przerwą gap. */
    private String lastLoggedStatus = "";
    private long lastTickLog;

    private void startRecording() {
        try {
            Espn.Lineup l = Belka.get(ctx).lineup();
            org.json.JSONObject hd = new org.json.JSONObject();
            hd.put("gameId", pbp.gameId);
            hd.put("game", l == null ? "" : l.game.label());
            hd.put("plays", pbp.nPlays);
            hd.put("offsetS", Prefs.OFFSET_S[Prefs.offset(ctx)]);
            hd.put("anchorN", Prefs.ANCHOR_N[Prefs.anchorN(ctx)]);
            hd.put("ptsOnly", Prefs.anchorPtsOnly(ctx));
            hd.put("skipStudio", Prefs.skipStudio(ctx));
            try { hd.put("version", ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName); } catch (Exception ignored) { }
            String nm = l == null ? null
                    : (l.game.away.abbr + "_" + l.game.home.abbr).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_]", "");
            Recorder.start(ctx, pbp.gameId, nm, hd);
        } catch (Exception ignored) { }
    }

    private void startSync(int gap) {
        Recorder.log("syncStart", "gap", gap);
        mode = Mode.SYNC;
        status = "synchronizacja z panelem statystyk…";
        openPanel(0, ok -> {
            if (!ok) { failSync(); return; }
            afterOpen(gap, 0);
        });
    }

    /** Panel otwarty: pusty = przed meczem (rzut sędziowski), inaczej dopasowanie do przebiegu ESPN. */
    private void afterOpen(int gap, int tries) {
        if (mode != Mode.SYNC) return;
        {
            PanelA11y pa = PanelA11y.instance;
            if (gap < 0 && pa != null && pa.read() == null && shownIdx >= 1 && tries < 3) {
                // mecz już trwał (coś było na belce) – panel po otwarciu bywa chwilę pusty, zanim się
                // wczyta; to nie jest studio przed meczem (NOP–LAL 15.12: Guide → „czeka na rzut sędziowski”)
                status = "czekam, aż panel się wczyta…";
                later(() -> afterOpen(gap, tries + 1), 1000);
                return;
            }
            if (gap < 0 && pa != null && pa.read() == null) {
                // pusty panel = przed meczem; skład pojawia się tuż po rzucie sędziowskim
                if (Prefs.skipStudio(ctx) && !BelkaService.virtual && !pbp.gameId.equals(searchedFor)) {
                    searchedFor = pbp.gameId;
                    searchStart = BelkaService.positionMs();
                    lastEmpty = searchStart;
                    firstFull = -1;
                    status = "szukam rzutu sędziowskiego…";
                    later(() -> probe(searchStart + SEARCH_STEP), 1500);
                    return;
                }
                waitTipoff();
                return;
            }
            final long posAtRead = BelkaService.positionMs();
            final List<Pbp.TeamSnap> snaps = new ArrayList<>();
            readBoth(ok2 -> {
                if (!ok2 || snaps.isEmpty()) { failSync(); return; }
                int from = gap < 0 ? 0 : gap + 1;
                int to = pbp.nPlays - 1;
                if (gap >= 0) { int ng = pbp.nextGap(gap + 1); if (ng >= 0) to = ng; }
                int[] m = pbp.match(snaps, from, to);
                if (m == null || m[1] > 3 * snaps.size()) { failSync(); return; }
                preGame = false;
                // zgrubnie: stan z panelu obowiązuje od akcji m[0] do następnej – nie wiemy, ile minęło.
                // Panel zostaje otwarty do najbliższej zmiany statystyk – wtedy wiemy dokładnie.
                anchor(m[0], posAtRead);
                show(m[0]);
                status = "synchronizacja dokładna – czekam na najbliższą akcję";
                mode = Mode.BREAK;
                refining = true;
                breakIdx = m[0];
                breakStartT = SystemClock.elapsedRealtime();
                polls = 0;
                beginWatch();
                pollBreak();
            }, snaps);
        }
    }

    // ---------------- szukanie rzutu sędziowskiego (przeskok przez studio) ----------------

    static final long SEARCH_STEP = 90000;
    private String searchedFor;
    private long searchStart, lastEmpty, firstFull = -1, ownSeekT;

    /** Przewija do pos, otwiera panel i sprawdza, czy są już składy. */
    private void probe(long pos) {
        if (mode != Mode.SYNC) return;
        if (firstFull < 0 && pos - searchStart > 45 * 60000) { endSearch(searchStart, "nie znalazłem rzutu sędziowskiego"); return; }
        ownSeekT = SystemClock.elapsedRealtime();
        if (!BelkaService.seekTo(pos)) { endSearch(searchStart, "nie mogę przewinąć nagrania"); return; }
        status = "szukam rzutu sędziowskiego… (" + pos / 60000 + " min)";
        // panel zostaje otwarty – przewijanie przez odtwarzacz działa także przy nim
        later(() -> {
            PanelA11y a0 = PanelA11y.instance;
            final boolean[] rechecked = {false};
            final Runnable[] self = new Runnable[1];
            self[0] = () -> {
                PanelA11y a = PanelA11y.instance;
                Pbp.TeamSnap s = a == null ? null : a.read();
                boolean full = s != null && s.onJerseys.size() >= 5;
                Recorder.log("probe", "seekTo", pos, "full", full, "rechecked", rechecked[0]);
                if (!full && !rechecked[0]) {
                    // pusto – sprawdź jeszcze raz za chwilę, panel czasem wczytuje się dłużej
                    rechecked[0] = true;
                    later(self[0], 1500);
                    return;
                }
                if (firstFull < 0) {
                    // faza 1: do przodu, aż pojawią się składy
                    if (!full) { lastEmpty = pos; probe(pos + SEARCH_STEP); return; }
                    firstFull = pos;
                    // składy już są – wróć o ten sam krok do ostatniego pustego panelu i tam czekaj
                    endSearch(lastEmpty, "wracam przed rzut sędziowski");
                    return;
                }
                if (!full) {
                    // faza 2: cofanie – pierwszy pusty panel = jesteśmy tuż przed rzutem sędziowskim; zostajemy
                    status = "jestem przed rzutem sędziowskim – czekam";
                    waitTipoff();
                    return;
                }
                long back = pos - 30000;
                if (back <= lastEmpty) {
                    // dalej już było pusto – wróć tam i czekaj
                    endSearch(lastEmpty, "wracam przed rzut sędziowski");
                } else {
                    probe(back);
                }
            };
            Runnable check = () -> later(self[0], 3000); // panel potrzebuje chwili na wczytanie po przewinięciu
            if (a0 != null && a0.isPanelOpen()) check.run();
            else openPanel(0, ok -> { if (ok) later(check, 2000); else endSearch(lastEmpty, "nie udało się otworzyć panelu"); });
        }, 3000);
    }

    /** Wraca do pos; panel zostaje otwarty i czeka na pojawienie się składów (rzut sędziowski). */
    private void endSearch(long pos, String msg) {
        ownSeekT = SystemClock.elapsedRealtime();
        BelkaService.seekTo(pos);
        status = msg;
        later(() -> {
            PanelA11y a = PanelA11y.instance;
            if (a != null && a.isPanelOpen()) { waitTipoff(); return; }
            closePanel();
            mode = Mode.TRACK;
            anchorPos = -1;
            fails = 0;
            nextSyncAt = SystemClock.elapsedRealtime();
            stableSince = SystemClock.elapsedRealtime() - STABLE_MS; // nasze przewinięcie – nie czekaj 10 s
        }, 2500);
    }

    /** Czeka z otwartym panelem na pojawienie się składów = rzut sędziowski (pierwszy wpis ESPN). */
    private void waitTipoff() {
        mode = Mode.SYNC;
        preGame = true;
        final long start = SystemClock.elapsedRealtime();
        final boolean[] sawEmpty = {false};
        status = "przed meczem – panel czeka na rzut sędziowski";
        Runnable r = new Runnable() {
            @Override public void run() {
                if (mode != Mode.SYNC) return;
                PanelA11y a = PanelA11y.instance;
                if (a == null || !a.isPanelOpen()) { preGame = false; failSync(); return; }
                Pbp.TeamSnap s = a.read();
                if (s != null && !sawEmpty[0]) {
                    // składy widoczne od razu – to nie jest moment rzutu; zwykła synchronizacja
                    closePanel(); preGame = false; mode = Mode.TRACK; anchorPos = -1;
                    nextSyncAt = SystemClock.elapsedRealtime(); return;
                }
                if (s == null) sawEmpty[0] = true;
                if (s == null) {
                    if (SystemClock.elapsedRealtime() - start > 20 * 60000) { closePanel(); mode = Mode.TRACK; anchorPos = -1; nextSyncAt = SystemClock.elapsedRealtime() + 60000; return; }
                    later(this, 700);
                    return;
                }
                long pos = BelkaService.positionMs();
                boolean zero = true;
                for (int[] v : s.stats.values()) for (int x : v) if (x != 0) zero = false;
                closePanel();
                preGame = false;
                mode = Mode.TRACK;
                if (!zero) { anchorPos = -1; nextSyncAt = SystemClock.elapsedRealtime() + 1000; return; } // przewinięto dalej
                anchor(0, pos - 350);
                tipAnchor = true;
                status = "zsynchronizowano na rzucie sędziowskim";
            }
        };
        later(r, 700);
    }

    /** Czy po akcji idx nikt nie ma jeszcze żadnej statystyki (początek meczu). */
    private boolean noStatsYet(int idx) {
        for (int v : pbp.stats[idx]) if (v != 0) return false;
        return true;
    }

    private boolean tipAnchor;

    /** Czy w nowym odczycie którakolwiek statystyka zawodnika spadła względem poprzedniego (sig z sig()). */
    static boolean anyDecrease(String prev, String now) {
        java.util.Map<String, int[]> a = parseSig(prev), b = parseSig(now);
        for (java.util.Map.Entry<String, int[]> e : a.entrySet()) {
            int[] x = e.getValue(), y = b.get(e.getKey());
            if (y == null) continue;
            for (int k = 0; k < Math.min(x.length, y.length); k++) if (y[k] < x[k]) return true;
        }
        return false;
    }

    /** Czy nowy odczyt różni się od poprzedniego tylko dopisanymi zawodnikami (wartości wspólnych bez zmian). */
    static boolean onlyAdded(String prev, String now) {
        java.util.Map<String, int[]> a = parseSig(prev), b = parseSig(now);
        if (b.size() <= a.size()) return false;
        for (java.util.Map.Entry<String, int[]> e : a.entrySet()) {
            int[] y = b.get(e.getKey());
            if (y == null || !java.util.Arrays.equals(e.getValue(), y)) return false;
        }
        return true;
    }

    private static java.util.Map<String, int[]> parseSig(String sig) {
        java.util.Map<String, int[]> m = new java.util.HashMap<>();
        if (sig == null) return m;
        java.util.regex.Matcher mt = java.util.regex.Pattern.compile("([^{ ,=]+)=(\\[[^\\]]*\\]|-?\\d+)").matcher(sig);
        while (mt.find()) {
            String[] parts = mt.group(2).replace("[", "").replace("]", "").split(",\\s*");
            int[] v = new int[parts.length];
            try { for (int i = 0; i < parts.length; i++) v[i] = Integer.parseInt(parts[i].trim()); } catch (Exception ex) { continue; }
            m.put(mt.group(1), v);
        }
        return m;
    }

    private void anchor(int idx, long pos) {
        Recorder.log("anchor", "idx", idx, "playId", pbp.playId[idx], "wall", pbp.wall[idx], "atPos", pos, "mode", String.valueOf(mode),
                "refining", refining, "status", status);
        fails = 0;
        tipAnchor = false; // każda inna synchronizacja – przesunięcie z ustawień działa
        anchorIdx = idx;
        anchorWall = pbp.wall[idx];
        anchorPos = pos;
        lastPos = BelkaService.positionMs();
        lastPosT = SystemClock.elapsedRealtime();
        shownIdx = -2;
        if (rwPending && BelkaService.virtual)
            liveRewindMeasured(System.currentTimeMillis() - (anchorWall - Prefs.OFFSET_S[Prefs.offset(ctx)] * 1000L));
    }

    private void failSync() {
        Recorder.log("syncFail", "status", status, "userAbort", userAbort);
        if (userAbort) {
            // przerwane, bo używasz pilota – to nie błąd; spróbujemy po 10 s spokoju
            userAbort = false;
            closePanel();
            mode = Mode.TRACK;
            refining = false;
            preGame = false;
            if (anchorPos < 0) nextSyncAt = SystemClock.elapsedRealtime();
            stableSince = SystemClock.elapsedRealtime();
            status = "przerwane – używasz pilota";
            return;
        }
        closePanel();
        mode = Mode.TRACK;
        anchorPos = -1;
        long d = retryDelay();
        nextSyncAt = SystemClock.elapsedRealtime() + d;
        status = status + (fails >= 4 ? " – wstrzymane (przewiń nagranie, by spróbować znowu)" : " – ponowię za " + (d < 60000 ? d / 1000 + " s" : d / 60000 + " min"));
    }

    // ---------------- przerwa ----------------

    private void startBreak(int g) {
        Recorder.log("breakStart", "gap", g, "playId", pbp.playId[g]);
        mode = Mode.BREAK;
        breakIdx = g;
        breakStartT = SystemClock.elapsedRealtime();
        polls = 0;
        status = "przerwa – czekam na wznowienie gry";
        openPanel(0, ok -> {
            if (!ok) { failSync(); return; }
            fails = 0;
            beginWatch();
            pollBreak();
        });
    }

    // porównanie panel–panel: zmiana = inny odczyt tej samej drużyny niż sekundę wcześniej
    private final java.util.Map<String, String> prevSig = new java.util.HashMap<>();
    private final java.util.Map<String, Long> prevT = new java.util.HashMap<>();
    private final java.util.Map<String, Integer> prevCount = new java.util.HashMap<>();
    private final java.util.Map<String, Object[]> pending = new java.util.HashMap<>();
    private int changes;
    private int startIdx;

    private void beginWatch() {
        switching = false;
        PTS_ONLY[0] = Prefs.anchorPtsOnly(ctx);
        prevSig.clear();
        prevT.clear();
        prevCount.clear();
        pending.clear();
        predictedFor = -9;
        holdUntil = 0;
        lastTabClick = SystemClock.elapsedRealtime();
        changes = 0;
        startIdx = breakIdx;
    }

    static final boolean[] PTS_ONLY = {false};

    private static String sig(Pbp.TeamSnap s) {
        java.util.TreeMap<String, String> t = new java.util.TreeMap<>();
        for (java.util.Map.Entry<String, int[]> e : s.stats.entrySet())
            t.put(e.getKey(), PTS_ONLY[0] ? String.valueOf(e.getValue()[0]) // tylko punkty
                    : java.util.Arrays.toString(e.getValue())); // PTS, REB, AST, PF; bez składu: zmiany zawodników się nie liczą
        return t.toString();
    }

    private Runnable pollR;
    private long lastKick, nextPollAt, panelGoneSince;
    private boolean switching;

    /** Panel się zmienił (zdarzenie ułatwień dostępu) – odczytaj go od razu zamiast czekać do pełnej sekundy. */
    void kick() {
        h.post(() -> {
            if (mode != Mode.BREAK || pollR == null || switching) return;
            long now = SystemClock.elapsedRealtime();
            // tylko PRZYSPIESZA odczyt: gdy najbliższy jest już za chwilę, nic nie zmieniaj
            // (zdarzenia z aplikacji NBA przychodzą bez przerwy – przesuwanie odczytu by go zagłodziło)
            if (now - lastKick < 300 || nextPollAt - now <= 200) return;
            lastKick = now;
            h.removeCallbacks(pollR);
            nextPollAt = now + 120;
            h.postDelayed(pollR, 120); // chwila na dorysowanie panelu
        });
    }

    private void pollBreak() {
        h.removeCallbacks(pollR);
        pollR = () -> {
            if (mode != Mode.BREAK) return;
            PanelA11y a = PanelA11y.instance;
            if (a != null && !a.isPanelOpen()) {
                // panel chwilowo niewidoczny (np. przerysowuje się po przełączeniu) – uznaj za zamknięty
                // dopiero, gdy nie ma go przez co najmniej 2 s
                long t0 = SystemClock.elapsedRealtime();
                if (panelGoneSince == 0) panelGoneSince = t0;
                if (t0 - panelGoneSince < 2000) { pollBreak(); return; }
            }
            if (a == null || !a.isPanelOpen()) {
                // panel nadal zamknięty przy drugim sprawdzeniu (np. zamknięty ręcznie)
                if (refining) { endRefine(); return; }
                endBreakFail();
                return;
            }
            if (refining && SystemClock.elapsedRealtime() - breakStartT > 90000) { endRefine(); return; }
            panelGoneSince = 0;
            Pbp.TeamSnap s = a.read();
            if (s != null) {
                s.teamId = pbp.resolveTeam(s);
                String key = s.teamId == null ? "?" : s.teamId;
                long nowT = SystemClock.elapsedRealtime();
                String now = sig(s);
                boolean partial = s.onJerseys.size() < 5
                        || (prevCount.containsKey(key) && s.stats.size() < prevCount.get(key));
                String prev = prevSig.get(key);
                Long pt = prevT.get(key);
                long age = pt == null ? 0 : nowT - pt;
                if (age > 8000) prev = null; // za stary odczyt – nie wiadomo, kiedy zaszła zmiana
                boolean confirmed = false;
                long detectPos = BelkaService.positionMs();
                Recorder.log("read", "team", key, "sig", now, "partial", partial, "changed", prev != null && !prev.equals(now));
                if (partial) {
                    // panel jeszcze się rysuje po przełączeniu – pomiń ten odczyt
                } else if (prev == null || prev.equals(now) || onlyAdded(prev, now)) {
                    // onlyAdded: poprzedni odczyt był niepełny (panel dopiero dorysowywał listę zawodników) –
                    // dopisani zawodnicy to nie akcja, tylko nowy punkt wyjścia (NOP–LAL 15.12, 3.87)
                    if (prev != null && !prev.equals(now)) Recorder.log("baseline", "team", key);
                    prevSig.put(key, now); prevT.put(key, nowT); prevCount.put(key, s.stats.size());
                    pending.remove(key);
                } else {
                    Object[] pd = pending.get(key);
                    if (pd != null && now.equals(pd[0])) {
                        // ten sam nowy stan w dwóch odczytach z rzędu = prawdziwa zmiana
                        // …chyba że coś spadło: w grze statystyki tylko rosną, więc spadek
                        // (np. zbiórka przepisana z jednego zawodnika na drugiego) = korekta, nie akcja
                        confirmed = !anyDecrease(prev, now);
                        if (!confirmed) Recorder.log("correction", "team", key);
                        detectPos = (Long) pd[1];
                        age = (Long) pd[2];
                        pending.remove(key);
                        prevSig.put(key, now); prevT.put(key, nowT); prevCount.put(key, s.stats.size());
                    } else {
                        pending.put(key, new Object[]{now, detectPos, age});
                    }
                }
                if (confirmed) {
                    Recorder.log("change", "team", key, "detectPos", detectPos, "ageMs", age, "n", changes + 1);
                    changes++;
                    int need = Prefs.ANCHOR_N[Prefs.anchorN(ctx)];
                    if (changes < need) {
                        // wcześniejsze zmiany mogą być korektą statystyk; punktem odniesienia jest N-ta
                        status = (refining ? "synchronizacja: " : "po przerwie: ") + changes + ". akcja, czekam na " + need + ".";
                        List<Pbp.TeamSnap> one = new ArrayList<>();
                        one.add(s);
                        int[] m1 = pbp.match(one, startIdx + 1, endOfRange(startIdx));
                        if (m1 != null && m1[1] <= 2) breakIdx = m1[0]; // tylko do wyboru zakładki
                    } else {
                        final long posAtRead = detectPos;
                        final long ageAtDetect = age;
                        final List<Pbp.TeamSnap> snaps = new ArrayList<>();
                        snaps.add(s);
                        Done finish = ok -> {
                            int[] m = pbp.match(snaps, startIdx + 1, endOfRange(startIdx));
                            if (m != null && m[1] <= 3 * snaps.size() && pbp.ft[m[0]]) {
                                // rzut wolny ma w ESPN niepewną godzinę – czekaj na następną akcję
                                breakIdx = m[0];
                                status = "rzut wolny – czekam na kolejną akcję";
                                pollBreak();
                                return;
                            }
                            if (m == null || m[1] > 0) {
                                // Zmiana pasuje dokładnie do stanu SPRZED przerwy: korekta statystyk albo akcja,
                                // którą ESPN zapisał przed wpisem przerwy (np. faul przy czasie na żądanie).
                                // To nie jest wznowienie gry – przyjmij nowy stan i czekaj dalej.
                                int[] back = pbp.match(snaps, Math.max(0, startIdx - 40), startIdx);
                                if (back != null && back[1] == 0) {
                                    Recorder.log("correction", "idx", back[0]);
                                    changes = 0;
                                    status = "korekta statystyk w przerwie – czekam dalej";
                                    pollBreak();
                                    return;
                                }
                            }
                            closePanel();
                            boolean wasRefining = refining;
                            refining = false;
                            if (m == null || m[1] > 3 * snaps.size()) {
                                if (wasRefining) { mode = Mode.TRACK; status = "na żywo (synchronizacja zgrubna)"; return; }
                                endBreakFail(); return;
                            }
                            // posAtRead = chwila wykrycia 2. zmiany; odczyt co 1 s → średnio ~0,5 s spóźnienia
                            // zmiana zaszła między poprzednim a tym odczytem – bierzemy środek
                            anchor(m[0], posAtRead - Math.max(500, ageAtDetect / 2));
                            shownIdx = startIdx; // akcje, które właśnie się wydarzyły, trafią na pasek
                            mode = Mode.TRACK;
                            status = (wasRefining ? "zsynchronizowano: " : "po przerwie: ") + pbp.period[m[0]];
                        };
                        // jedna drużyna dopasowana bez żadnej różnicy wystarczy – panel zamyka się od razu;
                        // druga zakładka tylko wtedy, gdy dopasowanie jest niepewne
                        int[] m1 = pbp.match(snaps, startIdx + 1, endOfRange(startIdx));
                        if (m1 != null && m1[1] == 0) finish.run(true);
                        else readOther(s, finish, snaps);
                        return;
                    }
                }
                // zakładka:
                //  • przed 1. akcją – szybko na zmianę (nie wiadomo, kto zagra),
                //  • po 1. akcji – drużyna, która według ESPN zagra jako następna, trzymana do 10 s,
                //  • potem znów szybko na zmianę.
                long t = SystemClock.elapsedRealtime();
                String want = null;
                String target = pbp.nextChangeTeam(breakIdx);
                if (changes >= 1 && target != null && predictedFor != breakIdx) {
                    predictedFor = breakIdx;
                    holdUntil = t + 10000;
                    want = target;
                } else if (t >= holdUntil && t - lastTabClick > 1500 && s.teamId != null) {
                    want = otherTeam(s.teamId);
                }
                if (s.teamId != null && pending.containsKey(s.teamId)) want = null; // potwierdź zmianę na tej zakładce
                if (want != null && !want.equals(s.teamId)) {
                    for (String tab : a.tabs()) if (want.equals(teamIdForTab(tab))) {
                        lastTabClick = t;
                        polls++;
                        switching = true;
                        switchTab(tab, s.teamId, sw -> { switching = false; pollBreak(); });
                        return;
                    }
                } else if (want != null) {
                    lastTabClick = t;
                }
            }
            polls++;
            if (SystemClock.elapsedRealtime() - breakStartT > 20 * 60000) { endBreakFail(); return; }
            pollBreak();
        };
        nextPollAt = SystemClock.elapsedRealtime() + 1000;
        h.postDelayed(pollR, 1000);
    }

    /** Pierwsza akcja fragmentu meczu (po poprzedniej długiej przerwie), w którym leży akcja idx. */
    static final long BOARD_MS = 20000;
    private int boardShownFor = -9;
    private boolean finalShown;
    static final long FINAL_DELAY = 15000;
    private long boardUntil;

    private String breakTitle(int g) {
        String p = pbp.period[g];             // np. „2Q 5:32”
        String clock = p.substring(p.indexOf(' ') + 1);
        String q = p.substring(0, p.indexOf(' '));
        boolean end = clock.startsWith("0.0") || clock.equals("0:00");
        return end ? "KONIEC " + q.replace("Q", ". KWARTY") : "PRZERWA  ·  " + q.replace("Q", ". kw.") + "  " + clock;
    }

    private int segmentStart(int idx) {
        int st = 0;
        for (int gp : pbp.gaps) if (gp < idx) st = gp + 1; else break;
        return st;
    }

    private String otherTeam(String teamId) {
        Espn.Lineup l = Belka.get(ctx).lineup();
        if (l == null) return null;
        return teamId.equals(l.game.away.id) ? l.game.home.id : l.game.away.id;
    }

    private int endOfRange(int from) {
        int ng = pbp.nextGap(from + 1);
        int end = ng >= 0 ? ng : pbp.nPlays - 1;
        // Pierwsza synchronizacja: stan z panelu bywa taki sam tuż przed przerwą i w jej trakcie
        // (np. kosz → przerwa na żądanie → zmiany), więc nagranie mogło już być ZA przerwą.
        // Dopuszczamy jeszcze jeden fragment – wygrywa dokładne dopasowanie (najmniejszy błąd).
        if (refining && ng >= 0) {
            int ng2 = pbp.nextGap(ng + 1);
            end = ng2 >= 0 ? ng2 : pbp.nPlays - 1;
        }
        return end;
    }

    /** Dokładna synchronizacja nie złapała akcji w minutę – zostajemy przy zgrubnej. */
    // ---------------- ręczne zgłoszenie wznowienia gry (przycisk Guide) ----------------

    private int[] undoIdx;      // {anchorIdx, gap}
    private long[] undoPos;     // {anchorWall, anchorPos, czas naciśnięcia}
    private String guideMsg = "";

    String guideStatus() { return guideMsg; }

    /** Krótkie naciśnięcie Guide: w przerwie = gra właśnie ruszyła; poza przerwą = otwórz panel i zsynchronizuj. */
    void guideShort() {
        Recorder.log("guideShort", "mode", String.valueOf(mode));
        h.post(() -> {
            if (pbp == null) { guideMsg = "Guide: brak danych meczu"; return; }
            long now = SystemClock.elapsedRealtime();
            if (mode == Mode.SYNC) { guideMsg = "Guide: synchronizacja już trwa"; return; }
            // bez przerwy (panel nie czeka na wznowienie) – Guide otwiera panel Stats i synchronizuje
            if (mode == Mode.TRACK && now >= boardUntil) {
                Recorder.log("guideSync");
                fails = 0; nextSyncAt = 0;
                guideMsg = "Guide: synchronizacja z panelem";
                startSync(-1);
                return;
            }
            int g;
            if (mode == Mode.BREAK && refining) { endRefine(); guideMsg = "Guide: zamknięto synchronizację na starcie"; return; }
            if (mode == Mode.BREAK) g = startIdx;
            else g = boardShownFor;                              // jeszcze wisi tablica statystyk
            long pos = BelkaService.positionMs();
            if (pos < 0 || g < 0) return;
            undoIdx = new int[]{anchorIdx, g};
            undoPos = new long[]{anchorWall, anchorPos, now};
            // pierwsza prawdziwa akcja po przerwie (bez zmian i czasów, które ESPN wpisuje jeszcze w przerwie)
            int r = -1;
            for (int i = g + 1; i < pbp.nPlays; i++) {
                if (pbp.events[i] != null || pbp.ft[i]) { r = i; break; }
                if (i > g + 1 && pbp.wall[i] - pbp.wall[g + 1] > 20000) { r = i; break; }
            }
            if (r < 0) r = Math.min(g + 1, pbp.nPlays - 1);
            cancelOps();
            boardUntil = 0;
            Belka.get(ctx).hideBreakStats();
            closePanel();
            // gra ruszyła teraz = zegar meczu wystartował od stanu z chwili przerwania (albo 12:00 / 5:00 w nowej kwarcie);
            // pierwsza akcja r pada po tylu sekundach, ile ubyło z zegara
            double start = clockSec(pbp.period[g]);
            int pg = periodNo(pbp.period[g]), pr = periodNo(pbp.period[r]);
            if (pr != pg) start = pr > 4 ? 300 : 720;
            double dt = start - clockSec(pbp.period[r]);
            if (Double.isNaN(dt) || dt < 0) dt = 4;
            if (dt > 90) dt = 90;
            anchor(r, pos + Math.round(dt * 1000));
            shownIdx = g;
            mode = Mode.TRACK;
            status = "wznowienie zgłoszone przyciskiem Guide";
            guideMsg = "Guide: wznowienie zgłoszone (przytrzymaj Guide, by cofnąć)";
        });
    }

    /** „2Q 5:32” → 332 s; „4Q 45.3” → 45.3 s. */
    private static double clockSec(String per) {
        try {
            String c = per.substring(per.indexOf(' ') + 1).trim();
            if (c.contains(":")) { String[] a = c.split(":"); return Integer.parseInt(a[0]) * 60 + Double.parseDouble(a[1]); }
            return Double.parseDouble(c);
        } catch (Exception e) { return Double.NaN; }
    }

    private static int periodNo(String per) {
        try { return Integer.parseInt(per.substring(0, per.indexOf('Q'))); } catch (Exception e) { return -1; }
    }

    /** Przytrzymanie Guide: cofnij przypadkowe zgłoszenie – panel wraca i czeka na wznowienie. */
    void guideLong() {
        Recorder.log("guideLong");
        h.post(() -> {
            if (undoIdx == null || pbp == null || SystemClock.elapsedRealtime() - undoPos[2] > 5 * 60000) {
                guideMsg = "Guide: nie ma czego cofać"; return;
            }
            anchorIdx = undoIdx[0];
            anchorWall = undoPos[0];
            anchorPos = undoPos[1];
            int g = undoIdx[1];
            undoIdx = null;
            if (g >= pbp.nPlays || anchorIdx >= pbp.nPlays) { anchorPos = -1; nextSyncAt = 0; guideMsg = "Guide: nie ma czego cofać"; return; }
            shownIdx = -2;
            show(g);
            startBreak(g);
            guideMsg = "Guide: cofnięto – panel znowu czeka na wznowienie";
        });
    }

    private void endRefine() {
        Recorder.log("refineEnd");
        refining = false;
        closePanel();
        mode = Mode.TRACK;
        status = "na żywo (synchronizacja zgrubna – dokładna przy najbliższej przerwie)";
    }

    /** Dołącza odczyt drugiej drużyny (pierwszy już jest). */
    private void readOther(Pbp.TeamSnap first, Done done, List<Pbp.TeamSnap> out) {
        PanelA11y a = PanelA11y.instance;
        if (a == null) { done.run(true); return; }
        String other = null;
        for (String t : a.tabs()) {
            String tid = teamIdForTab(t);
            if (tid != null && !tid.equals(first.teamId)) other = t;
        }
        if (other == null) { done.run(true); return; }
        switchTab(other, first.teamId, sw -> {
            PanelA11y b = PanelA11y.instance;
            Pbp.TeamSnap s2 = b == null ? null : b.read();
            if (s2 != null) {
                s2.teamId = pbp.resolveTeam(s2);
                if (s2.teamId != null && !s2.teamId.equals(first.teamId)) out.add(s2);
            }
            done.run(true);
        });
    }

    private void endBreakFail() {
        status = "nie wykryto wznowienia";
        failSync();
    }
}

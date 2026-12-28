package pl.nbaclutch.belka;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Logika belki: rozpoznanie meczu, pobranie składów, pokazywanie/ukrywanie nakładek. */
final class Belka {
    private static Belka inst;

    static synchronized Belka get(Context c) {
        if (inst == null) inst = new Belka(c.getApplicationContext());
        return inst;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final WindowManager wm;
    private final Map<String, Espn.Lineup> cache = new HashMap<>();

    // stan bieżącej sesji League Pass
    private boolean sessionAlive;
    private String curKey;          // tytuł|podtytuł
    private String curTitle, curSubtitle;
    private int curState = PlaybackState.STATE_NONE;
    private boolean wasPlaying;
    private Espn.Lineup lineup;
    private String status = "Czekam na mecz w League Pass";
    private int generation;

    private View bar, picker;
    private boolean previewMode;

    private final Runnable autoHide = this::hideBar;
    private final Runnable noMetadata = () -> {
        if (sessionAlive && curTitle == null && lineup == null && picker == null) {
            status = "League Pass nie podał tytułu – wybór meczu z listy";
            openPicker(LocalDate.now(), false);
        }
    };

    private Belka(Context c) {
        ctx = c;
        wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
    }

    String status() { return status; }

    // ================== tryb na żywo ==================

    private Espn.Lineup liveLineup;
    private android.widget.FrameLayout barWrap;

    Espn.Lineup lineup() { return lineup; }
    boolean sessionAlive() { return sessionAlive && !previewMode; }

    /** Nowy stan z trybu na żywo (null = wróć do zwykłego składu). */
    void setLive(Espn.Lineup l) { setLive(l, false); }

    /** normal = zwykły bieg meczu (nie synchronizacja/przeskok) – tylko wtedy podświetlamy zmiany zawodników. */
    void setLive(Espn.Lineup l, boolean normal) {
        main.post(() -> {
            if (!Prefs.enabled(ctx)) { liveLineup = null; return; } // wyłączona belka nie wraca przy następnej akcji (4.24)
            if (l != null) markSubs(liveLineup, l, normal && Tv.on(ctx));
            liveLineup = l;
            if (lineup == null || !sessionAlive) return;
            Espn.Lineup show = shown();
            if (bar != null && barWrap != null && bar.getTag() instanceof Espn.Lineup
                    && (((Espn.Lineup) bar.getTag()).live || show.live)) {
                barWrap.removeAllViews();
                barWrap.addView(buildContent(show));
                bar.setTag(show);
                bar.animate().setListener(null);
                bar.animate().cancel();
                bar.setAlpha(1f);
                main.removeCallbacks(autoHide);
            } else if (l != null) {
                main.removeCallbacks(autoHide);
                showBar(show);
            }
        });
    }

    /** A/B (od 3.79): kto właśnie wszedł na boisko – chwila wejścia (podświetlenie 5 s); przenosi trwające podświetlenia. */
    private static void markSubs(Espn.Lineup prev, Espn.Lineup now, boolean mark) {
        boolean same = prev != null && prev.game == now.game;
        markTeam(same ? prev.away : null, now.away, mark && same);
        markTeam(same ? prev.home : null, now.home, mark && same);
    }

    private static void markTeam(java.util.List<Espn.Player> prev, java.util.List<Espn.Player> now, boolean mark) {
        java.util.Map<String, Espn.Player> old = new java.util.HashMap<>();
        if (prev != null) for (Espn.Player p : prev) old.put(p.jersey + "|" + p.name, p);
        long t = android.os.SystemClock.uptimeMillis();
        java.util.List<Espn.Player> in = new java.util.ArrayList<>();
        for (Espn.Player p : now) {
            Espn.Player o = old.get(p.jersey + "|" + p.name);
            if (!p.starter) continue;
            if (o != null && o.starter) { if (t - o.subAt < EntriesView.SUB_MS) p.subAt = o.subAt; }
            // w trybie na żywo lista to sama piątka na boisku – wchodzący zwykle nie był w niej wcale (poprawka 3.83)
            else if (prev != null && !prev.isEmpty()) in.add(p);
        }
        // pełna wymiana piątki naraz to raczej przeskok niż zmiany – wtedy bez podświetlenia
        if (mark && in.size() < 5) for (Espn.Player p : in) p.subAt = t;
    }

    // ---------- pasek zdarzeń (kto zdobył punkty, asysty, bloki, faule) ----------

    private final java.util.ArrayDeque<Object[]> events = new java.util.ArrayDeque<>();
    private View ticker;
    private boolean tickerBusy;
    private final Runnable nextEv = this::nextEvent;

    void event(Espn.Team t, String text) { event(t, text, null, null, null); }

    /**
     * Od 4.09: extra = dodatkowy pasek ze średnimi z sezonu (nad paskiem; null = brak), hl = fragmenty tekstu podświetlane
     * po chwili na zielono (powyżej średniej), flash = fragment, który krótko błyska (przebicie średniej punktów).
     */
    void event(Espn.Team t, String text, Object cells, java.util.List<String> hl, String flash) {
        Recorder.log("ticker", "team", t.abbr, "text", text);
        main.post(() -> {
            if (!sessionAlive || !Prefs.enabled(ctx) || !canOverlay()) return;
            while (events.size() > 4) events.poll(); // nie zalegaj – liczy się bieżąca akcja
            events.add(new Object[]{t, text, cells, hl, flash});
            if (!tickerBusy) nextEvent();
        });
    }

    private int tickGen;

    private void nextEvent() {
        Object[] e = events.poll();
        if (e == null) {
            tickerBusy = false;
            final View v = ticker;
            if (v != null && v.getTag() instanceof Object[]) {
                // A/B: tekst się zwija, plakietka chowa za krawędź
                tvHideEvent(v, () -> {
                    if (ticker == v && !tickerBusy) { try { wm.removeView(v); } catch (Exception ignored) { } ticker = null; }
                });
            } else if (v != null) v.animate().alpha(0f).setDuration(300).withEndAction(() -> {
                if (ticker == v && !tickerBusy) { try { wm.removeView(v); } catch (Exception ignored) { } ticker = null; }
            }).start();
            return;
        }
        tickerBusy = true;
        if (ticker != null && ticker.getTag() instanceof Object[] && Tv.on(ctx)) {
            // A/B: stary pasek najpierw się chowa, potem wsuwa się nowy
            final View old = ticker;
            final int gen = tickGen;
            ticker = null;
            tvHideEvent(old, () -> {
                try { wm.removeView(old); } catch (Exception ignored) { }
                if (gen == tickGen && tickerBusy && ticker == null) showEvent(e);
            });
            return;
        }
        showEvent(e);
    }

    /** Szerokość tekstu paska (z pogrubionym nazwiskiem, gdy tekst ma spany). */
    private static float barWidth(android.widget.TextView tx, String text) {
        CharSequence cs = tx.getText();
        if (cs instanceof android.text.Spanned)
            return android.text.Layout.getDesiredWidth(cs, tx.getPaint());
        return tx.getPaint().measureText(text);
    }

    /** Paski w trakcie chowania – nie dostają już cienia (3.97). */
    private final java.util.Set<View> hidingRows = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    private void tvHideEvent(View v, Runnable end) {
        Object[] tag = (Object[]) v.getTag();
        View badge = (View) tag[0], tx = (View) tag[1];
        int dir = (Integer) tag[2];
        // 3.97: cień (elevation) jest liczony z obrysu całego paska, więc przy zwijaniu zostawał sam jako „poświata” –
        // gaśnie razem z początkiem chowania
        if (badge.getParent() instanceof View) {
            View row = (View) badge.getParent();
            hidingRows.add(row);
            row.animate().cancel();
            row.animate().setListener(null).z(0).setStartDelay(0).setDuration(120).start();
        }
        Tv.collapse(tx, () -> Tv.slideOut(badge, 0, dir, 0, end));
    }

    // ---------- od 4.09: pasek średnich, podświetlenie i błysk ----------

    static final int AVG_GREEN = 0xFF3DDC84, AVG_DARK = 0xFF0B1F12;

    /** Od 4.21 (Michał 22.12.2026, podgląd kreski-jasnosc): pionowe kreski między statystykami – 2 dp, 50% bieli, na całą wysokość. */
    static final int SEP_C = 0xB3FFFFFF; // 4.23: 70% bieli na próbę (Michał; 4.22 = 50%)
    static int SEP_W(float dens) { return Math.max(1, Math.round(dens)); } // 4.22: z powrotem 1 dp (Michał: cieńsze lepiej wyglądały)

    /**
     * Od 4.21: zwykły pasek – zamiast znaku „|” kawałki tekstu oddzielone pionowymi kreskami od góry do dołu belki.
     * Zwraca pudełko o stałej szerokości (getMinimumWidth), styl tekstu jak tx.
     */
    private android.widget.LinearLayout segBox(android.widget.TextView tx, String text, float s, float dens, int barH) {
        String[] parts = text.split("  \\|  ");
        android.widget.LinearLayout box = new android.widget.LinearLayout(ctx);
        box.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(12 * s), sepW = SEP_W(dens), total = 0;
        float size = tx.getTextSize();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                View sep = new View(ctx);
                sep.setBackgroundColor(SEP_C);
                box.addView(sep, new android.widget.LinearLayout.LayoutParams(sepW, barH));
                total += sepW;
            }
            CharSequence cs = Tv.partText(ctx, parts[i], i == 0);
            android.widget.TextView v = copyText(tx, cs, size);
            v.setGravity(Gravity.CENTER_VERTICAL);
            int pl = i == 0 ? tx.getPaddingLeft() : pad, pr = i == parts.length - 1 ? tx.getPaddingRight() : pad;
            v.setPadding(pl, 0, pr, 0);
            int w = (int) Math.ceil(android.text.Layout.getDesiredWidth(cs, v.getPaint())) + pl + pr + dp(2);
            box.addView(v, new android.widget.LinearLayout.LayoutParams(w, barH));
            total += w;
        }
        box.setMinimumWidth(total);
        return box;
    }

    /**
     * Od 4.20 (Michał 21.12.2026, podgląd srednie-jedna-belka-linia): część belki za plakietką w dwóch wierszach – u góry nazwisko
     * i wartości z meczu w kolumnach, pod cienką przezroczystą linią „SEASON AVG” i średnie z sezonu, każda pod swoją kolumną
     * (pusta, gdy brak). data = {nazwa, List<String[]{wartość, średnia}>, indeks świecącej wartości (−1 = brak), podpis, długo (Boolean)}.
     * Tło wierszy rysowane osobno (linia między nimi przezroczysta); styl tekstu jak tekst paska tx. Tag = świecąca wartość albo null.
     */
    @SuppressWarnings("unchecked")
    private android.widget.LinearLayout cellsBox(android.widget.TextView tx, Object[] data, float s, float dens, int barH, float rad) {
        boolean mat = Tv.mat(ctx), hc = Tv.hc(ctx), glass = Tv.glass(ctx), pill = mat || glass;
        java.util.List<String[]> cells = (java.util.List<String[]>) data[1];
        int fi = data.length > 2 && data[2] instanceof Integer ? (Integer) data[2] : -1;
        String label = data.length > 3 && data[3] instanceof String ? (String) data[3] : "SEASON AVG";
        int gap = Math.max(1, Math.round(2 * dens));
        int topH = Math.round((barH - gap) * 0.56f), botH = barH - gap - topH;
        float size = tx.getTextSize();
        int colPad = dp(10 * s), inPad = dp(4 * s), sepW = SEP_W(dens), endPad = dp(6 * s);
        int sepC = SEP_C; // 4.21: jednakowe kreski 2 dp, 50% bieli (Michał)

        android.widget.TextView name = copyText(tx, Tv.partText(ctx, (String) data[0], true), size);
        android.widget.TextView lab = copyText(tx, label, size * 0.66f);
        lab.setTextColor(Tv.m2(ctx) ? Tv.M2_LABEL : pill || hc ? 0xFFCAC4D0 : 0xFF9FB4C8);
        lab.setTypeface(Tv.m2(ctx) ? Tv.barFont(ctx, 600) : Tv.on(ctx) ? Tv.barFont(ctx, 700) : android.graphics.Typeface.DEFAULT_BOLD);
        lab.setLetterSpacing(0.04f);
        int nameW = (int) Math.ceil(Math.max(android.text.Layout.getDesiredWidth(name.getText(), name.getPaint()),
                lab.getPaint().measureText(label))) + tx.getPaddingLeft() + dp(8 * s);

        float[] rt = {0, Math.min(rad, topH), 0, 0}, rb = {0, 0, Math.min(rad, botH), 0};
        android.widget.LinearLayout top = new android.widget.LinearLayout(ctx), bot = new android.widget.LinearLayout(ctx);
        for (android.widget.LinearLayout r : new android.widget.LinearLayout[]{top, bot}) {
            r.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, 0, endPad, 0);
        }
        top.setBackground(glass ? Tv.glassPanel(dens, rt, 0) : pill ? Tv.flat(Tv.mSurf(ctx), rt) : Tv.panel(ctx, 0xE6, dens, rt));
        bot.setBackground(glass ? Tv.glassPanel(dens, rb, 0) : pill ? Tv.flat(Tv.mSurf(ctx), rb) : Tv.panel(ctx, 0xE6, dens, rb));
        name.setPadding(tx.getPaddingLeft(), 0, 0, 0);
        lab.setPadding(tx.getPaddingLeft(), 0, 0, 0);
        name.setGravity(Gravity.CENTER_VERTICAL);
        lab.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(name, new android.widget.LinearLayout.LayoutParams(nameW, topH));
        bot.addView(lab, new android.widget.LinearLayout.LayoutParams(nameW, botH));
        int total = nameW + endPad;
        android.widget.TextView mark = null;
        for (int i = 0; i < cells.size(); i++) {
            String[] c = cells.get(i);
            android.widget.TextView v = copyText(tx, Tv.partText(ctx, c[0], false), size);
            v.setPadding(inPad, 0, inPad, 0);
            String avgText = c.length > 1 && c[1] != null ? c[1] : "";
            android.widget.TextView a = copyText(tx, avgText, size * 0.85f);
            a.setTypeface(Tv.m2(ctx) ? Tv.barFont(ctx, 500) : Tv.on(ctx) ? Tv.barFont(ctx, 600) : android.graphics.Typeface.DEFAULT_BOLD);
            if (Tv.m2(ctx)) a.setTextColor(Tv.M2_AVG);
            a.setGravity(Gravity.CENTER);
            int w = (int) Math.ceil(Math.max(android.text.Layout.getDesiredWidth(v.getText(), v.getPaint()) + 2 * inPad, a.getPaint().measureText(avgText))) + 2 * colPad;
            for (android.widget.LinearLayout r : new android.widget.LinearLayout[]{top, bot}) {
                View sep = new View(ctx);
                sep.setBackgroundColor(sepC);
                r.addView(sep, new android.widget.LinearLayout.LayoutParams(sepW, r == top ? topH : botH));
            }
            android.widget.FrameLayout vc = new android.widget.FrameLayout(ctx);
            vc.addView(v, new android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            top.addView(vc, new android.widget.LinearLayout.LayoutParams(w, topH));
            bot.addView(a, new android.widget.LinearLayout.LayoutParams(w, botH));
            total += sepW + w;
            if (i == fi) mark = v;
        }
        android.widget.LinearLayout box = new android.widget.LinearLayout(ctx);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.addView(top, new android.widget.LinearLayout.LayoutParams(total, topH));
        android.widget.LinearLayout.LayoutParams blp = new android.widget.LinearLayout.LayoutParams(total, botH);
        blp.topMargin = gap; // cienka przezroczysta linia między wierszami
        box.addView(bot, blp);
        box.setTag(mark);
        box.setMinimumWidth(total);
        return box;
    }

    private android.widget.TextView copyText(android.widget.TextView tx, CharSequence text, float sizePx) {
        android.widget.TextView v = new android.widget.TextView(ctx);
        v.setText(text);
        v.setTextColor(tx.getCurrentTextColor());
        v.setTypeface(tx.getTypeface());
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizePx);
        v.setFontFeatureSettings(tx.getFontFeatureSettings());
        if (tx.getShadowRadius() > 0) v.setShadowLayer(tx.getShadowRadius(), tx.getShadowDx(), tx.getShadowDy(), tx.getShadowColor());
        v.setIncludeFontPadding(false);
        v.setMaxLines(1);
        return v;
    }

    /** Podświetlenie / błysk wartości w kolumnie (tło bg, napis fg, bez cienia); on = false przywraca. */
    private static void cellMark(android.widget.TextView v, boolean on, int bg, int fg, float dens) {
        Object st = v.getTag();
        if (st == null) { st = new Object[]{v.getCurrentTextColor(), v.getShadowRadius(), v.getShadowDx(), v.getShadowDy(), v.getShadowColor()}; v.setTag(st); }
        Object[] o = (Object[]) st;
        if (on) {
            v.setBackground(Tv.flat(bg, new float[]{3 * dens, 3 * dens, 3 * dens, 3 * dens}));
            v.setTextColor(fg);
            v.setShadowLayer(0, 0, 0, 0);
        } else {
            v.setBackground(null);
            v.setTextColor((Integer) o[0]);
            if ((Float) o[1] > 0) v.setShadowLayer((Float) o[1], (Float) o[2], (Float) o[3], (Integer) o[4]);
        }
    }

    /** Zielone tło pod fragmentami tekstu paska (on = false zdejmuje). */
    private static void greenParts(android.widget.TextView tx, java.util.List<String> parts, boolean on) {
        colorParts(tx, parts, on, AVG_GREEN, AVG_DARK);
    }

    /** Tło w kolorze bg i napis fg pod fragmentami tekstu paska (on = false zdejmuje). */
    private static void colorParts(android.widget.TextView tx, java.util.List<String> parts, boolean on, int bg, int fg) {
        CharSequence cur = tx.getText();
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(cur);
        if (!on) {
            for (Object o : sb.getSpans(0, sb.length(), AvgSpan.class)) sb.removeSpan(o);
            for (Object o : sb.getSpans(0, sb.length(), AvgFg.class)) sb.removeSpan(o);
        } else {
            String str = sb.toString();
            for (String p : parts) {
                int i = str.indexOf("  " + p);
                if (i < 0) continue;
                i += 2;
                sb.setSpan(new AvgSpan(bg), i, i + p.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new AvgFg(fg), i, i + p.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        tx.setText(sb);
    }
    private static final class AvgSpan extends android.text.style.BackgroundColorSpan { AvgSpan(int c) { super(c); } }
    private static final class AvgFg extends android.text.style.ForegroundColorSpan { AvgFg(int c) { super(c); } }

    /**
     * Kolor błysku (Michał, 21.12.2026, 4.11): jak podświetlenie zmian (3.87) – kolor piłki #EE6730 z prawie czarnym napisem,
     * jednakowo dla każdej drużyny (4.10 w kolorze stroju – przy ciemnych strojach niewidoczny).
     */
    static int[] flashColors(Espn.Team t) {
        return new int[]{EntriesView.SUB_BG, EntriesView.SUB_TXT};
    }

    private void showEvent(Object[] e) {
        Espn.Team t = (Espn.Team) e[0];
        boolean tv = Tv.on(ctx), tvB = Tv.b(ctx), m2 = Tv.m2(ctx);
        float s = Prefs.TSIZE_SCALE[Prefs.tSize(ctx)];
        android.widget.LinearLayout row = Tv.round(ctx) && !Tv.hc(ctx) ? new PillRow(ctx) : new android.widget.LinearLayout(ctx); // 4.01: pastylka jednym tłem
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        android.widget.TextView badge = new android.widget.TextView(ctx);
        badge.setText(t.abbr);
        badge.setTextColor(t.textColor);
        badge.setTypeface(tv || m2 ? Tv.barFont(ctx, 800) : android.graphics.Typeface.DEFAULT_BOLD);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18 * s * (tv ? Tv.TEXT_K : 1f));
        if (m2) badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, (e.length > 2 && e[2] instanceof Object[] ? 21 : 19) * s); // Figtree szersza od Roboto Condensed
        badge.setGravity(Gravity.CENTER);
        float dens = ctx.getResources().getDisplayMetrics().density;
        boolean mat = Tv.mat(ctx), hc = Tv.hc(ctx), glass = Tv.glass(ctx), pill = mat || glass, plain = Tv.style(ctx) == 0;
        // od 4.14 (wariant F1): kosz ze średnimi z sezonu – kolumny „mecz / AVG średnia”, belka wyższa
        final Object[] cellsData = e.length > 2 && e[2] instanceof Object[] ? (Object[]) e[2] : null;
        int barH = dp((pill ? (cellsData != null ? 52 : 36) : (cellsData != null ? 46 : 32)) * s);
        float rad = pill ? barH / 2f : hc ? 0 : 3 * dens; // fazowana tabliczka z zaokrąglonymi rogami (od 3.78); Material: pastylka
        if (pill) {
            // Material (3.93), szkło (4.00): wspólna ciemna „pastylka”, w niej plakietka w kolorze stroju z odstępem 4 dp
            int in = dp(4 * s);
            // od 4.01 ciemne/szklane tło całego paska rysuje PillRow jednym kształtem; plakietka ma tylko kolorową pastylkę
            badge.setBackground(new android.graphics.drawable.InsetDrawable(
                    Tv.teamBadge(ctx, t, dens, new float[]{rad - in, rad - in, rad - in, rad - in}), in, in, 0, in));
            // 3.95 (Michał): przed zaokrągleniem z każdej strony odstęp szerokości litery „L”
            int pr = (barH - 2 * in) / 2, lw = Math.round(badge.getPaint().measureText("L"));
            badge.setPadding(in + pr + lw, 0, pr + lw, 0);
        } else {
            badge.setBackground(Tv.teamBadge(ctx, t, dens, new float[]{rad, 0, 0, rad}));
            badge.setPadding(dp(12 * s), 0, dp(12 * s), 0);
        }
        if (t.textColor == 0xFFFFFFFF && !mat && !hc) badge.setShadowLayer(2, 0, dens, 0x99000000); // też szkło
        row.addView(badge, new android.widget.LinearLayout.LayoutParams(-2, barH));
        android.widget.TextView tx = new android.widget.TextView(ctx);
        tx.setText((String) e[1]);
        tx.setTextColor(Tv.nameColor(ctx));
        if (pill) ((PillRow) row).setPill(glass ? Tv.glassPanel(dens, new float[]{rad, rad, rad, rad}, 0)
                : Tv.flat(Tv.mSurf(ctx), new float[]{rad, rad, rad, rad}), badge, tx);
        else tx.setBackground(tvB && plain
                ? Uniforms.withAccent(Uniforms.bevelDark(0xE6, dens, new float[]{0, rad, rad, 0}), t.color, dens, false, 0, (int) rad)
                : Tv.panel(ctx, 0xE6, dens, new float[]{0, rad, rad, 0}));
        if (!mat && !hc) tx.setShadowLayer(1, 0, dens, 0xFF000000);
        tx.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18 * s * (tv ? Tv.TEXT_K : 1f));
        tx.setGravity(Gravity.CENTER_VERTICAL);
        int wgt = Prefs.tWeight(ctx);
        tx.setTypeface(wgt == 0 ? android.graphics.Typeface.DEFAULT
                : wgt == 1 ? android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                : android.graphics.Typeface.DEFAULT_BOLD);
        if (tv) {
            tx.setTypeface(Tv.barFont(ctx, wgt == 0 ? 400 : wgt == 1 ? 500 : 700));
            tx.setFontFeatureSettings("tnum");
            tx.setText(Tv.barText(ctx, (String) e[1]));
            if (hc) tx.setTypeface(Tv.barFont(ctx, wgt == 2 ? 700 : 600)); // kontrast: o stopień grubsza
            if (!mat && !hc) tx.setShadowLayer(3.5f * dens, 0, 2f * dens, 0xFF000000); // od 3.83 (3.82: 2,5/1,5): wyraźniejszy cień (Michał: „jakby go nie było”)
        }
        if (m2) { // Material 2 (4.25): własny układ czcionek, niezależny od ustawień „Animacja” i „czcionka”
            tx.setTypeface(Tv.barFont(ctx, 800));
            tx.setFontFeatureSettings("tnum");
            tx.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18 * s);
            tx.setText(Tv.partText(ctx, (String) e[1], true));
        }
        tx.setMaxLines(1);
        tx.setHorizontallyScrolling(false);
        tx.setIncludeFontPadding(false);
        tx.setPadding(dp(14 * s), 0, dp(16 * s), 0);
        // szerokość wyliczona z tekstu (z zapasem), żeby nic nie było obcinane;
        // gdy tekst nie mieści się na ekranie – mniejsza czcionka
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        float badgeW = badge.getPaint().measureText(t.abbr) + badge.getPaddingLeft() + badge.getPaddingRight();
        int maxText = (int) (screenW * 0.96f - badgeW);
        float tw = barWidth(tx, (String) e[1]) + tx.getPaddingLeft() + tx.getPaddingRight() + dp(6);
        if (cellsData == null && tw > maxText) { // 4.17: belka z kolumnami ma własny pomiar niżej
            float k = maxText / tw;
            tx.setTextSize(TypedValue.COMPLEX_UNIT_PX, tx.getTextSize() * k);
            tw = barWidth(tx, (String) e[1]) + tx.getPaddingLeft() + tx.getPaddingRight() + dp(6);
        }
        View txv = tx;
        final java.util.List<android.widget.TextView> hlViews = new java.util.ArrayList<>();
        android.widget.TextView ptsView = null;
        if (cellsData != null) {
            // 4.20: plakietka na całą wysokość; tło za nią (pastylka) tylko do jej prawej krawędzi, wiersze mają własne tło
            if (pill) ((PillRow) row).setPill(glass ? Tv.glassPanel(dens, new float[]{rad, 0, 0, rad}, 0)
                    : Tv.flat(Tv.mSurf(ctx), new float[]{rad, 0, 0, rad}), badge, badge);
            android.widget.LinearLayout box = cellsBox(tx, cellsData, s, dens, barH, rad);
            // 4.17: stała szerokość z pomiaru (okno nakładki z WRAP_CONTENT mierzone jest najpierw wąsko)
            int bw = box.getMinimumWidth();
            if (bw > maxText) { // nie mieści się na ekranie – mniejsza czcionka (jak zwykły pasek)
                tx.setTextSize(TypedValue.COMPLEX_UNIT_PX, tx.getTextSize() * maxText / (float) bw);
                box = cellsBox(tx, cellsData, s * maxText / (float) bw, dens, barH, rad);
                bw = box.getMinimumWidth();
            }
            ptsView = (android.widget.TextView) box.getTag();
            row.addView(box, new android.widget.LinearLayout.LayoutParams(bw, barH));
            txv = box;
        } else if (((String) e[1]).contains("  |  ")) {
            // 4.21: kawałki z pionowymi kreskami na całą wysokość (zamiast „|”)
            android.widget.LinearLayout box = segBox(tx, (String) e[1], s, dens, barH);
            int bw = box.getMinimumWidth();
            if (bw > maxText) {
                tx.setTextSize(TypedValue.COMPLEX_UNIT_PX, tx.getTextSize() * maxText / (float) bw);
                box = segBox(tx, (String) e[1], s * maxText / (float) bw, dens, barH);
                bw = box.getMinimumWidth();
            }
            box.setBackground(tx.getBackground());
            if (pill) ((PillRow) row).setPill(glass ? Tv.glassPanel(dens, new float[]{rad, rad, rad, rad}, 0)
                    : Tv.flat(Tv.mSurf(ctx), new float[]{rad, rad, rad, rad}), badge, box);
            row.addView(box, new android.widget.LinearLayout.LayoutParams(bw, barH));
            txv = box;
        } else row.addView(tx, new android.widget.LinearLayout.LayoutParams((int) Math.ceil(tw), barH));

        if (ticker != null) { try { wm.removeView(ticker); } catch (Exception ignored) { } ticker = null; }
        int pos = Prefs.posFor(ctx, curFeed);
        int dir = pos == 0 ? -1 : 1; // pasek na górze wysuwa się z góry, na dole – z dołu
        View win = row;
        if (tvB) {
            // B: cień pod paskiem – okno większe o margines na cień (od strony środka ekranu)
            Tv.shadow(row, rad, 0, false);
            android.widget.FrameLayout f = new android.widget.FrameLayout(ctx);
            f.setClipChildren(true);
            f.setPadding(dp(8), dir < 0 ? 0 : dp(8), dp(8), dir < 0 ? dp(8) : 0);
            f.addView(row);
            win = f;
            final android.widget.LinearLayout r0 = row;
            // 4.16: w stylach z pastylką (Material, szkło) bez cienia – na TV widoczny jako ciemna poświata przy zaokrągleniu (Michał)
            if (!pill) row.postDelayed(() -> { if (!hidingRows.contains(r0)) r0.setElevation(4 * dens); }, 560);
        }
        if (tv) win.setTag(new Object[]{badge, txv, dir});
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        // gdy składy są na dole, zdarzenia idą na górę – i odwrotnie
        lp.gravity = (pos == 0 ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
        // od 3.80: pasek na dole podniesiony o 1% wysokości ekranu (Michał, 12.12)
        if (pos != 0) lp.y = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.01f);
        if (tvB) lp.flags |= WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        try {
            if (tv) {
                wm.addView(win, lp);
                ticker = win;
                Tv.slideIn(badge, 0, dir, 0, null);
                Tv.reveal(txv, 170);
            } else {
                win.setAlpha(0f);
                wm.addView(win, lp);
                ticker = win;
                win.animate().alpha(1f).setDuration(250).start();
            }
        } catch (Exception exc) { tickerBusy = false; return; }
        // na końcu wyświetlania na zielono to, co powyżej średniej (4.09; od 4.14 komórki F1);
        // błysk punktów przy przebiciu średniej (bez napisu, od 4.11 w kolorze piłki)
        @SuppressWarnings("unchecked") final java.util.List<String> hl = e.length > 3 ? (java.util.List<String>) e[3] : null;
        final String flash = e.length > 4 ? (String) e[4] : null;
        final View shownWin = win;
        final android.widget.TextView pv = ptsView;
        if (flash != null) {
            java.util.List<String> one = java.util.Collections.singletonList(flash);
            final int[] fc = flashColors(t);
            // 4.19 (Michał): w belce z kolumnami przebita liczba świeci na pomarańczowo cały czas (jak zmiana w składach), bez migania
            if (pv != null) main.postDelayed(() -> { if (ticker == shownWin) cellMark(pv, true, fc[0], fc[1], dens); }, 500);
            else for (int k = 0; k < 4; k++) {
                final boolean on = k % 2 == 0;
                main.postDelayed(() -> { if (ticker == shownWin) colorParts(tx, one, on, fc[0], fc[1]); }, 700 + k * 260L);
            }
        }
        if (cellsData != null && !hlViews.isEmpty())
            main.postDelayed(() -> { if (ticker == shownWin) for (android.widget.TextView v : hlViews) cellMark(v, true, AVG_GREEN, AVG_DARK, dens); },
                    flash != null ? 2900 : 3000);
        else if (hl != null && !hl.isEmpty())
            main.postDelayed(() -> { if (ticker == shownWin) greenParts(tx, hl, true); }, flash != null ? 2900 : 3000);
        // 4.18: belka ze średnimi (przebicie średniej) dłużej – 10 s (Michał: nie zdążał przeczytać); pozostałe jak dotąd
        boolean longShow = cellsData != null && cellsData.length > 4 && Boolean.TRUE.equals(cellsData[4]); // przebicie średniej
        main.postDelayed(nextEv, longShow ? 10000 : events.isEmpty() ? 6000 : 3500);
    }

    // ---------- tablica statystyk zespołów na przerwie ----------

    private View breakBoard;
    private final Runnable hideBoard = this::hideBreakStats;

    void showBreakStats(String title, Espn.Team away, Espn.Team home, java.util.List<Object[]> rows,
                        java.util.List<String> lineA, java.util.List<String> lineH, long ms) {
        showBoard(title, away, home, rows, lineA, lineH, ms, true); // od 3.91 jak na koniec meczu, od 3.92 z wynikiem kwartami do przerwy
    }

    /** Tablica statystyk; lineA/lineH = wynik kwartami (koniec meczu, od 3.92 też przerwa), compact = mniejsze wiersze. */
    void showBoard(String title, Espn.Team away, Espn.Team home, java.util.List<Object[]> rows,
                   java.util.List<String> lineA, java.util.List<String> lineH, long ms, boolean compact) {
        Recorder.log("board", "title", title);
        main.post(() -> {
            if (!sessionAlive || !Prefs.enabled(ctx) || !canOverlay()) return;
            hideBreakStats();
            float sd = ctx.getResources().getDisplayMetrics().density;
            int st = Tv.style(ctx); boardStyle = st;
            android.widget.FrameLayout root = new android.widget.FrameLayout(ctx);
            android.widget.LinearLayout box = new android.widget.LinearLayout(ctx);
            box.setOrientation(android.widget.LinearLayout.VERTICAL);
            if (st == 0) root.setBackgroundColor(0xB0070B14); // półprzezroczyste – mecz widać pod spodem
            else {
                // 3.99: tablica w stylu paska – Material: ciemna karta z dużym zaokrągleniem; kontrast: czarna, kanciasta;
                // 4.00 szkło: szklana karta na ciemnym podbiciu (bez rozmycia tła tekst byłby nieczytelny)
                float r = st == 1 || st == 3 ? 22 * sd : 0;
                box.setBackground(st == 3 ? Tv.glassPanel(sd, new float[]{r, r, r, r}, 0xA6101418)
                        : Tv.flat(st == 1 ? Tv.M_CARD : Tv.HC_BG, new float[]{r, r, r, r}));
                int p = (int) (18 * sd);
                box.setPadding(p, (int) (14 * sd), p, (int) (14 * sd));
            }
            int colL = (int) (230 * sd), colV = (int) (120 * sd), rowH = (int) ((compact ? 20 : 25) * sd);
            float fBig = compact ? 14 : 16, fSub = compact ? 12.5f : 14;
            android.widget.TextView t = boardText(title, 15, boardSub(), false);
            t.setPadding(0, 0, 0, (int) (6 * sd));
            box.addView(t, new android.widget.LinearLayout.LayoutParams(colL + 2 * colV, -2));
            android.widget.LinearLayout head = new android.widget.LinearLayout(ctx);
            head.addView(new View(ctx), new android.widget.LinearLayout.LayoutParams(colL, 1));
            head.addView(teamHead(away, sd), new android.widget.LinearLayout.LayoutParams(colV, (int) (38 * sd)));
            head.addView(teamHead(home, sd), new android.widget.LinearLayout.LayoutParams(colV, (int) (38 * sd)));
            if (lineA != null && lineH != null) {
                // wynik kwartami: Q1 Q2 Q3 Q4 (OT) razem
                for (int side = 0; side < 2; side++) {
                    java.util.List<String> q = side == 0 ? lineA : lineH;
                    Espn.Team tm = side == 0 ? away : home;
                    android.widget.LinearLayout lr = new android.widget.LinearLayout(ctx);
                    lr.setGravity(Gravity.CENTER_VERTICAL);
                    android.widget.TextView nm = boardText(tm.abbr, fBig + 2, 0xFFFFFFFF, true);
                    nm.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    nm.setPadding((int) (12 * sd), 0, 0, 0);
                    int qw = (colL + 2 * colV - (int) (90 * sd)) / Math.max(1, q.size());
                    lr.addView(nm, new android.widget.LinearLayout.LayoutParams((int) (90 * sd), (int) (28 * sd)));
                    for (int k = 0; k < q.size(); k++) {
                        boolean tot = k == q.size() - 1;
                        android.widget.TextView c = boardText(q.get(k), tot ? fBig + 4 : fBig + 1, tot || st != 0 ? 0xFFFFFFFF : 0xFFDDE3EC, tot);
                        if (tot) c.setTypeface(st == 0 ? android.graphics.Typeface.DEFAULT_BOLD : Tv.barFont(ctx, 700));
                        lr.addView(c, new android.widget.LinearLayout.LayoutParams(qw, (int) (28 * sd)));
                    }
                    box.addView(lr);
                }
                View sp = new View(ctx);
                box.addView(sp, new android.widget.LinearLayout.LayoutParams(1, (int) (8 * sd)));
            }
            box.addView(head);
            for (int k = 0; k < rows.size(); k++) {
                Object[] r = rows.get(k);
                boolean sub = (Boolean) r[4];
                int better = (Integer) r[3];
                android.widget.LinearLayout row = new android.widget.LinearLayout(ctx);
                row.setGravity(Gravity.CENTER_VERTICAL);
                if (!sub) {
                    if (st == 1 || st == 3) row.setBackground(Tv.flat(0x14FFFFFF, new float[]{8 * sd, 8 * sd, 8 * sd, 8 * sd}));
                    else row.setBackgroundColor(st == 2 ? 0x24FFFFFF : 0x1AFFFFFF);
                }
                android.widget.TextView l = boardText((String) r[0], sub ? fSub : fBig, sub ? boardSub() : 0xFFFFFFFF, false);
                l.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                l.setPadding((int) ((sub ? 26 : 12) * sd), 0, 0, 0);
                row.addView(l, new android.widget.LinearLayout.LayoutParams(colL, rowH));
                row.addView(val((String) r[1], better == -1, sub, sub ? fSub : fBig), new android.widget.LinearLayout.LayoutParams(colV, rowH));
                row.addView(val((String) r[2], better == 1, sub, sub ? fSub : fBig), new android.widget.LinearLayout.LayoutParams(colV, rowH));
                box.addView(row);
            }
            root.addView(box, new android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            try {
                root.setAlpha(0f);
                wm.addView(root, lp);
                breakBoard = root;
                root.animate().alpha(1f).setDuration(300).start();
                if (ms > 0) main.postDelayed(hideBoard, ms); // ms ≤ 0: do końca transmisji
            } catch (Exception ignored) { }
        });
    }

    /** Wartość w tablicy; lepsza pogrubiona z pomarańczowym znacznikiem jak w statystykach meczu. */
    private View val(String v, boolean best, boolean sub, float size) {
        android.widget.TextView t = boardText(best ? v + " ◂" : v + "   ", size,
                best || boardStyle != 0 && !sub ? 0xFFFFFFFF : (sub ? boardSub() : 0xFFDDE3EC), best);
        if (best) {
            android.text.SpannableString sp = new android.text.SpannableString(v + " ◂");
            sp.setSpan(new android.text.style.ForegroundColorSpan(0xFFFF8A3D), v.length() + 1, v.length() + 2, 0);
            t.setText(sp);
            t.setTypeface(boardStyle == 0 ? android.graphics.Typeface.DEFAULT_BOLD : Tv.barFont(ctx, 700));
        }
        t.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        t.setPadding(0, 0, (int) (10 * ctx.getResources().getDisplayMetrics().density), 0);
        return t;
    }

    void hideBreakStats() {
        main.removeCallbacks(hideBoard);
        final View v = breakBoard;
        breakBoard = null;
        if (v != null) v.animate().alpha(0f).setDuration(300).withEndAction(() -> {
            try { wm.removeView(v); } catch (Exception ignored) { }
        }).start();
    }

    /** Styl tablicy (0 dotychczasowy, 1 Material, 2 kontrast) – ustalany przy jej tworzeniu. */
    private int boardStyle;

    /** Kolor tekstu pomocniczego (tytuł, podwiersze): w kontraście jaśniejszy. */
    private int boardSub() { return boardStyle == 2 ? 0xFFD0D0D0 : boardStyle == 1 ? 0xFFC9C5CE : boardStyle == 3 ? 0xFFD8DEE8 : 0xFFB8C4D6; }

    private android.widget.TextView boardText(String s, float sp, int color, boolean bold) {
        android.widget.TextView t = new android.widget.TextView(ctx);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (boardStyle != 0) {
            // Material / kontrast: ta sama Roboto Condensed co pasek; kontrast o stopień grubszy
            t.setTypeface(Tv.barFont(ctx, bold ? 700 : boardStyle == 2 ? 600 : 500));
            t.setFontFeatureSettings("tnum");
            if (boardStyle == 3) t.setShadowLayer(3 * ctx.getResources().getDisplayMetrics().density, 0, ctx.getResources().getDisplayMetrics().density, 0xC0000000);
        } else if (bold) t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        return t;
    }

    private View teamHead(Espn.Team tm, float sd) {
        android.widget.TextView t = boardText(tm.abbr, 20, tm.textColor, true);
        t.setTypeface(boardStyle == 0 ? android.graphics.Typeface.DEFAULT_BOLD : Tv.barFont(ctx, 800));
        float r = boardStyle == 1 || boardStyle == 3 ? 19 * sd : 0; // Material i szkło: pastylka
        t.setBackground(Tv.teamBadge(ctx, tm, sd, r > 0 ? new float[]{r, r, r, r} : null)); // od 3.91 jak plakietka na belce, od 3.99 wg stylu i lustra
        t.setPadding(0, 0, 0, 0);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private void clearTicker() {
        tickGen++;
        events.clear();
        main.removeCallbacks(nextEv);
        tickerBusy = false;
        if (ticker != null) { try { wm.removeView(ticker); } catch (Exception ignored) { } ticker = null; }
    }

    /** Pasek zdarzeń z kolejką i tablica statystyk znikają od razu (przewinięcie nagrania, od 4.24). */
    void clearInfo() {
        clearTicker();
        hideBreakStats();
    }

    private Espn.Lineup shown() {
        return liveLineup != null && lineup != null && liveLineup.game == lineup.game ? liveLineup : lineup;
    }

    // ================== zdarzenia z usługi ==================

    private String curFeed;

    String feed() { return curFeed != null ? curFeed : Prefs.lastFeed(ctx); }

    void onSession(String title, String subtitle, String feed, int state) {
        main.post(() -> {
            if (feed != null && !feed.isEmpty() && !feed.equals(curFeed)) {
                curFeed = feed;
                Prefs.setLastFeed(ctx, feed);
                if (bar != null && lineup != null) refreshStyle();
            }
            handleSession(title, subtitle, state);
        });
    }

    void onSessionEnded() {
        main.post(() -> {
            sessionAlive = false;
            curFeed = null;
            curKey = curTitle = curSubtitle = null;
            lineup = null;
            liveLineup = null;
            clearTicker();
            hideBreakStats();
            wasPlaying = false;
            generation++;
            main.removeCallbacks(noMetadata);
            if (!previewMode) hideBar();
            closePicker();
            status = "Czekam na mecz w League Pass";
        });
    }

    private void handleSession(String title, String subtitle, int state) {
        if (!Prefs.enabled(ctx)) { hideBar(); return; }
        sessionAlive = true;
        previewMode = false;
        curState = state;
        if (title != null && !title.trim().isEmpty()) {
            String key = title + "|" + subtitle;
            if (!key.equals(curKey)) {
                curKey = key;
                curTitle = title;
                curSubtitle = subtitle;
                lineup = null;
                wasPlaying = false;
                hideBar();
                clearInfo(); // tablica „KONIEC MECZU” / pasek poprzedniego meczu (4.24)
                main.removeCallbacks(noMetadata);
                resolve(key, title, subtitle);
            }
        } else if (lineup == null) {
            main.removeCallbacks(noMetadata);
            if (isPlaying(state)) main.postDelayed(noMetadata, 8000);
        }
        updateVisibility();
    }

    private static boolean isPlaying(int s) {
        return s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING;
    }

    private void updateVisibility() {
        if (lineup == null || !sessionAlive || !Prefs.enabled(ctx)) return;
        boolean playing = isPlaying(curState);
        int secs = Prefs.MODE_SECONDS[Prefs.mode(ctx)];
        if (liveLineup != null && shown() == liveLineup) {
            main.removeCallbacks(autoHide);
            showBar(liveLineup);
            return;
        }
        if (curState == PlaybackState.STATE_PAUSED) {
            main.removeCallbacks(autoHide);
            showBar(lineup);
            wasPlaying = false;
        } else if (playing && !wasPlaying) {
            wasPlaying = true;
            showBar(lineup);
            main.removeCallbacks(autoHide);
            if (secs > 0) main.postDelayed(autoHide, secs * 1000L);
        }
    }

    // ================== rozpoznanie meczu ==================

    private void resolve(String key, String title, String subtitle) {
        final int gen = ++generation; // przed pamięcią podręczną: spóźniona odpowiedź o poprzednim meczu przepada (4.24)
        Espn.Lineup cached = cache.get(key);
        if (cached != null) { setLineup(cached); return; }
        final LocalDate date = Espn.parseDate(subtitle) != null ? Espn.parseDate(subtitle) : LocalDate.now();
        int at = title.indexOf(" @ ");
        if (at < 0) at = title.indexOf(" at ");
        if (at < 0) at = title.toLowerCase().indexOf(" vs");
        if (at < 0) {
            status = "Tytuł „" + title + "” bez drużyn – wybór z listy";
            openPicker(date, false);
            return;
        }
        final String away = title.substring(0, at).trim();
        final String home = title.substring(title.indexOf(' ', at + 1) + 1).trim();
        status = "Szukam meczu " + title + " w ESPN…";
        io.execute(() -> {
            try {
                Espn.Game g = Espn.match(away, home, date);
                if (g == null) {
                    main.post(() -> {
                        if (gen != generation) return;
                        status = "Nie znalazłem „" + title + "” w ESPN – wybór z listy";
                        openPicker(date, false);
                    });
                    return;
                }
                Espn.Lineup l = Espn.lineup(g);
                main.post(() -> {
                    if (gen != generation) return;
                    cache.put(key, l);
                    setLineup(l);
                });
            } catch (Exception e) {
                main.post(() -> {
                    if (gen != generation) return;
                    status = "Błąd pobierania z ESPN (" + e.getClass().getSimpleName() + ") – ponowię za 20 s";
                    main.postDelayed(() -> {
                        if (gen == generation && lineup == null && key.equals(curKey)) {
                            generation++;
                            resolve(key, title, subtitle);
                        }
                    }, 20000);
                });
            }
        });
    }

    /** Po zmianie jasności: ponownie nałóż kolory strojów i przerysuj belkę. */
    void refreshUniforms() {
        main.post(() -> {
            if (lineup == null) return;
            Uniforms.apply(ctx, lineup.game);
            if (bar != null) { removeBarNow(); showBar(shown()); }
        });
    }

    private void setLineup(Espn.Lineup l) {
        lineup = l;
        String uni = Uniforms.apply(ctx, l.game); // kolory strojów z LockerVision
        Uniforms.notifyIfNeeded(ctx);
        status = "Mecz: " + l.game.label() + "  (ESPN " + l.game.id + ", " + l.away.size() + " + " + l.home.size()
                + " zawodników" + (l.fromRoster ? ", z kadry drużyn" : "") + ")"
                + (uni != null ? "\nStroje: " + uni : "\nStroje: brak w pliku – kolory klubów");
        wasPlaying = false;
        updateVisibility();
    }

    // ================== wybór meczu z listy ==================

    /** fromApp = wywołane z ekranu aplikacji (podgląd), a nie przez brak dopasowania. */
    void openPicker(LocalDate date, boolean fromApp) {
        if (!fromApp && !Prefs.enabled(ctx)) return;
        if (!canOverlay()) { status = "Brak zgody na nakładkę (SYSTEM_ALERT_WINDOW)"; return; }
        closePicker();
        final int gen = generation;
        io.execute(() -> {
            List<Espn.Game> games;
            try {
                games = Espn.gamesForLocalDate(date);
                if (fromApp && games.isEmpty()) games = Espn.gamesForLocalDate(date.minusDays(1));
            } catch (Exception e) {
                games = new ArrayList<>();
            }
            final List<Espn.Game> list = games;
            main.post(() -> {
                if (!fromApp && gen != generation) return;
                showPicker(date, list, fromApp);
            });
        });
    }

    private void showPicker(LocalDate date, List<Espn.Game> games, boolean fromApp) {
        closePicker();
        LinearLayout panel = new LinearLayout(ctx) {
            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (e.getAction() == KeyEvent.ACTION_UP) closePicker();
                    return true;
                }
                return super.dispatchKeyEvent(e);
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(14), dp(20), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0101828);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(2), 0xFFC8102E);
        panel.setBackground(bg);

        TextView t = new TextView(ctx);
        t.setText("NBA Belka – wybierz mecz (" + date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) + ")");
        t.setTextColor(Color.WHITE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        t.setPadding(0, 0, 0, dp(8));
        panel.addView(t);

        LinearLayout listBox = new LinearLayout(ctx);
        listBox.setOrientation(LinearLayout.VERTICAL);
        Button first = null;
        if (games.isEmpty()) {
            TextView none = new TextView(ctx);
            none.setText("Brak meczów albo brak połączenia z ESPN.");
            none.setTextColor(0xFFB0C4DE);
            none.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            listBox.addView(none);
        }
        for (Espn.Game g : games) {
            Button b = pickerButton(g.label() + "      " + g.localTime());
            b.setOnClickListener(v -> choose(g, fromApp));
            listBox.addView(b);
            if (first == null) first = b;
        }
        ScrollView sv = new ScrollView(ctx);
        sv.addView(listBox);
        panel.addView(sv, new LinearLayout.LayoutParams(dp(520), LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button cancel = pickerButton("Zamknij (bez belki)");
        cancel.setOnClickListener(v -> closePicker());
        panel.addView(cancel);
        if (first == null) first = cancel;

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.CENTER;
        lp.height = Math.min(dp(440), ctx.getResources().getDisplayMetrics().heightPixels - dp(60));
        try {
            wm.addView(panel, lp);
            picker = panel;
            first.requestFocus();
            main.postDelayed(this::closePicker, 90_000);
        } catch (Exception e) {
            status = "Nie udało się pokazać listy: " + e.getMessage();
        }
    }

    private void choose(Espn.Game g, boolean fromApp) {
        closePicker();
        final String key = curKey;
        final boolean preview = fromApp && !sessionAlive;
        final int gen = generation;
        status = "Pobieram składy " + g.label() + "…";
        io.execute(() -> {
            try {
                Espn.Lineup l = Espn.lineup(g);
                main.post(() -> {
                    if (preview) {
                        previewMode = true;
                        status = "Podgląd: " + g.label();
                        showBar(l);
                        main.removeCallbacks(autoHide);
                        main.postDelayed(() -> { previewMode = false; hideBar(); }, 20000);
                        return;
                    }
                    if (gen != generation) return;
                    if (key != null) cache.put(key, l);
                    setLineup(l);
                });
            } catch (Exception e) {
                main.post(() -> status = "Błąd pobierania składów: " + e.getClass().getSimpleName());
            }
        });
    }

    private void closePicker() {
        if (picker != null) {
            try { wm.removeView(picker); } catch (Exception ignored) { }
            picker = null;
        }
    }

    private Button pickerButton(String text) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setPadding(dp(14), dp(4), dp(14), dp(4));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, round(0xFFC8102E));
        s.addState(new int[]{}, round(0xFF22304E));
        b.setBackground(s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(40));
        lp.topMargin = dp(5);
        b.setLayoutParams(lp);
        return b;
    }

    // ================== belka ==================

    void refreshStyle() {
        if (bar != null && lineup != null) { removeBarNow(); showBar(shown()); }
    }

    private void showBar(Espn.Lineup l) {
        if (!canOverlay()) { status = "Brak zgody na nakładkę (SYSTEM_ALERT_WINDOW)"; return; }
        if (bar != null && bar.getTag() == l) {
            bar.animate().setListener(null);
            bar.animate().cancel();
            bar.setAlpha(1f);
            if (Tv.on(ctx)) Tv.settle(bar);
            return;
        }
        removeBarNow();
        int pos = previewMode ? Prefs.posFor(ctx, Prefs.lastFeed(ctx)) : Prefs.posFor(ctx, curFeed);
        boolean top = pos == 1, vertical = pos == 2;
        int align = vertical ? 0 : Prefs.align(ctx);
        android.widget.FrameLayout v = new android.widget.FrameLayout(ctx);
        v.addView(buildContent(l));
        barWrap = v;
        v.setTag(l);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                align == 0 ? WindowManager.LayoutParams.MATCH_PARENT : WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = (top || vertical ? Gravity.TOP : Gravity.BOTTOM) | (align == 1 ? Gravity.LEFT : align == 2 ? Gravity.RIGHT : 0);
        lp.y = 0;
        if (Tv.b(ctx)) {
            // B: margines na cień od strony środka ekranu
            v.setPadding(0, top || vertical ? 0 : dp(8), 0, top || vertical ? dp(8) : 0);
            v.setClipChildren(true);
        }
        try {
            if (Tv.on(ctx)) {
                // A/B: belka wsuwa się zza krawędzi; w pionie każda kolumna ze swojej strony
                wm.addView(v, lp);
                bar = v;
                tvSlideBar(v, vertical, top, true, null);
            } else {
                v.setAlpha(0f);
                wm.addView(v, lp);
                bar = v;
                v.animate().setListener(null).alpha(1f).setDuration(350).start();
            }
        } catch (Exception e) {
            status = "Nie udało się pokazać belki: " + e.getMessage();
        }
    }

    private View buildContent(Espn.Lineup l) {
        int pos = previewMode ? Prefs.posFor(ctx, Prefs.lastFeed(ctx)) : Prefs.posFor(ctx, curFeed);
        boolean top = pos == 1, vertical = pos == 2;
        int align = vertical ? 0 : Prefs.align(ctx);
        boolean split = !l.live && Prefs.split(ctx);
        return vertical
                ? BarView.buildVertical(ctx, l, Prefs.SIZE_SCALE_V[Prefs.size(ctx)], split)
                : BarView.build(ctx, l, Prefs.SIZE_SCALE[Prefs.size(ctx)], Prefs.SPEED_MS[Prefs.speed(ctx)], top, split, align);
    }

    private void tvSlideBar(android.widget.FrameLayout v, boolean vertical, boolean top, boolean in, Runnable end) {
        View content = v.getChildCount() > 0 ? v.getChildAt(0) : null;
        if (content == null) { if (end != null) end.run(); return; }
        if (vertical && content instanceof android.view.ViewGroup && ((android.view.ViewGroup) content).getChildCount() == 2) {
            android.view.ViewGroup g = (android.view.ViewGroup) content;
            if (in) { Tv.slideIn(g.getChildAt(0), -1, 0, 0, null); Tv.slideIn(g.getChildAt(1), 1, 0, 60, end); }
            else { Tv.slideOut(g.getChildAt(0), -1, 0, 0, null); Tv.slideOut(g.getChildAt(1), 1, 0, 0, end); }
        } else {
            int dy = top ? -1 : 1;
            if (in) Tv.slideIn(content, 0, dy, 0, end); else Tv.slideOut(content, 0, dy, 0, end);
        }
    }

    private void hideBar() {
        main.removeCallbacks(autoHide);
        final View v = bar;
        if (v == null) return;
        if (Tv.on(ctx) && v instanceof android.widget.FrameLayout) {
            int pos = previewMode ? Prefs.posFor(ctx, Prefs.lastFeed(ctx)) : Prefs.posFor(ctx, curFeed);
            tvSlideBar((android.widget.FrameLayout) v, pos == 2, pos == 1, false, () -> {
                if (bar == v) removeBarNow();
            });
            return;
        }
        v.animate().alpha(0f).setDuration(350).setListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (bar == v) removeBarNow();
            }
        }).start();
    }

    private void removeBarNow() {
        if (bar != null) {
            try { wm.removeView(bar); } catch (Exception ignored) { }
            bar = null;
            barWrap = null;
        }
    }

    void disable() {
        main.post(() -> {
            main.removeCallbacks(noMetadata);
            liveLineup = null;
            clearInfo();
            hideBar();
            closePicker();
        });
    }

    boolean canOverlay() { return Settings.canDrawOverlays(ctx); }

    private GradientDrawable round(int c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c);
        g.setCornerRadius(dp(6));
        return g;
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics());
    }
}

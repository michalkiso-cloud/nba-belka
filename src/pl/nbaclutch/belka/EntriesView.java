package pl.nbaclutch.belka;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Wiersz „numer + nazwisko”.
 * static: wszystko naraz (gdy się nie mieści – lekko zmniejsza czcionkę).
 * paged: jak w BBC – linia stoi, a co kilka sekund podmienia się na kolejną porcję;
 *        wpis, który się nie mieści, przechodzi w całości na następną stronę (nic nie jest ucinane).
 */
class EntriesView extends View {
    private static final int GOLD = 0xFFFFC94A;
    private static final int WHITE = 0xFFFFFFFF;

    private final List<Espn.Player> entries;
    private final boolean paged;
    private final float textPx, gapPx, padPx;
    private final long intervalMs;
    private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint name = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pts = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pf = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<List<Espn.Player>> pages = new ArrayList<>();
    private int page;
    private float scale = 1f;
    /** Wygląd „telewizyjny” A/B (od 3.79): wąska czcionka, podświetlenie zmiany zawodnika. */
    static volatile boolean tvStyle;
    /** Czcionki ustalane przy budowie belki (setStyle); null = zwykłe systemowe (od 4.25, wcześniej tylko A/B). */
    private static volatile Typeface numFace, nameFace;

    static void setStyle(Context c) {
        tvStyle = Tv.on(c);
        boolean own = tvStyle || Tv.m2(c);
        numFace = own ? Tv.lineFont(c, 2) : null;
        nameFace = own ? Tv.lineFont(c, 1) : null;
    }
    private final boolean tv;
    private final Espn.Team team;
    private final Paint hl = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Runnable next = new Runnable() {
        @Override public void run() {
            if (pages.size() < 2) return;
            animate().alpha(0f).setDuration(220).withEndAction(() -> {
                page = (page + 1) % pages.size();
                invalidate();
                animate().alpha(1f).setDuration(220).start();
            }).start();
            postDelayed(this, intervalMs);
        }
    };

    EntriesView(Context c, List<Espn.Player> entries, boolean paged, float textPx, long intervalMs) {
        this(c, entries, paged, textPx, intervalMs, null);
    }

    EntriesView(Context c, List<Espn.Player> entries, boolean paged, float textPx, long intervalMs, Espn.Team team) {
        super(c);
        this.tv = Tv.on(c);
        this.team = team;
        this.entries = entries;
        this.paged = paged;
        this.textPx = textPx;
        this.gapPx = textPx * 1.1f;
        this.padPx = textPx * 0.6f;
        this.intervalMs = intervalMs;
        num.setTypeface(Typeface.DEFAULT_BOLD);
        num.setColor(GOLD);
        name.setTypeface(Typeface.DEFAULT);
        name.setColor(WHITE);
        pts.setTypeface(Typeface.DEFAULT_BOLD);
        pts.setColor(0xFF7FD3FF);
        pf.setTypeface(Typeface.DEFAULT_BOLD);
        // cień pod napisami – pasuje do fazowanej tabliczki (od 3.78)
        float sh = c.getResources().getDisplayMetrics().density;
        for (Paint p : new Paint[]{num, name, pts, pf}) p.setShadowLayer(1, 0, sh, 0xFF000000);
        final Typeface nf = numFace, mf = nameFace;
        if (nf != null && mf != null) {
            num.setTypeface(nf);
            name.setTypeface(mf);
            pts.setTypeface(nf);
            pf.setTypeface(nf);
            for (Paint p : new Paint[]{num, name, pts, pf}) p.setFontFeatureSettings("tnum");
        }
        setSize(textPx);
    }

    private String label(Espn.Player p) { return p.name; } // bez wersalików (Michał, 12.12)

    /** Czas podświetlenia zmiany zawodnika (od 3.84: 10 s, wcześniej 5 s). */
    static final long SUB_MS = 10000;

    /** Od 3.87: tło podświetlenia zmiany w kolorze piłki (#EE6730), jednakowe dla obu drużyn; napis prawie czarny (kontrast ok. 6:1). */
    static final int SUB_BG = 0xFFEE6730, SUB_TXT = 0xFF141414;

    /** Siła podświetlenia zmiany (0..1): narasta 0,3 s, trzyma, gaśnie w ostatniej sekundzie. */
    static float subGlow(Espn.Player p) {
        if (p.subAt <= 0) return 0f;
        long age = android.os.SystemClock.uptimeMillis() - p.subAt;
        if (age < 0 || age >= SUB_MS) return 0f;
        if (age < 300) return age / 300f;
        if (age > SUB_MS - 1000) return (SUB_MS - age) / 1000f;
        return 1f;
    }

    /** Naturalna szerokość całej listy w jednej linii (z marginesami). */
    static float natural(List<Espn.Player> list, float textPx) {
        Paint n = new Paint(Paint.ANTI_ALIAS_FLAG), b = new Paint(Paint.ANTI_ALIAS_FLAG);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        final Typeface nf = numFace, mf = nameFace;
        if (nf != null && mf != null) { n.setTypeface(mf); b.setTypeface(nf); n.setFontFeatureSettings("tnum"); b.setFontFeatureSettings("tnum"); }
        n.setTextSize(textPx);
        b.setTextSize(textPx);
        float w = 2 * textPx * 0.6f + 2;
        for (int i = 0; i < list.size(); i++) {
            Espn.Player p = list.get(i);
            if (i > 0) w += textPx * 1.1f;
            if (p.jersey != null && !p.jersey.isEmpty()) w += b.measureText(p.jersey + " ");
            w += n.measureText(p.name);
            w += b.measureText(p.ptsText()) + b.measureText(p.pfText()) * 0.8f;
        }
        return list.isEmpty() ? 0 : w;
    }

    private void setSize(float px) {
        num.setTextSize(px);
        name.setTextSize(px);
        pts.setTextSize(px);
        pf.setTextSize(px * 0.8f);
    }

    private float width(Espn.Player p) {
        float w = name.measureText(label(p)) + pts.measureText(p.ptsText()) + pf.measureText(p.pfText());
        if (p.jersey != null && !p.jersey.isEmpty()) w += num.measureText(p.jersey + " ");
        return w;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        layoutEntries(w);
    }

    private void layoutEntries(int w) {
        pages.clear();
        page = 0;
        float avail = w - 2 * padPx;
        if (avail <= 0) return;
        if (!paged) {
            setSize(textPx);
            float total = 0;
            for (int i = 0; i < entries.size(); i++) total += width(entries.get(i)) + (i > 0 ? gapPx : 0);
            scale = total > avail ? Math.max(0.7f, avail / total) : 1f;
            pages.add(entries);
            return;
        }
        setSize(textPx);
        List<Espn.Player> cur = new ArrayList<>();
        float used = 0;
        for (Espn.Player p : entries) {
            float pw = width(p);
            float need = cur.isEmpty() ? pw : used + gapPx + pw;
            if (!cur.isEmpty() && need > avail) {
                pages.add(cur);
                cur = new ArrayList<>();
                need = pw;
            }
            cur.add(p);
            used = need;
        }
        if (!cur.isEmpty()) pages.add(cur);
        removeCallbacks(next);
        if (pages.size() > 1 && isAttachedToWindow()) postDelayed(next, intervalMs);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (paged && pages.size() > 1) { removeCallbacks(next); postDelayed(next, intervalMs); }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(next);
    }

    @Override protected void onDraw(Canvas c) {
        if (pages.isEmpty()) return;
        float s = paged ? 1f : scale;
        setSize(textPx * s);
        float gap = gapPx * s;
        Paint.FontMetrics fm = name.getFontMetrics();
        float baseline = (getHeight() + (-fm.ascent - fm.descent) * 0.92f) / 2f;
        float x = padPx;
        List<Espn.Player> list = pages.get(Math.min(page, pages.size() - 1));
        boolean anim = false;
        for (Espn.Player p : list) {
            float g = tv && team != null ? subGlow(p) : 0f;
            if (g > 0f) {
                // zmiana zawodnika (A/B): od 3.87 tło w kolorze piłki, wspólne dla obu drużyn (czarne stroje były niewidoczne)
                anim = true;
                float r = 2 * getResources().getDisplayMetrics().density;
                float pad = textPx * 0.3f;
                hl.setColor(SUB_BG);
                hl.setAlpha(Math.round(255 * g));
                c.drawRoundRect(x - pad, getHeight() * 0.1f, x + width(p) + pad, getHeight() * 0.9f, r, r, hl);
                num.setColor(Uniforms.mix(GOLD, SUB_TXT, g));
                name.setColor(Uniforms.mix(WHITE, SUB_TXT, g));
                if (g > 0.5f) { num.clearShadowLayer(); name.clearShadowLayer(); }
            }
            if (p.jersey != null && !p.jersey.isEmpty()) {
                String n = p.jersey + " ";
                c.drawText(n, x, baseline, num);
                x += num.measureText(n);
            }
            String nm = label(p);
            c.drawText(nm, x, baseline, name);
            x += name.measureText(nm);
            if (g > 0f) {
                float sh = getResources().getDisplayMetrics().density;
                num.setColor(GOLD); name.setColor(WHITE);
                num.setShadowLayer(1, 0, sh, 0xFF000000); name.setShadowLayer(1, 0, sh, 0xFF000000);
            }
            String pt = p.ptsText();
            if (!pt.isEmpty()) {
                int pc = pts.getColor();
                if (g > 0f) pts.setColor(Uniforms.mix(pc, SUB_TXT, g));
                c.drawText(pt, x, baseline, pts); x += pts.measureText(pt);
                pts.setColor(pc);
            }
            String f = p.pfText();
            if (!f.isEmpty()) {
                int fc = Espn.Player.pfColor(p.pf);
                pf.setColor(g > 0f ? Uniforms.mix(fc, SUB_TXT, g) : fc);
                c.drawText(f, x, baseline, pf); x += pf.measureText(f);
            }
            x += gap;
        }
        if (anim) postInvalidateDelayed(40);
    }
}

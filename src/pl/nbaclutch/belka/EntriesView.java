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
        super(c);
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
        setSize(textPx);
    }

    /** Naturalna szerokość całej listy w jednej linii (z marginesami). */
    static float natural(List<Espn.Player> list, float textPx) {
        Paint n = new Paint(Paint.ANTI_ALIAS_FLAG), b = new Paint(Paint.ANTI_ALIAS_FLAG);
        b.setTypeface(Typeface.DEFAULT_BOLD);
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
        float w = name.measureText(p.name) + pts.measureText(p.ptsText()) + pf.measureText(p.pfText());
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
        for (Espn.Player p : list) {
            if (p.jersey != null && !p.jersey.isEmpty()) {
                String n = p.jersey + " ";
                c.drawText(n, x, baseline, num);
                x += num.measureText(n);
            }
            c.drawText(p.name, x, baseline, name);
            x += name.measureText(p.name);
            String pt = p.ptsText();
            if (!pt.isEmpty()) { c.drawText(pt, x, baseline, pts); x += pts.measureText(pt); }
            String f = p.pfText();
            if (!f.isEmpty()) { pf.setColor(Espn.Player.pfColor(p.pf)); c.drawText(f, x, baseline, pf); x += pf.measureText(f); }
            x += gap;
        }
    }
}

package pl.nbaclutch.belka;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Niska belka: dwa wiersze (goście, gospodarze).
 * Każdy wiersz: [SKRÓT w kolorze drużyny] [pierwsza piątka – stała] | [ławka – zmienia się co kilka sekund]
 */
final class BarView {
    private BarView() {}

    /** align: 0 = cała szerokość, 1 = do lewej (belka kończy się za ostatnim nazwiskiem), 2 = do prawej. */
    static View build(Context c, Espn.Lineup l, float scale, long intervalMs, boolean top, boolean split, int align) {
        float density = c.getResources().getDisplayMetrics().density;
        int screenW = c.getResources().getDisplayMetrics().widthPixels;
        float sd = scale * density;
        int rowH = (int) (16.5f * sd);
        boolean tv = Tv.on(c), tvB = Tv.b(c);
        EntriesView.tvStyle = tv;
        float textPx = 12f * sd * (tv ? Tv.LINEUP_K : 1f);
        int badgeW = (int) (46 * sd);
        int divW = Math.max(1, (int) sd);

        // szerokości kolumn (wspólne dla obu wierszy, żeby belka była prostokątem)
        int[] w = null; // {piątka, ławka} albo {cały skład}
        if (align != 0) {
            List<Espn.Player>[] sa = splitLists(l.away), sh = splitLists(l.home);
            boolean doSplit = split && !sa[0].isEmpty() && !sh[0].isEmpty();
            int avail = screenW - badgeW;
            if (doSplit) {
                int sw = (int) Math.ceil(Math.max(EntriesView.natural(sa[0], textPx), EntriesView.natural(sh[0], textPx)));
                int bw = (int) Math.ceil(Math.max(EntriesView.natural(sa[1], textPx), EntriesView.natural(sh[1], textPx)));
                if (sw + divW + bw > avail) {
                    // ławka się nie mieści – zwężamy ją do połowy składu (2 porcje podmieniane co kilka sekund)
                    bw = Math.max(halfWidth(sa[1], textPx), halfWidth(sh[1], textPx));
                    sw = Math.min(sw, (avail - divW) / 2);
                    bw = Math.min(bw, avail - divW - sw);
                }
                w = new int[]{sw, bw};
            } else {
                List<Espn.Player> a = sorted(l.away), h = sorted(l.home);
                int aw = (int) Math.ceil(Math.max(EntriesView.natural(a, textPx), EntriesView.natural(h, textPx)));
                if (aw > avail) aw = Math.max(halfWidth(a, textPx), halfWidth(h, textPx));
                w = new int[]{Math.min(aw, avail)};
            }
        }

        LinearLayout outer = new LinearLayout(c);
        outer.setOrientation(LinearLayout.VERTICAL);

        View accent = new View(c);
        accent.setBackgroundColor(0xFFC8102E);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, (int) density));
        if (tvB) { accent.setVisibility(View.GONE); Tv.shadow(outer, 3 * density, 4 * density, true); } // B: linie w kolorze stroju na wierszach
        if (!top) outer.addView(accent, alp);

        // każdy wiersz to osobna fazowana tabliczka (od 3.78) – jej krawędzie zastępują linię między wierszami
        outer.addView(row(c, l.game.away, l.away, sd, rowH, textPx, intervalMs, split, badgeW, divW, w), rowLp(w));
        outer.addView(row(c, l.game.home, l.home, sd, rowH, textPx, intervalMs, split, badgeW, divW, w), rowLp(w));
        if (top) outer.addView(accent, alp);
        return outer;
    }

    /** Szerokość, przy której lista dzieli się na dwie porcje (pierwsza i druga połowa). */
    private static int halfWidth(List<Espn.Player> list, float textPx) {
        if (list.isEmpty()) return 0;
        int half = (list.size() + 1) / 2;
        float a = EntriesView.natural(list.subList(0, half), textPx);
        float b = EntriesView.natural(list.subList(half, list.size()), textPx);
        return (int) Math.ceil(Math.max(a, b)) + 2;
    }

    @SuppressWarnings("unchecked")
    private static List<Espn.Player>[] splitLists(List<Espn.Player> players) {
        List<Espn.Player> starters = new ArrayList<>(), bench = new ArrayList<>();
        for (Espn.Player p : players) (p.starter ? starters : bench).add(p);
        return new List[]{starters, bench};
    }

    private static List<Espn.Player> sorted(List<Espn.Player> players) {
        List<Espn.Player> all = new ArrayList<>(players);
        java.util.Collections.sort(all, (a, b) -> Integer.compare(Espn.num(a.jersey), Espn.num(b.jersey)));
        return all;
    }

    /** Przy wyrównaniu wiersze muszą mieć WRAP_CONTENT – inaczej LinearLayout rozciąga belkę na cały ekran. */
    private static LinearLayout.LayoutParams rowLp(int[] w) {
        return new LinearLayout.LayoutParams(w == null ? LinearLayout.LayoutParams.MATCH_PARENT
                : LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams lp(int[] w, int idx, int rowH) {
        if (w == null) return new LinearLayout.LayoutParams(0, rowH, 1f);
        return new LinearLayout.LayoutParams(w[idx], rowH);
    }

    private static View row(Context c, Espn.Team team, List<Espn.Player> players,
                            float sd, int rowH, float textPx, long intervalMs, boolean split,
                            int badgeW, int divW, int[] w) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        float dens = c.getResources().getDisplayMetrics().density;
        boolean tv = Tv.on(c);
        r.setBackground(Tv.b(c) && Tv.style(c) == 0
                ? Uniforms.withAccent(Uniforms.bevelDark(0xEB, dens, null), team.color, dens, true, 0, 0)
                : Tv.panel(c, 0xEB, dens, null));

        TextView badge = new TextView(c);
        badge.setText(team.abbr);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx * 0.95f);
        badge.setTextColor(team.textColor);
        badge.setTypeface(tv ? Tv.cond(2) : Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        badge.setSingleLine(true);
        badge.setIncludeFontPadding(false);
        badge.setBackground(Tv.teamBadge(c, team, dens, null));
        if (team.textColor == 0xFFFFFFFF && Tv.style(c) == 0) badge.setShadowLayer(2, 0, dens, 0x99000000);
        r.addView(badge, new LinearLayout.LayoutParams(badgeW, rowH));

        List<Espn.Player>[] sb = splitLists(players);
        boolean rowSplit = split && !sb[0].isEmpty() && (w == null || w.length == 2);
        if (!rowSplit) {
            // jedna linia: cały skład po numerach (gdy się nie zmieści – podmiana co kilka sekund)
            LinearLayout.LayoutParams p = w == null ? lp(null, 0, rowH)
                    : new LinearLayout.LayoutParams(w.length == 2 ? w[0] + divW + w[1] : w[0], rowH);
            r.addView(new EntriesView(c, sorted(players), true, textPx, intervalMs, team), p);
            return r;
        }
        r.addView(new EntriesView(c, sb[0], false, textPx, intervalMs, team), lp(w, 0, rowH));
        View div = new View(c);
        div.setBackgroundColor(0x55FFFFFF);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(divW, (int) (rowH * 0.6f));
        dlp.gravity = Gravity.CENTER_VERTICAL;
        r.addView(div, dlp);
        r.addView(new EntriesView(c, sb[1], true, textPx, intervalMs, team), lp(w, 1, rowH));
        return r;
    }

    // ================== układ pionowy ==================

    /** Goście w kolumnie przy lewej krawędzi, gospodarze przy prawej – składy od góry. */
    static View buildVertical(Context c, Espn.Lineup l, float scale, boolean split) {
        float density = c.getResources().getDisplayMetrics().density;
        float sd = scale * density;
        int rowH = (int) (17 * sd);
        boolean tv = Tv.on(c);
        EntriesView.tvStyle = tv;
        float textPx = 12f * sd * (tv ? Tv.LINEUP_K : 1f);

        FrameLayout root = new FrameLayout(c);
        View left = column(c, l.game.away, l.away, split, sd, rowH, textPx, density, -1);
        View right = column(c, l.game.home, l.home, split, sd, rowH, textPx, density, 1);
        root.addView(left, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
        root.addView(right, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.RIGHT));
        return root;
    }

    private static View column(Context c, Espn.Team team, List<Espn.Player> players, boolean split,
                               float sd, int rowH, float textPx, float density, int side) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        boolean tv = Tv.on(c), tvB = Tv.b(c), mat = Tv.mat(c), hc = Tv.hc(c), rnd = Tv.round(c);
        float cr = mat ? 14 * sd : Tv.glass(c) ? 16 * sd : 3 * density;
        col.setBackground(Tv.panel(c, 0xE6, density, rnd ? new float[]{cr, cr, cr, cr} : null));
        if (rnd) { col.setPadding((int) (4 * sd), (int) (4 * sd), (int) (4 * sd), (int) (2 * sd)); Tv.shadow(col, cr, 0, true); } // 4.16: bez cienia w Material/szkle (poświata przy zaokrągleniu – Michał)
        else if (tvB) Tv.shadow(col, cr, 4 * density, true);

        TextView head = new TextView(c);
        head.setText(team.abbr);
        head.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx * 1.05f);
        head.setTextColor(team.textColor);
        head.setTypeface(tv ? Tv.cond(2) : Typeface.DEFAULT_BOLD);
        head.setGravity(Gravity.CENTER);
        head.setIncludeFontPadding(false);
        int headH = (int) (rowH * (rnd ? 1.3f : 1.15f));
        float hr = rnd ? headH / 2f : 0;
        head.setBackground(Tv.teamBadge(c, team, density, rnd ? new float[]{hr, hr, hr, hr} : null));
        if (team.textColor == 0xFFFFFFFF && Tv.style(c) == 0) head.setShadowLayer(2, 0, density, 0x99000000);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, headH);
        if (rnd) hlp.bottomMargin = (int) (3 * sd);
        col.addView(head, hlp);

        View accent = new View(c);
        accent.setBackgroundColor(0xFFC8102E);
        // od 3.80: w B bez linii pod skrótem drużyny (Michał: niepotrzebna)
        if (!tvB && Tv.style(c) == 0) col.addView(accent, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, (int) density)));

        List<Espn.Player>[] sb = splitLists(players);
        boolean doSplit = split && !sb[0].isEmpty();
        List<Espn.Player> first = doSplit ? sb[0] : sorted(players);

        // stała szerokość kolumny numerów, żeby nazwiska stały w jednej linii
        android.graphics.Paint bp = new android.graphics.Paint();
        bp.setTypeface(tv ? Tv.cond(2) : Typeface.DEFAULT_BOLD);
        if (tv) bp.setFontFeatureSettings("tnum");
        bp.setTextSize(textPx);
        float numW = 0;
        for (Espn.Player p : players) numW = Math.max(numW, bp.measureText(p.jersey == null ? "" : p.jersey));
        int numPx = (int) Math.ceil(numW) + 2 + (mat ? (int) (10 * sd) : 0);

        int padTop = (int) (2 * sd);
        col.addView(new View(c), new LinearLayout.LayoutParams(1, padTop));
        for (Espn.Player p : first) col.addView(playerRow(c, p, numPx, rowH, textPx, sd, team, side), rowWrap());
        if (doSplit && !sb[1].isEmpty()) {
            View div = new View(c);
            div.setBackgroundColor(0x55FFFFFF);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1);
            dlp.topMargin = (int) (3 * sd);
            dlp.bottomMargin = (int) (3 * sd);
            dlp.leftMargin = (int) (6 * sd);
            dlp.rightMargin = (int) (6 * sd);
            col.addView(div, dlp);
            for (Espn.Player p : sb[1]) col.addView(playerRow(c, p, numPx, rowH, textPx, sd, team, side), rowWrap());
        }
        col.addView(new View(c), new LinearLayout.LayoutParams(1, padTop));
        return col;
    }

    private static LinearLayout.LayoutParams rowWrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private static View playerRow(Context c, Espn.Player p, int numPx, int rowH, float textPx, float sd,
                                  Espn.Team team, int side) {
        boolean tv = Tv.on(c), mat = Tv.mat(c), hc = Tv.hc(c);
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding((int) ((mat ? 1 : 7) * sd), 0, (int) (9 * sd), 0);
        if (mat) rowH = (int) (rowH * 1.12f);

        TextView n = new TextView(c);
        n.setText(p.jersey == null ? "" : p.jersey);
        n.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx);
        n.setTextColor(Tv.numColor(c, team));
        n.setTypeface(tv ? Tv.cond(2) : Typeface.DEFAULT_BOLD);
        if (tv) n.setFontFeatureSettings("tnum");
        n.setIncludeFontPadding(false);
        n.setSingleLine(true);
        if (mat) {
            // Material: numer w „pastylce” w ciemnym odcieniu koloru stroju
            n.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx * 0.88f);
            n.setGravity(Gravity.CENTER);
            int ph = (int) (rowH * 0.84f);
            n.setBackground(Tv.flat(Tv.numPill(team), new float[]{ph / 2f, ph / 2f, ph / 2f, ph / 2f}));
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(numPx, ph);
            nlp.gravity = Gravity.CENTER_VERTICAL;
            r.addView(n, nlp);
        } else {
            n.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            r.addView(n, new LinearLayout.LayoutParams(numPx, rowH));
        }

        TextView name = new TextView(c);
        name.setText(p.name);
        name.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx);
        name.setTextColor(Tv.nameColor(c));
        if (!mat && !hc) name.setShadowLayer(1, 0, c.getResources().getDisplayMetrics().density, 0xFF000000);
        if (tv) name.setTypeface(Tv.cond(1));
        if (hc) name.setTypeface(tv ? Tv.barFont(c, 600) : Typeface.DEFAULT_BOLD);
        if (Tv.glass(c)) name.setShadowLayer(3 * c.getResources().getDisplayMetrics().density, 0, c.getResources().getDisplayMetrics().density, 0xC0000000); // szkło: mocniejszy cień
        name.setIncludeFontPadding(false);
        name.setSingleLine(true);
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setPadding((int) (6 * sd), 0, 0, 0);
        r.addView(name, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, rowH));
        if (p.pts >= 0) {
            TextView pt = new TextView(c);
            pt.setText(p.ptsText());
            pt.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx);
            pt.setTextColor(0xFF7FD3FF);
            pt.setTypeface(Typeface.DEFAULT_BOLD);
            pt.setIncludeFontPadding(false);
            pt.setSingleLine(true);
            pt.setGravity(Gravity.CENTER_VERTICAL);
            pt.setPadding((int) (4 * sd), 0, 0, 0);
            r.addView(pt, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, rowH));
        }
        if (p.pf > 0) {
            TextView f = new TextView(c);
            f.setText(p.pfText());
            f.setTextSize(TypedValue.COMPLEX_UNIT_PX, textPx * 0.8f);
            f.setTextColor(Espn.Player.pfColor(p.pf));
            f.setTypeface(Typeface.DEFAULT_BOLD);
            f.setIncludeFontPadding(false);
            f.setSingleLine(true);
            f.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(f, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, rowH));
        }
        if (tv) subHighlight(r, n, name, p, team, side, c.getResources().getDisplayMetrics().density, Tv.round(c) ? 8 : 2, !mat && !hc);
        return r;
    }

    /** A/B (od 3.79): zawodnik, który właśnie wszedł na boisko – wsunięcie i 10 s podświetlenia w kolorze piłki (od 3.87, wspólne dla obu drużyn). */
    private static void subHighlight(LinearLayout r, TextView n, TextView name, Espn.Player p, Espn.Team team,
                                     int side, float density, int cornerDp, boolean nameShadow) {
        final int numCol = n.getCurrentTextColor(), nameCol = name.getCurrentTextColor();
        final boolean keepNum = n.getBackground() != null; // numer ma własne tło (pastylka w Material)
        if (EntriesView.subGlow(p) <= 0f) return;
        long age = android.os.SystemClock.uptimeMillis() - p.subAt;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(EntriesView.SUB_BG);
        bg.setCornerRadius(cornerDp * density);
        r.setBackground(bg);
        int txt = EntriesView.SUB_TXT;
        // punkty i faule też ciemne na pomarańczu (niebieskie/pomarańczowe były nieczytelne)
        java.util.List<TextView> extra = new java.util.ArrayList<>();
        java.util.List<Integer> extraCol = new java.util.ArrayList<>();
        for (int i = 0; i < r.getChildCount(); i++) {
            View v = r.getChildAt(i);
            if (v != n && v != name && v instanceof TextView) { extra.add((TextView) v); extraCol.add(((TextView) v).getCurrentTextColor()); }
        }
        if (age < 350) Tv.slideIn(r, side, 0, 0, null);
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(Math.max(1, EntriesView.SUB_MS - age));
        a.addUpdateListener(an -> {
            float g = EntriesView.subGlow(p);
            bg.setAlpha(Math.round(255 * g));
            if (!keepNum) n.setTextColor(Uniforms.mix(numCol, txt, g)); // Material: numer w ciemnej pastylce zostaje jasny (3.98)
            name.setTextColor(Uniforms.mix(nameCol, txt, g));
            for (int i = 0; i < extra.size(); i++) extra.get(i).setTextColor(Uniforms.mix(extraCol.get(i), txt, g));
            if (g > 0.5f || !nameShadow) name.setShadowLayer(0, 0, 0, 0); else name.setShadowLayer(1, 0, density, 0xFF000000);
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) {
                r.setBackground(null);
                n.setTextColor(numCol);
                name.setTextColor(nameCol);
                for (int i = 0; i < extra.size(); i++) extra.get(i).setTextColor(extraCol.get(i));
                if (nameShadow) name.setShadowLayer(1, 0, density, 0xFF000000);
            }
        });
        r.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { if (!a.isStarted()) a.start(); }
            @Override public void onViewDetachedFromWindow(View v) { a.cancel(); }
        });
    }
}

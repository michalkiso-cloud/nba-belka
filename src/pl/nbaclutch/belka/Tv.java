package pl.nbaclutch.belka;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;

/**
 * Wygląd „telewizyjny” (od 3.79), ustawienie „Animacja”:
 * 0 = bez animacji (jak dotychczas),
 * A = wsuwanie/chowanie belki i paska + czcionka Roboto Condensed (cyfry stałej szerokości; nazwiska bez wersalików),
 * B = A + linia w kolorze stroju + ten sam cień i zaokrąglenie 3 dp na belce i pasku.
 * W A i B: zmiana zawodnika w składzie – wchodzący podświetlony 5 s w kolorze stroju.
 * Bez podświetlania zmian statystyk i bez marginesów 5% (decyzja Michała, 12.12.2026).
 */
final class Tv {
    private Tv() {}

    static int mode(Context c) { return Prefs.anim(c); }
    static boolean on(Context c) { return Prefs.anim(c) >= 1; }
    static boolean b(Context c) { return Prefs.anim(c) == 2; }

    // ---------------- styl (od 3.93): 0 dotychczasowy, 1 Material, 2 kontrast ----------------
    /** Rodzaj wyglądu: 0 dotychczasowy, 1 Material (też „Material z lustrem”), 2 kontrast, 3 szkło. */
    static int style(Context c) { int s = Prefs.style(c); return s == 3 || s == 5 ? 1 : s == 4 ? 3 : s; }
    /** Od 4.25 „Material 2”: wygląd Material, ale czcionka Figtree i układ „duża gruba liczba + mały skrót” (podgląd material-czcionki). */
    static boolean m2(Context c) { return Prefs.style(c) == 5; }
    static boolean mat(Context c) { return style(c) == 1; }
    static boolean hc(Context c) { return style(c) == 2; }
    static boolean glass(Context c) { return style(c) == 3; }
    /** Kształt zaokrąglony (pastylki, karty): Material i szkło. */
    static boolean round(Context c) { int s = style(c); return s == 1 || s == 3; }
    /** Material: ciemna powierzchnia (ok. 93%) i jasny tekst. */
    static final int M_TEXT = 0xFFE6E0E9;
    /** Tło Material z kryciem z ustawień (od 3.99). */
    static int mSurf(Context c) { return (Math.round(Prefs.MALPHA[Prefs.mAlpha(c)] * 2.55f) << 24) | 0x1D1B20; }
    static final int M_CARD = 0xEE1D1B20; // tablica w przerwie: 93%
    static final int HC_BG = 0xFF000000, HC_NUM = 0xFFFFD400;

    /** Kolor numerów w składzie. */
    static int numColor(Context c, Espn.Team t) {
        if (mat(c)) return Uniforms.mix(t.color | 0xFF000000, 0xFFFFFFFF, 0.72f);
        if (hc(c)) return HC_NUM;
        if (glass(c)) return 0xFFFFE39A;
        return 0xFFFFC94A;
    }
    /** Material: tło „pastylki” z numerem – ciemny odcień koloru stroju. */
    static int numPill(Espn.Team t) { return Uniforms.mix(t.color | 0xFF000000, 0xFF000000, 0.55f); }
    /** Od 3.96 we wszystkich stylach czysta biel (Michał: #E6E0E9 w Material za słabo widoczny na TV). */
    static int nameColor(Context c) { return 0xFFFFFFFF; }

    static android.graphics.drawable.GradientDrawable flat(int color, float[] corners) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        if (corners != null) {
            float[] r = new float[8];
            for (int i = 0; i < 4; i++) { r[2 * i] = corners[i]; r[2 * i + 1] = corners[i]; }
            g.setCornerRadii(r);
        }
        return g;
    }
    /** Plakietka drużyny: fazowana (styl 0) albo płaska w kolorze stroju. */
    static boolean mirror(Context c) { int m = Prefs.mirror(c); return m == 0 ? (style(c) == 0 || Prefs.style(c) == 3) : m == 1; }
    static android.graphics.drawable.Drawable teamBadge(Context c, Espn.Team t, float dens, float[] corners) {
        if (glass(c) && Prefs.mirror(c) == 0) return glassBadge(t, dens, corners);
        if (mirror(c)) return Uniforms.bevelBadge(t, dens, corners);
        android.graphics.drawable.GradientDrawable g = flat(t.color, corners);
        if (t.borderColor != 0) g.setStroke(Math.max(1, Math.round(dens)), t.borderColor);
        return g;
    }
    /** Tło tekstu: fazowana ciemna tabliczka (styl 0), powierzchnia Material albo czerń. */
    static android.graphics.drawable.Drawable panel(Context c, int alpha, float dens, float[] corners) {
        if (mat(c)) return flat(mSurf(c), corners);
        if (hc(c)) return flat(HC_BG, corners);
        if (glass(c)) return glassPanel(dens, corners, 0);
        return Uniforms.bevelDark(alpha, dens, corners);
    }

    // ---------------- szkło (od 4.00, podgląd trendy-3.92 wariant 1) ----------------
    // Android 10 na TV nie rozmywa tła pod nakładką (rozmycie okien dopiero od Androida 12) – szkło bez rozmycia:
    // półprzezroczysta biel z jaśniejszą górą, jasna krawędź i połysk na górnej krawędzi.

    /** Tło szkła; base = dodatkowe ciemne podbicie pod spodem (0 = brak), np. na tablicy dla czytelności. */
    static android.graphics.drawable.Drawable glassPanel(float dens, float[] corners, int base) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x38FFFFFF, 0x0FFFFFFF, 0x1FFFFFFF});
        float[] cr = corners == null ? new float[4] : corners;
        g.setCornerRadii(new float[]{cr[0], cr[0], cr[1], cr[1], cr[2], cr[2], cr[3], cr[3]});
        g.setStroke(Math.max(1, Math.round(dens)), 0x33FFFFFF);
        android.graphics.drawable.Drawable top = shine(cr, dens, 0xA6FFFFFF);
        if (base != 0) {
            android.graphics.drawable.GradientDrawable b = flat(base, cr);
            return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{b, g, top});
        }
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{g, top});
    }

    /** Plakietka jak zabarwione szkło: kolor stroju rozjaśniony u góry, lekko przezroczysty u dołu, połysk na górnej krawędzi. */
    static android.graphics.drawable.Drawable glassBadge(Espn.Team t, float dens, float[] corners) {
        int c = t.color | 0xFF000000;
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Uniforms.mix(c, 0xFFFFFFFF, 0.35f), (c & 0x00FFFFFF) | 0xD9000000});
        float[] cr = corners == null ? new float[4] : corners;
        g.setCornerRadii(new float[]{cr[0], cr[0], cr[1], cr[1], cr[2], cr[2], cr[3], cr[3]});
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{g, shine(cr, dens, 0xA6FFFFFF)});
    }

    /** Jasna linia na górnej krawędzi (wcięta o promień zaokrąglenia). */
    private static android.graphics.drawable.Drawable shine(float[] cr, float dens, int color) {
        android.graphics.drawable.ColorDrawable d = new android.graphics.drawable.ColorDrawable(color);
        android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{d});
        l.setLayerGravity(0, android.view.Gravity.TOP | android.view.Gravity.FILL_HORIZONTAL);
        l.setLayerHeight(0, Math.max(1, Math.round(dens)));
        l.setLayerInsetLeft(0, (int) cr[0]);
        l.setLayerInsetRight(0, (int) cr[1]);
        return l;
    }

    /** Powiększenie tekstu przy węższej czcionce (mieści się przy podobnej szerokości). */
    static final float TEXT_K = 1.1f;
    static final float LINEUP_K = 1.08f;

    static Typeface cond(int weight) { // 0 zwykła, 1 półgruba, 2 gruba
        if (weight >= 2) return Typeface.create("sans-serif-condensed", Typeface.BOLD);
        if (weight == 1) return Typeface.create("sans-serif-condensed-medium", Typeface.NORMAL);
        return Typeface.create("sans-serif-condensed", Typeface.NORMAL);
    }

    private static final java.util.Map<Integer, Typeface> BAR_FONTS = new java.util.HashMap<>();

    /**
     * Od 3.81: pasek wydarzeń – Roboto Condensed dołączona do aplikacji (assets/fonts, licencja OFL),
     * bo w systemie TV brakuje grubości 500 i tekst wychodził cieńszy niż na podglądzie. wght: 400/500/700.
     */
    static Typeface barFont(Context c, int wght) {
        boolean fig = m2(c);
        int key = fig ? 10000 + wght : wght;
        Typeface t = BAR_FONTS.get(key);
        if (t != null) return t;
        try {
            t = new Typeface.Builder(c.getAssets(), fig ? "fonts/Figtree.ttf" : "fonts/RobotoCondensed.ttf")
                    .setFontVariationSettings("'wght' " + wght).setWeight(wght).build();
        } catch (Exception e) { t = null; }
        if (t == null) t = cond(wght >= 700 ? 2 : wght >= 500 ? 1 : 0);
        BAR_FONTS.put(key, t);
        return t;
    }

    /** Czcionka składów: weight 1 = nazwisko, 2 = numer/skrót (Material 2: Figtree 600/800, inaczej jak dotąd). */
    static Typeface lineFont(Context c, int weight) {
        if (m2(c)) return barFont(c, weight == 2 ? 800 : 600);
        return on(c) ? cond(weight) : weight == 2 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
    }
    /** Material 2: Figtree jest szersza od Roboto Condensed – litery w składach trochę mniejsze. */
    static float lineK(Context c) { return m2(c) ? 0.94f * (on(c) ? 1f : LINEUP_K) : 1f; }

    /** Fragment tekstu inną grubością i wielkością (Material 2). */
    private static final class FontSpan extends android.text.style.MetricAffectingSpan {
        private final Typeface t;
        private final float k;
        private final int color; // 0 = kolor widoku; inaczej tylko na zwykłym (białym) tekście – na pomarańczowym tle zostaje ciemny
        FontSpan(Typeface t, float k, int color) { this.t = t; this.k = k; this.color = color; }
        @Override public void updateMeasureState(android.text.TextPaint p) { p.setTypeface(t); p.setTextSize(p.getTextSize() * k); }
        @Override public void updateDrawState(android.text.TextPaint p) {
            updateMeasureState(p);
            if (color != 0 && p.getColor() == 0xFFFFFFFF) p.setColor(color);
        }
    }

    private static final java.util.regex.Pattern STAT_NUM = java.util.regex.Pattern.compile("^\\d+( [A-Z]+)$"),
            STAT_SHOT = java.util.regex.Pattern.compile("^((?:FG|3P|FT|TEAM:) )[^( ]+( \\(.*\\))?$");
    static final float LABEL_K = 13.5f / 18f;
    /** Szare skróty i podpis, prawie białe średnie – jak na podglądzie (Michał, 28.12.2026). */
    static final int M2_LABEL = 0xFFCFD0D4, M2_AVG = 0xFFE2E3E6;

    /**
     * Kawałek paska: pierwszy = nazwisko z dopiskiem („K. Wrona  +2”), kolejne = statystyki.
     * Material 2: „32 PTS”, „FG 12-21 (57%)” – liczba gruba (czcionka widoku), skrót i procent mniejsze, cieńsze i szare.
     */
    static CharSequence partText(Context c, String text, boolean first) {
        if (!m2(c)) return first && on(c) ? barText(c, text) : text;
        android.text.SpannableString sp = new android.text.SpannableString(text);
        int fl = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        if (first) {
            int cut = text.indexOf("  ");
            if (cut <= 0) cut = text.length();
            sp.setSpan(new FontSpan(barFont(c, 700), 1f, 0), 0, cut, fl);
            if (cut < text.length()) sp.setSpan(new FontSpan(barFont(c, 600), 1f, 0), cut, text.length(), fl);
            return sp;
        }
        java.util.regex.Matcher m = STAT_NUM.matcher(text);
        if (!m.matches()) m = STAT_SHOT.matcher(text);
        if (!m.matches()) return text;
        for (int i = 1; i <= m.groupCount(); i++)
            if (m.start(i) >= 0) sp.setSpan(new FontSpan(barFont(c, 500), LABEL_K, M2_LABEL), m.start(i), m.end(i), fl);
        return sp;
    }

    /** Tekst paska: nazwisko (do pierwszej podwójnej spacji) pogrubione, reszta wg ustawienia grubości. */
    static CharSequence barText(Context c, String text) {
        int cut = text.indexOf("  ");
        if (cut <= 0 || android.os.Build.VERSION.SDK_INT < 28) return text;
        android.text.SpannableString sp = new android.text.SpannableString(text);
        sp.setSpan(new android.text.style.TypefaceSpan(barFont(c, 700)), 0, cut, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sp;
    }

    /** Cień jak „elevation” z zaokrąglonym obrysem (zestaw B). */
    static void shadow(View v, float radiusPx, float elevPx, boolean clip) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
                o.setAlpha(0.9f);
            }
        });
        v.setClipToOutline(clip);
        v.setElevation(elevPx);
    }

    // ---------------- animacje ----------------

    /** Wsunięcie widoku zza krawędzi: dx/dy = kierunek, z którego przychodzi (−1, 0, 1). */
    static void slideIn(View v, int dx, int dy, long delay, Runnable end) {
        v.setAlpha(0f);
        v.post(() -> {
            v.setTranslationX(dx * (v.getWidth() + 4f));
            v.setTranslationY(dy * (v.getHeight() + 4f));
            v.setAlpha(1f);
            v.animate().setListener(null).translationX(0).translationY(0).setStartDelay(delay)
                    .setDuration(320).setInterpolator(new DecelerateInterpolator(2f))
                    .withEndAction(end).start();
        });
    }

    static void slideOut(View v, int dx, int dy, long delay, Runnable end) {
        v.animate().setListener(null).translationX(dx * (v.getWidth() + 4f)).translationY(dy * (v.getHeight() + 4f))
                .setStartDelay(delay).setDuration(240).setInterpolator(new AccelerateInterpolator(1.5f))
                .withEndAction(end).start();
    }

    /** Rozwinięcie tekstu od lewej (przycinanie). */
    static void reveal(View v, long delay) {
        v.setClipBounds(new Rect(0, 0, 0, 0));
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
        a.setStartDelay(delay);
        a.setDuration(320);
        a.setInterpolator(new DecelerateInterpolator(1.6f));
        a.addUpdateListener(an -> {
            float f = (float) an.getAnimatedValue();
            v.setClipBounds(new Rect(0, 0, Math.round(v.getWidth() * f), v.getHeight()));
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) { v.setClipBounds(null); }
        });
        a.start();
    }

    /** Zwinięcie tekstu do lewej. */
    static void collapse(View v, Runnable end) {
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(1f, 0f);
        a.setDuration(220);
        a.setInterpolator(new AccelerateInterpolator(1.4f));
        a.addUpdateListener(an -> {
            float f = (float) an.getAnimatedValue();
            v.setClipBounds(new Rect(0, 0, Math.round(v.getWidth() * f), v.getHeight()));
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) { if (end != null) end.run(); }
        });
        a.start();
    }

    /** Zatrzymanie animacji i powrót na miejsce (np. gdy belka ma zostać). */
    static void settle(View v) {
        v.animate().setListener(null);
        v.animate().cancel();
        v.setTranslationX(0);
        v.setTranslationY(0);
        v.setAlpha(1f);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) settle(g.getChildAt(i));
        }
    }
}

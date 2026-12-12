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

    /** Powiększenie tekstu przy węższej czcionce (mieści się przy podobnej szerokości). */
    static final float TEXT_K = 1.1f;
    static final float LINEUP_K = 1.08f;

    static Typeface cond(int weight) { // 0 zwykła, 1 półgruba, 2 gruba
        if (weight >= 2) return Typeface.create("sans-serif-condensed", Typeface.BOLD);
        if (weight == 1) return Typeface.create("sans-serif-condensed-medium", Typeface.NORMAL);
        return Typeface.create("sans-serif-condensed", Typeface.NORMAL);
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

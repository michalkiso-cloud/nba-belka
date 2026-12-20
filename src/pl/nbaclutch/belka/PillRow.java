package pl.nbaclutch.belka;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;

/**
 * Pasek wydarzeń w stylach z pastylką (Material, szkło), od 4.01: tło całego paska rysowane jednym kształtem
 * (wcześniej dwa kawałki – pod plakietką i pod tekstem – i na styku był widoczny uskok).
 * Tło sięga do prawej krawędzi widocznej części tekstu (rozwijanie/zwijanie) i przesuwa się razem z plakietką.
 */
final class PillRow extends LinearLayout {
    private Drawable bg;
    private View badge, tx;
    private int lastRight = -1;
    private float lastTy = Float.NaN, lastA = -1f;
    private final ViewTreeObserver.OnPreDrawListener watch = () -> {
        if (right() != lastRight || ty() != lastTy || alpha() != lastA) invalidate();
        return true;
    };

    PillRow(Context c) {
        super(c);
        setWillNotDraw(false);
    }

    void setPill(Drawable bg, View badge, View tx) { this.bg = bg; this.badge = badge; this.tx = tx; invalidate(); }

    private int right() {
        if (tx == null) return getWidth();
        Rect cb = tx.getClipBounds();
        return tx.getLeft() + (cb == null ? tx.getWidth() : Math.max(0, cb.right));
    }

    private float ty() { return badge == null ? 0 : badge.getTranslationY(); }
    /** Plakietka jest chwilę niewidoczna przed wsunięciem – tło też. */
    private float alpha() { return badge == null ? 1f : badge.getAlpha(); }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); getViewTreeObserver().addOnPreDrawListener(watch); }
    @Override protected void onDetachedFromWindow() { getViewTreeObserver().removeOnPreDrawListener(watch); super.onDetachedFromWindow(); }

    @Override protected void dispatchDraw(Canvas canvas) {
        if (bg != null) {
            lastRight = right();
            lastTy = ty();
            lastA = alpha();
            int h = getHeight(), r = Math.max(lastRight, badge == null ? 0 : badge.getRight());
            canvas.save();
            canvas.translate(0, lastTy);
            bg.setBounds(0, 0, r, h);
            bg.setAlpha(Math.round(255 * lastA));
            bg.draw(canvas);
            canvas.restore();
        }
        super.dispatchDraw(canvas);
    }
}

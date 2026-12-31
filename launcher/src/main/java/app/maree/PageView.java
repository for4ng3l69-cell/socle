package app.maree;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;

/** Une grille. Quand un élément change de case, il y va en glissant. */
@SuppressLint("ViewConstructor")
final class PageView extends ViewGroup {
    int cols, rows, page;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF spot = new RectF(), was = new RectF();
    private float glow, card;
    private final Spring shine = new Spring(400, false, .004f, v -> {
        glow = v;
        invalidate();
    });
    private final Spring slide = new Spring(500, false, .004f, v -> {
        slid = v;
        invalidate();
    });
    private float slid = 1;

    PageView(Context c, int page, int cols, int rows) {
        super(c);
        this.page = page;
        this.cols = cols;
        this.rows = rows;
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
    }

    static Item item(View v) { return (Item) v.getTag(); }

    float cellW() { return (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) cols; }

    float cellH() { return (getHeight() - getPaddingTop() - getPaddingBottom()) / (float) rows; }

    @Override public boolean shouldDelayChildPressedState() { return false; }

    @Override public boolean hasOverlappingRendering() { return false; }

    /** Fond de page, montré quand on organise l'accueil. */
    void card(float a) {
        if (a == card) return;
        card = a;
        invalidate();
    }

    /** Montre où l'élément tomberait ; x < 0 pour ne rien montrer. */
    void aim(int x, int y, int w, int h) {
        if (x < 0) {
            shine.to(0);
            return;
        }
        float cw = cellW(), ch = cellH(), in = Ui.dp(4);
        float l = getPaddingLeft() + x * cw + in, t = getPaddingTop() + y * ch + in;
        RectF now = new RectF(l, t, l + w * cw - in * 2, t + h * ch - in * 2);
        if (now.equals(spot) && shine.target == 1) return;
        if (glow < .05f) was.set(now);
        else was.set(Ui.mix(was.left, spot.left, slid), Ui.mix(was.top, spot.top, slid), Ui.mix(was.right, spot.right, slid), Ui.mix(was.bottom, spot.bottom, slid));
        spot.set(now);
        slide.set(0);
        slide.to(1);
        shine.to(1);
    }

    @Override protected void onDraw(Canvas c) {
        if (card > 0) {
            paint.setColor(Ui.alpha(0xFFFFFF, .14f * card));
            c.drawRoundRect(Ui.dp(6), 0, getWidth() - Ui.dp(6), getHeight(), Ui.dp(28), Ui.dp(28), paint);
        }
        if (glow > 0) {
            paint.setColor(Ui.alpha(0xFFFFFF, .24f * glow));
            c.drawRoundRect(Ui.mix(was.left, spot.left, slid), Ui.mix(was.top, spot.top, slid), Ui.mix(was.right, spot.right, slid),
                    Ui.mix(was.bottom, spot.bottom, slid), Ui.dp(20), Ui.dp(20), paint);
        }
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        setMeasuredDimension(w, h);
        float cw = (w - getPaddingLeft() - getPaddingRight()) / (float) cols, ch = (h - getPaddingTop() - getPaddingBottom()) / (float) rows;
        for (int n = 0; n < getChildCount(); n++) {
            Item i = item(getChildAt(n));
            getChildAt(n).measure(MeasureSpec.makeMeasureSpec(Math.round(cw * i.w), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.round(ch * i.h), MeasureSpec.EXACTLY));
        }
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float cw = cellW(), ch = cellH();
        for (int n = 0; n < getChildCount(); n++) {
            View v = getChildAt(n);
            Item i = item(v);
            int x = Math.round(getPaddingLeft() + i.x * cw), y = Math.round(getPaddingTop() + i.y * ch);
            int dx = v.getLeft() - x, dy = v.getTop() - y;
            boolean moved = !changed && v.getWidth() > 0 && (dx != 0 || dy != 0) && v.getVisibility() == VISIBLE;
            v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
            if (moved && Ui.motion()) {
                v.setTranslationX(v.getTranslationX() + dx);
                v.setTranslationY(v.getTranslationY() + dy);
                v.animate().translationX(0).translationY(0).setStartDelay(0).setDuration(Ui.time(320)).setInterpolator(Ui.TIDE);
            }
        }
    }
}

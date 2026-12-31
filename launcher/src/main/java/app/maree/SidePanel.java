package app.maree;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Le panneau du bord : on tire la languette, les applis préférées sortent, on relâche sur l'une d'elles. */
@SuppressLint("ViewConstructor")
final class SidePanel extends View {
    interface Host {
        boolean panelAllowed();
        void picked(App a, RectF from);
    }

    static final int COUNT = 7;
    private final Host host;
    List<App> apps = new ArrayList<>();
    private final Spring p = new Spring(260, true, .002f, v -> invalidate());
    /** Hauteur du doigt, adoucie : les icônes voisines grossissent comme une loupe. */
    private final Spring lens = new Spring(700, false, .5f, v -> invalidate());
    private final Spring near = new Spring(420, true, .004f, v -> invalidate());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF();
    private boolean open, dragged;
    private int over = -1;
    private float downX;

    SidePanel(Context c, Host h) {
        super(c);
        host = h;
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(Ui.dp(15));
    }

    boolean shown() { return open; }

    private boolean right() { return Prefs.i("side") == 2; }

    private float middle() { return getHeight() * .46f; }

    private float gap() { return Ui.dp(60); }

    private float x(float fromEdge) { return right() ? getWidth() - fromEdge : fromEdge; }

    /** Place de l'icône n, panneau ouvert. */
    RectF slot(int n) {
        float y = middle() + (n - (apps.size() - 1) / 2f) * gap(), s = Ui.dp(23), k = 0;
        if (near.value > 0) {
            k = Math.max(0, 1 - Math.abs(lens.value - y) / Ui.dp(105)) * near.value;
            k = k * k * (3 - 2 * k);
        }
        s *= 1 + .5f * k;
        float cx = x(Ui.dp(43) + Ui.dp(34) * k);
        return new RectF(cx - s, y - s, cx + s, y + s);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int ri, int b) { claim(); }

    /** Demande à Android de ne pas prendre ce coin de bord pour son geste de retour. */
    void claim() {
        if (Build.VERSION.SDK_INT < 29 || getWidth() == 0) return;
        int m = Math.round(middle()), w = Ui.px(24), h = Ui.px(80), x = right() ? getWidth() - w : 0;
        setSystemGestureExclusionRects(Prefs.on("side") ? Collections.singletonList(new Rect(x, m - h, x + w, m + h)) : Collections.emptyList());
        invalidate();
    }

    void open() {
        if (open) return;
        apps = new ArrayList<>(Apps.often(COUNT));
        if (apps.isEmpty()) return;
        open = true;
        Ui.tick(this, false);
        p.to(1);
    }

    void close() {
        open = false;
        over = -1;
        near.to(0);
        p.to(0);
    }

    void drop() {
        open = false;
        over = -1;
        near.set(0);
        p.set(0);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        float ex = right() ? getWidth() - e.getX() : e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!open && (!Prefs.on("side") || ex > Ui.dp(20) || Math.abs(e.getY() - middle()) > Ui.dp(80) || !host.panelAllowed())) return false;
                downX = ex;
                dragged = !open;
                if (open) aim(e.getY(), ex);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!open && ex - downX > Ui.dp(8)) open();
                if (open) aim(e.getY(), ex);
                return true;
            case MotionEvent.ACTION_UP:
                int n = over;
                near.to(0);
                if (!open) open(); // Un simple appui sur la languette l'ouvre aussi.
                else if (n >= 0) {
                    RectF from = slot(n);
                    App a = apps.get(n);
                    close();
                    host.picked(a, from);
                } else if (!dragged) close();
                over = -1;
                return true;
            default:
                close();
                return true;
        }
    }

    private void aim(float y, float ex) {
        if (near.target == 0) lens.set(y);
        lens.to(y);
        near.to(1);
        int n = Math.round((y - middle()) / gap() + (apps.size() - 1) / 2f);
        if (n < 0 || n >= apps.size() || ex > Ui.dp(170) || ex < Ui.dp(18)) n = -1;
        if (n != over && n >= 0) Ui.tick(this, false);
        over = n;
    }

    @Override public boolean hasOverlappingRendering() { return false; }

    @Override protected void onDraw(Canvas c) {
        float t = p.value;
        if (!Prefs.on("side")) return;
        if (t < 1 && host.panelAllowed()) {
            // La languette
            float a = Ui.clamp(1 - t * 3), cx = x(Ui.dp(4)), m = middle();
            paint.setColor(Ui.alpha(0xFFFFFF, .6f * a));
            c.drawRoundRect(cx - Ui.dp(1.8f), m - Ui.dp(24), cx + Ui.dp(1.8f), m + Ui.dp(24), Ui.dp(2), Ui.dp(2), paint);
        }
        if (t <= .002f || apps.isEmpty()) return;
        c.drawColor(Ui.alpha(0, .32f * Ui.clamp(t)));
        float tall = apps.size() * gap() / 2 + Ui.dp(6), out = (1 - t) * Ui.dp(90), a = x(Ui.dp(10) - out), b = x(Ui.dp(76) - out);
        r.set(Math.min(a, b), middle() - tall, Math.max(a, b), middle() + tall);
        Glass.draw(c, r, Ui.dp(28), 0xFFFFFF, Prefs.i("folderAlpha") / 100f, Ui.clamp(t));
        for (int i = 0; i < apps.size(); i++) {
            // Elles sortent l'une après l'autre, du milieu vers les bouts.
            float late = Math.abs(i - (apps.size() - 1) / 2f) * .09f, k = t > 1 ? t : Ui.span(t, late, late + .62f);
            RectF s = slot(i);
            s.offset((right() ? 1 : -1) * (1 - k) * Ui.dp(110), 0);
            App app = apps.get(i);
            paint.setColor(0xFFFFFFFF);
            if (app.icon != null) c.drawBitmap(app.icon, null, s, paint);
            if (i != over || near.value < .3f) continue;
            float w = paint.measureText(app.label), h = Ui.dp(34), x0 = right() ? s.left - Ui.dp(12) - w - Ui.dp(28) : s.right + Ui.dp(12);
            r.set(x0, s.centerY() - h / 2, x0 + w + Ui.dp(28), s.centerY() + h / 2);
            paint.setColor(Ui.alpha(0x111417, .82f * Ui.clamp(near.value)));
            c.drawRoundRect(r, h / 2, h / 2, paint);
            paint.setColor(Ui.alpha(0xFFFFFF, near.value));
            c.drawText(app.label, x0 + Ui.dp(14), s.centerY() + Ui.dp(5), paint);
        }
    }
}

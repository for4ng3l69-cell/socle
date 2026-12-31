package app.maree;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;

/** Toutes les applis en nid d'abeille, les plus ouvertes au centre. On la pousse dans tous les sens ; les bords rapetissent comme sur une bulle. */
@SuppressLint("ViewConstructor")
final class Galaxy extends ViewGroup implements Choreographer.FrameCallback {
    private final Drawer.Host host;
    private final List<String> names = new ArrayList<>();
    private float[] hx = {}, hy = {};
    private float dx, dy, maxX, maxY;
    float panX, panY;
    private float vx, vy, lastX, lastY, downX, downY, t = 1;
    private boolean running, dragging;
    private long last;
    private VelocityTracker speed;
    private final int slop;
    int bottom, ink;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    Galaxy(Context c, Drawer.Host h) {
        super(c);
        host = h;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setClipChildren(false);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
    }

    void fill(List<App> apps) {
        dx = Icons.size() + Ui.dp(28);
        dy = dx * .93f;
        text.setTextSize(Ui.dp(10.5f));
        while (getChildCount() > apps.size()) removeViewAt(getChildCount() - 1);
        names.clear();
        for (int i = 0; i < apps.size(); i++) {
            App a = apps.get(i);
            TileView v = (TileView) getChildAt(i);
            boolean same = v != null && v.item.key.equals(a.key);
            if (v == null) {
                v = new TileView(getContext(), Item.app(a.key));
                v.label = false;
                addView(v);
            }
            if (!same) v.item = Item.app(a.key);
            host.bind(v);
            names.add(TextUtils.ellipsize(a.label, text, dx * .92f, TextUtils.TruncateAt.END).toString());
        }
        cells(apps.size());
        requestLayout();
        place();
    }

    /** Cases d'un nid d'abeille, de la plus proche du centre à la plus lointaine ; plus haut que large, comme l'écran. */
    private void cells(int n) {
        if (hx.length == n && n > 0 && maxX > 0) return;
        List<float[]> l = new ArrayList<>();
        int far = (int) Math.ceil(Math.sqrt(n)) + 3;
        for (int j = -far; j <= far; j++) for (int i = -far; i <= far; i++) l.add(new float[]{i + (j & 1) * .5f, j});
        l.sort((a, b) -> Double.compare(Math.hypot(a[0] * 1.6, a[1]), Math.hypot(b[0] * 1.6, b[1])));
        hx = new float[n];
        hy = new float[n];
        maxX = maxY = 0;
        for (int i = 0; i < n; i++) {
            hx[i] = l.get(i)[0];
            hy[i] = l.get(i)[1];
            maxX = Math.max(maxX, Math.abs(hx[i]));
            maxY = Math.max(maxY, Math.abs(hy[i]));
        }
    }

    private float limitX() { return Math.max(0, (maxX + .3f) * dx - getWidth() * .36f); }

    private float limitY() { return Math.max(0, (maxY + .4f) * dy - (getHeight() - bottom) * .42f); }

    /** Le tiroir demande si un glissé vers le bas nous concerne encore. */
    @Override public boolean canScrollVertically(int way) { return way < 0 ? panY < limitY() - 2 : panY > 2 - limitY(); }

    void home() {
        rest();
        panX = panY = 0;
        place();
    }

    /** Avancée de l'ouverture, de 0 à 1 : la galaxie se déroule en tournant. */
    void at(float v) {
        if (t == v) return;
        t = v;
        place();
    }

    @Override protected void onMeasure(int ws, int hs) {
        setMeasuredDimension(MeasureSpec.getSize(ws), MeasureSpec.getSize(hs));
        int s = MeasureSpec.makeMeasureSpec(Math.round(Icons.size() * 1.17f), MeasureSpec.EXACTLY);
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(s, s);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).layout(0, 0, getChildAt(i).getMeasuredWidth(), getChildAt(i).getMeasuredHeight());
        place();
    }

    private void place() {
        if (getWidth() == 0 || hx.length != getChildCount()) return;
        float w = getWidth(), h = getHeight() - bottom, reach = (float) Math.hypot(w, h) * .75f;
        for (int i = 0; i < hx.length; i++) {
            TileView v = (TileView) getChildAt(i);
            float x = hx[i] * dx + panX, y = hy[i] * dy + panY;
            // Loin du centre : plus petit, et ramené vers l'intérieur.
            float d = (float) Math.hypot(x / (w * .5f), y / (h * .5f)), e = Ui.span(d, .58f, 1.45f);
            e = e * e * (3 - 2 * e);
            float s = 1 - .78f * e;
            x *= 1 - .13f * e;
            y *= 1 - .13f * e;
            if (t < 1) {
                float late = Ui.clamp((float) Math.hypot(x, y) / reach) * .45f, k = Ui.span(t, late, late + .55f);
                k = 1 - (1 - k) * (1 - k);
                double turn = (1 - k) * 1.5;
                float c = (float) Math.cos(turn), q = (float) Math.sin(turn), nx = (x * c - y * q) * k;
                y = (x * q + y * c) * k;
                x = nx;
                s *= k;
            }
            boolean seen = s > .03f && Math.abs(x) < w / 2 + dx && Math.abs(y) < h / 2 + bottom + dy;
            v.setVisibility(seen ? VISIBLE : INVISIBLE);
            if (!seen) continue;
            v.setTranslationX(w / 2 + x - v.getMeasuredWidth() / 2f);
            v.setTranslationY(h / 2 + y - v.getMeasuredHeight() / 2f);
            v.base(s);
        }
        invalidate();
    }

    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        if (!Prefs.on("labels") || t < .6f || names.size() != getChildCount()) return;
        for (int i = 0; i < names.size(); i++) {
            TileView v = (TileView) getChildAt(i);
            float a = Ui.span(v.base, .78f, .98f) * Ui.span(t, .6f, 1) * v.getAlpha();
            if (v.getVisibility() != VISIBLE || a <= .02f) continue;
            text.setColor(Ui.alpha(ink, a));
            c.drawText(names.get(i), v.getTranslationX() + v.getWidth() / 2f, v.getTranslationY() + v.getHeight() / 2f + Icons.size() * .5f * v.base + Ui.dp(13), text);
        }
    }

    @Override public boolean hasOverlappingRendering() { return false; }

    // --- Mouvement ---

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            boolean caught = running && Math.hypot(vx, vy) > Ui.dp(120);
            down(e);
            return caught;
        }
        if (speed != null) speed.addMovement(e);
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE && Math.hypot(e.getX() - downX, e.getY() - downY) > slop) {
            grab(e);
            return true;
        }
        return false;
    }

    private void down(MotionEvent e) {
        rest();
        dragging = false;
        downX = lastX = e.getX();
        downY = lastY = e.getY();
        if (speed != null) speed.recycle();
        speed = VelocityTracker.obtain();
        speed.addMovement(e);
    }

    private void grab(MotionEvent e) {
        dragging = true;
        lastX = e.getX();
        lastY = e.getY();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            if (speed == null || downX != e.getX() || downY != e.getY()) down(e);
            return true;
        }
        if (speed == null) return true;
        speed.addMovement(e);
        if (a == MotionEvent.ACTION_MOVE) {
            if (!dragging) {
                if (Math.hypot(e.getX() - downX, e.getY() - downY) > slop) grab(e);
                return true;
            }
            float mx = e.getX() - lastX, my = e.getY() - lastY;
            lastX = e.getX();
            lastY = e.getY();
            // Au-delà du bord, l'élastique résiste.
            boolean far = out() > 1;
            panX += far && mx * panX > 0 ? mx * .35f : mx;
            panY += far && my * panY > 0 ? my * .35f : my;
            place();
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            speed.computeCurrentVelocity(1000);
            vx = dragging ? speed.getXVelocity() : 0;
            vy = dragging ? speed.getYVelocity() : 0;
            dragging = false;
            running = true;
            last = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }
        return true;
    }

    void rest() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override protected void onDetachedFromWindow() {
        rest();
        super.onDetachedFromWindow();
    }

    @Override public void doFrame(long now) {
        if (!running) return;
        float dt = last == 0 ? 1 / 120f : Math.min((now - last) / 1e9f, 1 / 30f);
        last = now;
        boolean busy = false;
        for (int i = 0; i < 4; i++) busy = step(dt / 4);
        place();
        if (busy) Choreographer.getInstance().postFrameCallback(this);
        else running = false;
    }

    /** Avance la glissade ; faux une fois posée. */
    private boolean step(float dt) {
        float f = out(), ox = f > 1 ? panX - panX / f : 0, oy = f > 1 ? panY - panY / f : 0;
        vx += (ox == 0 ? -vx * 2.4f : -ox * 170 - vx * 22) * dt;
        vy += (oy == 0 ? -vy * 2.4f : -oy * 170 - vy * 22) * dt;
        panX += vx * dt;
        panY += vy * dt;
        return Math.hypot(vx, vy) > 8 || Math.abs(ox) > .6f || Math.abs(oy) > .6f;
    }

    /** Au-delà de 1, on est sorti de l'ovale où la galaxie remplit encore l'écran. */
    private float out() { return (float) Math.hypot(panX / Math.max(1, limitX()), panY / Math.max(1, limitY())); }
}

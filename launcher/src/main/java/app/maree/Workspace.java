package app.maree;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** L'accueil : les pages, le dock, les points, et tous les gestes. */
@SuppressLint("ViewConstructor")
final class Workspace extends ViewGroup {
    interface Host {
        View view(Item i);
        void refresh(View v, Item i);
        void pull(float dy);
        void pulled(float speed);
        void gesture(int action);
        void edit();
        boolean editing();
        void page(int page);
        void splash(float x, float y, float power);
    }

    static final int NONE = 0, SIDE = 1, UP = 2, DOWN = 3, PINCH = 4;

    private final Host host;
    final List<PageView> pages = new ArrayList<>();
    PageView dock;
    private Map<Item, View> views = new IdentityHashMap<>();
    private Board board;
    int top, bottom;
    private int pageH, dockH, extra;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF glass = new RectF();
    int ink = 0xFFFFFFFF;

    /** Position, en pages. */
    private final Spring scroll = new Spring(230, true, .0008f, v -> place());
    private final Spring edit = new Spring(320, true, .002f, v -> place());
    private final int slop;
    private final GestureDetector taps;
    private final ScaleGestureDetector pinch;
    private VelocityTracker speed;
    private float startX, startY, startScroll, pulledFrom;
    private int mode;
    private boolean waved;
    private ValueAnimator jiggle;

    Workspace(Context c, Host h) {
        super(c);
        host = h;
        setWillNotDraw(false);
        setClipChildren(false);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }

            @Override public boolean onSingleTapUp(MotionEvent e) {
                if (host.editing()) host.edit();
                else if (Prefs.i("indicator") == 3 && pill.contains(e.getX(), e.getY())) host.gesture(2);
                else host.splash(e.getX(), e.getY(), .45f);
                return true;
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                if (!host.editing()) host.gesture(Prefs.i("gTap"));
                return true;
            }

            @Override public void onLongPress(MotionEvent e) {
                if (mode != NONE || host.editing()) return;
                Ui.tick(Workspace.this, true);
                host.edit();
            }
        });
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            float sum;

            @Override public boolean onScaleBegin(ScaleGestureDetector d) {
                sum = 1;
                return true;
            }

            @Override public boolean onScale(ScaleGestureDetector d) {
                sum *= d.getScaleFactor();
                if (sum > 1.25f && mode != PINCH) {
                    mode = PINCH;
                    scroll.to(target());
                    host.gesture(Prefs.i("gSpread"));
                }
                if (sum < .82f && mode != PINCH) {
                    mode = PINCH;
                    scroll.to(target());
                    host.gesture(Prefs.i("gPinch"));
                }
                return true;
            }
        });
    }

    // --- Contenu ---

    /** Remet les vues en accord avec la disposition, en gardant celles qui existent. */
    void sync(Board b) {
        board = b;
        if (dock == null) {
            dock = new PageView(getContext(), Board.DOCK, b.dock, 1);
            addView(dock);
        }
        dock.cols = b.dock;
        int n = b.pages() + extra;
        while (pages.size() > n) removeView(pages.remove(pages.size() - 1));
        while (pages.size() < n) {
            PageView p = new PageView(getContext(), pages.size(), b.cols, b.rows);
            pages.add(p);
            addView(p, pages.size() - 1);
        }
        for (PageView p : pages) {
            p.cols = b.cols;
            p.rows = b.rows;
        }
        Map<Item, View> now = new IdentityHashMap<>();
        for (Item i : b.items) {
            PageView home = i.page == Board.DOCK ? dock : pages.get(i.page);
            View v = views.remove(i);
            // Une appli devenue dossier garde sa tuile, un widget jamais.
            if (v != null && v.getParent() != home) ((ViewGroup) v.getParent()).removeView(v);
            if (v == null) v = host.view(i);
            v.setTag(i);
            if (v.getParent() == null) home.addView(v);
            host.refresh(v, i);
            now.put(i, v);
        }
        for (View v : views.values()) if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
        views = now;
        for (PageView p : pages) p.requestLayout();
        dock.requestLayout();
        if (scroll.target > n - 1 && !Prefs.on("loop")) scroll.to(n - 1);
        requestLayout();
        place();
    }

    /** Oublie toutes les vues : la prochaine mise en place repart de zéro. */
    void clear() {
        for (PageView p : pages) removeView(p);
        pages.clear();
        if (dock != null) removeView(dock);
        dock = null;
        views.clear();
    }

    View view(Item i) { return views.get(i); }

    void refresh() {
        for (Map.Entry<Item, View> e : views.entrySet()) host.refresh(e.getValue(), e.getKey());
        invalidate();
    }

    /** Une page vide de plus, le temps d'un déplacement. */
    void extra(boolean yes) {
        if (extra == (yes ? 1 : 0)) return;
        extra = yes ? 1 : 0;
        sync(board);
    }

    int page() { return Math.floorMod(Math.round(scroll.value), Math.max(1, pages.size())); }

    PageView current() { return pages.get(Math.min(page(), pages.size() - 1)); }

    void go(int page, boolean smooth) {
        int n = pages.size();
        page = Math.max(0, Math.min(n - 1, page));
        if (smooth) scroll.to(page + (Prefs.on("loop") ? Math.round((scroll.value - page) / n) * n : 0));
        else scroll.set(page);
        host.page(page);
    }

    float editing() { return edit.value; }

    void edit(boolean yes) {
        edit.to(yes ? 1 : 0);
        if (jiggle != null) jiggle.cancel();
        jiggle = null;
        if (yes && Ui.motion()) {
            jiggle = ValueAnimator.ofFloat(0, (float) Math.PI * 2);
            jiggle.setDuration(340);
            jiggle.setInterpolator(new LinearInterpolator());
            jiggle.setRepeatCount(ValueAnimator.INFINITE);
            jiggle.addUpdateListener(a -> shake((float) a.getAnimatedValue()));
            jiggle.start();
        } else shake(-1);
    }

    private void shake(float phase) {
        for (PageView p : pages) {
            if (phase >= 0 && p.getVisibility() != VISIBLE) continue;
            for (int i = 0; i < p.getChildCount(); i++) {
                View v = p.getChildAt(i);
                v.setRotation(phase < 0 ? 0 : (float) Math.sin(phase + i * 1.9f) * (PageView.item(v).single() ? 1.5f : .4f));
            }
        }
    }

    // --- Mise en place ---

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        setMeasuredDimension(w, h);
        dockH = Icons.size() + Ui.px(30);
        pageH = h - top - bottom - dockH - Ui.px(38);
        for (PageView p : pages) {
            p.setPadding(Ui.px(10), 0, Ui.px(10), 0);
            p.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(pageH, MeasureSpec.EXACTLY));
        }
        if (dock != null) {
            int side = Ui.px(14);
            // Dock compact : juste la place de ses icônes, au milieu.
            if (Prefs.i("dockStyle") == 4) side = Math.max(side, (w - dock.cols * (Icons.size() + Ui.px(18))) / 2);
            dock.setPadding(side, 0, side, 0);
            dock.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dockH, MeasureSpec.EXACTLY));
        }
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int y = top + Ui.px(4);
        for (PageView p : pages) p.layout(0, y, r - l, y + pageH);
        if (dock != null) dock.layout(0, b - t - bottom - dockH - Ui.px(6), r - l, b - t - bottom - Ui.px(6));
        place();
    }

    private float offset(int i) {
        float d = i - scroll.value;
        int n = pages.size();
        if (!Prefs.on("loop") || n < 2) return d;
        d = d - (float) Math.floor(d / n) * n;
        return d >= n / 2f ? d - n : d;
    }

    /** Place chaque page selon la position et l'effet choisi. */
    private void place() {
        if (getWidth() == 0) return;
        float e = edit.value, w = getWidth() * Ui.mix(1, .84f, e), s = Ui.mix(1, .8f, e);
        int fx = e > .02f ? Effects.SLIDE : Prefs.i("effect");
        for (int i = 0; i < pages.size(); i++) {
            PageView p = pages.get(i);
            float d = offset(i);
            boolean seen = Math.abs(d) < (e > .02f ? 1.6f : .999f);
            p.setVisibility(seen ? VISIBLE : INVISIBLE);
            if (!seen) continue;
            Effects.apply(p, fx, d, w);
            if (fx == Effects.WAVE && (scroll.running() || mode == SIDE || waved)) Effects.wave(p, d, w);
            if (e != 0) {
                p.setPivotY(pageH * .3f);
                p.setScaleX(s);
                p.setScaleY(s);
            }
            p.card(Ui.clamp(e));
            // Le dépoli des cartes suit leur place sur le fond.
            if (Frost.on()) for (int k = 0; k < p.getChildCount(); k++) if (p.getChildAt(k) instanceof ClockView) p.getChildAt(k).invalidate();
        }
        waved = fx == Effects.WAVE && (scroll.running() || mode == SIDE);
        if (dock != null) {
            dock.setTranslationY(e * Ui.dp(140));
            dock.setAlpha(Ui.clamp(1 - e * 1.5f));
        }
        invalidate();
    }

    /** Les icônes arrivent en partant du centre. */
    void enter() {
        int style = Prefs.i("enter");
        if (style == 0 || !Ui.motion() || pages.isEmpty() || getWidth() == 0) return;
        for (PageView p : new PageView[]{current(), dock}) for (int i = 0; i < p.getChildCount(); i++) {
            View v = p.getChildAt(i);
            Item it = PageView.item(v);
            if (v.getVisibility() != VISIBLE) continue;
            float cx = it.x + it.w / 2f - p.cols / 2f, cy = p == dock ? p.rows : it.y + it.h / 2f - board.rows / 2f;
            float far = (float) Math.hypot(cx, cy);
            v.animate().cancel();
            v.setAlpha(0);
            if (style == 1) { // Éclosion : du centre vers les bords
                v.setTranslationX(cx * Ui.dp(26));
                v.setTranslationY(cy * Ui.dp(26));
                v.setScaleX(1.35f);
                v.setScaleY(1.35f);
            } else if (style == 2) { // Montée, ligne après ligne
                v.setTranslationY(Ui.dp(120));
                far = p == dock ? board.rows * .7f : it.y * .7f;
            } else { // Bulles
                v.setScaleX(.2f);
                v.setScaleY(.2f);
                far = (it.x * 7 + it.y * 5) % 9 * .5f;
            }
            v.animate().alpha(1).scaleX(1).scaleY(1).translationX(0).translationY(0).setStartDelay(Ui.time(Math.round(far * 38)))
                    .setDuration(Ui.time(460)).setInterpolator(style == 3 ? new android.view.animation.OvershootInterpolator(1.6f) : Ui.TIDE);
        }
    }

    @Override protected void onDraw(Canvas c) {
        if (dock == null || board == null) return;
        float e = Ui.clamp(edit.value);
        int look = Prefs.i("dockStyle");
        if (look != 0 && e < 1) {
            float side = look == 1 ? Ui.dp(12) : look == 4 ? dock.getPaddingLeft() - Ui.dp(8) : 0, y = dock.getTop() + dock.getTranslationY();
            if (look == 1 || look == 4) glass.set(side, y, getWidth() - side, y + dockH);
            else glass.set(0, y - Ui.dp(6), getWidth(), getHeight() + Ui.dp(60));
            Glass.draw(c, glass, Ui.dp(30), look == 3 ? Ui.accent(getContext()) : 0xFFFFFF, Prefs.i("dockAlpha") / 100f, 1 - e);
        }
        int n = pages.size(), kind = Prefs.i("indicator");
        if (kind == 3) {
            // La pastille de recherche s'efface devant les points le temps de changer de page.
            float turn = n < 2 ? 0 : Ui.clamp(Math.abs(scroll.value - Math.round(scroll.value)) * 5);
            pill(c, (1 - turn) * (1 - e));
            shown = Math.max(turn, e);
            kind = 0;
        } else shown = 1;
        if (kind == 2 || n < 2 || shown <= 0) return;
        float y = top + pageH * Ui.mix(1, .87f, e) + Ui.dp(15), gap = Ui.dp(12), x0 = getWidth() / 2f - (n - 1) * gap / 2;
        float at = Prefs.on("loop") ? scroll.value - (float) Math.floor(scroll.value / n) * n : Math.max(0, Math.min(n - 1, scroll.value));
        if (kind == 0) {
            // Le point actif s'étire d'une page à l'autre.
            paint.setColor(Ui.alpha(ink, .4f * shown));
            for (int i = 0; i < n; i++) c.drawCircle(x0 + i * gap, y, Ui.dp(2.6f), paint);
            float base = Math.min((float) Math.floor(at), n - 1), f = at - base, r = Ui.dp(3.2f);
            float a = x0 + (base + Ui.span(f, .4f, 1)) * gap, b = x0 + (base + Ui.span(f, 0, .6f)) * gap;
            if (base == n - 1 && f > 0) { a = x0 + (n - 1) * gap; b = a; }
            paint.setColor(Ui.alpha(ink, shown));
            c.drawRoundRect(a - r, y - r, b + r, y + r, r, r, paint);
        } else {
            float wide = Ui.dp(56), part = wide / n, x = getWidth() / 2f - wide / 2, r = Ui.dp(1.5f);
            paint.setColor(Ui.alpha(ink, .35f));
            c.drawRoundRect(x, y - r, x + wide, y + r, r, r, paint);
            paint.setColor(ink);
            float a = x + Math.min(at, n - 1) * part;
            c.drawRoundRect(a, y - r, a + part, y + r, r, r, paint);
        }
    }

    private float shown = 1;
    private final android.graphics.RectF pill = new android.graphics.RectF();

    private void pill(Canvas c, float a) {
        String s = Ui.t("Recherche", "Search");
        paint.setTextSize(Ui.dp(13));
        paint.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        float w = paint.measureText(s) + Ui.dp(42), y = top + pageH + Ui.dp(12), x = (getWidth() - w) / 2, h = Ui.dp(14);
        pill.set(x, y - h, x + w, y + h);
        if (a <= 0) return;
        Glass.draw(c, pill, h, 0x101216, .32f, a);
        paint.setColor(Ui.alpha(0xFFFFFFFF, a));
        c.drawText(s, x + Ui.dp(28), y + Ui.dp(4.6f), paint);
        paint.setStyle(android.graphics.Paint.Style.STROKE);
        paint.setStrokeWidth(Ui.dp(1.5f));
        c.drawCircle(x + Ui.dp(17), y - Ui.dp(.8f), Ui.dp(3.8f), paint);
        c.drawLine(x + Ui.dp(19.8f), y + Ui.dp(2), x + Ui.dp(22.4f), y + Ui.dp(4.6f), paint);
        paint.setStyle(android.graphics.Paint.Style.FILL);
    }

    // --- Gestes ---

    private float target() {
        int n = pages.size();
        float t = Math.round(scroll.value);
        return Prefs.on("loop") && n > 1 ? t : Math.max(0, Math.min(n - 1, t));
    }

    @Override public boolean shouldDelayChildPressedState() { return false; }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        // Toucher l'écran pendant qu'une page glisse la rattrape, sans ouvrir d'appli.
        boolean caught = scroll.running() && Math.abs(scroll.target - scroll.value) > .06f;
        track(e);
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) return caught;
        return mode != NONE;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        // Un geste intercepté a déjà commencé ailleurs : seuls les gestes sur le vide comptent comme appuis.
        track(e);
        if (mode == NONE || e.getActionMasked() == MotionEvent.ACTION_CANCEL) taps.onTouchEvent(e);
        else {
            MotionEvent x = MotionEvent.obtain(e);
            x.setAction(MotionEvent.ACTION_CANCEL);
            taps.onTouchEvent(x);
            x.recycle();
        }
        if (over(e)) mode = NONE;
        return true;
    }

    private static boolean over(MotionEvent e) { return e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL; }

    private long tracked;
    private int trackedAction = -1;

    private void track(MotionEvent e) {
        int action = e.getActionMasked();
        // Le même événement passe par les deux méthodes : on ne le compte qu'une fois.
        if (e.getEventTime() == tracked && action == trackedAction) return;
        tracked = e.getEventTime();
        trackedAction = action;
        if (action == MotionEvent.ACTION_DOWN) {
            mode = NONE;
            startX = e.getX();
            startY = e.getY();
            startScroll = scroll.value;
            if (speed != null) speed.recycle();
            speed = VelocityTracker.obtain();
            if (scroll.running()) scroll.stop();
        }
        if (speed == null) return;
        speed.addMovement(e);
        if (!host.editing()) pinch.onTouchEvent(e);
        float dx = e.getX() - startX, dy = e.getY() - startY;
        if (action == MotionEvent.ACTION_MOVE) {
            if (mode == NONE && e.getPointerCount() == 1 && Math.max(Math.abs(dx), Math.abs(dy)) > slop) {
                if (Math.abs(dx) > Math.abs(dy)) {
                    mode = SIDE;
                    startX = e.getX();
                    startScroll = scroll.value;
                } else if (!host.editing()) {
                    mode = dy < 0 ? UP : DOWN;
                    pulledFrom = e.getY();
                    if (mode == DOWN) {
                        Ui.tick(this, false);
                        host.gesture(Prefs.i("gDown"));
                    }
                }
            }
            if (mode == SIDE) {
                float to = startScroll - (e.getX() - startX) / (getWidth() * Ui.mix(1, .84f, edit.value));
                int last = pages.size() - 1;
                if (!Prefs.on("loop") || last < 1) {
                    if (to < 0) to /= 3;
                    if (to > last) to = last + (to - last) / 3;
                }
                scroll.set(to);
            } else if (mode == UP && Prefs.i("gUp") == 1) host.pull(e.getY() - pulledFrom);
        } else if (over(e)) {
            speed.computeCurrentVelocity(1000);
            if (mode == SIDE || mode == NONE && scroll.value != Math.round(scroll.value)) {
                float v = -speed.getXVelocity() / getWidth();
                float to = Math.abs(v) > .35f ? (v > 0 ? (float) Math.floor(scroll.value) + 1 : (float) Math.ceil(scroll.value) - 1) : Math.round(scroll.value);
                // Jamais plus d'une page à la fois.
                to = Math.max(Math.round(startScroll) - 1, Math.min(Math.round(startScroll) + 1, to));
                if (!Prefs.on("loop") || pages.size() < 2) to = Math.max(0, Math.min(pages.size() - 1, to));
                scroll.to(to, v, null);
                host.page(Math.floorMod(Math.round(to), pages.size()));
            } else if (mode == UP) {
                if (Prefs.i("gUp") == 1) host.pulled(speed.getYVelocity());
                else if (action == MotionEvent.ACTION_UP) host.gesture(Prefs.i("gUp"));
            }
            speed.recycle();
            speed = null;
        }
    }

    /** Case visée sur l'accueil : {page, x, y}, ou null. */
    int[] cell(float x, float y, Item it) {
        PageView p = y > dock.getTop() - Ui.dp(8) && edit.value < .5f ? dock : current();
        RectF r = Ui.inside(p, this);
        float k = r.width() / p.getWidth();
        float cw = p.cellW() * k, ch = p.cellH() * k;
        // Coin de l'élément, à partir de son milieu.
        float cx = (x - r.left - p.getPaddingLeft() * k) / cw - (it.w - 1) / 2f, cy = (y - r.top) / ch - (it.h - 1) / 2f;
        int gx = Math.max(0, Math.min(p.cols - it.w, (int) Math.floor(cx))), gy = Math.max(0, Math.min(p.rows - it.h, (int) Math.floor(cy)));
        if (p.cols < it.w || p.rows < it.h) return null;
        return new int[]{p.page, gx, gy};
    }

    PageView pageOf(int page) { return page == Board.DOCK ? dock : pages.get(page); }
}

package app.maree;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * Couvre l'écran pendant que l'appli démarre.
 *
 * Une appli met de 100 ms à plusieurs secondes avant sa première image. Pendant ce temps, l'icône s'ouvre
 * jusqu'à devenir l'écran de démarrage de l'appli, et son dessin se fond dans la couleur pour ne pas faire doublon. L'appli apparaît par-dessus,
 * sur la même couleur : ni saut, ni écran vide. Au retour, le même chemin se fait à l'envers.
 */
@SuppressLint("ViewConstructor")
final class CoverView extends View {
    interface Watcher { void depth(float t); }

    private final Opening opening = new Opening();
    private final RectF from = new RectF();
    private final Watcher watcher;
    private ValueAnimator run;
    private Bitmap icon;
    private int color, style;
    private float t, round;
    private long full;
    private boolean vanish;
    private Runnable almost, after;
    App app;

    CoverView(Context c, Watcher w) {
        super(c);
        watcher = w;
        setVisibility(GONE);
    }

    boolean shown() { return getVisibility() == VISIBLE; }

    /** Taille de l'icône sur l'écran de démarrage d'Android. */
    static float big() { return Ui.dp(160); }

    /** Vrai tant que l'écran est couvert : rien ne se touche dessous. */
    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) { return true; }

    @Override public boolean hasOverlappingRendering() { return false; }

    /** L'appli prend la suite : plus rien à animer ici, tout le processeur est pour elle. */
    void rest() { full = 0; }

    void color(int c) {
        color = c;
        invalidate();
    }

    void icon(Bitmap b) {
        if (b == null) return;
        icon = b;
        invalidate();
    }

    /** go : à appeler quand l'écran est presque couvert. */
    void open(App a, RectF where, float round, int color, Bitmap icon, Runnable go) {
        app = a;
        from.set(where);
        this.round = round;
        this.color = color;
        this.icon = icon;
        style = Prefs.i("open");
        vanish = false;
        almost = go;
        after = null;
        t = 0;
        setAlpha(1);
        setVisibility(VISIBLE);
        play(1, Ui.time(style == Opening.GROW || style == Opening.RISE || style == Opening.CIRCLE ? 420 : 560), Prefs.i("launch") == 1 ? 0 : .62f);
    }

    /** Referme vers cette place ; null si l'icône n'est plus à l'écran. */
    void close(RectF where, float round, Runnable done) {
        if (!shown()) return;
        almost = null;
        after = done;
        if (where != null) {
            from.set(where);
            this.round = round;
            vanish = false;
        } else {
            float s = Ui.dp(56);
            from.set(getWidth() / 2f - s / 2, getHeight() * .62f, getWidth() / 2f + s / 2, getHeight() * .62f + s);
            vanish = true;
        }
        if (style == Opening.NONE) style = Opening.GROW;
        play(0, Ui.time(style == Opening.GROW ? 440 : 480), 2);
    }

    /** Se retire sans rien oublier : l'écran d'une appli lente est peut-être déjà devant. */
    void step(boolean aside) {
        if (app == null) return;
        setVisibility(aside ? GONE : VISIBLE);
        watcher.depth(aside ? 0 : t);
    }

    /** Tout de suite, sans animation. */
    void drop() {
        if (run != null) run.cancel();
        run = null;
        almost = null;
        Runnable r = after;
        after = null;
        t = 0;
        app = null;
        icon = null;
        setVisibility(GONE);
        watcher.depth(0);
        if (r != null) r.run();
    }

    private void play(float to, long ms, float goAt) {
        if (run != null) run.cancel();
        if (!Ui.motion()) {
            t = to;
            go();
            if (to == 0) drop();
            return;
        }
        float start = t;
        full = 0;
        run = ValueAnimator.ofFloat(0, 1);
        run.setDuration(ms);
        run.setInterpolator(null);
        run.addUpdateListener(v -> {
            float x = (float) v.getAnimatedValue();
            t = Ui.mix(start, to, Ui.TIDE.getInterpolation(x));
            if (to == 0 && vanish) setAlpha(Ui.span(t, .05f, .5f));
            watcher.depth(t);
            invalidate();
            if (x >= goAt) go();
            if (x < 1) return;
            run = null;
            if (to == 0) drop();
            else full = SystemClock.uptimeMillis();
        });
        run.start();
    }

    private void go() {
        Runnable r = almost;
        almost = null;
        if (r != null) r.run();
    }

    private final android.graphics.Paint ink = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

    /** L'appli tarde vraiment : trois points battent doucement au milieu. */
    private void dots(Canvas c, float wait) {
        if (wait <= 0) return;
        int base = android.graphics.Color.luminance(color | 0xFF000000) > .5f ? 0x000000 : 0xFFFFFF;
        for (int i = 0; i < 3; i++) {
            float k = .5f + .5f * (float) Math.sin(wait * 6 - i * .9f);
            ink.setColor(Ui.alpha(base, Ui.clamp(wait * 2.5f) * (.25f + .45f * k)));
            c.drawCircle(getWidth() / 2f + (i - 1) * Ui.dp(18), getHeight() / 2f, Ui.dp(3.6f + 1.4f * k), ink);
        }
    }

    @Override protected void onDraw(Canvas c) {
        float breath = 1;
        if (full != 0 && run == null) {
            // L'appli tarde : l'icône respire, l'écran ne paraît jamais figé.
            float wait = (SystemClock.uptimeMillis() - full - 350) / 1000f;
            if (wait > 0) breath = 1 + .045f * (float) Math.sin(wait * Math.PI * 1.6) * Ui.clamp(wait * 2);
            postInvalidateOnAnimation();
        }
        opening.draw(c, style, t, from, getWidth(), getHeight(), icon, color, round, big(), breath);
        if (full != 0 && run == null && !Prefs.on("logo")) dots(c, (SystemClock.uptimeMillis() - full - 700) / 1000f);
    }
}

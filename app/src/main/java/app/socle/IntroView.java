package app.socle;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.View;
import java.util.function.Supplier;

/**
 * Ouverture de l'appli : le téléphone se dessine, se remplit, puis va se poser
 * à sa place sur l'accueil pendant que le fond vert s'ouvre.
 */
final class IntroView extends View {
    private static final int TIME = 1700;
    /** Moment où l'accueil commence à apparaître. */
    private static final float OPEN = .62f;
    private static final String NAME = "Socle";
    private static final int WHITE = 0xFFFFFFFF, MINT = 0xFF63D8B0;

    private final Silhouette s;
    private final Palette p;
    private final int green;
    private final float dp;
    private final Paint word = new Paint(Paint.ANTI_ALIAS_FLAG), back = new Paint();
    private final Path hole = new Path();
    private final ArgbEvaluator color = new ArgbEvaluator();
    private final Supplier<PhoneView> home;
    private final Runnable open, end;
    private final ValueAnimator anim = ValueAnimator.ofFloat(0, 1);
    private final int[] here = new int[2], there = new int[2];
    private float t;
    private boolean started, opened;

    /** open : le fond commence à s'ouvrir. end : terminé, la vue peut partir. */
    IntroView(Context c, Palette p, Typeface font, Supplier<PhoneView> home, Runnable open, Runnable end) {
        super(c);
        this.p = p;
        this.home = home;
        this.open = open;
        this.end = end;
        dp = getResources().getDisplayMetrics().density;
        green = c.getColor(R.color.icon_bg);
        s = new Silhouette(dp);
        back.setColor(green);
        word.setTypeface(font);
        word.setFontVariationSettings("'wght' 700, 'opsz' 48");
        word.setTextSize(46 * dp);
        word.setLetterSpacing(-.015f);
        word.setColor(WHITE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Un toucher passe directement à l'accueil.
        setOnClickListener(v -> { if (started && t < OPEN) anim.setCurrentFraction(OPEN); });
    }

    void start() {
        if (started) return;
        started = true;
        anim.setDuration(TIME);
        anim.setInterpolator(null);
        anim.addUpdateListener(a -> {
            t = a.getAnimatedFraction();
            if (t >= OPEN) open();
            invalidate();
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                open();
                end.run();
            }
        });
        anim.start();
    }

    private void open() {
        if (opened) return;
        opened = true;
        open.run();
    }

    @Override protected void onDetachedFromWindow() {
        anim.removeAllListeners();
        anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), out = Motion.span(t, OPEN, 1);
        float go = out * out * (3 - 2 * out);
        float tall = Math.min(210 * dp, h * .4f), cx = w / 2, top = h * .45f - tall / 2, level = .46f * Motion.ease(Motion.span(t, .14f, .55f));

        PhoneView to = home.get();
        boolean land = to != null && to.isAttachedToWindow() && to.getHeight() > 0;
        float alpha = 1;
        if (land) {
            getLocationInWindow(here);
            to.getLocationInWindow(there);
            cx = Motion.mix(cx, there[0] - here[0] + to.getWidth() / 2f, go);
            top = Motion.mix(top, there[1] - here[1] + 2 * dp, go);
            tall = Motion.mix(tall, to.getHeight() - 4 * dp, go);
            level = Motion.mix(level, to.target(), go);
        } else {
            alpha = 1 - out;
        }

        // Le fond s'ouvre en cercle à partir du téléphone.
        c.save();
        if (out > 0) {
            hole.rewind();
            hole.addCircle(cx, top + tall / 2, (float) Math.hypot(w, h) * .8f * out * out, Path.Direction.CW);
            c.clipOutPath(hole);
        }
        c.drawRect(0, 0, w, h, back);
        c.restore();

        if (alpha > 0) {
            float tone = land ? go : 0;
            s.colors(mix(WHITE, p.ink, Math.min(1, tone * 2)), p.surface, mix(MINT, p.accent, tone));
            s.line.setAlpha((int) (255 * alpha));
            s.glass.setAlpha((int) (255 * (land ? Motion.span(out, 0, .4f) : 0)));
            s.fill.setAlpha((int) (255 * alpha));
            s.drawn = Motion.ease(Motion.span(t, 0, .34f));
            s.draw(c, cx, top, tall, w, alpha < .3f ? 0 : level, Motion.mix(5, 2.5f, go) * dp, false, -1);
        }

        float x = (w - word.measureText(NAME)) / 2, line = h * .45f + Math.min(210 * dp, h * .4f) / 2 + 74 * dp;
        for (int i = 0; i < NAME.length(); i++) {
            float in = Motion.ease(Motion.span(t, .2f + i * .035f, .42f + i * .035f)), gone = Motion.span(out, 0, .35f);
            word.setAlpha((int) (255 * in * (1 - gone)));
            c.drawText(NAME, i, i + 1, x + word.measureText(NAME, 0, i), line + 34 * dp * (1 - in) - 18 * dp * gone, word);
        }
    }

    private int mix(int a, int b, float x) { return (int) color.evaluate(x, a, b); }
}

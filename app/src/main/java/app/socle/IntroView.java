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
import android.view.animation.OvershootInterpolator;
import java.util.function.Supplier;

/**
 * Ouverture de l'appli : le téléphone se dessine, se remplit, puis va se poser
 * à sa place sur l'accueil pendant que le fond vert s'ouvre.
 * Au nouvel an, il lance d'abord un feu d'artifice et l'année change.
 */
final class IntroView extends View {
    private static final int TIME = 1700, PARTY = 4700, LANDING = 646;
    /** Au nouvel an, moment où l'année change, en millisecondes. */
    private static final int TURN = 1320;
    private static final String NAME = "Socle";
    private static final int WHITE = 0xFFFFFFFF, MINT = 0xFF63D8B0;

    private final Silhouette s;
    private final Palette p;
    private final int green;
    private final float dp;
    /** Année fêtée, ou 0 pour l'ouverture habituelle. */
    final int year;
    private final int time;
    /** Moment où l'accueil commence à apparaître, de 0 à 1. */
    private final float openAt;
    private final Fireworks fire;
    private final String wish = T.t("Happy New Year");
    private final Paint word = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG), back = new Paint();
    private final Path hole = new Path();
    private final ArgbEvaluator color = new ArgbEvaluator();
    private final Supplier<PhoneView> home;
    private final Runnable open, end;
    private final ValueAnimator anim = ValueAnimator.ofFloat(0, 1);
    private final OvershootInterpolator roll = new OvershootInterpolator(1.2f);
    private final int[] here = new int[2], there = new int[2];
    private float t;
    private boolean started, opened;

    /** open : le fond commence à s'ouvrir. end : terminé, la vue peut partir. */
    IntroView(Context c, Palette p, Typeface font, int year, Supplier<PhoneView> home, Runnable open, Runnable end) {
        super(c);
        this.p = p;
        this.year = year;
        time = year > 0 ? PARTY : TIME;
        openAt = 1 - (float) LANDING / time;
        this.home = home;
        this.open = open;
        this.end = end;
        dp = getResources().getDisplayMetrics().density;
        green = c.getColor(R.color.icon_bg);
        s = new Silhouette(dp);
        fire = year > 0 ? new Fireworks(dp) : null;
        back.setColor(green);
        word.setTypeface(font);
        word.setFontVariationSettings("'wght' 700, 'opsz' 48");
        word.setTextSize((year > 0 ? 68 : 46) * dp);
        word.setLetterSpacing(-.015f);
        word.setColor(WHITE);
        small.setTypeface(font);
        small.setFontVariationSettings("'wght' 600, 'opsz' 24");
        small.setTextSize(24 * dp);
        small.setTextAlign(Paint.Align.CENTER);
        small.setColor(WHITE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Un toucher passe directement à l'accueil.
        setOnClickListener(v -> { if (started && t < openAt) anim.setCurrentFraction(openAt); });
    }

    void start() {
        if (started) return;
        started = true;
        anim.setDuration(time);
        anim.setInterpolator(null);
        anim.addUpdateListener(a -> {
            t = a.getAnimatedFraction();
            if (t >= openAt) open();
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
        float w = getWidth(), h = getHeight(), out = Motion.span(t, openAt, 1), ms = t * time;
        float go = out * out * (3 - 2 * out);
        float tall = Math.min(210 * dp, h * .4f), cx = w / 2, top = h * .45f - tall / 2, level = .46f * Motion.ease(Motion.span(ms, 240, 935));
        if (fire != null) top += 7 * dp * Fireworks.kick(ms) * (1 - go);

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

        if (fire != null) fire.draw(c, ms, cx, top, 1 - Motion.span(out, 0, .4f));

        if (alpha > 0) {
            float tone = land ? go : 0;
            s.colors(mix(WHITE, p.ink, Math.min(1, tone * 2)), p.surface, mix(MINT, p.accent, tone));
            s.line.setAlpha((int) (255 * alpha));
            s.glass.setAlpha((int) (255 * (land ? Motion.span(out, 0, .4f) : 0)));
            s.fill.setAlpha((int) (255 * alpha));
            s.drawn = Motion.ease(Motion.span(ms, 0, 580));
            s.draw(c, cx, top, tall, w, alpha < .3f ? 0 : level, Motion.mix(5, 2.5f, go) * dp, false, -1);
        }

        float line = h * .45f + Math.min(210 * dp, h * .4f) / 2 + 74 * dp;
        if (fire != null) {
            year(c, w, line, ms, Motion.span(out, 0, .35f));
            return;
        }
        float x = (w - word.measureText(NAME)) / 2;
        for (int i = 0; i < NAME.length(); i++) {
            float in = Motion.ease(Motion.span(ms, 340 + i * 60, 714 + i * 60)), gone = Motion.span(out, 0, .35f);
            word.setAlpha((int) (255 * in * (1 - gone)));
            c.drawText(NAME, i, i + 1, x + word.measureText(NAME, 0, i), line + 34 * dp * (1 - in) - 18 * dp * gone, word);
        }
    }

    /** L'ancienne année apparaît, puis ses chiffres qui changent défilent vers la nouvelle. */
    private void year(Canvas c, float w, float line, float ms, float gone) {
        String old = String.valueOf(year - 1), now = String.valueOf(year);
        float in = Motion.ease(Motion.span(ms, 340, 760)), tall = 70 * dp;
        float cell = 0;
        for (char d = '0'; d <= '9'; d++) cell = Math.max(cell, word.measureText(String.valueOf(d)));
        float x = (w - cell * now.length()) / 2, y = line + 34 * dp * (1 - in) - 18 * dp * gone;
        c.save();
        c.clipRect(0, y - 58 * dp, w, y + 12 * dp);
        for (int i = 0; i < now.length(); i++) {
            float turn = old.charAt(i) == now.charAt(i) ? 0 : roll.getInterpolation(Motion.span(ms, TURN, TURN + 700));
            digit(c, old, i, x + cell * (i + .5f), y - tall * turn, in * (1 - gone) * (1 - Math.min(1, turn)));
            if (turn > 0) digit(c, now, i, x + cell * (i + .5f), y + tall * (1 - turn), in * (1 - gone) * Math.min(1, turn));
        }
        c.restore();
        float say = Motion.ease(Motion.span(ms, TURN + 350, TURN + 850));
        small.setAlpha((int) (255 * say * (1 - gone)));
        c.drawText(wish, w / 2, line + 42 * dp + 20 * dp * (1 - say) - 18 * dp * gone, small);
    }

    private void digit(Canvas c, String s, int i, float x, float y, float alpha) {
        word.setAlpha((int) (255 * alpha));
        c.drawText(s, i, i + 1, x - word.measureText(s, i, i + 1) / 2, y, word);
    }

    private int mix(int a, int b, float x) { return (int) color.evaluate(x, a, b); }
}

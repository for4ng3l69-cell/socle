package app.maree;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Le nouveau fond d'écran arrive en spirale, derrière les icônes. */
@SuppressLint("ViewConstructor")
final class Swirl extends View {
    private static final int BLADES = 6, STEPS = 22;
    private final Bitmap wall;
    private final Path path = new Path();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final ValueAnimator run = ValueAnimator.ofFloat(0, 1);
    private float t;

    Swirl(Context c, Bitmap wall, Runnable end) {
        super(c);
        this.wall = wall;
        run.setDuration(Ui.time(1250));
        run.setInterpolator(null);
        run.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            invalidate();
        });
        run.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) { end.run(); }
        });
    }

    void go() { run.start(); }

    /** Va directement à la fin. */
    void finish() { if (run.isStarted()) run.end(); }

    /** Des lames courbes qui partent du centre et s'élargissent jusqu'à se toucher. t = 0 : rien ; t = 1 : tout. */
    static void blades(Path path, float cx, float cy, float far, float t) {
        path.reset();
        double turn = t * 1.9, each = Math.PI * 2 / BLADES;
        for (int b = 0; b < BLADES; b++) {
            for (int side = 0; side < 2; side++) for (int k = 0; k <= STEPS; k++) {
                float q = side == 0 ? k / (float) STEPS : 1 - k / (float) STEPS;
                float wide = Ui.span(t, q * .38f, q * .38f + .6f);
                wide *= wide * (3 - 2 * wide);
                double g = b * each + q * 2.7 + turn + (side == 0 ? 0 : each * wide * 1.01);
                float x = cx + (float) Math.cos(g) * far * q, y = cy + (float) Math.sin(g) * far * q;
                if (side == 0 && k == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            path.close();
        }
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (t <= 0) return;
        if (t >= 1) {
            c.drawBitmap(wall, 0, 0, null);
            return;
        }
        // Un peu plus que la diagonale : entre deux points, le bord d'une lame coupe au plus court.
        blades(path, w / 2, h / 2, (float) Math.hypot(w, h) * .54f, t);
        c.save();
        c.clipPath(path);
        c.drawBitmap(wall, 0, 0, null);
        c.restore();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dp(1.6f));
        p.setColor(Ui.alpha(0xFFFFFF, .55f * (1 - t)));
        c.drawPath(path, p);
    }
}

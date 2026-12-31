package app.maree;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.widget.FrameLayout;

import java.util.Random;

/** Une icône retirée s'envole en poussière. */
@SuppressLint("ViewConstructor")
final class Dust extends View {
    private static final int SIDE = 26;
    private final float[] x = new float[SIDE * SIDE], y = new float[SIDE * SIDE], vx = new float[SIDE * SIDE], vy = new float[SIDE * SIDE], late = new float[SIDE * SIDE];
    private final int[] color = new int[SIDE * SIDE];
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float grain;
    private int n;
    private float t;

    private Dust(Context c, Bitmap b, RectF at) {
        super(c);
        Bitmap s = Bitmap.createScaledBitmap(b, SIDE, SIDE, true);
        Random r = new Random();
        grain = Math.max(at.width(), at.height()) / SIDE;
        for (int j = 0; j < SIDE; j++) for (int i = 0; i < SIDE; i++) {
            int q = s.getPixel(i, j);
            if (Color.alpha(q) < 40) continue;
            x[n] = at.left + (i + .5f) * at.width() / SIDE;
            y[n] = at.top + (j + .5f) * at.height() / SIDE;
            vx[n] = Ui.dp(30 + r.nextFloat() * 110);
            vy[n] = Ui.dp(-20 - r.nextFloat() * 120);
            // Le souffle vient de la gauche : ce côté part en premier.
            late[n] = i / (float) SIDE * .45f + r.nextFloat() * .1f;
            color[n++] = q;
        }
    }

    static void blow(FrameLayout root, Bitmap b, RectF at) {
        if (!Ui.motion() || at.isEmpty()) return;
        Dust d = new Dust(root.getContext(), b, at);
        d.setElevation(Ui.dp(24));
        d.setOutlineProvider(null);
        root.addView(d, new FrameLayout.LayoutParams(-1, -1));
        ValueAnimator a = ValueAnimator.ofFloat(0, 1);
        a.setDuration(Ui.time(950));
        a.setInterpolator(null);
        a.addUpdateListener(v -> {
            d.t = (float) v.getAnimatedValue();
            d.invalidate();
            if (d.t == 1) root.post(() -> root.removeView(d));
        });
        a.start();
    }

    @Override public boolean hasOverlappingRendering() { return false; }

    @Override protected void onDraw(Canvas c) {
        for (int i = 0; i < n; i++) {
            float k = Ui.span(t, late[i], late[i] + .45f);
            if (k >= 1) continue;
            float s = grain * Ui.mix(.72f, .15f, k), e = k * k;
            p.setColor(color[i]);
            p.setAlpha(Math.round(Color.alpha(color[i]) * (1 - k)));
            float px = x[i] + vx[i] * e, py = y[i] + vy[i] * e + (float) Math.sin(k * 5 + i) * Ui.dp(5) * k;
            c.drawRect(px - s, py - s, px + s, py + s, p);
        }
    }
}

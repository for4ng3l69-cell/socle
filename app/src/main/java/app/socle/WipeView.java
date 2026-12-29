package app.socle;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.view.View;
import android.view.ViewGroup;

/** Image de l'ancien écran, percée d'un cercle qui grandit depuis le doigt : couleur, thème, langue. */
final class WipeView extends View {
    private static Bitmap old;
    private static float x, y;

    private final Bitmap image = old;
    private final Path hole = new Path();
    private final ValueAnimator anim = ValueAnimator.ofFloat(0, 1);

    private WipeView(Context c) {
        super(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** À appeler juste avant de recréer l'écran. */
    static void keep(View v, float px, float py) {
        old = null;
        if (!Motion.on() || v.getWidth() == 0) return;
        try {
            Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(b));
            old = b;
            x = px;
            y = py;
        } catch (OutOfMemoryError | RuntimeException e) {
            // L'écran changera simplement d'un coup.
        }
    }

    static void play(ViewGroup shell) {
        if (old == null) return;
        WipeView w = new WipeView(shell.getContext());
        old = null;
        shell.addView(w, new ViewGroup.LayoutParams(-1, -1));
        w.anim.setDuration(520);
        w.anim.addUpdateListener(a -> w.invalidate());
        w.anim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) { shell.post(() -> shell.removeView(w)); }
        });
        w.anim.start();
    }

    @Override protected void onDetachedFromWindow() {
        anim.removeAllListeners();
        anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas c) {
        hole.rewind();
        hole.addCircle(x, y, (float) Math.hypot(getWidth(), getHeight()) * (float) anim.getAnimatedValue(), Path.Direction.CW);
        c.clipOutPath(hole);
        c.drawBitmap(image, 0, 0, null);
    }
}

package app.maree;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

/** Enveloppe d'un widget : laisse passer les appuis, mais garde l'appui long pour le déplacer. */
final class WidgetBox extends FrameLayout {
    private boolean held;
    private float x, y;
    private final int slop;
    private final Runnable hold = () -> held = performLongClick();
    /** Pendant l'organisation de l'accueil, le widget lui-même ne répond plus. */
    static boolean frozen;

    WidgetBox(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setLongClickable(true);
    }

    private void watch(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                held = false;
                x = e.getX();
                y = e.getY();
                removeCallbacks(hold);
                postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(e.getX() - x, e.getY() - y) > slop) removeCallbacks(hold);
                break;
            default:
                removeCallbacks(hold);
        }
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        watch(e);
        return held || frozen;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN) watch(e);
        return true;
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(hold);
        super.onDetachedFromWindow();
    }
}

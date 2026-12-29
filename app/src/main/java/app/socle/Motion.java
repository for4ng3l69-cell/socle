package app.socle;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.StateListAnimator;
import android.animation.ValueAnimator;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import android.view.animation.AnimationSet;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LayoutAnimationController;
import android.view.animation.OvershootInterpolator;
import android.view.animation.TranslateAnimation;
import android.widget.ListView;
import android.widget.TextView;

/** Animations de l'interface. Aucune si le téléphone est réglé pour ne pas en montrer. */
final class Motion {
    private static final DecelerateInterpolator SLOW = new DecelerateInterpolator(2);

    private Motion() { }

    static boolean on() { return ValueAnimator.areAnimatorsEnabled(); }

    static float ease(float t) { return SLOW.getInterpolation(t); }

    /** Part de t écoulée entre a et b, de 0 à 1. */
    static float span(float t, float a, float b) { return Math.max(0, Math.min(1, (t - a) / (b - a))); }

    static float mix(float a, float b, float t) { return a + (b - a) * t; }

    private static float dp(View v, float x) { return x * v.getResources().getDisplayMetrics().density; }

    /** L'ancien écran s'efface pendant que le nouveau glisse à sa place. */
    static void swap(ViewGroup root, View old, View now, boolean forward) {
        if (!on()) return;
        float way = dp(root, forward ? 36 : -36);
        if (old != null && old.getWidth() > 0) {
            // Hors de la page : il ne reçoit plus les touches.
            root.getOverlay().add(old);
            old.animate().cancel();
            old.animate().alpha(0).translationX(-way).setDuration(110).withEndAction(() -> root.getOverlay().remove(old));
        }
        now.setAlpha(0);
        now.setTranslationX(way);
        now.animate().alpha(1).translationX(0).setDuration(280).setInterpolator(SLOW);
    }

    /** Les éléments montent l'un après l'autre. */
    static void cascade(ViewGroup g, View except) {
        if (!on()) return;
        int n = 0;
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v != except && v.getVisibility() == View.VISIBLE) rise(v, Math.min(n++, 10) * 40);
        }
    }

    static void rise(View v, long delay) {
        if (!on()) return;
        float alpha = v.getAlpha();
        v.setAlpha(0);
        v.setTranslationY(dp(v, 22));
        v.animate().alpha(alpha).translationY(0).setStartDelay(delay).setDuration(360).setInterpolator(SLOW);
    }

    /** Ce qui s'ajoute plus tard dans ce groupe monte aussi, l'un après l'autre. */
    static void alive(ViewGroup g) {
        g.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            long last;
            int n;

            @Override public void onChildViewAdded(View parent, View child) {
                long now = SystemClock.uptimeMillis();
                n = now - last > 60 ? 0 : n + 1;
                last = now;
                rise(child, Math.min(n, 10) * 45);
            }

            @Override public void onChildViewRemoved(View parent, View child) { }
        });
    }

    /** Se tasse un peu sous le doigt. */
    static void press(View v) {
        StateListAnimator s = new StateListAnimator();
        s.addState(new int[]{android.R.attr.state_pressed}, scale(.96f, 90));
        AnimatorSet up = scale(1, 260);
        up.setInterpolator(new OvershootInterpolator(3));
        s.addState(new int[]{}, up);
        v.setStateListAnimator(s);
    }

    private static AnimatorSet scale(float to, int time) {
        AnimatorSet a = new AnimatorSet();
        a.playTogether(ObjectAnimator.ofFloat(null, View.SCALE_X, to), ObjectAnimator.ofFloat(null, View.SCALE_Y, to));
        a.setDuration(time);
        return a;
    }

    /** Petit rebond pour ce qui vient de changer. */
    static void pop(View v) {
        if (!on()) return;
        v.setScaleX(.7f);
        v.setScaleY(.7f);
        v.animate().scaleX(1).scaleY(1).setStartDelay(0).setDuration(380).setInterpolator(new OvershootInterpolator(2.5f));
    }

    /** Change un texte en douceur. */
    static void say(TextView t, String s) {
        if (s.contentEquals(t.getText())) return;
        t.setText(s);
        if (!on()) return;
        t.setAlpha(0);
        t.animate().alpha(1).setStartDelay(0).setDuration(320);
    }

    /** Lignes d'une longue liste, à son ouverture seulement. */
    static void list(ListView l) {
        if (!on()) return;
        AnimationSet a = new AnimationSet(true);
        a.addAnimation(new AlphaAnimation(0, 1));
        a.addAnimation(new TranslateAnimation(0, 0, dp(l, 22), 0));
        a.setDuration(300);
        a.setInterpolator(SLOW);
        l.setLayoutAnimation(new LayoutAnimationController(a, .1f));
    }
}

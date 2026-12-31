package app.maree;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;

import java.util.Locale;

/** Petits outils communs : mesures, couleurs, textes. */
final class Ui {
    static final DecelerateInterpolator SLOW = new DecelerateInterpolator(2);
    /** Départ vif, arrivée très douce. */
    static final PathInterpolator TIDE = new PathInterpolator(.2f, .0f, .0f, 1f);

    private Ui() { }

    static float dp(float x) { return x * Resources.getSystem().getDisplayMetrics().density; }

    static int px(float x) { return Math.round(dp(x)); }

    static float mix(float a, float b, float t) { return a + (b - a) * t; }

    static float clamp(float x) { return Math.max(0, Math.min(1, x)); }

    /** Part de t écoulée entre a et b, de 0 à 1. */
    static float span(float t, float a, float b) { return clamp((t - a) / (b - a)); }

    static boolean motion() { return ValueAnimator.areAnimatorsEnabled(); }

    /** Durée adaptée à la vitesse choisie. */
    static long time(long ms) { return ms * 100 / Math.max(25, Prefs.i("speed")); }

    static String t(String fr, String en) { return Locale.getDefault().getLanguage().equals("fr") ? fr : en; }

    static boolean dark(Context c) {
        int d = Prefs.i("dark");
        if (d != 0) return d == 2;
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    static int accent(Context c) {
        int a = Prefs.i("accent");
        if (a != 0) return a;
        return Build.VERSION.SDK_INT >= 31 ? c.getColor(android.R.color.system_accent1_500) : 0xFF0B8A83;
    }

    static int back(Context c) { return dark(c) ? 0xFF0D0F10 : 0xFFF2F4F5; }

    static int card(Context c) { return dark(c) ? 0xFF1D2022 : 0xFFFFFFFF; }

    static int text(Context c) { return dark(c) ? 0xFFF1F3F3 : 0xFF14181A; }

    static int faint(Context c) { return dark(c) ? 0xFF9AA3A6 : 0xFF667075; }

    static int alpha(int color, float a) { return (color & 0xFFFFFF) | Math.round(clamp(a) * 255) << 24; }

    /** Vrai si le téléphone sait flouter ce qui est derrière l'accueil. */
    static boolean blurs(Context c) {
        return Build.VERSION.SDK_INT >= 31 && Prefs.on("blur") && c.getSystemService(android.view.WindowManager.class).isCrossWindowBlurEnabled();
    }

    static int blend(int a, int b, float t) {
        return Color.argb(Math.round(mix(Color.alpha(a), Color.alpha(b), t)), Math.round(mix(Color.red(a), Color.red(b), t)),
                Math.round(mix(Color.green(a), Color.green(b), t)), Math.round(mix(Color.blue(a), Color.blue(b), t)));
    }

    /** Texte lisible sur cette couleur. */
    static int on(int color) { return Color.luminance(color) > .45f ? 0xFF14181A : Color.WHITE; }

    static Drawable round(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    static Drawable touch(Context c, int color, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(alpha(accent(c), .22f)), color == 0 ? null : round(color, radius), round(Color.WHITE, radius));
    }

    static void tick(View v, boolean strong) {
        if (Prefs.on("haptic")) v.performHapticFeedback(strong ? HapticFeedbackConstants.LONG_PRESS : HapticFeedbackConstants.CLOCK_TICK);
    }

    /** Place d'un rectangle de v dans un de ses parents, transformations comprises. */
    static RectF inside(View v, RectF local, View root) {
        RectF r = new RectF(local);
        while (v != root) {
            v.getMatrix().mapRect(r);
            r.offset(v.getLeft(), v.getTop());
            ViewParent p = v.getParent();
            if (!(p instanceof View)) break;
            v = (View) p;
            r.offset(-v.getScrollX(), -v.getScrollY());
        }
        return r;
    }

    static RectF inside(View v, View root) { return inside(v, new RectF(0, 0, v.getWidth(), v.getHeight()), root); }
}

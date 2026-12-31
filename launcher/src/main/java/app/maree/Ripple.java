package app.maree;

import android.animation.ValueAnimator;
import android.annotation.TargetApi;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.view.View;

/** Une onde qui traverse l'accueil et déforme les icônes comme la surface de l'eau. Dessinée par la puce graphique ; Android 13 ou plus. */
final class Ripple {
    private static final String CODE =
            "uniform shader content; uniform float2 at; uniform float front; uniform float wide; uniform float force;"
            + "half4 main(float2 p) {"
            + "  float2 d = p - at; float l = max(length(d), 1.0); float x = (l - front) / wide;"
            + "  float w = sin(x * 3.2) * exp(-x * x) * force;"
            + "  float2 q = p - d / l * w;"
            + "  half4 c = content.eval(q);"
            + "  c.rgb = min(c.rgb + c.a * half(max(0.0, w) / wide * 0.9), half3(c.a));"
            + "  return c; }";

    private static ValueAnimator run;

    private Ripple() { }

    /** power : 1 pour une onde franche, moins pour un simple frisson. */
    static void go(View v, float x, float y, float power) {
        if (Build.VERSION.SDK_INT < 33 || !Prefs.on("ripple") || !Ui.motion() || v.getWidth() == 0 || !v.isAttachedToWindow()) return;
        play(v, x, y, power);
    }

    static void stop() { if (run != null) run.cancel(); }

    @TargetApi(33)
    private static void play(View v, float x, float y, float power) {
        stop();
        RuntimeShader s;
        try {
            s = new RuntimeShader(CODE);
        } catch (RuntimeException e) {
            return; // Puce graphique capricieuse : pas d'onde, c'est tout.
        }
        float far = (float) Math.hypot(Math.max(x, v.getWidth() - x), Math.max(y, v.getHeight() - y)) + Ui.dp(120);
        s.setFloatUniform("at", x, y);
        s.setFloatUniform("wide", Ui.dp(70));
        ValueAnimator a = ValueAnimator.ofFloat(0, 1);
        a.setDuration(Ui.time(900));
        a.setInterpolator(null);
        a.addUpdateListener(k -> {
            float t = (float) k.getAnimatedValue();
            s.setFloatUniform("front", far * (1 - (1 - t) * (1 - t)));
            s.setFloatUniform("force", Ui.dp(26) * power * (1 - t));
            v.setRenderEffect(RenderEffect.createRuntimeShaderEffect(s, "content"));
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator b) {
                v.setRenderEffect(null);
                if (run == a) run = null;
            }
        });
        run = a;
        a.start();
    }
}

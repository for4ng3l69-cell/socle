package app.socle;

import android.graphics.Canvas;
import android.graphics.Paint;
import java.time.LocalDate;
import java.time.Month;
import java.util.function.Supplier;

/** Feu d'artifice du nouvel an : les fusées partent du haut du téléphone et éclatent dans le ciel. */
final class Fireworks {
    static Supplier<LocalDate> today = LocalDate::now;

    /** Montée d'une fusée, puis durée de son éclat, en millisecondes. */
    private static final int RISE = 420, GLOW = 1300;
    private static final int WHITE = 0xFFFFFFFF, MINT = 0xFF8FF0CC, GOLD = 0xFFFFD479, CORAL = 0xFFFF9C85;
    /** Départ (ms), position dans l'écran (de 0 à 1), rayon (dp), couleur. */
    private static final float[][] SHOTS = {
            {900, .50f, .13f, 118}, {1250, .20f, .20f, 84}, {1450, .81f, .17f, 92}, {1850, .36f, .09f, 78},
            {2050, .68f, .24f, 88}, {2350, .14f, .35f, 66}, {2450, .87f, .36f, 70}, {2600, .50f, .12f, 128}};
    private static final int[] COLORS = {GOLD, MINT, CORAL, WHITE, MINT, GOLD, WHITE, GOLD};

    private final Paint spark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;

    Fireworks(float dp) {
        this.dp = dp;
        spark.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Année à fêter, du 31 décembre au 7 janvier, ou 0. */
    static int year(LocalDate d) {
        if (d.getMonth() == Month.DECEMBER && d.getDayOfMonth() == 31) return d.getYear() + 1;
        return d.getMonth() == Month.JANUARY && d.getDayOfMonth() <= 7 ? d.getYear() : 0;
    }

    /** Recul du téléphone à chaque départ, de 0 à 1. */
    static float kick(float ms) {
        float k = 0;
        for (float[] s : SHOTS) if (ms >= s[0]) k = Math.max(k, 1 - Motion.span(ms, s[0], s[0] + 260));
        return k;
    }

    /** ms : temps écoulé. x, y : haut du téléphone. */
    void draw(Canvas c, float ms, float x, float y, float alpha) {
        if (alpha <= 0) return;
        for (int i = 0; i < SHOTS.length; i++) {
            float[] s = SHOTS[i];
            float age = ms - s[0];
            if (age < 0 || age > RISE + GLOW) continue;
            float tx = s[1] * c.getWidth(), ty = s[2] * c.getHeight();
            spark.setColor(COLORS[i]);
            if (age < RISE) rocket(c, age / RISE, x, y, tx, ty, alpha);
            else burst(c, (age - RISE) / GLOW, i, tx, ty, s[3] * dp, alpha);
        }
    }

    private void rocket(Canvas c, float t, float x, float y, float tx, float ty, float alpha) {
        spark.setStrokeWidth(3 * dp);
        for (int k = 0; k < 6; k++) {
            float a = Motion.ease(Math.max(0, t - k * .045f)), b = Motion.ease(Math.max(0, t - (k + 1) * .045f));
            spark.setAlpha((int) (255 * alpha * (1 - k / 6f)));
            c.drawLine(Motion.mix(x, tx, a), Motion.mix(y, ty, a), Motion.mix(x, tx, b), Motion.mix(y, ty, b), spark);
        }
    }

    private void burst(Canvas c, float t, int seed, float x, float y, float r, float alpha) {
        // Éclair bref au centre.
        float flash = 1 - Motion.span(t, 0, .16f);
        if (flash > 0) {
            spark.setAlpha((int) (150 * alpha * flash));
            c.drawCircle(x, y, r * .3f * (1.3f - flash), spark);
        }
        float head = Motion.ease(t), tail = Motion.ease(Math.max(0, t - .13f)), fall = r * .38f * t * t;
        float fallTail = r * .38f * (float) Math.pow(Math.max(0, t - .13f), 2), fade = 1 - Motion.span(t, .55f, 1);
        int n = 26;
        for (int k = 0; k < n; k++) {
            // Deux couronnes, un peu irrégulières.
            float far = (k % 2 == 0 ? 1 : .58f) * (.9f + .1f * (float) Math.sin(k * 12.9 + seed * 4.1));
            double way = 2 * Math.PI * k / n + seed * .7;
            float dx = (float) Math.cos(way) * r * far, dy = (float) Math.sin(way) * r * far;
            // Les étincelles scintillent en s'éteignant.
            float shine = t < .5f ? 1 : .6f + .4f * (float) Math.sin(t * 60 + k * 2.3);
            spark.setAlpha((int) (255 * alpha * fade * shine));
            spark.setStrokeWidth((k % 2 == 0 ? 3.6f : 2.8f) * dp * (1 - .5f * t));
            c.drawLine(x + dx * tail, y + dy * tail + fallTail, x + dx * head, y + dy * head + fall, spark);
        }
    }
}

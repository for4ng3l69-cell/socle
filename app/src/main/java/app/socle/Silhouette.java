package app.socle;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;

/** Dessin du téléphone et de son liquide, partagé par l'accueil et l'ouverture de l'appli. */
final class Silhouette {
    /** Durée d'une vague. L'horloge est commune : deux dessins superposés ondulent ensemble. */
    private static final int WAVE = 2600;

    final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), glass = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint soft = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF body = new RectF(), screen = new RectF();
    private final Path clip = new Path(), wave = new Path(), outline = new Path(), part = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final float dp;
    /** Part du contour déjà tracée. */
    float drawn = 1;

    Silhouette(float dp) {
        this.dp = dp;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeWidth(2.5f * dp);
    }

    void colors(int ink, int surface, int accent) {
        line.setColor(ink);
        glass.setColor(surface);
        fill.setColor(accent);
    }

    static float phase() { return (android.os.SystemClock.uptimeMillis() % WAVE) / (float) WAVE; }

    /** scan : position de 0 à 1 d'une barre de recherche, ou négatif. */
    void draw(Canvas c, float cx, float top, float h, float maxWidth, float level, float amp, boolean bubbles, float scan) {
        float w = Math.min(h * .49f, maxWidth), r = w * .17f, in = Math.min(7 * dp, w * .09f);
        body.set(cx - w / 2, top, cx + w / 2, top + h);
        c.drawRoundRect(body, r, r, glass);
        screen.set(body.left + in, body.top + in, body.right - in, body.bottom - in);
        float sr = Math.max(0, r - in * .8f), ph = phase();
        if (level > 0 || scan >= 0) {
            c.save();
            clip.rewind();
            clip.addRoundRect(screen, sr, sr, Path.Direction.CW);
            c.clipPath(clip);
            soft.setColor(fill.getColor());
            if (level > 0) {
                float y = screen.bottom - screen.height() * level;
                soft.setAlpha(80);
                wave(c, y - amp * .6f, amp, ph + .4f, soft);
                wave(c, y, amp, ph, fill);
                if (bubbles) bubbles(c, y);
            }
            if (scan >= 0) {
                float y = screen.top + screen.height() * scan, tall = screen.height() * .22f;
                soft.setAlpha(45);
                c.drawRect(screen.left, y - tall / 2, screen.right, y + tall / 2, soft);
                c.drawRect(screen.left, y - dp, screen.right, y + dp, fill);
            }
            c.restore();
        }
        if (drawn >= 1) {
            c.drawRoundRect(body, r, r, line);
        } else if (drawn > 0) {
            outline.rewind();
            outline.addRoundRect(body, r, r, Path.Direction.CW);
            measure.setPath(outline, true);
            part.rewind();
            measure.getSegment(0, measure.getLength() * drawn, part, true);
            c.drawPath(part, line);
        }
        dot.setColor(line.getColor());
        c.drawCircle(cx, screen.top + Math.min(11 * dp, h * .06f), Math.min(3.2f * dp, w * .04f) * drawn, dot);
    }

    private void bubbles(Canvas c, float surface) {
        float deep = screen.bottom - surface, t = (android.os.SystemClock.uptimeMillis() % 60_000) / 1000f;
        if (deep < 24 * dp) return;
        for (int i = 0; i < 7; i++) {
            float up = (t * (.22f + .05f * (i % 3)) + i * .37f) % 1;
            float x = screen.left + screen.width() * ((i * .29f + .13f) % 1) + 3 * dp * (float) Math.sin(t * 2 + i);
            soft.setColor(glass.getColor());
            soft.setAlpha((int) (90 * Math.sin(up * Math.PI)));
            c.drawCircle(x, screen.bottom - deep * up, (1.4f + i % 3) * dp, soft);
        }
    }

    private void wave(Canvas c, float top, float amp, float ph, Paint p) {
        wave.rewind();
        wave.moveTo(screen.left, screen.bottom);
        for (int i = 0; i <= 24; i++) {
            float t = i / 24f;
            wave.lineTo(screen.left + screen.width() * t, top + amp * (float) Math.sin((t + ph) * 2 * Math.PI));
        }
        wave.lineTo(screen.right, screen.bottom);
        wave.close();
        c.drawPath(wave, p);
    }
}

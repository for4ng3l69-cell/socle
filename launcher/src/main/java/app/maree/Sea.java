package app.maree;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.util.ArrayList;
import java.util.List;

/** La mer du fond d'écran vivant : des vagues qui avancent, penchent avec le téléphone et répondent au doigt. */
final class Sea {
    private static final int WAVES = 5, POINTS = 48;

    private static final class Drop { float x, y, age; }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path path = new Path();
    private final List<Drop> drops = new ArrayList<>();
    private Shader sky, sun;
    private final Shader[] water = new Shader[WAVES];
    private int set = -1;
    private float w, h;
    float time, tilt, page = .5f;

    void size(float w, float h, int set) {
        if (this.w == w && this.h == h && this.set == set) return;
        this.w = w;
        this.h = h;
        this.set = set;
        int[] s = Walls.SETS[set];
        sky = new LinearGradient(0, 0, w * .25f, h, s[0], s[1], Shader.TileMode.CLAMP);
        sun = new RadialGradient(0, 0, w * .95f, new int[]{Ui.alpha(s[2], .95f), Ui.alpha(s[2], .35f), Ui.alpha(s[2], 0)}, new float[]{0, .4f, 1}, Shader.TileMode.CLAMP);
        for (int i = 0; i < WAVES; i++) {
            float top = level(i);
            int a = Ui.blend(s[3], s[4], i / (WAVES - 1f));
            water[i] = new LinearGradient(0, top - h * .07f, 0, top + h * .28f, Ui.alpha(Ui.blend(a, s[1], .5f), .82f), Ui.alpha(a, .95f), Shader.TileMode.CLAMP);
        }
    }

    private float level(int i) { return h * (.48f + .115f * i); }

    void touch(float x, float y) {
        Drop d = new Drop();
        d.x = x;
        d.y = y;
        if (drops.size() > 5) drops.remove(0);
        drops.add(d);
    }

    /** speed : de 1, mer vive, à 0, mer d'huile. */
    void step(float dt, float speed) {
        time += dt * speed;
        for (int i = drops.size() - 1; i >= 0; i--) if ((drops.get(i).age += dt) > 2.4f) drops.remove(i);
    }

    void draw(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setAlpha(255);
        p.setShader(sky);
        c.drawRect(0, 0, w, h, p);
        float sx = w * (.86f - .16f * page) + (float) Math.sin(time * .3) * w * .02f, sy = h * .3f + (float) Math.sin(time * .22) * h * .012f;
        c.save();
        c.translate(sx, sy);
        p.setShader(sun);
        c.drawRect(-sx, -sy, w - sx, h - sy, p);
        c.restore();
        for (int i = 0; i < WAVES; i++) {
            float near = (i + 1f) / WAVES, base = level(i), lean = (float) Math.tan(tilt) * (.55f + .45f * near);
            path.reset();
            path.moveTo(0, h + 1);
            for (int k = 0; k <= POINTS; k++) {
                float u = k / (float) POINTS, x = u * w;
                float y = base + (u - .5f) * w * lean
                        + h * .034f * (float) Math.sin(u * (3.4 + i * .8) + i * 2.1 + time * (.75 + .2 * i) + page * (.6 + i * .35))
                        + h * .011f * (float) Math.sin(u * 9 - time * (1.3 + .15 * i) + i);
                for (Drop d : drops) {
                    // L'onde s'éloigne du doigt en s'affaiblissant, plus forte sur l'eau proche.
                    float dist = Math.abs(x - d.x) / w, g = (dist - d.age * .55f) / .13f;
                    y -= h * .055f * near * (float) (Math.exp(-g * g) * Math.cos(g * 2.4) * Math.exp(-d.age * 1.5));
                }
                path.lineTo(x, y);
            }
            path.lineTo(w, h + 1);
            path.close();
            p.setShader(water[i]);
            c.drawPath(path, p);
        }
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        for (Drop d : drops) {
            float t = d.age / 1.1f;
            if (t >= 1) continue;
            for (int r = 0; r < 2; r++) {
                float k = Ui.clamp(t - r * .16f);
                if (k <= 0) continue;
                p.setStrokeWidth(Ui.dp(2.4f) * (1 - k));
                p.setColor(Ui.alpha(0xFFFFFF, .38f * (1 - k)));
                c.drawCircle(d.x, d.y, Ui.dp(130) * Ui.SLOW.getInterpolation(k), p);
            }
        }
    }
}

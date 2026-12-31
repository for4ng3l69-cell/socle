package app.maree;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

/** Le verre : une teinte légère, un reflet en haut et un bord qui accroche la lumière dans deux coins. Rien à calculer d'une image à l'autre. */
final class Glass {
    private static final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Dégradés d'un carré de côté 1, étirés à la taille voulue. */
    private static final Shader SHEEN = new LinearGradient(0, 0, 0, 1, new int[]{0x42FFFFFF, 0x0CFFFFFF, 0x00FFFFFF, 0x1EFFFFFF}, new float[]{0, .28f, .7f, 1}, Shader.TileMode.CLAMP);
    private static final Shader RIM = new LinearGradient(0, 0, 1, 1, new int[]{0xE6FFFFFF, 0x30FFFFFF, 0x14FFFFFF, 0x9CFFFFFF}, new float[]{0, .32f, .66f, 1}, Shader.TileMode.CLAMP);
    private static final Matrix m = new Matrix();
    private static final RectF in = new RectF();

    private Glass() { }

    /** Teinte seule si le verre est coupé dans les réglages. */
    static void draw(Canvas c, RectF r, float round, int color, float alpha, float shown) {
        fill.setShader(null);
        fill.setColor(Ui.alpha(color, alpha * shown));
        c.drawRoundRect(r, round, round, fill);
        if (!Prefs.on("glass") || shown <= 0) return;
        m.setScale(r.width(), r.height());
        m.postTranslate(r.left, r.top);
        SHEEN.setLocalMatrix(m);
        RIM.setLocalMatrix(m);
        fill.setShader(SHEEN);
        fill.setAlpha(Math.round(255 * Ui.clamp(shown)));
        c.drawRoundRect(r, round, round, fill);
        float s = Ui.dp(1.1f);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(s);
        edge.setShader(RIM);
        edge.setAlpha(Math.round(255 * Ui.clamp(shown)));
        in.set(r);
        in.inset(s / 2, s / 2);
        c.drawRoundRect(in, round - s / 2, round - s / 2, edge);
    }
}

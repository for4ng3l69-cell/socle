package app.maree;

import android.graphics.Bitmap;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Dessine l'ouverture d'une appli. t = 0 : l'icône à sa place ; t = 1 : l'écran plein, identique à celui que l'appli montre en démarrant. */
final class Opening {
    static final int GROW = 0, TIDE = 1, CIRCLE = 2, MOSAIC = 3, FLIP = 4, DOORS = 5, RISE = 6, NONE = 7, INK = 8, PORTAL = 9, BLINDS = 10, SPIRAL = 11;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF(), at = new RectF();
    private final Camera camera = new Camera();
    private final Matrix matrix = new Matrix();

    /** L'icône fond dans la couleur en route : le seul logo visible ensuite est celui du téléphone ou de l'appli. */
    private float ghost = 1;

    static String[] names() {
        return new String[]{Ui.t("Déploiement", "Expand"), Ui.t("Marée", "Tide"), Ui.t("Cercle", "Circle"), Ui.t("Mosaïque", "Mosaic"),
                Ui.t("Volte", "Flip"), Ui.t("Portes", "Doors"), Ui.t("Envol", "Rise"), Ui.t("Aucune", "None"),
                Ui.t("Encre", "Ink"), Ui.t("Portail", "Portal"), Ui.t("Stores", "Blinds"), Ui.t("Spirale", "Spiral")};
    }

    /** round : arrondi de l'icône ; big : taille de l'icône au centre à la fin ; breath : petite respiration pendant l'attente. */
    void draw(Canvas c, int style, float t, RectF from, float w, float h, Bitmap icon, int color, float round, float big, float breath) {
        float cx = from.centerX(), cy = from.centerY(), u = Ui.clamp(t);
        int solid = color | 0xFF000000;
        ghost = Prefs.on("logo") ? 1 : 1 - Ui.span(u, .1f, .5f);
        p.setColor(solid);
        switch (style) {
            case TIDE:
                // Deux vagues : une première, claire, annonce la seconde.
                p.setColor(Ui.alpha(solid, .5f));
                wave(c, w, h, h * (1.12f - 1.3f * Ui.span(u, 0, .85f)), h * .035f, u * 9);
                p.setColor(solid);
                wave(c, w, h, h * (1.12f - 1.24f * Ui.span(u, .1f, 1)), h * .03f, u * 7 + 2);
                break;
            case CIRCLE:
                float far = (float) Math.hypot(Math.max(cx, w - cx), Math.max(cy, h - cy));
                p.setAlpha(Math.round(255 * Ui.span(u, 0, .12f)));
                c.drawCircle(cx, cy, Ui.mix(from.width() * .4f, far + 2, u), p);
                break;
            case MOSAIC:
                if (u == 1) {
                    c.drawRect(0, 0, w, h, p);
                    break;
                }
                float side = w / 7;
                int rows = (int) Math.ceil(h / side);
                float max = (float) Math.hypot(Math.max(cx, w - cx), Math.max(cy, h - cy));
                for (int y = 0; y < rows; y++) for (int x = 0; x < 7; x++) {
                    float mx = (x + .5f) * side, my = (y + .5f) * side;
                    float late = (float) Math.hypot(mx - cx, my - cy) / max * .62f, k = Ui.span(u, late, late + .38f);
                    if (k <= 0) continue;
                    // Un peu plus que la case à la fin, pour ne laisser aucun joint.
                    float s = side * k / 2 + k * 1.5f, q = side * .5f * (1 - k);
                    r.set(mx - s, my - s, mx + s, my + s);
                    c.drawRoundRect(r, q, q, p);
                }
                break;
            case DOORS:
                float in = w / 2 * u + 1;
                c.drawRect(0, 0, u == 0 ? 0 : in, h, p);
                c.drawRect(u == 0 ? w : w - in, 0, w, h, p);
                break;
            case RISE:
                r.set(0, h * (1 - u), w, h * (1 - u) + h);
                float soft = Ui.dp(48) * (1 - u) * 1.4f;
                if (u > 0) c.drawRoundRect(r, soft, soft, p);
                break;
            case SPIRAL:
                if (u == 0) break;
                if (u == 1) {
                    c.drawRect(0, 0, w, h, p);
                    break;
                }
                Swirl.blades(path, cx, cy, (float) Math.hypot(Math.max(cx, w - cx), Math.max(cy, h - cy)) * 1.06f, u);
                c.drawPath(path, p);
                break;
            case INK:
                if (u == 0) break;
                // Une goutte aux bords vivants, qui avale l'écran.
                float all = (float) Math.hypot(Math.max(cx, w - cx), Math.max(cy, h - cy)) * 1.32f;
                path.reset();
                for (int i = 0; i <= 72; i++) {
                    double g = Math.PI * 2 * i / 72;
                    float l = Ui.mix(from.width() * .35f, all, u) * (1 + (float) (.13 * Math.sin(3 * g + u * 7) + .07 * Math.sin(7 * g - u * 11) + .03 * Math.sin(13 * g + u * 5)));
                    float px = cx + (float) Math.cos(g) * l, py = cy + (float) Math.sin(g) * l;
                    if (i == 0) path.moveTo(px, py);
                    else path.lineTo(px, py);
                }
                path.close();
                c.drawPath(path, p);
                // Quelques éclaboussures en avance sur la goutte.
                for (int i = 0; i < 9; i++) {
                    double g = i * 2.4;
                    float l = all * Ui.span(u, 0, .8f) * (1.12f + i % 3 * .12f);
                    c.drawCircle(cx + (float) Math.cos(g) * l, cy + (float) Math.sin(g) * l, Ui.dp(5 + i % 4 * 4) * Ui.span(u, 0, .2f), p);
                }
                break;
            case PORTAL:
                // Des anneaux arrivent des bords et se referment autour de l'icône.
                float wide = (float) Math.hypot(w, h) / 2 + 2, ring = wide / 7;
                if (u == 1) {
                    c.drawRect(0, 0, w, h, p);
                    break;
                }
                p.setStyle(Paint.Style.STROKE);
                for (int i = 0; i < 7; i++) {
                    float q = Ui.span(u, (6 - i) * .09f, (6 - i) * .09f + .44f);
                    if (q <= 0) continue;
                    p.setStrokeWidth(ring * q + q * 2);
                    float l = ring * (i + .5f);
                    r.set(w / 2 - l, h / 2 - l, w / 2 + l, h / 2 + l);
                    c.drawArc(r, i * 50 + 240 * (1 - q), 360 * q, false, p);
                }
                p.setStyle(Paint.Style.FILL);
                break;
            case BLINDS:
                float strip = w / 6;
                for (int i = 0; i < 6; i++) {
                    // Les bandes proches de l'icône partent d'abord ; une sur deux descend.
                    float late = Math.abs((i + .5f) * strip - cx) / w * .45f, q = Ui.span(u, late, late + .55f);
                    if (q <= 0) continue;
                    if (i % 2 == 0) c.drawRect(i * strip - 1, h * (1 - q), (i + 1) * strip + 1, h, p);
                    else c.drawRect(i * strip - 1, 0, (i + 1) * strip + 1, h * q, p);
                }
                break;
            default: // GROW et FLIP
                // La largeur prend un peu d'avance sur la hauteur : le mouvement paraît souple.
                float a = u, b = Ui.mix(u * u, u, .55f);
                r.set(Ui.mix(from.left, 0, a), Ui.mix(from.top, 0, b), Ui.mix(from.right, w, a), Ui.mix(from.bottom, h, b));
                float corner = Ui.mix(round, Ui.dp(30), Ui.span(u, 0, .3f)) * (1 - Ui.span(u, .86f, 1));
                int save = c.save();
                boolean back = false;
                if (style == FLIP) {
                    float turn = 360 * u;
                    back = turn > 90 && turn < 270;
                    camera.save();
                    camera.setLocation(0, 0, -22);
                    camera.rotateY(turn);
                    camera.getMatrix(matrix);
                    camera.restore();
                    matrix.preTranslate(-r.centerX(), -r.centerY());
                    matrix.postTranslate(r.centerX(), r.centerY());
                    c.concat(matrix);
                }
                p.setAlpha(Math.round(255 * Ui.span(u, 0, .16f)));
                c.drawRoundRect(r, corner, corner, p);
                float s = Ui.mix(from.width(), big, u) * breath;
                at.set(r.centerX() - s / 2, r.centerY() - s / 2, r.centerX() + s / 2, r.centerY() + s / 2);
                if (!back) icon(c, icon, at);
                c.restoreToCount(save);
                return;
        }
        // Ailleurs, l'icône rejoint le centre en suivant une courbe.
        float k = Ui.span(u, 0, .92f), s = Ui.mix(from.width(), big, k) * breath;
        float x = Ui.mix(cx, w / 2, k), y = Ui.mix(cy, h / 2, k) - (float) Math.sin(k * Math.PI) * Ui.dp(26);
        at.set(x - s / 2, y - s / 2, x + s / 2, y + s / 2);
        icon(c, icon, at);
    }

    private void icon(Canvas c, Bitmap b, RectF where) {
        if (b == null || ghost <= 0) return;
        p.setAlpha(Math.round(255 * ghost));
        c.drawBitmap(b, null, where, p);
    }

    private void wave(Canvas c, float w, float h, float y, float tall, float phase) {
        if (y > h + tall) return;
        path.reset();
        path.moveTo(0, h);
        for (int i = 0; i <= 24; i++) {
            float x = w * i / 24;
            path.lineTo(x, y + (float) Math.sin(i / 24f * Math.PI * 2.4 + phase) * tall);
        }
        path.lineTo(w, h);
        path.close();
        c.drawPath(path, p);
    }
}

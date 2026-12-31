package app.maree;

import android.view.View;

/** Passage d'une page à l'autre. d : distance de la page au centre, de -1 à 1. */
final class Effects {
    static final int SLIDE = 0, WAVE = 1, CUBE = 2, CAROUSEL = 3, STACK = 4, ZOOM = 5, FLIP = 6, FAN = 7;

    private Effects() { }

    static String[] names() {
        return new String[]{Ui.t("Glisse", "Slide"), Ui.t("Vague", "Wave"), "Cube", Ui.t("Carrousel", "Carousel"),
                Ui.t("Pile", "Stack"), "Zoom", Ui.t("Volte", "Flip"), Ui.t("Éventail", "Fan")};
    }

    static void apply(View v, int fx, float d, float w) {
        float a = Math.abs(d), tx = d * w, alpha = 1, scale = 1, rotY = 0, rot = 0, px = v.getWidth() / 2f, py = v.getHeight() / 2f;
        switch (fx) {
            case CUBE:
                px = d < 0 ? v.getWidth() : 0;
                rotY = 82 * d;
                alpha = 1 - a * .35f;
                break;
            case CAROUSEL:
                rotY = -38 * d;
                scale = 1 - .2f * a;
                alpha = 1 - .5f * a;
                break;
            case STACK:
                if (d < 0) {
                    tx = d * w * .22f;
                    scale = 1 - .14f * a;
                    alpha = 1 - a;
                }
                break;
            case ZOOM:
                tx = d * w * .3f;
                scale = d < 0 ? 1 + .5f * a : 1 - .4f * a;
                alpha = Ui.clamp(1 - a * 1.7f);
                break;
            case FLIP:
                tx = 0;
                rotY = 180 * d;
                alpha = a < .5f ? 1 : 0;
                break;
            case FAN:
                px = v.getWidth() / 2f;
                py = v.getHeight() * 1.4f;
                tx = 0;
                rot = d * 42;
                alpha = Ui.clamp(1.25f - a);
                break;
            default:
        }
        v.setCameraDistance(Ui.dp(9000));
        v.setPivotX(px);
        v.setPivotY(py);
        v.setTranslationX(tx);
        v.setScaleX(scale);
        v.setScaleY(scale);
        v.setRotationY(rotY);
        v.setRotation(rot);
        v.setAlpha(alpha);
    }

    /** Vague : chaque icône suit la précédente avec un peu de retard. */
    static void wave(PageView p, float d, float w) {
        for (int n = 0; n < p.getChildCount(); n++) {
            View v = p.getChildAt(n);
            Item i = PageView.item(v);
            float late = (d > 0 ? i.x : p.cols - 1 - i.x) + i.y * .55f, a = Math.abs(d);
            v.setTranslationX(d * w * .09f * late);
            v.setTranslationY((float) Math.sin(a * Math.PI) * Ui.dp(7) * (i.x % 2 == 0 ? 1 : -1));
            float s = 1 - .22f * (float) Math.sin(Math.min(a, 1) * Math.PI / 2);
            v.setScaleX(s);
            v.setScaleY(s);
        }
    }
}

package app.maree;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Le verre dépoli : le fond d'écran, flouté une seule fois en tout petit, montré derrière les cartes. Seulement pour nos propres fonds. */
final class Frost {
    private static final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final Matrix m = new Matrix();
    private static final int[] at = new int[2];
    private static final int WIDE = 72;
    private static BitmapShader shader;
    private static volatile int shown = -1, tall;

    private Frost() { }

    static boolean on() { return shader != null && Prefs.on("glass"); }

    /** Notre fond est-il toujours en place ? Une photo choisie ailleurs change le numéro donné par Android. */
    static void look(Context c, Runnable then) {
        int n = Prefs.i("sea"), w = c.getResources().getDisplayMetrics().widthPixels, h = Math.max(w, Walls.height(c));
        Apps.work.execute(() -> {
            int id = 0;
            try {
                id = WallpaperManager.getInstance(c).getWallpaperId(WallpaperManager.FLAG_SYSTEM);
            } catch (RuntimeException e) {
                // Numéro inconnu : pas de dépoli.
            }
            boolean ours = id > 0 && id == Prefs.i("wallId") && !SeaWallpaper.active(c);
            if (ours && n == shown && h == tall || !ours && shown < 0) return;
            int high = Math.round(WIDE * h / (float) w);
            Bitmap b = ours ? blur(Walls.bitmap(WIDE, high, n)) : null;
            Apps.main.post(() -> {
                int now = b == null ? -1 : n;
                shown = now;
                tall = h;
                shader = b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                then.run();
            });
        });
    }

    /** Dessine le morceau de fond flouté qui se trouve sous v. */
    static void draw(Canvas c, View v, RectF r, float round) {
        if (!on() || v.getWidth() == 0 || !v.isAttachedToWindow()) return;
        v.getLocationOnScreen(at);
        float s = v.getResources().getDisplayMetrics().widthPixels / (float) WIDE;
        m.setScale(s, s);
        m.postTranslate(-at[0], -at[1]);
        shader.setLocalMatrix(m);
        p.setShader(shader);
        c.drawRoundRect(r, round, round, p);
    }

    /** Trois moyennes glissantes de suite : l'œil n'y voit pas la différence avec un vrai flou. */
    static Bitmap blur(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] a = new int[w * h], o = new int[w * h];
        b.getPixels(a, 0, w, 0, 0, w, h);
        for (int k = 0; k < 3; k++) {
            pass(a, o, w, h);
            pass(o, a, h, w);
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(a, 0, w, 0, 0, w, h);
        return out;
    }

    /** Floute les lignes et rend l'image tournée, prête pour les colonnes. */
    private static void pass(int[] a, int[] o, int w, int h) {
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int r = 0, g = 0, l = 0;
            for (int d = -1; d <= 1; d++) {
                int q = a[y * w + Math.max(0, Math.min(w - 1, x + d))];
                r += q >> 16 & 255;
                g += q >> 8 & 255;
                l += q & 255;
            }
            o[x * h + y] = 0xFF000000 | r / 3 << 16 | g / 3 << 8 | l / 3;
        }
    }
}

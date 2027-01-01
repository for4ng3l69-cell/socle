package app.maree;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.io.IOException;

/** Les fonds d'écran : des vagues dessinées sur place, puis des images fabriquées par tools/walls.py. */
final class Walls {
    /** Les images, à la suite des dessins. */
    private static final int[] PICTURES = {R.drawable.wall_dusk, R.drawable.wall_petals, R.drawable.wall_fire, R.drawable.wall_violet, R.drawable.wall_abyss, R.drawable.wall_liquid, R.drawable.wall_copper};
    static final int DRAWN = 11;
    static android.content.res.Resources res;

    /** Ciel, bas, puis trois vagues. Les images y ont aussi leurs couleurs, pour la mer vivante. */
    static final int[][] SETS = {
            {0xFF0B3B4A, 0xFF17A398, 0xFFFFC48A, 0xFF0E6E7A, 0xFF08323F},
            {0xFFFFB199, 0xFFFF7E67, 0xFFFFE7B8, 0xFFD9486E, 0xFF6E2A63},
            {0xFFBFE6F5, 0xFF5BB4DD, 0xFFFFFFFF, 0xFF2C86BC, 0xFF14507F},
            {0xFFE9E2F8, 0xFFB79CE6, 0xFFFFD6EC, 0xFF7E62C4, 0xFF3E2F78},
            {0xFFDDEFD2, 0xFF8DC48A, 0xFFFFF3B0, 0xFF3F8F66, 0xFF16503F},
            {0xFF0B0D10, 0xFF1B2127, 0xFF3A4753, 0xFF12171C, 0xFF000000},
            {0xFF14072E, 0xFF5B1A8C, 0xFFFF3DA5, 0xFF2B2FBF, 0xFF0A0630},
            {0xFF07142B, 0xFF155E63, 0xFF6CF2B4, 0xFF1B4F8A, 0xFF0A1636},
            {0xFF140B0C, 0xFF6B3F2A, 0xFFF0C394, 0xFF4A2A22, 0xFF0C0A12},
            {0xFF02040C, 0xFF0B1E66, 0xFF3F7BFF, 0xFF0A1B52, 0xFF01030A},
            {0xFF2A2D31, 0xFF8D949B, 0xFFF2F4F6, 0xFF565C63, 0xFF17191C},
            {0xFF5A2412, 0xFFF6A02C, 0xFFFFD56A, 0xFFA8401C, 0xFF120809},
            {0xFF0A0612, 0xFF6B2C6A, 0xFFF0A8D8, 0xFF8E3550, 0xFF1A0A30},
            {0xFF5D0A4A, 0xFFF4501C, 0xFFFFAB3C, 0xFFF08AC0, 0xFF1F78E8},
            {0xFF12105E, 0xFF8A48D8, 0xFFF0A0E0, 0xFF5AA8FF, 0xFF1A50D0},
            {0xFF00010A, 0xFF0A1E8C, 0xFF3F7BFF, 0xFF0A2FD0, 0xFF00010A},
            {0xFF23272B, 0xFF736F80, 0xFFB8D4DE, 0xFF5A5866, 0xFF1A1D20},
            {0xFF1C0D10, 0xFF6B3F2A, 0xFFF1CFA3, 0xFF4A2A22, 0xFF0C0C14}};

    private Walls() { }

    static void draw(Canvas c, float w, float h, int n) {
        int[] s = SETS[n];
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(0, 0, w * .25f, h, s[0], s[1], Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        float r = w * .95f, x = w * .78f, y = h * .3f;
        p.setShader(new RadialGradient(x, y, r, new int[]{Ui.alpha(s[2], .95f), Ui.alpha(s[2], .35f), Ui.alpha(s[2], 0)}, new float[]{0, .4f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        for (int i = 0; i < 4; i++) {
            float t = i / 3f, top = h * (.5f + .13f * i);
            int a = Ui.blend(s[3], s[4], t);
            p.setShader(new LinearGradient(0, top - h * .06f, 0, top + h * .3f, Ui.alpha(Ui.blend(a, s[1], .45f), .85f), Ui.alpha(a, .96f), Shader.TileMode.CLAMP));
            Path q = new Path();
            q.moveTo(0, h);
            for (int k = 0; k <= 60; k++) {
                float u = k / 60f;
                q.lineTo(w * u, top + h * .055f * (float) Math.sin(u * (3.6 + i * .7) + i * 2.1) + h * .018f * (float) Math.sin(u * 8 + i));
            }
            q.lineTo(w, h);
            q.close();
            c.drawPath(q, p);
        }
    }

    static Bitmap bitmap(int w, int h, int n) {
        if (n >= DRAWN) return picture(w, h, PICTURES[n - DRAWN]);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        draw(new Canvas(b), w, h, n);
        return b;
    }

    /** L'image remplit tout, recadrée au milieu. */
    private static Bitmap picture(int w, int h, int id) {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inScaled = false;
        o.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeResource(res, id, o);
        o.inJustDecodeBounds = false;
        o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.min(o.outWidth / Math.max(1, w), o.outHeight / Math.max(1, h)))));
        Bitmap b = android.graphics.BitmapFactory.decodeResource(res, id, o), out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        float s = Math.max(w / (float) b.getWidth(), h / (float) b.getHeight()), x = (w - b.getWidth() * s) / 2, y = (h - b.getHeight() * s) / 2;
        new Canvas(out).drawBitmap(b, null, new android.graphics.RectF(x, y, x + b.getWidth() * s, y + b.getHeight() * s), new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG));
        b.recycle();
        return out;
    }

    /** Hauteur de l'écran entier, barres comprises. */
    static int height(Context c) {
        android.graphics.Point p = new android.graphics.Point();
        c.getSystemService(android.view.WindowManager.class).getDefaultDisplay().getRealSize(p);
        return p.y;
    }

    private static final Bitmap[] thumbs = new Bitmap[SETS.length];

    /** Petite image du fond n, dessinée une seule fois et jamais sur le fil principal. */
    static void thumb(int n, java.util.function.Consumer<Bitmap> show) {
        if (thumbs[n] != null) {
            show.accept(thumbs[n]);
            return;
        }
        int w = Ui.px(60), h = Ui.px(120);
        Apps.work.execute(() -> {
            Bitmap b = thumbs[n] != null ? thumbs[n] : bitmap(w, h, n);
            Apps.main.post(() -> {
                thumbs[n] = b;
                show.accept(b);
            });
        });
    }

    /** Pose le fond d'écran, hors du fil principal ; done reçoit vrai si le téléphone l'a accepté. */
    static void apply(Context c, int n, java.util.function.Consumer<Boolean> done) {
        int w = c.getResources().getDisplayMetrics().widthPixels, h = height(c);
        Apps.work.execute(() -> {
            boolean ok;
            int id = 0;
            try {
                Bitmap b = bitmap(w, h, n);
                id = WallpaperManager.getInstance(c).setBitmap(b, null, true, WallpaperManager.FLAG_SYSTEM);
                ok = true;
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                ok = false;
            }
            boolean yes = ok;
            int mine = id;
            Apps.main.post(() -> {
                if (yes) Prefs.set("wallId", mine);
                done.accept(yes);
            });
        });
    }
}

package app.volet;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** The background of the lock screen: lights that drift over a gradient, or a photo. */
final class LockLook {
    static final int PHOTO = 4;
    /** Top, bottom, then the three lights. */
    private static final int[][] STYLES = {
            {0xFF0B1030, 0xFF24146B, 0xFF3D5AFE, 0xFF9C27FF, 0xFF00C8D4},
            {0xFF1C0B22, 0xFF571433, 0xFFFF6A3D, 0xFFFF2E7E, 0xFFFFA940},
            {0xFF03182B, 0xFF0A4468, 0xFF00A6D8, 0xFF2D6BFF, 0xFF3FD0E0},
            {0xFF061D18, 0xFF0D4537, 0xFF22B868, 0xFF7FC850, 0xFF10A898}};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final RectF box = new RectF();
    private final Matrix matrix = new Matrix();
    private final Shader[] lights = new Shader[3];
    private final int[] colors;
    private final Bitmap photo;
    private Shader base;
    private int height;

    LockLook(Context c) {
        int style = Prefs.lockStyle(c);
        Bitmap found = style == PHOTO ? BitmapFactory.decodeFile(file(c).getPath()) : null;
        photo = found;
        colors = STYLES[style == PHOTO ? 0 : style];
        for (int i = 0; i < 3; i++) lights[i] = new RadialGradient(0, 0, 1,
                new int[]{colors[2 + i] & 0xFFFFFF | 0xB0000000, colors[2 + i] & 0xFFFFFF | 0x48000000, colors[2 + i] & 0xFFFFFF},
                new float[]{0, .5f, 1}, Shader.TileMode.CLAMP);
    }

    /** {@code time} moves the lights; {@code zoom} is 1 at rest. */
    void draw(Canvas canvas, int w, int h, float time, float zoom, float dim) {
        if (photo != null) {
            float k = Math.max(w / (float) photo.getWidth(), h / (float) photo.getHeight()) * zoom;
            float x = photo.getWidth() * k / 2, y = photo.getHeight() * k / 2;
            box.set(w / 2f - x, h / 2f - y, w / 2f + x, h / 2f + y);
            paint.setShader(null);
            canvas.drawBitmap(photo, null, box, paint);
            // White text has to stay readable over any photo.
            canvas.drawColor(0x38000000);
        } else {
            if (base == null || height != h) {
                height = h;
                base = new LinearGradient(0, 0, 0, h, colors[0], colors[1], Shader.TileMode.CLAMP);
            }
            paint.setShader(base);
            canvas.drawRect(0, 0, w, h, paint);
            float r = Math.max(w, h) * .48f * zoom;
            light(canvas, 0, w * (.18f + .16f * (float) Math.sin(time * .7f)), h * (.22f + .06f * (float) Math.cos(time * .9f)), r);
            light(canvas, 1, w * (.88f + .14f * (float) Math.cos(time * .6f + 1)), h * (.52f + .09f * (float) Math.sin(time * .8f)), r);
            light(canvas, 2, w * (.3f + .22f * (float) Math.sin(time * .5f + 2)), h * (.92f + .05f * (float) Math.sin(time + 1)), r * .9f);
        }
        if (dim > 0) canvas.drawColor(Math.round(255 * Math.min(1, dim)) << 24);
    }

    private void light(Canvas canvas, int i, float x, float y, float r) {
        matrix.setScale(r, r);
        matrix.postTranslate(x, y);
        lights[i].setLocalMatrix(matrix);
        paint.setShader(lights[i]);
        canvas.drawCircle(x, y, r, paint);
    }

    private static File file(Context c) { return new File(c.getFilesDir(), "lock.jpg"); }

    static boolean hasPhoto(Context c) { return file(c).exists(); }

    /** Keeps a copy no bigger than the screen needs. Not for the main thread. */
    static void keepPhoto(Context c, Uri from) throws IOException {
        ContentResolver r = c.getContentResolver();
        int side = Math.max(c.getResources().getDisplayMetrics().heightPixels, c.getResources().getDisplayMetrics().widthPixels);
        Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(r, from), (d, info, s) -> {
            d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            // The short side covers the screen's long one at worst: enough for any framing.
            float k = side / (float) Math.min(info.getSize().getWidth(), info.getSize().getHeight());
            if (k < 1) d.setTargetSize(Math.max(1, Math.round(info.getSize().getWidth() * k)), Math.max(1, Math.round(info.getSize().getHeight() * k)));
        });
        File part = new File(c.getFilesDir(), "lock.part");
        try (OutputStream out = new FileOutputStream(part)) {
            if (!b.compress(Bitmap.CompressFormat.JPEG, 92, out)) throw new IOException();
        }
        if (!part.renameTo(file(c))) throw new IOException();
    }
}

package app.volet;

import android.graphics.Bitmap;

/** Blurs a picture of the screen, for phones whose system blur is missing or turned off. */
final class Blur {
    static final int SHRINK = 8;

    private Blur() {}

    /** {@code radius} is in screen pixels. The result is small: it is stretched when drawn. */
    static Bitmap of(Bitmap screen, int radius) {
        Bitmap soft = screen.copy(Bitmap.Config.ARGB_8888, false);
        int w = Math.max(1, soft.getWidth() / SHRINK), h = Math.max(1, soft.getHeight() / SHRINK);
        // Two halvings before the last one: a single big reduction would skip pixels and shimmer.
        Bitmap half = Bitmap.createScaledBitmap(soft, w * 4, h * 4, true);
        Bitmap quarter = Bitmap.createScaledBitmap(half, w * 2, h * 2, true);
        Bitmap small = Bitmap.createScaledBitmap(quarter, w, h, true).copy(Bitmap.Config.ARGB_8888, true);
        int[] px = new int[w * h];
        small.getPixels(px, 0, w, 0, 0, w, h);
        blur(px, w, h, Math.max(1, Math.round(radius / (float) SHRINK / 2)));
        small.setPixels(px, 0, w, 0, 0, w, h);
        return small;
    }

    /** Three box blurs, which look like a Gaussian one. */
    static void blur(int[] px, int w, int h, int r) {
        int[] tmp = new int[px.length];
        for (int i = 0; i < 3; i++) {
            pass(px, tmp, w, h, r);
            pass(tmp, px, h, w, r);
        }
    }

    /** Blurs each row and writes it as a column, so two passes cover both directions. */
    private static void pass(int[] in, int[] out, int w, int h, int r) {
        int n = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w, red = 0, green = 0, blue = 0;
            for (int i = -r; i <= r; i++) {
                int p = in[row + clamp(i, w)];
                red += p >> 16 & 255; green += p >> 8 & 255; blue += p & 255;
            }
            for (int x = 0; x < w; x++) {
                out[x * h + y] = 0xFF000000 | red / n << 16 | green / n << 8 | blue / n;
                int a = in[row + clamp(x + r + 1, w)], b = in[row + clamp(x - r, w)];
                red += (a >> 16 & 255) - (b >> 16 & 255);
                green += (a >> 8 & 255) - (b >> 8 & 255);
                blue += (a & 255) - (b & 255);
            }
        }
    }

    private static int clamp(int x, int w) { return x < 0 ? 0 : Math.min(x, w - 1); }
}

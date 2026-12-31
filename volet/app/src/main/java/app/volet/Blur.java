package app.volet;

import android.graphics.Bitmap;

import java.util.Arrays;

/** Blurs a picture of the screen, for phones whose system blur is missing or turned off. */
final class Blur {
    static final int SHRINK = 8, GROW = 2;

    private Blur() {}

    /** {@code radius} is in screen pixels. The result is small: it is stretched when drawn. */
    static Bitmap of(Bitmap screen, int radius) {
        Bitmap soft = screen.copy(Bitmap.Config.ARGB_8888, false);
        int w = Math.max(1, soft.getWidth() / SHRINK), h = Math.max(1, soft.getHeight() / SHRINK);
        // Two halvings before the last one: a single big reduction would skip pixels and shimmer.
        Bitmap half = Bitmap.createScaledBitmap(soft, w * 4, h * 4, true);
        Bitmap quarter = Bitmap.createScaledBitmap(half, w * 2, h * 2, true);
        Bitmap small = Bitmap.createScaledBitmap(quarter, w, h, true);
        int[] px = new int[w * h];
        small.getPixels(px, 0, w, 0, 0, w, h);
        int[] out = blur(px, w, h, Math.max(1, Math.round(radius / (float) SHRINK / 2)), GROW);
        return Bitmap.createBitmap(out, w * GROW, h * GROW, Bitmap.Config.ARGB_8888);
    }

    /**
     * Three box blurs, which look like a Gaussian one, then an enlargement by {@code grow}. The colors
     * keep 8 more bits on the way, and a grain too fine to see hides the steps between the final ones:
     * without that, soft areas show square outlines.
     */
    static int[] blur(int[] px, int w, int h, int r, int grow) {
        int W = w * grow, H = h * grow;
        int[] out = new int[W * H], tmp = new int[px.length], c = new int[px.length];
        Arrays.fill(out, 0xFF000000);
        for (int shift = 16; shift >= 0; shift -= 8) {
            for (int i = 0; i < px.length; i++) c[i] = (px[i] >> shift & 255) << 8;
            for (int i = 0; i < 3; i++) {
                pass(c, tmp, w, h, r);
                pass(tmp, c, h, w, r);
            }
            int seed = 1;
            for (int y = 0; y < H; y++) {
                float fy = Math.max(0, Math.min(h - 1, (y + .5f) / grow - .5f));
                int y0 = (int) fy, y1 = Math.min(h - 1, y0 + 1);
                fy -= y0;
                for (int x = 0; x < W; x++) {
                    float fx = Math.max(0, Math.min(w - 1, (x + .5f) / grow - .5f));
                    int x0 = (int) fx, x1 = Math.min(w - 1, x0 + 1);
                    fx -= x0;
                    float top = c[y0 * w + x0] * (1 - fx) + c[y0 * w + x1] * fx;
                    float bottom = c[y1 * w + x0] * (1 - fx) + c[y1 * w + x1] * fx;
                    seed = seed * 1103515245 + 12345;
                    int v = Math.round(top * (1 - fy) + bottom * fy) + (seed >>> 24);
                    out[y * W + x] |= Math.min(255, v >> 8) << shift;
                }
            }
        }
        return out;
    }

    /** Blurs each row and writes it as a column, so two passes cover both directions. */
    private static void pass(int[] in, int[] out, int w, int h, int r) {
        int n = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w, sum = 0;
            for (int i = -r; i <= r; i++) sum += in[row + clamp(i, w)];
            for (int x = 0; x < w; x++) {
                out[x * h + y] = (sum + r) / n;
                sum += in[row + clamp(x + r + 1, w)] - in[row + clamp(x - r, w)];
            }
        }
    }

    private static int clamp(int x, int w) { return x < 0 ? 0 : Math.min(x, w - 1); }
}

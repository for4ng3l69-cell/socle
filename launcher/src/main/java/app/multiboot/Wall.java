package app.multiboot;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Fond d'écran de chaque système, dessiné une fois puis gardé en image. */
final class Wall extends Drawable {
    private final Distro d;
    private Bitmap cache;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

    Wall(Distro d) { this.d = d; }

    @Override public void draw(Canvas c) {
        int w = getBounds().width(), h = getBounds().height();
        if (w <= 0 || h <= 0) return;
        if (cache == null || cache.getWidth() != w || cache.getHeight() != h) {
            cache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            paint(new Canvas(cache), w, h);
        }
        c.drawBitmap(cache, getBounds().left, getBounds().top, null);
    }

    private void gradient(Canvas c, float w, float h, int... colors) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 0, w * .6f, h, colors, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }

    private void glow(Canvas c, float x, float y, float r, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(x, y, r, color, color & 0xFFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
    }

    private static int mix(int a, int b, float t) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    private void paint(Canvas c, float w, float h) {
        float m = Math.max(w, h);
        Path q = new Path();
        switch (d) {
            case UBUNTU:
                gradient(c, w, h, 0xFF2C001E, 0xFF77216F, 0xFFE95420);
                // Rayons partant du coin bas droit
                for (int i = 0; i < 9; i++) {
                    double a = Math.toRadians(184 + i * 10), b = Math.toRadians(188 + i * 10);
                    q.rewind();
                    q.moveTo(w * 1.05f, h * 1.02f);
                    q.lineTo(w + 2 * m * (float) Math.cos(a), h + 2 * m * (float) Math.sin(a));
                    q.lineTo(w + 2 * m * (float) Math.cos(b), h + 2 * m * (float) Math.sin(b));
                    q.close();
                    p.setColor(i % 2 == 0 ? 0x14FFFFFF : 0x1A000000);
                    c.drawPath(q, p);
                }
                glow(c, w, h, m * .6f, 0x66FF8A50);
                break;
            case ARCH:
                gradient(c, w, h, 0xFF0B1020, 0xFF12324A, 0xFF1A5A7C);
                glow(c, w * .7f, h * .3f, m * .35f, 0x3373C7F0);
                for (int layer = 0; layer < 4; layer++) {
                    p.setColor(mix(0xFF1B5877, 0xFF080C14, layer / 3f));
                    q.rewind();
                    float base = h * (.5f + .13f * layer);
                    q.moveTo(0, h);
                    for (int i = 0; i <= 6; i++) {
                        float y = base - (i % 2 == 0 ? 0 : h * (.1f + .07f * ((i * 7 + layer * 5) % 4) / 3f));
                        q.lineTo(w * (i / 6f) + (layer % 2 == 0 ? 0 : w * .06f * (i % 2)), y);
                    }
                    q.lineTo(w, h);
                    q.close();
                    c.drawPath(q, p);
                }
                break;
            case KALI:
                gradient(c, w, h, 0xFF10131A, 0xFF0B0D12, 0xFF101C36);
                glow(c, w * .85f, h * .55f, m * .45f, 0x33367BF0);
                p.setStyle(Paint.Style.STROKE);
                for (int i = 0; i < 26; i++) {
                    float t = i / 25f;
                    p.setStrokeWidth(m * .0011f);
                    p.setColor((Math.round(30 + 150 * (1 - Math.abs(2 * t - 1))) << 24) | (mix(0xFF367BF0, 0xFF49AEE6, t) & 0xFFFFFF));
                    q.rewind();
                    q.moveTo(-w * .1f, h * (.38f + .16f * t));
                    q.cubicTo(w * (.35f + .1f * t), h * (.2f + .3f * t), w * (.55f + .2f * t), h * (.95f - .2f * t), w * 1.1f, h * (.5f + .4f * t));
                    c.drawPath(q, p);
                }
                break;
            case DEBIAN:
                gradient(c, w, h, 0xFF141A24, 0xFF1D3140, 0xFF17414A);
                glow(c, w * .3f, h * .68f, m * .4f, 0x40D70A53);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                for (int k = 0; k < 5; k++) {
                    q.rewind();
                    for (int i = 0; i <= 200; i++) {
                        double a = i * .055 + k * .16;
                        float r = m * (.015f + .0028f * i) * (1 + k * .05f);
                        float x = w * .36f + r * (float) Math.cos(a), y = h * .62f + r * (float) Math.sin(a);
                        if (i == 0) q.moveTo(x, y); else q.lineTo(x, y);
                    }
                    p.setStrokeWidth(m * (.004f - .0006f * k));
                    p.setColor(((110 - 20 * k) << 24) | (mix(0xFFD70A53, 0xFFF58CB0, k / 4f) & 0xFFFFFF));
                    c.drawPath(q, p);
                }
                break;
            case FEDORA:
                gradient(c, w, h, 0xFF0B1A3A, 0xFF1F4C8F, 0xFF6FB6E3);
                glow(c, w * .25f, h * .22f, m * .22f, 0x66CFE8FF);
                for (int i = 0; i < 5; i++) {
                    float y = h * (.52f + .1f * i);
                    q.rewind();
                    q.moveTo(0, y);
                    q.cubicTo(w * .3f, y - h * (.09f - .01f * i), w * .6f, y + h * .08f, w, y - h * .04f * (i % 2 == 0 ? 1 : -1));
                    q.lineTo(w, h);
                    q.lineTo(0, h);
                    q.close();
                    p.setColor(mix(0xFF3E7FC1, 0xFF0A1B3D, i / 4f));
                    c.drawPath(q, p);
                }
                break;
            default:
                gradient(c, w, h, 0xFF20302A, 0xFF2F5A3C, 0xFF6FA045);
                glow(c, w * .8f, h * .2f, m * .4f, 0x409ADB4F);
                // Nervures d'une grande feuille
                for (int i = 0; i < 9; i++) {
                    float y = h * (1.02f - .1f * i);
                    q.rewind();
                    q.moveTo(w * (.1f + .05f * i), y);
                    q.quadTo(w * (.6f + .03f * i), y - h * .02f, w * 1.1f, y - h * .28f);
                    q.quadTo(w * (.5f + .03f * i), y - h * .16f, w * (.1f + .05f * i), y);
                    q.close();
                    p.setColor(i % 2 == 0 ? 0x24D8F0A8 : 0x1A0B2A16);
                    c.drawPath(q, p);
                }
        }
        p.setStyle(Paint.Style.FILL);
    }

    @Override public void setAlpha(int a) {}
    @Override public void setColorFilter(ColorFilter f) {}
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}

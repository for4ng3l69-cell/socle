package app.multiboot;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Petits pictogrammes au trait, dessinés sur une grille de 24. Les emblèmes sont des dessins maison. */
final class Glyph extends Drawable {
    static final int GRID = 0, TERMINAL = 1, SEARCH = 2, POWER = 3, GEAR = 4, CLOSE = 5, BATTERY = 6, LINUX = 7;
    final int kind;
    final Distro emblem;
    final int size;
    int level = 100;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    Glyph(int kind, int color, int size) { this(kind, null, color, size); }
    Glyph(Distro emblem, int color, int size) { this(-1, emblem, color, size); }
    private Glyph(int kind, Distro emblem, int color, int size) {
        this.kind = kind; this.emblem = emblem; this.size = size;
        p.setColor(color);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    private void line() { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.8f); }
    private void fill() { p.setStyle(Paint.Style.FILL); }

    @Override public void draw(Canvas c) {
        RectF b = new RectF(getBounds());
        float s = Math.min(b.width(), b.height());
        int save = c.save();
        c.translate(b.centerX() - s / 2, b.centerY() - s / 2);
        c.scale(s / 24, s / 24);
        if (emblem != null) emblem(c); else icon(c);
        c.restoreToCount(save);
    }

    private void icon(Canvas c) {
        Path q = new Path();
        switch (kind) {
            case GRID:
                fill();
                for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++) c.drawCircle(5 + 7 * x, 5 + 7 * y, 1.9f, p);
                break;
            case TERMINAL:
                line();
                c.drawRoundRect(2.5f, 4, 21.5f, 20, 2.5f, 2.5f, p);
                q.moveTo(6.5f, 9); q.lineTo(9.5f, 12); q.lineTo(6.5f, 15);
                c.drawPath(q, p);
                c.drawLine(12, 15.5f, 16.5f, 15.5f, p);
                break;
            case SEARCH:
                line();
                c.drawCircle(10.5f, 10.5f, 6, p);
                c.drawLine(15, 15, 20, 20, p);
                break;
            case POWER:
                line();
                c.drawArc(4.5f, 5, 19.5f, 20, -55, 290, false, p);
                c.drawLine(12, 3, 12, 11, p);
                break;
            case GEAR:
                line();
                c.drawCircle(12, 12, 3, p);
                c.drawCircle(12, 12, 6.8f, p);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * i / 4;
                    float x = (float) Math.cos(a), y = (float) Math.sin(a);
                    c.drawLine(12 + 7.2f * x, 12 + 7.2f * y, 12 + 9.2f * x, 12 + 9.2f * y, p);
                }
                break;
            case CLOSE:
                line();
                c.drawLine(7, 7, 17, 17, p);
                c.drawLine(17, 7, 7, 17, p);
                break;
            case LINUX:
                // Un manchot : corps, ventre, bec et pattes
                line();
                q.moveTo(12, 2.5f); q.cubicTo(8.5f, 2.5f, 8, 5, 8, 8); q.cubicTo(8, 11, 4.5f, 13, 4.5f, 17.5f);
                q.quadTo(4.5f, 20.5f, 7, 20.5f); q.lineTo(17, 20.5f); q.quadTo(19.5f, 20.5f, 19.5f, 17.5f);
                q.cubicTo(19.5f, 13, 16, 11, 16, 8); q.cubicTo(16, 5, 15.5f, 2.5f, 12, 2.5f);
                q.moveTo(9, 20); q.cubicTo(7.5f, 15, 10, 13.5f, 12, 13.5f); q.cubicTo(14, 13.5f, 16.5f, 15, 15, 20);
                c.drawPath(q, p);
                fill();
                c.drawCircle(10.6f, 6.6f, .9f, p);
                c.drawCircle(13.4f, 6.6f, .9f, p);
                q.rewind();
                q.moveTo(10.4f, 8.8f); q.lineTo(13.6f, 8.8f); q.lineTo(12, 11); q.close();
                c.drawPath(q, p);
                break;
            default:
                line();
                c.drawRoundRect(2, 7, 19, 17, 2, 2, p);
                c.drawLine(21.5f, 10.5f, 21.5f, 13.5f, p);
                fill();
                c.drawRect(4, 9, 4 + 13 * level / 100f, 15, p);
        }
    }

    private void emblem(Canvas c) {
        Path q = new Path();
        switch (emblem) {
            case UBUNTU:
                line();
                p.setStrokeWidth(2.4f);
                for (int i = 0; i < 3; i++) c.drawArc(5.5f, 5.5f, 18.5f, 18.5f, 120 * i + 22, 76, false, p);
                fill();
                for (int i = 0; i < 3; i++) {
                    double a = Math.toRadians(120 * i);
                    c.drawCircle(12 + 8.2f * (float) Math.cos(a), 12 + 8.2f * (float) Math.sin(a), 2.5f, p);
                }
                break;
            case ARCH:
                fill();
                q.moveTo(12, 2.5f); q.lineTo(21.5f, 21.5f);
                q.quadTo(17, 18.5f, 14.8f, 18); q.quadTo(14.6f, 13.5f, 12, 13.5f);
                q.quadTo(9.4f, 13.5f, 9.2f, 18); q.quadTo(7, 18.5f, 2.5f, 21.5f); q.close();
                c.drawPath(q, p);
                break;
            case KALI:
                line();
                p.setStrokeWidth(2);
                q.moveTo(3, 7); q.cubicTo(9, 4, 16, 6, 18, 12); q.cubicTo(19, 15, 20, 17, 21, 21);
                q.moveTo(5, 12); q.cubicTo(10, 9, 15, 10, 18, 12);
                q.moveTo(13, 5.8f); q.lineTo(17, 3);
                c.drawPath(q, p);
                break;
            case DEBIAN:
                line();
                p.setStrokeWidth(2);
                for (int i = 0; i <= 60; i++) {
                    double a = i * 0.155 - 1;
                    float r = 1.2f + i * 0.138f, x = 12 + r * (float) Math.cos(a), y = 12 + r * (float) Math.sin(a);
                    if (i == 0) q.moveTo(x, y); else q.lineTo(x, y);
                }
                c.drawPath(q, p);
                break;
            case FEDORA:
                line();
                p.setStrokeWidth(2.6f);
                q.moveTo(17, 5); q.cubicTo(13.5f, 3, 11, 5, 11, 8.5f); q.lineTo(11, 16); q.cubicTo(11, 20, 7.5f, 21, 5.5f, 19);
                q.moveTo(7, 12); q.lineTo(16, 12);
                c.drawPath(q, p);
                break;
            default:
                line();
                p.setStrokeWidth(2.4f);
                q.moveTo(4, 5); q.lineTo(4, 15); q.quadTo(4, 19, 8, 19); q.lineTo(16, 19); q.quadTo(20, 19, 20, 15);
                q.lineTo(20, 11); q.quadTo(20, 8.5f, 17.5f, 8.5f); q.quadTo(15, 8.5f, 15, 11); q.lineTo(15, 14.5f);
                q.moveTo(15, 11); q.quadTo(15, 8.5f, 12.5f, 8.5f); q.quadTo(10, 8.5f, 10, 11); q.lineTo(10, 14.5f);
                c.drawPath(q, p);
        }
    }

    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }
    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}

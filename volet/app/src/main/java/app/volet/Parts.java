package app.volet;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.SeekBar;

/** The pieces the panel is made of. */
final class Parts {
    static final int GLASS = 0x33FFFFFF;
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private Parts() {}

    static void icon(Canvas canvas, Drawable d, float cx, float cy, float size, int color) {
        d.setTint(color);
        d.setBounds(Math.round(cx - size / 2), Math.round(cy - size / 2), Math.round(cx + size / 2), Math.round(cy + size / 2));
        d.draw(canvas);
    }

    static void text(Canvas canvas, TextPaint p, CharSequence text, float x, float y, float width) {
        CharSequence cut = TextUtils.ellipsize(text, p, width, TextUtils.TruncateAt.END);
        canvas.drawText(cut, 0, cut.length(), x, y, p);
    }

    abstract static class Piece extends View {
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        final float dp;

        Piece(Context c) {
            super(c);
            dp = c.getResources().getDisplayMetrics().density;
            ink.setColor(0xFFFFFFFF);
            ink.setTypeface(MEDIUM);
        }

        void textSize(float sp) {
            // Follows the phone's text size, up to what the tiles can hold.
            float scale = Math.min(1.2f, getResources().getConfiguration().fontScale);
            ink.setTextSize(sp * scale * dp);
        }
    }

    /** A button: wide with its name inside, or round with its name below. */
    static final class TileView extends Piece {
        final Tile tile;
        private final boolean wide;
        private final Drawable icon;
        private final int accent;
        private boolean on;
        private String detail = "";

        TileView(Context c, Tile tile, boolean wide, int accent) {
            super(c);
            this.tile = tile;
            this.wide = wide;
            this.accent = accent;
            icon = c.getDrawable(tile.icon).mutate();
            setClickable(true);
            setFocusable(true);
            setContentDescription(c.getString(tile.label));
        }

        boolean on() { return on; }

        void show(boolean on, String detail) {
            if (this.on == on && this.detail.equals(detail)) return;
            this.on = on;
            this.detail = detail;
            if (tile.commands(true).length > 0 || tile == Tile.TORCH || tile == Tile.VIBRATION) setStateDescription(detail);
            invalidate();
        }

        @Override public CharSequence getAccessibilityClassName() { return Button.class.getName(); }

        @Override public void setPressed(boolean pressed) {
            boolean was = isPressed();
            super.setPressed(pressed);
            if (was != pressed) animate().scaleX(pressed ? .92f : 1).scaleY(pressed ? .92f : 1).setDuration(pressed ? 90 : 220);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            fill.setColor(on ? accent : GLASS);
            if (wide) {
                canvas.drawRoundRect(0, 0, w, h, h * .36f, h * .36f, fill);
                float size = h * .36f, left = h * .24f;
                icon(canvas, icon, left + size / 2, h / 2, size, 0xFFFFFFFF);
                float x = left + size + 9 * dp, room = w - x - 8 * dp;
                ink.setTextAlign(Paint.Align.LEFT);
                ink.setAlpha(255);
                textSize(14);
                float need = ink.measureText(getContentDescription().toString());
                if (need > room) ink.setTextSize(ink.getTextSize() * Math.max(.8f, room / need));
                text(canvas, ink, getContentDescription(), x, h / 2 - 2 * dp, room);
                textSize(12);
                ink.setAlpha(200);
                text(canvas, ink, detail, x, h / 2 + 14 * dp, room);
            } else {
                canvas.drawCircle(w / 2, w / 2, w / 2, fill);
                icon(canvas, icon, w / 2, w / 2, w * .4f, 0xFFFFFFFF);
                ink.setTextAlign(Paint.Align.CENTER);
                textSize(11.5f);
                text(canvas, ink, getContentDescription(), w / 2, h - 3 * dp, w + 8 * dp);
            }
        }
    }

    /** A small round button for the header. */
    static final class IconView extends Piece {
        private final Drawable icon;

        IconView(Context c, int icon, int label) {
            super(c);
            this.icon = c.getDrawable(icon).mutate();
            setClickable(true);
            setFocusable(true);
            setContentDescription(c.getString(label));
        }

        @Override public CharSequence getAccessibilityClassName() { return Button.class.getName(); }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth();
            fill.setColor(isPressed() ? 0x66FFFFFF : GLASS);
            canvas.drawCircle(w / 2, w / 2, w / 2, fill);
            icon(canvas, icon, w / 2, w / 2, w * .5f, 0xFFFFFFFF);
        }

        @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }
    }

    interface Moved { void moved(float value); }

    /** A tall slider, filled from the bottom. */
    static final class SliderView extends Piece {
        private final Drawable icon;
        private final Moved moved;
        private final Path shape = new Path();
        private float value, startValue, startY;
        private boolean held;

        SliderView(Context c, int icon, int label, Moved moved) {
            super(c);
            this.icon = c.getDrawable(icon).mutate();
            this.moved = moved;
            setFocusable(true);
            setContentDescription(c.getString(label));
        }

        void show(float v) {
            if (held || Math.abs(v - value) < .001f) return;
            value = v;
            describe();
        }

        private void describe() {
            setStateDescription(Math.round(value * 100) + " %");
            invalidate();
        }

        private void change(float v) {
            float next = Math.max(0, Math.min(1, v));
            if (next == value) return;
            if (next == 0 || next == 1) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            value = next;
            describe();
            moved.moved(value);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    held = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    startY = e.getY();
                    startValue = value;
                    animate().scaleX(1.04f).scaleY(1.04f).setDuration(120);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    // Relative to where the finger landed, so touching the slider never makes it jump.
                    change(startValue + (startY - e.getY()) / getHeight());
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    held = false;
                    animate().scaleX(1).scaleY(1).setDuration(200);
                    return true;
                default: return true;
            }
        }

        @Override public CharSequence getAccessibilityClassName() { return SeekBar.class.getName(); }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }

        @Override public boolean performAccessibilityAction(int action, Bundle args) {
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) { change(value + .1f); return true; }
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) { change(value - .1f); return true; }
            return super.performAccessibilityAction(action, args);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            shape.reset();
            shape.addRoundRect(0, 0, w, h, w * .36f, w * .36f, Path.Direction.CW);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), top = h * (1 - value);
            canvas.save();
            canvas.clipPath(shape);
            canvas.drawColor(GLASS);
            fill.setColor(0xF2FFFFFF);
            canvas.drawRect(0, top, w, h, fill);
            canvas.restore();
            float cy = h - w * .5f;
            icon(canvas, icon, w / 2, cy, w * .36f, top < cy ? 0xFF3A3F4A : 0xFFFFFFFF);
        }
    }

    /** The background of the player: the cover, darkened, or plain glass. */
    static final class Cover extends Piece {
        private final RectF box = new RectF();
        private Bitmap art;
        private String title = "", artist = "";

        Cover(Context c) { super(c); }

        void show(String title, String artist, Bitmap art) {
            if (this.title.equals(title) && this.artist.equals(artist) && this.art == art) return;
            this.title = title;
            this.artist = artist;
            this.art = art;
            setContentDescription(artist.isEmpty() ? title : title + ", " + artist);
            shader();
            invalidate();
        }

        private void shader() {
            fill.setShader(null);
            if (art == null || getWidth() == 0) return;
            BitmapShader s = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float k = Math.max(getWidth() / (float) art.getWidth(), getHeight() / (float) art.getHeight());
            Matrix m = new Matrix();
            m.setScale(k, k);
            m.postTranslate((getWidth() - art.getWidth() * k) / 2, (getHeight() - art.getHeight() * k) / 2);
            s.setLocalMatrix(m);
            fill.setShader(s);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { shader(); }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), r = w * .17f, pad = 14 * dp;
            box.set(0, 0, w, h);
            fill.setColor(art == null ? GLASS : 0xFFFFFFFF);
            canvas.drawRoundRect(box, r, r, fill);
            if (art != null) {
                fill.setShader(null);
                fill.setColor(0x8C000000);
                canvas.drawRoundRect(box, r, r, fill);
                shader();
            }
            textSize(14);
            ink.setAlpha(255);
            text(canvas, ink, title, pad, h * .26f, w - 2 * pad);
            textSize(12);
            ink.setAlpha(200);
            text(canvas, ink, artist, pad, h * .26f + 18 * dp, w - 2 * pad);
        }
    }

    /** Previous, play, next. */
    static final class MediaButton extends Piece {
        private Drawable icon;
        private int shown;

        MediaButton(Context c, int icon, int label) {
            super(c);
            setClickable(true);
            setFocusable(true);
            setContentDescription(c.getString(label));
            show(icon);
        }

        void show(int res) {
            if (res == shown) return;
            shown = res;
            icon = getContext().getDrawable(res).mutate();
            invalidate();
        }

        @Override public CharSequence getAccessibilityClassName() { return Button.class.getName(); }

        @Override protected void onDraw(Canvas canvas) {
            icon(canvas, icon, getWidth() / 2f, getHeight() / 2f, Math.min(getWidth(), getHeight()) * .72f, isEnabled() ? 0xFFFFFFFF : 0x66FFFFFF);
        }
    }
}

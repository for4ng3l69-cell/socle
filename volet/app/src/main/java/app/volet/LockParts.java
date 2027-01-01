package app.volet;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;

import java.util.List;

/** The pieces of the lock screen that can be touched. */
final class LockParts {
    private LockParts() {}

    /** A round key: it sinks under the finger, lights up, and lets a ring go. */
    static final class Key extends Parts.Piece {
        final String text;
        private final Drawable icon;
        private final int accent;
        private final Runnable pressed;
        private float glow, ring = 1;
        private ValueAnimator lighting, ringing;
        private boolean lit;

        Key(Context c, String text, int icon, int label, int accent, Runnable pressed) {
            super(c);
            this.text = text;
            this.accent = accent;
            this.pressed = pressed;
            this.icon = icon == 0 ? null : c.getDrawable(icon).mutate();
            setFocusable(true);
            setClickable(true);
            setContentDescription(label == 0 ? text : c.getString(label));
            setOnClickListener(v -> pressed.run());
        }

        void lit(boolean on) { if (lit != on) { lit = on; invalidate(); } }

        @Override public CharSequence getAccessibilityClassName() { return Button.class.getName(); }

        // Acts when the finger lands, not when it lifts: fast typing would lose digits otherwise.
        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (!isEnabled()) return false;
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    press();
                    pressed.run();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: lift(); return true;
                default: return true;
            }
        }

        private void press() {
            animate().cancel();
            animate().scaleX(.86f).scaleY(.86f).setDuration(70).setInterpolator(new DecelerateInterpolator());
            if (lighting != null) lighting.cancel();
            glow = 1;
            if (ringing != null) ringing.cancel();
            ringing = ValueAnimator.ofFloat(0, 1).setDuration(480);
            ringing.setInterpolator(new DecelerateInterpolator());
            ringing.addUpdateListener(a -> { ring = (float) a.getAnimatedValue(); invalidate(); });
            ringing.start();
            invalidate();
        }

        private void lift() {
            animate().scaleX(1).scaleY(1).setDuration(380).setInterpolator(new OvershootInterpolator(3.2f));
            lighting = ValueAnimator.ofFloat(glow, 0).setDuration(380);
            lighting.addUpdateListener(a -> { glow = (float) a.getAnimatedValue(); invalidate(); });
            lighting.start();
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), c = w / 2;
            if (ring < 1) {
                fill.setStyle(Paint.Style.STROKE);
                fill.setStrokeWidth(3 * dp * (1 - ring) + .5f);
                fill.setColor(Math.round(170 * (1 - ring)) << 24 | 0xFFFFFF);
                canvas.drawCircle(c, c, c * (1 + .42f * ring), fill);
                fill.setStyle(Paint.Style.FILL);
            }
            fill.setColor(lit ? 0xF2FFFFFF : 0x2BFFFFFF);
            canvas.drawCircle(c, c, c, fill);
            if (glow > 0) {
                fill.setColor(accent & 0xFFFFFF | Math.round(230 * glow) << 24);
                canvas.drawCircle(c, c, c, fill);
            }
            if (icon != null) {
                Parts.icon(canvas, icon, c, c, w * .38f, lit ? 0xFF20242E : isEnabled() ? 0xFFFFFFFF : 0x55FFFFFF);
                return;
            }
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setTextSize(w * .42f);
            canvas.drawText(text, c, c - (ink.ascent() + ink.descent()) / 2, ink);
        }
    }

    /** One app's notifications, with or without what they say. */
    static final class Card extends Parts.Piece {
        Notice notice;
        private String title = "", text = "";

        Card(Context c) {
            super(c);
            setClickable(true);
            setFocusable(true);
        }

        void show(List<Notice> pile, boolean details) {
            notice = pile.get(0);
            if (details) {
                title = notice.title.isEmpty() ? notice.app : notice.title;
                text = notice.text.replace('\n', ' ');
            } else {
                title = notice.app;
                text = getResources().getQuantityString(R.plurals.hidden, pile.size(), pile.size());
            }
            setContentDescription(notice.app + ", " + title + ", " + text);
            invalidate();
        }

        @Override public CharSequence getAccessibilityClassName() { return Button.class.getName(); }

        @Override public void setPressed(boolean pressed) {
            boolean was = isPressed();
            super.setPressed(pressed);
            if (was != pressed) animate().scaleX(pressed ? .96f : 1).scaleY(pressed ? .96f : 1).setDuration(pressed ? 90 : 300)
                    .setInterpolator(new OvershootInterpolator(pressed ? 0 : 2.5f));
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), size = 38 * dp, x = 14 * dp;
            fill.setColor(isPressed() ? 0x52FFFFFF : 0x33FFFFFF);
            canvas.drawRoundRect(0, 0, w, h, 22 * dp, 22 * dp, fill);
            if (notice == null) return;
            if (notice.icon != null) {
                notice.icon.setBounds(Math.round(x), Math.round((h - size) / 2), Math.round(x + size), Math.round((h + size) / 2));
                notice.icon.draw(canvas);
            }
            x += size + 12 * dp;
            float room = w - x - 14 * dp;
            ink.setAlpha(255);
            textSize(15);
            Parts.text(canvas, ink, title, x, h / 2 - 4 * dp, room);
            textSize(13);
            ink.setAlpha(205);
            Parts.text(canvas, ink, text, x, h / 2 + 15 * dp, room);
        }
    }

    /** A plain line of text that can be touched. */
    static final class Link extends Parts.Piece {
        private final String text;

        Link(Context c, int label, Runnable touched) {
            super(c);
            text = c.getString(label);
            setClickable(true);
            setFocusable(true);
            setContentDescription(text);
            setOnClickListener(v -> touched.run());
        }

        @Override public CharSequence getAccessibilityClassName() { return Button.class.getName(); }
        @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }

        @Override protected void onDraw(Canvas canvas) {
            textSize(14);
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setAlpha(isPressed() ? 130 : 220);
            canvas.drawText(text, getWidth() / 2f, getHeight() / 2f - (ink.ascent() + ink.descent()) / 2, ink);
        }
    }
}

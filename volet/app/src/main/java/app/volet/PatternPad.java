package app.volet;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;

import java.util.ArrayList;
import java.util.List;

/** Nine dots to join with one finger. They swell and let a ring go as the line reaches them. */
final class PatternPad extends Parts.Piece {
    interface Drawn { void drawn(int[] cells); }

    private static final int RING = 420;

    private final Skin skin;
    private final int accent;
    private final Drawn done;
    private final List<Integer> path = new ArrayList<>();
    private final long[] reached = new long[9];
    private float fingerX, fingerY;
    private boolean down, held, bad;
    private final Runnable clear = this::clear;

    PatternPad(Context c, Skin skin, int accent, Drawn done) {
        super(c);
        this.skin = skin;
        this.accent = accent;
        this.done = done;
        setContentDescription(c.getString(R.string.enter_pattern));
    }

    void clear() {
        removeCallbacks(clear);
        path.clear();
        down = held = bad = false;
        invalidate();
    }

    /** Shows the line in red for a moment, then lets go of it. */
    void refuse() {
        held = false;
        bad = true;
        invalidate();
        postDelayed(clear, 900);
    }

    private float cell() { return getWidth() / 3f; }
    private float x(int i) { return cell() * (i % 3 + .5f); }
    private float y(int i) { return cell() * (i / 3 + .5f); }

    /** The dot a straight line between two others runs over, which Android counts too; -1 if there is none. */
    static int between(int a, int b) {
        int row = a / 3 + b / 3, column = a % 3 + b % 3;
        return a == b || row % 2 != 0 || column % 2 != 0 ? -1 : row / 2 * 3 + column / 2;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (held) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // From here the finger is drawing, not sliding the keys away.
                getParent().requestDisallowInterceptTouchEvent(true);
                clear();
                down = true;
                reach(e.getX(), e.getY());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!down) return true;
                for (int i = 0; i < e.getHistorySize(); i++) reach(e.getHistoricalX(i), e.getHistoricalY(i));
                reach(e.getX(), e.getY());
                return true;
            case MotionEvent.ACTION_UP:
                if (!down) return true;
                reach(e.getX(), e.getY());
                down = false;
                if (path.isEmpty()) return true;
                held = true;
                invalidate();
                done.drawn(path.stream().mapToInt(i -> i).toArray());
                return true;
            case MotionEvent.ACTION_CANCEL: clear(); return true;
            default: return true;
        }
    }

    private void reach(float x, float y) {
        // A quick finger can skip over a dot between two events.
        float far = (float) Math.hypot(x - fingerX, y - fingerY);
        int steps = path.isEmpty() ? 1 : Math.max(1, (int) Math.ceil(far / (cell() * .2f)));
        float fromX = fingerX, fromY = fingerY;
        for (int i = 1; i <= steps; i++) touch(fromX + (x - fromX) * i / steps, fromY + (y - fromY) * i / steps);
        fingerX = x;
        fingerY = y;
        invalidate();
    }

    private void touch(float x, float y) {
        int column = (int) Math.floor(x / cell()), row = (int) Math.floor(y / cell());
        if (column < 0 || column > 2 || row < 0 || row > 2) return;
        int i = row * 3 + column;
        if (path.contains(i) || Math.hypot(x - x(i), y - y(i)) > cell() * .32f) return;
        int mid = path.isEmpty() ? -1 : between(path.get(path.size() - 1), i);
        if (mid >= 0 && !path.contains(mid)) add(mid);
        add(i);
    }

    private void add(int i) {
        path.add(i);
        reached[i] = SystemClock.uptimeMillis();
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }

    @Override protected void onDraw(Canvas canvas) {
        int color = bad ? 0xFFFF6B6B : 0xFFFFFFFF;
        boolean secret = skin.hideLine && !bad;
        if (!secret && !path.isEmpty()) {
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeCap(Paint.Cap.ROUND);
            for (int pass = 0; pass < 2; pass++) {
                // A wide glow, then the line itself.
                fill.setStrokeWidth((pass == 0 ? 16 : 5) * dp);
                fill.setColor(pass == 0 ? (bad ? color : accent) & 0xFFFFFF | 0x66000000 : color & 0xFFFFFF | 0xDD000000);
                for (int i = 1; i < path.size(); i++) canvas.drawLine(x(path.get(i - 1)), y(path.get(i - 1)), x(path.get(i)), y(path.get(i)), fill);
                if (down) { int last = path.get(path.size() - 1); canvas.drawLine(x(last), y(last), fingerX, fingerY, fill); }
            }
            fill.setStyle(Paint.Style.FILL);
        }
        long now = SystemClock.uptimeMillis();
        boolean moving = false;
        for (int i = 0; i < 9; i++) {
            boolean on = path.contains(i) && !secret;
            float t = on ? Math.min(1, (now - reached[i]) / (RING * skin.speed)) : 1, size = 6.5f * dp;
            if (on) {
                if (t < 1 && skin.press != Skin.STILL) {
                    moving = true;
                    size *= 1 + .9f * (float) Math.sin(Math.PI * t) * (skin.press == Skin.JUMP ? 1.8f : 1);
                    if (skin.press == Skin.WAVE) {
                        fill.setStyle(Paint.Style.STROKE);
                        fill.setStrokeWidth(3 * dp * (1 - t) + .5f);
                        fill.setColor(Math.round(190 * (1 - t)) << 24 | color & 0xFFFFFF);
                        canvas.drawCircle(x(i), y(i), cell() * (.14f + .3f * t), fill);
                        fill.setStyle(Paint.Style.FILL);
                    }
                }
                fill.setColor((bad ? color : accent) & 0xFFFFFF | 0x99000000);
                canvas.drawCircle(x(i), y(i), cell() * .17f * LockView.spring(Math.min(1, t * 2)), fill);
            }
            fill.setColor(on ? color : 0xE6FFFFFF);
            canvas.drawCircle(x(i), y(i), size, fill);
        }
        if (moving) postInvalidateOnAnimation();
    }
}

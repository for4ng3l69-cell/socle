package app.volet;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.format.DateFormat;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

import java.util.Date;
import java.util.Locale;

/**
 * What both panels share: the blurred background, the clock, and closing by hand.
 * {@link PanelService} tells it how far it is open.
 */
abstract class Sheet extends ViewGroup {
    interface Host {
        /** The finger pulls the open panel up by this many pixels. */
        void pull(float up);
        void release(float velocityY);
        void close(Runnable then);
        void notifications();
        void controls();
    }

    /** Height of the clock's row, in dp. */
    static final int HEADER = 72;

    final AccessibilityService service;
    final Controls controls;
    final Host host;
    final float dp;
    final Rect insets = new Rect();
    float headerX, headerY;

    private final int slop;
    private final Paint backdropPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF full = new RectF();
    private Bitmap backdrop;
    private float dim = .3f, open;
    /** How far the pieces are in, on their own, when one panel replaces the other. */
    private float entered = 1;
    /** How far a picture that came late has faded in. */
    private float shown = 1;
    private ValueAnimator entering, showing;
    private float downX, downY, lastY;
    private boolean dragging;
    private VelocityTracker speed;

    Sheet(AccessibilityService service, Controls controls, Host host) {
        super(service);
        this.service = service;
        this.controls = controls;
        this.host = host;
        dp = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(service).getScaledTouchSlop();
        setWillNotDraw(false);
        setClipChildren(false);
        setFocusableInTouchMode(true);
        ink.setColor(0xFFFFFFFF);
        ink.setTypeface(Parts.MEDIUM);
        ColorMatrix vivid = new ColorMatrix();
        vivid.setSaturation(1.25f);
        backdropPaint.setColorFilter(new ColorMatrixColorFilter(vivid));
    }

    abstract void refresh();

    /** How opaque a piece is once the panel is open. */
    float fade(View v) { return 1; }

    /** Whether an upward swipe from here closes the panel, rather than scrolling something. */
    boolean canPull(float x, float y) { return true; }

    <T extends View> T add(T v) { addView(v); return v; }

    static void put(View v, float x, float y, float w, float h) {
        int l = Math.round(x), t = Math.round(y), r = Math.round(x + w), b = Math.round(y + h);
        v.measure(MeasureSpec.makeMeasureSpec(r - l, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(b - t, MeasureSpec.EXACTLY));
        v.layout(l, t, r, b);
    }

    /** The header's round buttons, from the right edge inwards. */
    void putButtons(float right, float y, View... buttons) {
        float size = 40 * dp;
        for (int i = 0; i < buttons.length; i++) put(buttons[i], right - size - i * (size + 10 * dp), y + 6 * dp, size, size);
    }

    // ---- Opening

    /** {@code picture} is null when the system blurs what's behind, or when nothing can. */
    void setBackdrop(Bitmap picture, float dim) {
        if (showing != null) { showing.cancel(); showing = null; }
        shown = 1;
        backdrop = picture;
        this.dim = dim;
        invalidate();
    }

    /** The picture came after the panel: it fades in rather than popping up. */
    void fadeBackdrop(Bitmap picture, float to) {
        float from = dim;
        setBackdrop(picture, from);
        showing = ValueAnimator.ofFloat(0, 1).setDuration(180);
        showing.addUpdateListener(a -> {
            shown = (float) a.getAnimatedValue();
            dim = from + (to - from) * shown;
            invalidate();
        });
        showing.start();
    }

    /** Brings the pieces in over a background that is already there. */
    void enter() {
        entering = ValueAnimator.ofFloat(.4f, 1).setDuration(220);
        entering.setInterpolator(new DecelerateInterpolator());
        entering.addUpdateListener(a -> { entered = (float) a.getAnimatedValue(); place(); });
        entering.start();
    }

    /** Back to normal, before the panel is put away. */
    void rest() {
        if (entering != null) { entering.cancel(); entering = null; }
        entered = 1;
        setBackdrop(null, dim);
    }

    void setInsets(int left, int top, int right, int bottom) {
        insets.set(left, top, right, bottom);
        requestLayout();
    }

    /** 0 is closed, 1 is open; a little more when the spring overshoots. */
    void setOpen(float p) {
        open = p;
        place();
        invalidate();
    }

    void place() {
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            float depth = getHeight() == 0 ? 0 : v.getTop() / (float) getHeight();
            // Lower pieces follow a little later.
            float start = .25f * depth;
            float at = open * entered;
            float p = at >= 1 ? at : Math.max(0, (at - start) / (1 - start));
            v.setTranslationY((p - 1) * 70 * dp);
            v.setAlpha(Math.min(1, p) * fade(v));
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        float p = Math.max(0, Math.min(1, open));
        if (backdrop != null) {
            // Covers the screen without being stretched, even if the phone was turned since.
            float scale = Math.max(getWidth() / (float) backdrop.getWidth(), getHeight() / (float) backdrop.getHeight());
            float w = backdrop.getWidth() * scale / 2, h = backdrop.getHeight() * scale / 2;
            full.set(getWidth() / 2f - w, getHeight() / 2f - h, getWidth() / 2f + w, getHeight() / 2f + h);
            backdropPaint.setAlpha(Math.round(255 * Math.min(1, p * 1.6f) * shown));
            canvas.drawBitmap(backdrop, null, full, backdropPaint);
        }
        canvas.drawColor(Math.round(255 * dim * p) << 24 | 0x0A0E18);

        float shift = (open - 1) * 40 * dp;
        ink.setTextSize(34 * dp);
        ink.setAlpha(Math.round(255 * p));
        Date now = new Date();
        canvas.drawText(DateFormat.getTimeFormat(service).format(now), headerX, headerY + 32 * dp + shift, ink);
        ink.setTextSize(13 * dp);
        ink.setAlpha(Math.round(210 * p));
        String day = DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), now).toString();
        canvas.drawText(day + "  ·  " + controls.battery() + " %", headerX, headerY + 52 * dp + shift, ink);
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
    }

    // ---- Closing by hand

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            dragging = false;
        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && upward(e)) {
            startDrag(e);
            return true;
        }
        return false;
    }

    private boolean upward(MotionEvent e) {
        float up = downY - e.getY();
        return up > slop && up > Math.abs(e.getX() - downX) && canPull(downX, downY);
    }

    /** Whether the finger hasn't moved: a swipe that missed its target must not close the panel. */
    boolean still(MotionEvent e) { return Math.hypot(e.getRawX() - downX, e.getRawY() - downY) <= slop; }

    private void startDrag(MotionEvent e) {
        dragging = true;
        lastY = e.getY();
        speed = VelocityTracker.obtain();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (speed != null) speed.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (!dragging && upward(e)) startDrag(e);
                if (dragging) { host.pull(lastY - e.getY()); lastY = e.getY(); }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    speed.computeCurrentVelocity(1000);
                    float v = speed.getYVelocity();
                    speed.recycle();
                    speed = null;
                    dragging = false;
                    host.release(v);
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP && still(e)) host.close(null);
                break;
            default:
        }
        return true;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP) host.close(null);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}

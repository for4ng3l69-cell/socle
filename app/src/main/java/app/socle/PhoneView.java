package app.socle;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Silhouette de téléphone qui se remplit avec l'avancement. */
final class PhoneView extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
            glass = new Paint(Paint.ANTI_ALIAS_FLAG), soft = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path(), wave = new Path();
    private final RectF body = new RectF(), screen = new RectF();
    private final float dp;
    private float level, target, phase;
    private boolean moving;
    private ValueAnimator anim;

    PhoneView(Context c, Palette p) {
        super(c);
        dp = getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2.5f * dp);
        line.setColor(p.ink);
        glass.setColor(p.surface);
        fill.setColor(p.accent);
        soft.setColor(p.accent);
        soft.setAlpha(80);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void set(float progress, boolean moving) {
        target = progress;
        if (!isAttachedToWindow() || !ValueAnimator.areAnimatorsEnabled()) level = progress;
        this.moving = moving;
        animateIfNeeded();
        invalidate();
    }

    private void animateIfNeeded() {
        boolean want = isAttachedToWindow() && ValueAnimator.areAnimatorsEnabled() && (moving || level != target);
        if (want && anim == null) {
            anim = ValueAnimator.ofFloat(0, 1);
            anim.setDuration(2600);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(null);
            anim.addUpdateListener(a -> {
                phase = (float) a.getAnimatedValue();
                level += (target - level) * .08f;
                if (Math.abs(target - level) < .001f) level = target;
                if (!moving && level == target) stop();
                invalidate();
            });
            anim.start();
        } else if (!want) {
            stop();
        }
    }

    private void stop() {
        if (anim != null) anim.cancel();
        anim = null;
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); animateIfNeeded(); }
    @Override protected void onDetachedFromWindow() { stop(); super.onDetachedFromWindow(); }

    @Override protected void onDraw(Canvas c) {
        float h = getHeight() - 4 * dp, w = Math.min(h * .49f, getWidth() - 8 * dp);
        float x = (getWidth() - w) / 2, y = 2 * dp, r = w * .17f, in = 7 * dp;
        body.set(x, y, x + w, y + h);
        c.drawRoundRect(body, r, r, glass);
        screen.set(x + in, y + in, x + w - in, y + h - in);
        float sr = Math.max(0, r - in * .8f);
        if (level > 0) {
            c.save();
            clip.rewind();
            clip.addRoundRect(screen, sr, sr, Path.Direction.CW);
            c.clipPath(clip);
            float top = screen.bottom - screen.height() * level;
            float amp = moving && level < 1 ? 4 * dp : 0;
            wave(c, top - amp * .6f, amp, phase + .4f, soft);
            wave(c, top, amp, phase, fill);
            c.restore();
        }
        c.drawRoundRect(body, r, r, line);
        c.drawCircle(getWidth() / 2f, screen.top + 11 * dp, 3.2f * dp, camera());
    }

    private Paint camera() {
        soft.setAlpha(80);
        Paint p = new Paint(line);
        p.setStyle(Paint.Style.FILL);
        return p;
    }

    private void wave(Canvas c, float top, float amp, float ph, Paint p) {
        wave.rewind();
        wave.moveTo(screen.left, screen.bottom);
        for (int i = 0; i <= 24; i++) {
            float t = i / 24f;
            wave.lineTo(screen.left + screen.width() * t, top + amp * (float) Math.sin((t + ph) * 2 * Math.PI));
        }
        wave.lineTo(screen.right, screen.bottom);
        wave.close();
        c.drawPath(wave, p);
    }
}

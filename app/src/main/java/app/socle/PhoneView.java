package app.socle;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.os.SystemClock;
import android.view.View;

/** Silhouette de téléphone qui se remplit avec l'avancement. */
final class PhoneView extends View {
    /** Durée de la fête quand un téléchargement se termine. */
    private static final int PARTY = 1300;

    private final Silhouette s;
    private final Palette p;
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG), bit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mark = new Path(), part = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final float dp;
    private float level, target, amp, slosh;
    private boolean moving, calm, scanning, done;
    private long last, party;
    private ValueAnimator anim;

    PhoneView(Context c, Palette p) {
        super(c);
        this.p = p;
        dp = getResources().getDisplayMetrics().density;
        s = new Silhouette(dp);
        s.colors(p.ink, p.surface, p.accent);
        tick.setStyle(Paint.Style.STROKE);
        tick.setStrokeCap(Paint.Cap.ROUND);
        tick.setStrokeJoin(Paint.Join.ROUND);
        tick.setColor(p.onAccent);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    float target() { return target; }

    void set(float progress, boolean moving) {
        target = progress;
        if (!isAttachedToWindow() || !Motion.on()) level = progress;
        this.moving = moving;
        update();
    }

    /** Une petite vague tranquille ; from : niveau d'où le liquide monte. */
    void rest(float from, float to) {
        calm = to > 0;
        target = to;
        level = Motion.on() ? from : to;
        if (from == to && calm && Motion.on()) amp = 2.5f * dp;
        update();
    }

    /** Barre qui parcourt l'écran pendant une recherche. */
    void scan() {
        scanning = true;
        update();
    }

    /** Coche ; animée et suivie de confettis si le téléchargement vient de finir. */
    void finish(boolean celebrate) {
        done = true;
        party = celebrate && Motion.on() ? SystemClock.uptimeMillis() : 0;
        update();
    }

    /** Remue le liquide. */
    void shake() {
        if (!Motion.on()) return;
        slosh = 1;
        setPivotX(getWidth() / 2f);
        setPivotY(getHeight());
        setRotation(0);
        animate().rotation(5).setDuration(90).withEndAction(() -> animate().rotation(0).setDuration(700)
                .setInterpolator(new android.view.animation.BounceInterpolator()));
        update();
    }

    private boolean partying() { return party > 0 && SystemClock.uptimeMillis() - party < PARTY; }

    private void update() {
        boolean want = isAttachedToWindow() && isShown() && Motion.on()
                && (moving || calm || scanning || partying() || slosh > 0 || level != target);
        if (want && anim == null) {
            last = SystemClock.uptimeMillis();
            anim = ValueAnimator.ofFloat(0, 1);
            anim.setDuration(1000);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.addUpdateListener(a -> step());
            anim.start();
        } else if (!want) {
            stop();
        }
        invalidate();
    }

    private void step() {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(100, now - last), ease = 1 - (float) Math.exp(-dt / 200);
        last = now;
        level += (target - level) * ease;
        if (Math.abs(target - level) < .001f) level = target;
        slosh = slosh < .02f ? 0 : slosh * (float) Math.exp(-dt / 600);
        float wanted = level >= 1 ? 0 : (moving ? 4 : calm ? 2.5f : 0) + slosh * 9;
        amp += (wanted * dp - amp) * ease;
        if (!moving && !calm && !scanning && !partying() && slosh == 0 && level == target) stop();
        invalidate();
    }

    private void stop() {
        if (anim != null) anim.cancel();
        anim = null;
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); update(); }
    @Override protected void onDetachedFromWindow() { stop(); super.onDetachedFromWindow(); }

    /** Rien ne tourne quand l'appli n'est pas à l'écran. */
    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) update(); else stop();
    }

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float scan = !scanning ? -1 : Motion.on() ? .5f - .42f * (float) Math.cos(now % 1800 / 1800f * 2 * Math.PI) : .5f;
        s.draw(c, getWidth() / 2f, 2 * dp, getHeight() - 4 * dp, getWidth() - 8 * dp, level, amp, moving, scan);
        if (!done) return;
        float t = party == 0 ? 1 : Math.min(1, (now - party) / (float) PARTY);
        tick(c, Motion.ease(Motion.span(t, .15f, .5f)));
        if (t > 0 && t < 1) confetti(c, t);
    }

    private void tick(Canvas c, float t) {
        if (t <= 0) return;
        float x = s.screen.centerX(), y = s.screen.centerY(), u = s.screen.width() * .2f;
        mark.rewind();
        mark.moveTo(x - u, y + u * .05f);
        mark.lineTo(x - u * .25f, y + u * .75f);
        mark.lineTo(x + u * 1.05f, y - u * .7f);
        measure.setPath(mark, false);
        part.rewind();
        measure.getSegment(0, measure.getLength() * t, part, true);
        tick.setStrokeWidth(u * .28f);
        c.drawPath(part, tick);
    }

    private void confetti(Canvas c, float t) {
        float out = Motion.ease(t), x = s.body.centerX(), y = s.body.centerY();
        int[] colors = {p.accent, p.warn, p.muted, p.accent};
        for (int i = 0; i < 28; i++) {
            double a = i * 2 * Math.PI / 28 + (i % 3) * .12;
            float far = .72f + .28f * ((i * 7) % 5) / 4f;
            float px = x + (float) Math.cos(a) * getWidth() * .46f * far * out;
            float py = y + (float) Math.sin(a) * getHeight() * .46f * far * out + 26 * dp * t * t;
            bit.setColor(colors[i % 4]);
            bit.setAlpha((int) (255 * (1 - Motion.span(t, .6f, 1))));
            c.save();
            c.rotate(i * 40 + 300 * t, px, py);
            float r = (2.5f + i % 3) * dp;
            if (i % 2 == 0) c.drawCircle(px, py, r, bit); else c.drawRect(px - r, py - r * .5f, px + r, py + r * .5f, bit);
            c.restore();
        }
    }
}

package app.maree;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.RectF;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** Les icônes tombent, rebondissent, et suivent l'inclinaison du téléphone. Le doigt les pousse ; un simple appui les range. */
@SuppressLint("ViewConstructor")
final class Falling extends View implements Choreographer.FrameCallback, SensorEventListener {
    static final class Ball {
        View v;
        float x0, y0, x, y, vx, vy, r, turn;
    }

    final List<Ball> balls = new ArrayList<>();
    private final List<View> faded = new ArrayList<>();
    private final float w, h, top;
    private float gx = 0, gy = 1, fingerX = -1, fingerY, downX, downY;
    private boolean moved, running = true;
    private long last;
    private final SensorManager sensors;
    private final Runnable end;

    Falling(Context c, Workspace home, float top, float bottom, Runnable end) {
        super(c);
        this.end = end;
        this.top = top;
        w = home.getWidth();
        h = home.getHeight() - bottom;
        for (PageView p : new PageView[]{home.current(), home.dock}) for (int i = 0; i < p.getChildCount(); i++) {
            View v = p.getChildAt(i);
            v.animate().cancel();
            if (!(v instanceof TileView)) {
                v.animate().alpha(.25f).setStartDelay(0).setDuration(Ui.time(250));
                faded.add(v);
                continue;
            }
            RectF b = ((TileView) v).iconBox();
            Ball k = new Ball();
            k.v = v;
            k.r = Math.min(b.width(), b.height()) / 2;
            k.x = k.x0 = p.getLeft() + v.getLeft() + b.centerX();
            k.y = k.y0 = p.getTop() + v.getTop() + b.centerY();
            // Un petit élan différent pour chacune : elles ne tombent pas au pas.
            k.vx = (float) Math.sin(i * 2.3 + p.page) * Ui.dp(130);
            v.setPivotX(b.centerX());
            v.setPivotY(b.centerY());
            balls.add(k);
        }
        sensors = c.getSystemService(SensorManager.class);
        Sensor s = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (s != null) sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME);
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override public void onSensorChanged(SensorEvent e) {
        gx = Ui.mix(gx, -e.values[0] / 9.81f, .25f);
        gy = Ui.mix(gy, e.values[1] / 9.81f, .25f);
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    @Override public void doFrame(long now) {
        if (!running) return;
        float dt = last == 0 ? 1 / 120f : Math.min((now - last) / 1e9f, 1 / 30f);
        last = now;
        for (int i = 0; i < 4; i++) step(dt / 4);
        for (Ball b : balls) {
            b.v.setTranslationX(b.x - b.x0);
            b.v.setTranslationY(b.y - b.y0);
            b.v.setRotation(b.turn);
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    void step(float dt) {
        float pull = Ui.dp(2100), bounce = .55f;
        for (Ball b : balls) {
            b.vx = (b.vx + gx * pull * dt) * (1 - .35f * dt);
            b.vy = (b.vy + gy * pull * dt) * (1 - .35f * dt);
            if (fingerX >= 0) {
                float dx = b.x - fingerX, dy = b.y - fingerY, l = (float) Math.hypot(dx, dy), reach = Ui.dp(95);
                if (l < reach && l > 1) {
                    float f = (1 - l / reach) * Ui.dp(26000) * dt;
                    b.vx += dx / l * f;
                    b.vy += dy / l * f;
                }
            }
            b.x += b.vx * dt;
            b.y += b.vy * dt;
        }
        for (int i = 0; i < balls.size(); i++) for (int j = i + 1; j < balls.size(); j++) {
            Ball a = balls.get(i), b = balls.get(j);
            float dx = b.x - a.x, dy = b.y - a.y, min = a.r + b.r, q = dx * dx + dy * dy;
            if (q >= min * min) continue;
            float l = (float) Math.sqrt(q);
            if (l < .01f) {
                dx = l = .01f;
                dy = 0;
            }
            float nx = dx / l, ny = dy / l, push = (min - l) / 2;
            a.x -= nx * push;
            a.y -= ny * push;
            b.x += nx * push;
            b.y += ny * push;
            float v = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
            if (v >= 0) continue;
            float k = -v * (1 + bounce) / 2;
            a.vx -= k * nx;
            a.vy -= k * ny;
            b.vx += k * nx;
            b.vy += k * ny;
        }
        for (Ball b : balls) {
            if (b.x < b.r) { b.x = b.r; b.vx = Math.abs(b.vx) * bounce; }
            if (b.x > w - b.r) { b.x = w - b.r; b.vx = -Math.abs(b.vx) * bounce; }
            if (b.y < top + b.r) { b.y = top + b.r; b.vy = Math.abs(b.vy) * bounce; }
            if (b.y > h - b.r) {
                b.y = h - b.r;
                b.vy = -Math.abs(b.vy) * bounce;
                b.vx *= 1 - 2 * dt;
            }
            b.turn += b.vx / b.r * dt * 28;
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                moved = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(e.getX() - downX, e.getY() - downY) > Ui.dp(10)) moved = true;
                if (moved) {
                    fingerX = Math.max(0, e.getX());
                    fingerY = e.getY();
                }
                break;
            default:
                fingerX = -1;
                if (!moved) finish(true);
        }
        return true;
    }

    /** Chaque icône retrouve sa case. */
    void finish(boolean smooth) {
        if (!running) return;
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
        if (sensors != null) sensors.unregisterListener(this);
        for (View v : faded) {
            v.animate().cancel();
            v.setAlpha(1);
        }
        int i = 0;
        for (Ball b : balls) {
            b.v.setRotation(b.turn % 360);
            if (smooth && Ui.motion()) b.v.animate().translationX(0).translationY(0).rotation(0).setStartDelay(Ui.time(i++ * 14)).setDuration(Ui.time(620))
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.1f));
            else {
                b.v.animate().cancel();
                b.v.setTranslationX(0);
                b.v.setTranslationY(0);
                b.v.setRotation(0);
            }
        }
        end.run();
    }
}

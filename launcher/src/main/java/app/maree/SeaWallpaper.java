package app.maree;

import android.app.WallpaperColors;
import android.graphics.Canvas;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.PowerManager;
import android.service.wallpaper.WallpaperService;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.SurfaceHolder;

/** Fond d'écran vivant. Sans personne pour le regarder, ou après un moment sans geste, il s'arrête et ne consomme plus rien. */
public final class SeaWallpaper extends WallpaperService {
    /** Durée d'agitation après le dernier geste, puis le temps que la mer se calme. */
    private static final float AWAKE = 14, CALM = 4;
    private static Water live;

    /** Couleurs changées depuis les réglages. */
    static void refresh() { if (live != null) live.repaint(); }

    static boolean active(android.content.Context c) {
        try {
            android.app.WallpaperInfo i = android.app.WallpaperManager.getInstance(c).getWallpaperInfo();
            return i != null && i.getPackageName().equals(c.getPackageName());
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override public Engine onCreateEngine() { return new Water(); }

    private final class Water extends Engine implements Choreographer.FrameCallback, SensorEventListener {
        private final Sea sea = new Sea();
        private boolean seen, running, listening;
        private float idle, lean;
        private long last, drawn;
        private SensorManager sensors;

        @Override public void onCreate(SurfaceHolder s) {
            super.onCreate(s);
            setTouchEventsEnabled(true);
            sensors = getSystemService(SensorManager.class);
            if (!isPreview()) live = this;
        }

        @Override public void onDestroy() {
            rest();
            if (live == this) live = null;
            super.onDestroy();
        }

        void repaint() {
            if (android.os.Build.VERSION.SDK_INT >= 27) notifyColorsChanged();
            wake();
            if (!running && seen) paint();
        }

        @Override public void onVisibilityChanged(boolean v) {
            seen = v;
            if (v) {
                paint();
                wake();
            } else rest();
        }

        @Override public void onSurfaceRedrawNeeded(SurfaceHolder s) { paint(); }

        @Override public void onSurfaceDestroyed(SurfaceHolder s) {
            seen = false;
            rest();
            super.onSurfaceDestroyed(s);
        }

        @Override public void onOffsetsChanged(float x, float y, float xs, float ys, int px, int py) {
            goal = x;
            wake();
        }

        private float goal = .5f;

        @Override public void onTouchEvent(MotionEvent e) {
            // Quand le lanceur transmet l'appui, onCommand s'en charge.
            wake();
        }

        @Override public Bundle onCommand(String action, int x, int y, int z, Bundle b, boolean result) {
            if ("android.wallpaper.tap".equals(action)) {
                sea.touch(x, y);
                wake();
            }
            return null;
        }

        private void wake() {
            idle = 0;
            PowerManager p = getSystemService(PowerManager.class);
            if (!seen || running || !Ui.motion() || p != null && p.isPowerSaveMode()) return;
            running = true;
            last = 0;
            Sensor s = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (s != null && !listening) listening = sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_UI);
            Choreographer.getInstance().postFrameCallback(this);
        }

        private void rest() {
            running = false;
            Choreographer.getInstance().removeFrameCallback(this);
            if (listening) sensors.unregisterListener(this);
            listening = false;
        }

        @Override public void onSensorChanged(SensorEvent e) {
            float x = e.values[0], y = e.values[1];
            // Téléphone posé à plat : pas de sens d'inclinaison, l'eau reste droite.
            float a = Math.hypot(x, y) < 3 ? 0 : (float) Math.atan2(x, Math.abs(y));
            lean = Math.max(-.3f, Math.min(.3f, a));
        }

        @Override public void onAccuracyChanged(Sensor s, int a) { }

        @Override public void doFrame(long now) {
            if (!running) return;
            Choreographer.getInstance().postFrameCallback(this);
            // 30 images par seconde suffisent à l'eau, sauf juste après un geste.
            if (idle > 2 && now - drawn < 30_000_000L) return;
            float dt = last == 0 ? 1 / 60f : Math.min((now - last) / 1e9f, .05f);
            last = drawn = now;
            idle += dt;
            sea.tilt += (lean - sea.tilt) * Math.min(1, dt * 4);
            sea.page += (goal - sea.page) * Math.min(1, dt * 6);
            sea.step(dt, 1 - Ui.span(idle, AWAKE, AWAKE + CALM));
            paint();
            if (idle > AWAKE + CALM) rest();
        }

        private void paint() {
            SurfaceHolder s = getSurfaceHolder();
            Canvas c = null;
            try {
                c = s.lockHardwareCanvas();
                if (c == null) return;
                sea.size(c.getWidth(), c.getHeight(), Prefs.i("sea"));
                sea.draw(c);
            } catch (RuntimeException e) {
                // Surface retirée entre-temps
            } finally {
                if (c != null) try {
                    s.unlockCanvasAndPost(c);
                } catch (RuntimeException e) {
                    // Idem
                }
            }
        }

        @android.annotation.TargetApi(27)
        @Override public WallpaperColors onComputeColors() {
            int[] s = Walls.SETS[Prefs.i("sea")];
            return new WallpaperColors(Color.valueOf(s[1]), Color.valueOf(s[3]), Color.valueOf(s[2]));
        }
    }
}

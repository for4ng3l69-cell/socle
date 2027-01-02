package app.socle;

import java.util.function.Consumer;
import javax.swing.Timer;

/** Petites animations. Aucune si elles sont coupées dans Windows ou dans les réglages. */
final class Anim {
    static boolean allowed = true;

    private Anim() { }

    static boolean on() { return allowed && Disk.get("motion", 1) == 1; }

    static void refresh() { allowed = Win.motion(); }

    static float ease(float t) { float u = 1 - t; return 1 - u * u * u; }
    static float span(float t, float a, float b) { return Math.max(0, Math.min(1, (t - a) / (b - a))); }

    /** Appelle step de 0 à 1, puis end. */
    static Timer run(int ms, Consumer<Float> step, Runnable end) {
        if (!on()) {
            step.accept(1f);
            if (end != null) end.run();
            return null;
        }
        long start = System.nanoTime();
        step.accept(0f);
        Timer t = new Timer(10, null);
        t.addActionListener(e -> {
            float x = Math.min(1, (System.nanoTime() - start) / 1e6f / ms);
            step.accept(x);
            if (x < 1) return;
            t.stop();
            if (end != null) end.run();
        });
        t.start();
        return t;
    }
}

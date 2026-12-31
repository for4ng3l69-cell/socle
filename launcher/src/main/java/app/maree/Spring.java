package app.maree;

import android.view.Choreographer;

/** Un ressort. On peut changer sa cible à tout moment : il repart de sa vitesse actuelle, sans à-coup. */
final class Spring implements Choreographer.FrameCallback {
    interface Sink { void at(float v); }

    float value, target, speed;
    private final float stiffness, eps;
    private final boolean bouncy;
    private final Sink sink;
    private Runnable end;
    private boolean running;
    private long last;

    /** bouncy : suit le réglage du rebond ; sinon s'arrête net sur sa cible. */
    Spring(float stiffness, boolean bouncy, float eps, Sink sink) {
        this.stiffness = stiffness;
        this.bouncy = bouncy;
        this.eps = eps;
        this.sink = sink;
    }

    void set(float v) {
        stop();
        speed = 0;
        value = target = v;
        sink.at(v);
    }

    void to(float t) { to(t, speed, null); }

    void to(float t, float velocity, Runnable done) {
        target = t;
        speed = velocity;
        end = done;
        if (!Ui.motion() || value == t && velocity == 0) {
            set(t);
            finish();
        } else if (!running) {
            running = true;
            last = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    void stop() {
        if (running) Choreographer.getInstance().removeFrameCallback(this);
        running = false;
    }

    boolean running() { return running; }

    @Override public void doFrame(long now) {
        if (!running) return;
        // Une image en retard ne fait pas sauter le mouvement : il ralentit, c'est tout.
        float dt = last == 0 ? 1 / 120f : Math.min((now - last) / 1e9f, 1 / 30f);
        last = now;
        boolean done = step(dt * Prefs.i("speed") / 100f);
        if (done) running = false;
        else Choreographer.getInstance().postFrameCallback(this);
        sink.at(value);
        if (done) finish();
    }

    /** Avance de dt secondes ; vrai une fois posé. */
    boolean step(float dt) {
        float damping = 2 * (float) Math.sqrt(stiffness) * (bouncy ? Ui.mix(1, .45f, Prefs.i("bounce") / 100f) : 1);
        int n = (int) Math.ceil(dt / .004f);
        for (int i = 0; i < n; i++) {
            float h = dt / n;
            speed += (stiffness * (target - value) - damping * speed) * h;
            value += speed * h;
        }
        if (Math.abs(target - value) > eps || Math.abs(speed) > eps * 20) return false;
        value = target;
        speed = 0;
        return true;
    }

    private void finish() {
        Runnable r = end;
        end = null;
        if (r != null) r.run();
    }
}

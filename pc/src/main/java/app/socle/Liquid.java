package app.socle;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JComponent;
import javax.swing.Timer;

/** Silhouette de téléphone qui se remplit, comme sur Android. */
final class Liquid extends JComponent {
    private static final int WAVE = 2600, PARTY = 1300;

    private float level, target, amp, slosh, drawn = 1;
    private boolean moving, calm, scanning, done;
    private long last = now(), party;
    private final Timer clock = new Timer(16, e -> step());

    Liquid(int w, int h) { setPreferredSize(new Dimension(w, h)); }

    private static long now() { return System.nanoTime() / 1_000_000; }

    void set(float progress, boolean moving) {
        target = progress;
        if (!isShowing() || !Anim.on()) level = progress;
        this.moving = moving;
        update();
    }

    /** Une petite vague tranquille. */
    void rest(float to) {
        calm = to > 0;
        moving = scanning = done = false;
        target = to;
        if (!Anim.on()) level = to;
        update();
    }

    void scan(boolean on) { scanning = on; update(); }

    void finish(boolean celebrate) {
        level = target = 1;
        moving = false;
        done = true;
        party = celebrate && Anim.on() ? now() : 0;
        update();
    }

    void shake() { if (Anim.on()) { slosh = 1; update(); } }

    /** Le contour se trace, puis le liquide monte. */
    void intro(float outline, float to) {
        drawn = outline;
        calm = true;
        level = target = to;
        amp = 3;
        repaint();
    }

    private boolean partying() { return party > 0 && now() - party < PARTY; }
    private boolean alive() { return moving || calm || scanning || partying() || slosh > 0 || level != target; }

    private void update() {
        if (isShowing() && Anim.on() && alive()) {
            if (!clock.isRunning()) { last = now(); clock.start(); }
        } else {
            clock.stop();
        }
        repaint();
    }

    private void step() {
        if (!isShowing() || !alive()) clock.stop();
        long n = now();
        float dt = Math.min(100, n - last), ease = 1 - (float) Math.exp(-dt / 200);
        last = n;
        level += (target - level) * ease;
        if (Math.abs(target - level) < .001f) level = target;
        slosh = slosh < .02f ? 0 : slosh * (float) Math.exp(-dt / 600);
        amp += ((level >= 1 ? 0 : (moving ? 4 : calm ? 2.5f : 0)) + slosh * 9 - amp) * ease;
        repaint();
    }

    @Override public void addNotify() {
        super.addNotify();
        javax.swing.SwingUtilities.invokeLater(this::update);
    }

    @Override public void removeNotify() { clock.stop(); super.removeNotify(); }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = Kit.smooth(g0);
        float h = getHeight() - 6, w = Math.min(h * .49f, getWidth() - 8), u = h / 300;
        h = Math.min(h, w / .49f);
        float x = (getWidth() - w) / 2, y = (getHeight() - h) / 2, r = w * .17f, in = Math.min(7 * Math.max(1, u), w * .09f);
        RoundRectangle2D body = new RoundRectangle2D.Float(x, y, w, h, 2 * r, 2 * r);
        g.setColor(Look.surface);
        g.fill(body);
        float sx = x + in, sy = y + in, sw = w - 2 * in, sh = h - 2 * in, sr = Math.max(0, r - in * .8f);
        RoundRectangle2D screen = new RoundRectangle2D.Float(sx, sy, sw, sh, 2 * sr, 2 * sr);
        float ph = now() % WAVE / (float) WAVE, a = amp * Math.max(.5f, u);
        if (level > 0) {
            float top = sy + sh * (1 - level);
            g.setColor(Look.fade(Look.accent, 80));
            fill(g, screen, sx, sy, sw, sh, top - a * .6f, a, ph + .4f);
            g.setColor(Look.accent);
            fill(g, screen, sx, sy, sw, sh, top, a, ph);
            if (moving) bubbles(g, sx, sy + sh, sw, top, u);
        }
        if (scanning) {
            float at = sy + sh * (Anim.on() ? .5f - .42f * (float) Math.cos(now() % 1800 / 1800f * 2 * Math.PI) : .5f), tall = sh * .22f;
            Graphics2D s = (Graphics2D) g.create();
            s.clip(new Rectangle2D.Float(sx, sy, sw, sh));
            s.setColor(Look.fade(Look.accent, 45));
            s.fill(new Rectangle2D.Float(sx, at - tall / 2, sw, tall));
            s.setColor(Look.accent);
            s.fill(new Rectangle2D.Float(sx, at - 1, sw, 2));
            s.dispose();
        }
        g.setColor(Look.ink);
        float line = 2.5f * Math.max(.8f, Math.min(1.5f, u));
        float round = 2 * (w + h) - 8 * r + 2 * (float) Math.PI * r;
        if (drawn > 0) {
            g.setStroke(drawn >= 1 ? new BasicStroke(line) : new BasicStroke(line, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[]{round * drawn, round * 2}, 0));
            g.draw(body);
            float d = Math.min(3.2f * Math.max(1, u), w * .04f) * drawn;
            g.fill(new Ellipse2D.Float(x + w / 2 - d, sy + Math.min(11 * u, h * .06f) - d, 2 * d, 2 * d));
        }
        if (done) {
            float t = party == 0 ? 1 : Math.min(1, (now() - party) / (float) PARTY);
            tick(g, x + w / 2, y + h / 2, sw * .2f, Anim.ease(Anim.span(t, .15f, .5f)));
            if (t > 0 && t < 1) confetti(g, x + w / 2, y + h / 2, t);
        }
        g.dispose();
    }

    /** Intersection calculée plutôt que découpe : les bords restent lisses. */
    private static void fill(Graphics2D g, Shape screen, float x, float y, float w, float h, float top, float amp, float ph) {
        Path2D p = new Path2D.Float();
        p.moveTo(x, y + h);
        for (int i = 0; i <= 24; i++) {
            float t = i / 24f;
            p.lineTo(x + w * t, Math.max(y, top + amp * (float) Math.sin((t + ph) * 2 * Math.PI)));
        }
        p.lineTo(x + w, y + h);
        p.closePath();
        java.awt.geom.Area a = new java.awt.geom.Area(p);
        a.intersect(new java.awt.geom.Area(screen));
        g.fill(a);
    }

    private static void bubbles(Graphics2D g, float x, float bottom, float w, float top, float u) {
        float deep = bottom - top, t = now() % 60_000 / 1000f;
        if (deep < 24 * u) return;
        for (int i = 0; i < 7; i++) {
            float up = (t * (.22f + .05f * (i % 3)) + i * .37f) % 1, d = (1.4f + i % 3) * Math.max(1, u);
            float bx = x + w * ((i * .29f + .13f) % 1) + 3 * (float) Math.sin(t * 2 + i);
            g.setColor(Look.fade(Look.surface, (int) (90 * Math.sin(up * Math.PI))));
            g.fill(new Ellipse2D.Float(bx - d, bottom - deep * up - d, 2 * d, 2 * d));
        }
    }

    private static void tick(Graphics2D g, float x, float y, float u, float t) {
        if (t <= 0) return;
        float ax = x - u, ay = y + u * .05f, bx = x - u * .25f, by = y + u * .75f, cx = x + u * 1.05f, cy = y - u * .7f;
        float len = (float) (Math.hypot(bx - ax, by - ay) + Math.hypot(cx - bx, cy - by));
        Path2D p = new Path2D.Float();
        p.moveTo(ax, ay);
        p.lineTo(bx, by);
        p.lineTo(cx, cy);
        g.setColor(Look.onAccent);
        g.setStroke(new BasicStroke(u * .28f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[]{len * t, len * 2}, 0));
        g.draw(p);
    }

    private void confetti(Graphics2D g, float x, float y, float t) {
        float out = Anim.ease(t);
        Color[] colors = {Look.accent, Look.warn, Look.muted, Look.accent};
        g.setComposite(AlphaComposite.SrcOver.derive(1 - Anim.span(t, .6f, 1)));
        for (int i = 0; i < 28; i++) {
            double a = i * 2 * Math.PI / 28 + (i % 3) * .12;
            float far = .72f + .28f * ((i * 7) % 5) / 4f, r = 2.5f + i % 3;
            double px = x + Math.cos(a) * getWidth() * .46 * far * out, py = y + Math.sin(a) * getHeight() * .46 * far * out + 26 * t * t;
            g.setColor(colors[i % 4]);
            Graphics2D b = (Graphics2D) g.create();
            b.translate(px, py);
            b.rotate(Math.toRadians(i * 40 + 300 * t));
            if (i % 2 == 0) b.fill(new Ellipse2D.Float(-r, -r, 2 * r, 2 * r)); else b.fill(new Rectangle2D.Float(-r, -r / 2, 2 * r, r));
            b.dispose();
        }
    }
}

package app.maree;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Un petit téléphone qui montre chaque réglage en direct, avec les vraies icônes. */
final class Preview extends FrameLayout {
    private Bitmap wall;
    private final Page one, two;
    private final View front;
    private final Opening opening = new Opening();
    private List<Bitmap> icons = new ArrayList<>();
    private ValueAnimator run;
    private float t = -1;
    private RectF from = new RectF();
    private int color, turn;

    /** Une mini page. */
    private final class Page extends View {
        final int start;
        float wave;

        Page(int start) {
            super(Preview.this.getContext());
            this.start = start;
        }

        @Override protected void onDraw(Canvas c) {
            for (int n = 0; n < shown(); n++) icon(c, n, cell(n, getWidth(), getHeight()), wave);
        }

        private void icon(Canvas c, int n, RectF r, float w) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            int cols = Prefs.i("cols"), x = n % cols, y = n / cols;
            float late = (w > 0 ? x : cols - 1 - x) + y * .55f;
            r.offset(w * getWidth() * .09f * late, 0);
            if (!icons.isEmpty()) c.drawBitmap(icons.get((n + start) % icons.size()), null, r, p);
            if (!Prefs.on("labels")) return;
            p.setColor(label());
            float h = r.width() * .09f * Prefs.i("labelSize") / 12f, wide = r.width() * (.3f + (n * 7 % 5) * .08f);
            c.drawRoundRect(r.centerX() - wide, r.bottom + r.width() * .16f, r.centerX() + wide, r.bottom + r.width() * .16f + h, h, h, p);
        }
    }

    Preview(Context c) {
        super(c);
        one = new Page(0);
        two = new Page(5);
        addView(one, new LayoutParams(-1, -1));
        addView(two, new LayoutParams(-1, -1));
        two.setVisibility(INVISIBLE);
        front = new View(c) {
            @Override protected void onDraw(Canvas x) { front(x); }
        };
        addView(front, new LayoutParams(-1, -1));
        setWillNotDraw(false);
        Walls.thumb(Prefs.i("sea"), b -> {
            wall = b;
            invalidate();
        });
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(26)); }
        });
        setOnClickListener(v -> open());
        setContentDescription(Ui.t("Aperçu : touche pour voir l'ouverture d'une appli", "Preview: tap to see an app open"));
        render();
    }

    private int shown() { return Math.min(Prefs.i("cols") * (Prefs.i("rows") - 2), 24); }

    private int label() {
        int w = Prefs.i("labelColor");
        return w == 2 ? 0xCC14181A : w == 3 ? Ui.blend(Ui.accent(getContext()), 0xFFFFFFFF, .55f) : 0xE6FFFFFF;
    }

    private RectF cell(int n, float w, float h) {
        int cols = Prefs.i("cols"), rows = Prefs.i("rows");
        float cw = (w - Ui.dp(12)) / cols, ch = h * .8f / rows, s = Math.min(Math.min(cw * .86f, ch * .8f), w * .155f * Prefs.i("iconSize") / 100f);
        float x = Ui.dp(6) + (n % cols + .5f) * cw, y = h * .05f + (n / cols + 2.42f) * ch;
        return new RectF(x - s / 2, y - s / 2, x + s / 2, y + s / 2);
    }

    /** Redessine tout avec les réglages du moment. */
    void render() {
        Icons.Style s = Icons.style(getContext());
        s.px = Ui.px(40);
        List<App> some = Apps.all.subList(0, Math.min(9, Apps.all.size()));
        int mine = ++turn;
        Apps.work.execute(() -> {
            List<Bitmap> l = new ArrayList<>();
            for (App a : some) {
                Bitmap b = Icons.small(getContext(), a, s);
                if (b != null) l.add(b);
            }
            Apps.main.post(() -> {
                if (mine != turn) return;
                icons = l;
                redraw();
            });
        });
        redraw();
    }

    private void redraw() {
        invalidate();
        one.invalidate();
        two.invalidate();
        front.invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (wall != null) c.drawBitmap(wall, null, new RectF(0, 0, getWidth(), getHeight()), new Paint(Paint.FILTER_BITMAP_FLAG));
        ClockView k = new ClockView(getContext());
        c.save();
        c.translate(0, getHeight() * .06f);
        float s = getWidth() / Ui.dp(400);
        c.scale(s, s);
        k.paint(c, Ui.dp(400), getHeight() * .8f / Prefs.i("rows") * 2 / s, Calendar.getInstance());
        c.restore();
    }

    private void front(Canvas c) {
        float w = getWidth(), h = getHeight();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        int n = Prefs.i("dock"), look = Prefs.i("dockStyle");
        float s = Math.min(w * .155f * Prefs.i("iconSize") / 100f, w * .86f / n), y = h * .92f - s / 2;
        if (look != 0) {
            float e = look == 1 ? Ui.dp(5) : look == 4 ? (w - n * s * 1.25f) / 2 - Ui.dp(4) : 0;
            Glass.draw(c, new RectF(e, y - Ui.dp(6), w - e, look == 1 || look == 4 ? y + s + Ui.dp(6) : h + Ui.dp(20)), Ui.dp(14), look == 3 ? Ui.accent(getContext()) : 0xFFFFFF, Prefs.i("dockAlpha") / 100f, 1);
        }
        p.setColor(0xFFFFFFFF);
        for (int i = 0; i < n && !icons.isEmpty(); i++) {
            float x = look == 4 ? w / 2 + (i + .5f - n / 2f) * s * 1.25f : (w - Ui.dp(12)) / n * (i + .5f) + Ui.dp(6);
            c.drawBitmap(icons.get((i + 3) % icons.size()), null, new RectF(x - s / 2, y, x + s / 2, y + s), p);
        }
        if (Prefs.i("indicator") != 2) for (int i = 0; i < 3; i++) {
            p.setAlpha(i == 0 ? 255 : 110);
            c.drawCircle(w / 2 + (i - 1) * Ui.dp(6), y - Ui.dp(13), Ui.dp(1.7f), p);
        }
        if (t >= 0 && !icons.isEmpty()) opening.draw(c, Prefs.i("open"), t, from, w, h, icons.get(5 % icons.size()), color, from.width() * .3f, w * .28f, 1);
    }

    /** Ouvre puis referme une appli dans l'aperçu. */
    void open() {
        if (Prefs.i("open") == Opening.NONE || icons.isEmpty() || !Ui.motion()) return;
        stop();
        from = cell(5, getWidth(), getHeight());
        color = Icons.main(icons.get(5 % icons.size()));
        run = ValueAnimator.ofFloat(0, 3);
        run.setDuration(Ui.time(1700));
        run.setInterpolator(null);
        run.addUpdateListener(a -> {
            float x = (float) a.getAnimatedValue();
            t = x < 1 ? Ui.TIDE.getInterpolation(x) : x < 2 ? 1 : 1 - Ui.TIDE.getInterpolation(x - 2);
            float s = 1 - .1f * t;
            one.setScaleX(s);
            one.setScaleY(s);
            if (x == 3) t = -1;
            front.invalidate();
        });
        run.start();
    }

    /** Montre le passage d'une page à l'autre. */
    void swipe() {
        if (!Ui.motion()) return;
        stop();
        two.setVisibility(VISIBLE);
        run = ValueAnimator.ofFloat(0, 2.4f);
        run.setDuration(Ui.time(2000));
        run.setInterpolator(null);
        run.addUpdateListener(a -> {
            float x = (float) a.getAnimatedValue(), d = x < 1 ? Ui.TIDE.getInterpolation(x) : x < 1.4f ? 1 : 1 - Ui.TIDE.getInterpolation(Ui.clamp(x - 1.4f));
            if (x == 2.4f) d = 0;
            turn(one, -d);
            turn(two, 1 - d);
        });
        run.start();
    }

    private void turn(Page v, float d) {
        int fx = Prefs.i("effect");
        Effects.apply(v, fx, d, getWidth());
        v.setVisibility(Math.abs(d) < .999f ? VISIBLE : INVISIBLE);
        v.wave = fx == Effects.WAVE ? d : 0;
        if (fx == Effects.WAVE) v.invalidate();
    }

    private void stop() {
        if (run != null) run.cancel();
        t = -1;
        turn(one, 0);
        turn(two, 1);
    }

    @Override protected void onDetachedFromWindow() {
        if (run != null) run.cancel();
        super.onDetachedFromWindow();
    }
}

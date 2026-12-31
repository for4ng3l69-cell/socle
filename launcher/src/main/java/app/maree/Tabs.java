package app.maree;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.function.IntConsumer;

/** Le choix de la vue, en bas du tiroir. La pastille s'étire d'un nom à l'autre et suit le doigt. */
@SuppressLint("ViewConstructor")
final class Tabs extends View {
    private final String[] names;
    private final IntConsumer pick;
    private int now;
    int ink, accent;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    /** Les deux bords n'ont pas la même raideur : la pastille s'allonge en route. */
    private final Spring a = new Spring(520, true, .002f, v -> invalidate()), b = new Spring(240, true, .002f, v -> invalidate());

    Tabs(Context c, String[] names, IntConsumer pick) {
        super(c);
        this.names = names;
        this.pick = pick;
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.setTextAlign(Paint.Align.CENTER);
        setContentDescription(String.join(", ", names));
    }

    void set(int n, boolean smooth) {
        now = n;
        if (smooth) {
            a.to(n);
            b.to(n);
        } else {
            a.set(n);
            b.set(n);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
        if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) return true;
        int n = Math.max(0, Math.min(names.length - 1, (int) (e.getX() / getWidth() * names.length)));
        if (n == now) return true;
        Ui.tick(this, false);
        set(n, true);
        pick.accept(n);
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), one = w / names.length, in = Ui.dp(4);
        r.set(0, 0, w, h);
        Glass.draw(c, r, h / 2, ink == 0xFFFFFFFF ? 0x20262A : 0xFFFFFF, .78f, 1);
        float x1 = Math.min(a.value, b.value) * one + in, x2 = (Math.max(a.value, b.value) + 1) * one - in;
        r.set(Math.max(in, x1), in, Math.min(w - in, x2), h - in);
        p.setColor(accent);
        c.drawRoundRect(r, h / 2, h / 2, p);
        p.setTextSize(Ui.dp(14));
        for (int i = 0; i < names.length; i++) {
            float k = Ui.clamp(1 - Math.abs((a.value + b.value) / 2 - i));
            p.setColor(Ui.blend(ink, Ui.on(accent), k));
            c.drawText(names[i], (i + .5f) * one, h / 2 + Ui.dp(5), p);
        }
    }
}

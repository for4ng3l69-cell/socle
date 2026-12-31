package app.maree;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.function.Consumer;

/** L'alphabet au bord du tiroir. Les lettres s'écartent sous le doigt, comme une vague. */
@SuppressLint("ViewConstructor")
final class Letters extends View {
    String all = "";
    int ink, accent;
    private int now = -1;
    private float y;
    private final Consumer<Character> pick;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float swell;
    private final Spring bulge = new Spring(420, true, .003f, v -> {
        swell = v;
        invalidate();
    });

    Letters(Context c, Consumer<Character> pick) {
        super(c);
        this.pick = pick;
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    private float step() { return Math.min(Ui.dp(19), getHeight() / (float) Math.max(1, all.length())); }

    private float top() { return (getHeight() - step() * all.length()) / 2; }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            // La vue déborde à gauche pour dessiner la vague : seul le bord droit se touche.
            if (e.getX() < getWidth() - Ui.dp(30) || all.isEmpty()) return false;
            getParent().requestDisallowInterceptTouchEvent(true);
            bulge.to(1);
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            now = -1;
            pick.accept((char) 0);
            bulge.to(0);
            return true;
        }
        y = e.getY();
        int n = Math.max(0, Math.min(all.length() - 1, (int) ((y - top()) / step())));
        if (n != now) {
            now = n;
            Ui.tick(this, false);
            pick.accept(all.charAt(n));
        }
        invalidate();
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        float step = step(), x = getWidth() - Ui.dp(12);
        for (int i = 0; i < all.length(); i++) {
            float cy = top() + (i + .5f) * step, d = (cy - y) / Ui.dp(46), k = swell * (float) Math.exp(-d * d);
            p.setTextSize(Ui.dp(10.5f + 9 * Math.max(0, k)));
            p.setColor(i == now ? accent : Ui.alpha(ink, .55f + .45f * Ui.clamp(k)));
            c.drawText(all, i, i + 1, x - Ui.dp(46) * k, cy + Ui.dp(4), p);
        }
        if (now < 0 || swell < .05f) return;
        float r = Ui.dp(28) * swell, cx = x - Ui.dp(100), cy = Math.max(r, Math.min(getHeight() - r, y));
        p.setColor(accent);
        c.drawCircle(cx, cy, r, p);
        p.setColor(Ui.on(accent));
        p.setTextSize(r);
        c.drawText(all, now, now + 1, cx, cy + r * .36f, p);
    }
}

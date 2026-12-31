package app.maree;

import android.content.Context;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Le menu d'un appui long. Il sort de l'icône. */
final class Popup extends FrameLayout {
    private final LinearLayout list;
    private final ScrollView card;
    private Runnable closed;
    private final Spring p = new Spring(420, true, .003f, this::at);

    Popup(Context c) {
        super(c);
        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.px(8), 0, Ui.px(8));
        card = new ScrollView(c);
        card.setVerticalScrollBarEnabled(false);
        card.setBackground(Ui.round(Ui.card(c), 24));
        card.setClipToOutline(true);
        card.setElevation(Ui.dp(12));
        card.addView(list);
        addView(card, new LayoutParams(Ui.px(236), -2));
    }

    int count() { return list.getChildCount(); }

    void line() {
        View v = new View(getContext());
        v.setBackgroundColor(Ui.alpha(Ui.text(getContext()), .08f));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, Ui.px(1));
        l.setMargins(Ui.px(18), Ui.px(6), Ui.px(18), Ui.px(6));
        list.addView(v, l);
    }

    void add(Drawable icon, CharSequence name, boolean danger, Runnable go) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.px(18), 0, Ui.px(18), 0);
        row.setBackground(Ui.touch(getContext(), 0, 12));
        if (icon != null) {
            ImageView i = new ImageView(getContext());
            i.setImageDrawable(icon);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(Ui.px(26), Ui.px(26));
            l.rightMargin = Ui.px(14);
            row.addView(i, l);
        }
        TextView t = new TextView(getContext());
        t.setText(name);
        t.setTextSize(15);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setTextColor(danger ? 0xFFE5484D : Ui.text(getContext()));
        row.addView(t);
        row.setOnClickListener(v -> {
            close();
            go.run();
        });
        list.addView(row, new LinearLayout.LayoutParams(-1, Ui.px(46)));
    }

    void show(FrameLayout root, RectF from, int top, int bottom, Runnable closed) {
        this.closed = closed;
        root.addView(this, new LayoutParams(-1, -1));
        int w = root.getWidth(), h = root.getHeight(), pad = Ui.px(12);
        card.measure(MeasureSpec.makeMeasureSpec(Ui.px(236), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h * 6 / 10, MeasureSpec.AT_MOST));
        int cw = card.getMeasuredWidth(), ch = card.getMeasuredHeight();
        float x = Math.max(pad, Math.min(w - cw - pad, from.centerX() - cw / 2f));
        boolean below = from.top - ch - pad < top;
        float y = below ? Math.min(from.bottom + pad, h - bottom - ch - pad) : from.top - ch - pad;
        LayoutParams l = (LayoutParams) card.getLayoutParams();
        l.height = ch;
        l.leftMargin = Math.round(x);
        l.topMargin = Math.round(y);
        l.gravity = Gravity.TOP | Gravity.LEFT;
        card.setPivotX(Math.max(0, Math.min(cw, from.centerX() - x)));
        card.setPivotY(below ? 0 : ch);
        p.set(0);
        p.to(1);
    }

    private void at(float t) {
        card.setScaleX(Ui.mix(.3f, 1, t));
        card.setScaleY(Ui.mix(.3f, 1, t));
        card.setAlpha(Ui.span(t, 0, .5f));
        for (int i = 0; i < list.getChildCount(); i++) {
            float k = Ui.span(t, .2f + i * .05f, .7f + i * .04f);
            list.getChildAt(i).setAlpha(k);
            list.getChildAt(i).setTranslationX((1 - k) * Ui.dp(-14));
        }
    }

    boolean closing() { return p.target == 0; }

    void close() {
        if (closing()) return;
        if (closed != null) closed.run();
        p.to(0, 0, () -> { if (getParent() != null) ((FrameLayout) getParent()).removeView(this); });
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (closing()) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) close();
        return true;
    }
}

package app.maree;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Un panneau qui monte du bas. On le ferme en le tirant vers le bas ou en touchant à côté. */
@SuppressLint("ViewConstructor")
final class Sheet extends FrameLayout {
    private final LinearLayout card;
    private final Spring p = new Spring(300, false, .001f, this::at);
    private float grip = -1;

    @SuppressLint("ClickableViewAccessibility")
    Sheet(Context c, String title, View body, int height, int bottom) {
        super(c);
        card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(Ui.back(c), 32));
        card.setClipToOutline(true);
        card.setClickable(true);
        card.setPadding(0, 0, 0, Ui.px(32) + bottom);
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextSize(20);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        t.setTextColor(Ui.text(c));
        t.setPadding(Ui.px(24), Ui.px(24), Ui.px(24), Ui.px(14));
        t.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) grip = e.getRawY();
            else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) p.set(Ui.clamp(1 - (e.getRawY() - grip) / card.getHeight()));
            else if (p.value < .8f) close();
            else p.to(1);
            return true;
        });
        card.addView(t, new LinearLayout.LayoutParams(-1, -2));
        card.addView(body, new LinearLayout.LayoutParams(-1, height > 0 ? 0 : -2, height > 0 ? 1 : 0));
        // Dépasse un peu en bas : les coins du dessous restent hors de l'écran.
        LayoutParams l = new LayoutParams(-1, height > 0 ? height : -2, Gravity.BOTTOM);
        l.bottomMargin = -Ui.px(32);
        addView(card, l);
        setOnClickListener(v -> close());
    }

    void show(FrameLayout root) {
        root.addView(this, new LayoutParams(-1, -1));
        card.setTranslationY(root.getHeight());
        post(() -> p.to(1));
    }

    void close() { p.to(0, 0, () -> { if (getParent() != null) ((FrameLayout) getParent()).removeView(this); }); }

    private void at(float t) {
        card.setTranslationY((1 - t) * card.getHeight());
        setBackgroundColor(Ui.alpha(0, .35f * Ui.clamp(t)));
    }
}

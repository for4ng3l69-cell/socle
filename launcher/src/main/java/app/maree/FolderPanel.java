package app.maree;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.RectF;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ScrollView;

/** Un dossier ouvert : il grandit depuis sa tuile, et y retourne. */
@SuppressLint("ViewConstructor")
final class FolderPanel extends FrameLayout {
    interface Host { void bind(TileView v, Item folder); void renamed(); void folderDepth(float t); void closed(TileView tile); }

    private final Host host;
    private final EditText title;
    private final FrameLayout card;
    private final RectF from = new RectF();
    private TileView tile;
    private PageView grid;
    Item item;
    private final Spring p = new Spring(300, true, .002f, this::at);

    FolderPanel(Context c, Host h) {
        super(c);
        host = h;
        setVisibility(GONE);
        setOnClickListener(v -> close(true));
        setClipChildren(false);
        title = new EditText(c);
        title.setBackground(null);
        title.setSingleLine();
        title.setGravity(Gravity.CENTER);
        title.setTextColor(0xFFFFFFFF);
        title.setHintTextColor(0x99FFFFFF);
        title.setHint(Ui.t("Nom du dossier", "Folder name"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        title.setImeOptions(EditorInfo.IME_ACTION_DONE);
        title.setOnEditorActionListener((v, a, e) -> {
            keep();
            return false;
        });
        card = new FrameLayout(c);
        card.setClickable(true);
        card.setClipToOutline(true);
    }

    boolean shown() { return item != null; }

    void open(TileView t, RectF where) {
        if (shown()) return;
        tile = t;
        item = t.item;
        from.set(where);
        removeAllViews();
        card.removeAllViews();
        int cols = 4, rows = (item.in.size() + cols - 1) / cols, w = Math.min(getRootView().getWidth() - Ui.px(36), Ui.px(420));
        int cell = Math.max(Ui.px(100), Icons.size() + Ui.px(44)), h = Math.min(rows * cell + Ui.px(28), (int) (getRootView().getHeight() * .58f));
        grid = new PageView(getContext(), 0, cols, rows);
        grid.setPadding(Ui.px(8), Ui.px(14), Ui.px(8), Ui.px(14));
        for (int n = 0; n < item.in.size(); n++) {
            Item i = Item.app(item.in.get(n));
            i.x = n % cols;
            i.y = n / cols;
            TileView v = new TileView(getContext(), i);
            v.setTag(i);
            v.ink = 0xFFFFFFFF;
            host.bind(v, item);
            grid.addView(v);
        }
        ScrollView scroll = new ScrollView(getContext()) {
            @Override protected void measureChild(View child, int ws, int hs) { measureChildWithMargins(child, ws, 0, hs, 0); }

            @Override protected void measureChildWithMargins(View child, int ws, int wu, int hs, int hu) {
                child.measure(ws, MeasureSpec.makeMeasureSpec(rows * cell + Ui.px(28), MeasureSpec.EXACTLY));
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(grid);
        card.addView(scroll, new LayoutParams(-1, -1));
        card.setBackground(Ui.round(Ui.alpha(Ui.dark(getContext()) ? 0x24292B : 0xE8EEF0, .34f), 32));
        LayoutParams cp = new LayoutParams(w, h, Gravity.CENTER);
        addView(card, cp);
        LayoutParams tp = new LayoutParams(-1, -2, Gravity.CENTER);
        tp.bottomMargin = h + Ui.px(76);
        addView(title, tp);
        title.setText(item.title);
        setVisibility(VISIBLE);
        t.setVisibility(INVISIBLE);
        measure(MeasureSpec.makeMeasureSpec(getRootView().getWidth(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(getRootView().getHeight(), MeasureSpec.EXACTLY));
        layout(0, 0, getMeasuredWidth(), getMeasuredHeight());
        p.set(0);
        p.to(1);
    }

    private void keep() {
        if (item == null) return;
        String now = title.getText().toString().trim();
        if (!now.equals(item.title)) {
            item.title = now;
            host.renamed();
        }
        title.clearFocus();
        getContext().getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
    }

    void close(boolean smooth) {
        if (!shown()) return;
        keep();
        item = null;
        if (smooth) p.to(0, p.speed, this::gone);
        else {
            p.set(0);
            gone();
        }
    }

    private void gone() {
        if (item != null) return;
        setVisibility(GONE);
        if (tile != null) {
            tile.setVisibility(VISIBLE);
            host.closed(tile);
        }
        tile = null;
        card.removeAllViews();
    }

    /** L'appli sous sa forme ouverte, pour qu'elle s'y referme. */
    PageView grid() { return grid; }

    private void at(float t) {
        host.folderDepth(Ui.clamp(t));
        setBackgroundColor(Ui.alpha(0, .3f * Ui.clamp(t)));
        title.setAlpha(Ui.span(t, .5f, 1));
        title.setTranslationY((1 - t) * Ui.dp(30));
        if (card.getWidth() == 0) return;
        card.setPivotX(0);
        card.setPivotY(0);
        card.setScaleX(Math.max(.01f, Ui.mix(from.width() / card.getWidth(), 1, t)));
        card.setScaleY(Math.max(.01f, Ui.mix(from.height() / card.getHeight(), 1, t)));
        card.setTranslationX(Ui.mix(from.left - card.getLeft(), 0, t));
        card.setTranslationY(Ui.mix(from.top - card.getTop(), 0, t));
        card.setAlpha(Ui.span(t, 0, .35f));
        // Les icônes éclosent l'une après l'autre.
        for (int i = 0; i < grid.getChildCount(); i++) {
            float k = Ui.span(t, Math.min(i, 12) * .035f, .6f + Math.min(i, 12) * .03f);
            View v = grid.getChildAt(i);
            v.setAlpha(k);
            v.setTranslationY((1 - k) * Ui.dp(18));
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) { return super.onTouchEvent(e) || true; }

    @Override public boolean shouldDelayChildPressedState() { return false; }
}

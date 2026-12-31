package app.maree;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

/** Une appli ou un dossier. Une seule vue, dessinée à la main : rien à mesurer, rien à empiler. */
@SuppressLint("ViewConstructor")
final class TileView extends View {
    Item item;
    boolean label = true;
    int ink = 0xFFFFFFFF;
    /** Une appli va se ranger dans cette tuile. */
    private float hug;
    float downX, downY;
    /** Appli en train de s'ouvrir ou de se fermer : son icône est ailleurs, on ne la dessine pas deux fois. */
    private String away;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF(), slot = new RectF();
    private final Spring press = new Spring(700, true, .002f, v -> {
        scale();
    });
    /** Taille voulue par la vue qui nous porte, à laquelle s'ajoute l'enfoncement sous le doigt. */
    float base = 1;
    private final Spring hold = new Spring(500, true, .003f, v -> {
        hug = v;
        invalidate();
    });
    private String shown = "", full;
    private int shownWidth;

    TileView(Context c, Item item) {
        super(c);
        this.item = item;
        setClickable(true);
        setLongClickable(true);
        setHapticFeedbackEnabled(true);
        text.setTextAlign(Paint.Align.CENTER);
    }

    void base(float s) {
        if (base == s) return;
        base = s;
        scale();
    }

    private void scale() {
        float s = base * (1 - .13f * press.value);
        setScaleX(s);
        setScaleY(s);
    }

    App app() { return Apps.by.get(item.key); }

    String name() {
        if (item.type == Item.FOLDER) return item.title.isEmpty() ? Ui.t("Dossier", "Folder") : item.title;
        App a = app();
        return a == null ? "" : a.label;
    }

    void refresh() {
        full = null;
        setContentDescription(name());
        invalidate();
    }

    void away(String key) {
        away = key;
        invalidate();
    }

    void hug(boolean yes) { hold.to(yes ? 1 : 0); }

    @Override public boolean hasOverlappingRendering() { return false; }

    @Override public void setPressed(boolean pressed) {
        if (pressed != isPressed()) {
            if (pressed) press.to(1);
            else press.to(0, press.speed, null);
        }
        super.setPressed(pressed);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
        }
        return super.onTouchEvent(e);
    }

    /** Côté d'une icône simple dans cette case. */
    float icon() {
        float cw = getWidth() / (float) item.w, ch = getHeight() / (float) item.h;
        return Math.min(Icons.size(), Math.min(cw * .86f, (ch - labelSpace()) * .92f));
    }

    private float labelSpace() { return label ? Ui.dp(Prefs.i("labelSize") * 1.25f + 7) : 0; }

    /** Où se trouve l'icône, dans cette vue. */
    RectF iconBox(RectF out) {
        float s = icon(), cw = getWidth() / (float) item.w, ch = getHeight() / (float) item.h;
        float side = (cw - s) / 2, top = (ch - s - labelSpace()) / 2;
        out.set(side, top, getWidth() - side, getHeight() - top - labelSpace());
        return out;
    }

    RectF iconBox() { return iconBox(new RectF()); }

    /** Case n d'un dossier. */
    private RectF slot(int n, RectF box, RectF out) {
        boolean big = !item.single();
        float pad = big ? box.width() * .075f : box.width() * .13f, gap = big ? box.width() * .07f : box.width() * .06f;
        float w = (box.width() - pad * 2 - gap * 2) / 3, h = (box.height() - pad * 2 - gap * 2) / 3, s = Math.min(w, h);
        float x = box.left + pad + n % 3 * (w + gap) + (w - s) / 2, y = box.top + pad + n / 3 * (h + gap) + (h - s) / 2;
        out.set(x, y, x + s, y + s);
        return out;
    }

    /** Grand dossier : l'appli sous le doigt, qui s'ouvre sans passer par le dossier. Null pour ouvrir le dossier. */
    String direct(RectF where) {
        if (item.type != Item.FOLDER || item.single()) return null;
        iconBox(box);
        int n = Math.min(item.in.size(), item.in.size() > 9 ? 8 : 9);
        for (int i = 0; i < n; i++) {
            slot(i, box, slot);
            where.set(slot);
            slot.inset(-slot.width() * .15f, -slot.height() * .15f);
            if (slot.contains(downX, downY)) return item.in.get(i);
        }
        return null;
    }

    /** Place d'une appli de ce dossier. */
    RectF boxOf(String key) {
        iconBox(box);
        int n = item.in.indexOf(key);
        if (n < 0 || n > 8) return new RectF(box);
        return slot(n, box, new RectF());
    }

    @Override protected void onDraw(Canvas c) {
        iconBox(box);
        float s = icon();
        if (item.type == Item.FOLDER) {
            float grow = s * .1f * hug;
            box.inset(-grow, -grow);
            float r = item.single() ? s * Math.max(.2f, .5f * Prefs.i("radius") / 100f) : s * .42f;
            Glass.draw(c, box, r, 0xFFFFFF, Prefs.i("folderAlpha") / 100f + .2f * hug, 1);
            int size = item.in.size();
            for (int i = 0; i < Math.min(9, size); i++) {
                slot(i, box, slot);
                if (i == 8 && size > 9 && !item.single()) {
                    // Dernière case : un aperçu de ce qui reste, à ouvrir.
                    float m = slot.width() * .46f, x = slot.left, y = slot.top, step = slot.width() * .54f;
                    for (int k = 0; k < 4 && 8 + k < size; k++) {
                        slot.set(x + k % 2 * step, y + k / 2 * step, x + k % 2 * step + m, y + k / 2 * step + m);
                        icon(c, Apps.by.get(item.in.get(8 + k)), slot);
                    }
                } else icon(c, Apps.by.get(item.in.get(i)), slot);
            }
            box.inset(grow, grow);
        } else {
            if (hug > 0) {
                float grow = s * .16f * hug;
                slot.set(box);
                slot.inset(-grow, -grow);
                paint.setColor(Ui.alpha(0xFFFFFF, .4f * hug));
                c.drawRoundRect(slot, s * .4f, s * .4f, paint);
                float in = s * .14f * hug;
                box.inset(in, in);
            }
            icon(c, app(), box);
            if (hug > 0) iconBox(box);
        }
        badge(c, s);
        if (label) label(c);
    }

    private void icon(Canvas c, App a, RectF r) {
        if (a != null && a.key.equals(away)) return;
        Bitmap b = a == null ? null : a.icon;
        if (b != null) {
            paint.setColor(0xFFFFFFFF);
            c.drawBitmap(b, null, r, paint);
        } else {
            paint.setColor(0x40FFFFFF);
            c.drawRoundRect(r, r.width() * .3f, r.width() * .3f, paint);
        }
    }

    private void badge(Canvas c, float s) {
        int mode = Prefs.i("badges");
        if (mode == 0 || Notes.count.isEmpty()) return;
        int n = 0;
        if (item.type == Item.APP) n = notes(app());
        else for (String k : item.in) n += notes(Apps.by.get(k));
        if (n == 0) return;
        float r = mode == 1 ? s * .1f : s * .17f, x = box.right - r * .7f, y = box.top + r * .7f;
        paint.setColor(0xFFF0453A);
        c.drawCircle(x, y, r, paint);
        if (mode != 2) return;
        text.setTextSize(r * 1.25f);
        text.setColor(0xFFFFFFFF);
        text.clearShadowLayer();
        c.drawText(n > 99 ? "99" : String.valueOf(n), x, y + r * .44f, text);
    }

    private static int notes(App a) {
        Integer n = a == null || !a.mine ? null : Notes.count.get(a.pkg());
        return n == null ? 0 : n;
    }

    private void label(Canvas c) {
        text.setTextSize(Ui.dp(Prefs.i("labelSize")));
        text.setColor(ink);
        // Ombre légère : le nom reste lisible sur n'importe quel fond d'écran.
        if (ink == 0xFFFFFFFF) text.setShadowLayer(Ui.dp(3), 0, Ui.dp(.8f), 0xA6000000);
        else text.clearShadowLayer();
        String now = name();
        int room = getWidth() - Ui.px(6);
        if (!now.equals(full) || room != shownWidth) {
            full = now;
            shownWidth = room;
            shown = TextUtils.ellipsize(now, text, room, TextUtils.TruncateAt.END).toString();
        }
        c.drawText(shown, getWidth() / 2f, box.bottom + Ui.dp(6) - text.ascent(), text);
    }

    /** Ce que le doigt emporte quand on déplace la tuile. */
    Bitmap picture() {
        Bitmap b = Bitmap.createBitmap(Math.max(1, getWidth()), Math.max(1, getHeight()), Bitmap.Config.ARGB_8888);
        boolean was = label;
        Canvas c = new Canvas(b);
        iconBox(box);
        float y = box.top;
        label = false;
        iconBox(box);
        c.translate(0, y - box.top);
        draw(c);
        label = was;
        full = null;
        return b;
    }
}

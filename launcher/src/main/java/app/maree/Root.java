package app.maree;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/** Contient tout l'accueil. Voit passer chaque geste en premier, et s'occupe des déplacements. */
@SuppressLint("ViewConstructor")
final class Root extends FrameLayout {
    interface Host {
        void landed(float x, float y);
        /** Le doigt est parti avec l'élément : fermer menu, tiroir et dossier. */
        void lifted(Drag d);
        void dropped(Drag d);
        void removed(Drag d);
    }

    static final class Drag {
        Item item;
        /** Dossier d'où l'appli est sortie, ou null. */
        Item folder;
        /** Venue du tiroir : à ajouter, pas à déplacer. */
        boolean fresh;
        View from;
        /** Destination. */
        int page, x, y;
        Item into;
        boolean nowhere;
    }

    private final Host host;
    private Workspace home;
    private Drag armed, drag;
    private float x, y, armX, armY, grabX, grabY;
    private final int slop;
    private ImageView ghost;
    private final TextView bin;
    private boolean overBin;
    private PageView lit;
    private TileView hugged;
    private int side;
    private int top;
    private final Spring gx = new Spring(900, false, .3f, v -> { if (ghost != null) ghost.setTranslationX(v); });
    private final Spring gy = new Spring(900, false, .3f, v -> { if (ghost != null) ghost.setTranslationY(v); });
    private final Runnable turn = this::turn;

    Root(Context c, Host h) {
        super(c);
        host = h;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        bin = new TextView(c);
        bin.setGravity(Gravity.CENTER);
        bin.setTextColor(0xFFFFFFFF);
        bin.setTextSize(15);
        bin.setVisibility(GONE);
    }

    void home(Workspace w) { home = w; }

    void top(int t) { top = t; }

    /** Un appui long vient d'avoir lieu : si le doigt bouge maintenant, l'élément le suit. */
    void arm(Drag d) {
        armed = d;
        armX = x;
        armY = y;
    }

    boolean dragging() { return drag != null; }

    @Override public boolean shouldDelayChildPressedState() { return false; }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        x = e.getX();
        y = e.getY();
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) armed = null;
        if (drag != null) {
            if (a == MotionEvent.ACTION_UP) drop();
            else if (a == MotionEvent.ACTION_CANCEL) cancel();
            else move();
            return true;
        }
        if (armed != null && a == MotionEvent.ACTION_MOVE && Math.hypot(x - armX, y - armY) > slop) {
            MotionEvent stop = MotionEvent.obtain(e);
            stop.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(stop);
            stop.recycle();
            lift();
            return true;
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) armed = null;
        return super.dispatchTouchEvent(e);
    }

    private void lift() {
        drag = armed;
        armed = null;
        View v = drag.from;
        RectF r = Ui.inside(v, this);
        v.setRotation(0);
        ghost = new ImageView(getContext());
        ghost.setImageBitmap(picture(v));
        ghost.setElevation(Ui.dp(20));
        ghost.setOutlineProvider(null);
        addView(ghost, new LayoutParams(Math.round(r.width()), Math.round(r.height())));
        grabX = armX - r.left;
        grabY = armY - r.top;
        gx.set(r.left);
        gy.set(r.top);
        if (Ui.motion()) ghost.animate().scaleX(1.12f).scaleY(1.12f).alpha(.94f).setDuration(Ui.time(160));
        v.setVisibility(INVISIBLE);
        Ui.tick(this, true);
        host.lifted(drag);
        if (!drag.fresh) {
            bin.setText(Ui.t("Retirer de l'accueil", "Remove from home"));
            LayoutParams l = new LayoutParams(-2, Ui.px(48), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            l.topMargin = top + Ui.px(6);
            bin.setPadding(Ui.px(28), 0, Ui.px(28), 0);
            bin(false);
            if (bin.getParent() == null) addView(bin, l);
            bin.setVisibility(VISIBLE);
            bin.setTranslationY(-Ui.dp(90));
            bin.animate().translationY(0).setDuration(Ui.time(280)).setInterpolator(Ui.TIDE).withEndAction(null);
            bin.bringToFront();
            ghost.bringToFront();
        }
        move();
    }

    static Bitmap picture(View v) {
        if (v instanceof TileView) return ((TileView) v).picture();
        Bitmap b = Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
        v.draw(new android.graphics.Canvas(b));
        return b;
    }

    private void bin(boolean over) {
        overBin = over;
        bin.setBackground(Ui.round(over ? 0xFFE5484D : 0xB31D2022, 24));
        bin.animate().scaleX(over ? 1.1f : 1).scaleY(over ? 1.1f : 1).setDuration(Ui.time(140));
    }

    private void move() {
        gx.to(x - grabX);
        gy.to(y - grabY);
        boolean over = !drag.fresh && y < top + Ui.dp(64);
        if (over != overBin) {
            bin(over);
            Ui.tick(this, false);
        }
        int edge = over ? 0 : x < Ui.dp(22) ? -1 : x > getWidth() - Ui.dp(22) ? 1 : 0;
        if (edge != side) {
            side = edge;
            removeCallbacks(turn);
            if (edge != 0) postDelayed(turn, 420);
        }
        aim(over);
    }

    /** Case visée, et réaction de ce qui s'y trouve. */
    private void aim(boolean over) {
        Item it = drag.item;
        // Le milieu de l'élément compte, pas le bout du doigt : on voit ce qu'on pose.
        float w = ghost.getLayoutParams().width, h = ghost.getLayoutParams().height;
        float mx = x - grabX + w / 2, my = y - grabY + h / 2;
        if (it.single()) {
            mx = x;
            my = y;
        }
        int[] c = over ? null : home.cell(mx, my, it);
        TileView hug = null;
        drag.into = null;
        drag.nowhere = c == null;
        if (c != null) {
            drag.page = c[0];
            drag.x = c[1];
            drag.y = c[2];
            PageView p = home.pageOf(c[0]);
            if (it.type <= Item.FOLDER && it.single()) for (int i = 0; i < p.getChildCount(); i++) {
                View v = p.getChildAt(i);
                if (!(v instanceof TileView) || ((TileView) v).item == it || !((TileView) v).item.hits(c[0], c[1], c[2], 1, 1)) continue;
                TileView t = (TileView) v;
                RectF r = Ui.inside(t, t.iconBox(), this);
                float in = r.width() * (t.item.single() ? .1f : .04f);
                r.inset(in, in);
                if (r.contains(x, y)) {
                    hug = t;
                    drag.into = t.item;
                }
            }
            if (lit != null && lit != p) lit.aim(-1, 0, 0, 0);
            lit = p;
            if (hug != null) p.aim(-1, 0, 0, 0);
            else p.aim(c[1], c[2], it.w, it.h);
        } else dark();
        if (hug != hugged) {
            if (hugged != null) hugged.hug(false);
            hugged = hug;
            if (hug != null) {
                hug.hug(true);
                Ui.tick(this, false);
            }
        }
    }

    private void dark() {
        if (lit != null) lit.aim(-1, 0, 0, 0);
        lit = null;
    }

    private void turn() {
        if (drag == null || side == 0) return;
        int p = home.page() + side;
        if (p < 0 || p >= home.pages.size()) return;
        home.go(p, true);
        Ui.tick(this, false);
        postDelayed(turn, 750);
        postDelayed(() -> { if (drag != null) aim(overBin); }, Ui.time(350));
    }

    private Drag end() {
        Drag d = drag;
        drag = null;
        side = 0;
        removeCallbacks(turn);
        dark();
        if (hugged != null) hugged.hug(false);
        hugged = null;
        bin.animate().translationY(-Ui.dp(90)).setDuration(Ui.time(200)).withEndAction(() -> bin.setVisibility(GONE));
        return d;
    }

    private void drop() {
        boolean gone = overBin;
        Drag d = end();
        if (gone) {
            ImageView g = ghost;
            ghost = null;
            Bitmap b = ((android.graphics.drawable.BitmapDrawable) g.getDrawable()).getBitmap();
            Dust.blow(this, b, new RectF(g.getTranslationX(), g.getTranslationY(), g.getTranslationX() + g.getWidth(), g.getTranslationY() + g.getHeight()));
            removeView(g);
            host.removed(d);
        } else host.dropped(d);
    }

    void cancel() {
        if (drag == null) return;
        Drag d = end();
        d.nowhere = true;
        host.dropped(d);
    }

    /** Le fantôme rejoint la vue qui l'attend ; null : il s'évanouit. */
    void land(View to) {
        ImageView g = ghost;
        if (g == null) return;
        ghost = null;
        gx.stop();
        gy.stop();
        if (to == null) {
            g.animate().alpha(0).scaleX(.4f).scaleY(.4f).setDuration(Ui.time(180)).withEndAction(() -> removeView(g));
            return;
        }
        to.setVisibility(INVISIBLE);
        // Après la mise en place, quand la vue connaît sa case.
        post(() -> {
            to.animate().cancel();
            to.setTranslationX(0);
            to.setTranslationY(0);
            RectF r = Ui.inside(to, this);
            g.animate().translationX(r.centerX() - g.getWidth() / 2f).translationY(r.centerY() - g.getHeight() / 2f).scaleX(1).scaleY(1).alpha(1)
                    .setDuration(Ui.time(240)).setInterpolator(Ui.TIDE).withEndAction(() -> {
                        to.setVisibility(VISIBLE);
                        removeView(g);
                        host.landed(r.centerX(), r.centerY());
                    });
        });
    }
}

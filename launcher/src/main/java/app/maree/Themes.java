package app.maree;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;

/** Les applis rangées toutes seules par thème. Une carte se déplie sur place quand on la touche. */
@SuppressLint("ViewConstructor")
final class Themes extends ScrollView {
    private static final int MORE = 9;
    /** Mots cherchés dans le nom et l'identifiant de l'appli, quand elle ne dit pas elle-même ce qu'elle est. */
    private static final String[] WORDS = {null,
            "whatsapp messag mms sms discord telegram signal instagram facebook snapchat tiktok twitter reddit contact dialer telephone phone mail gmail messenger threads bereal skype",
            "music musique spotify deezer youtube video netflix podcast radio soundcloud twitch disney primevideo vlc player tv",
            "game jeu clash roblox minecraft candy chess",
            "camera photo gallery galerie image lightroom snapseed canva capcut pinterest",
            "maps plans waze uber transit train sncf citymapper velo bike navigo flight airbnb booking blablacar voyage",
            "bank banque pay wallet amazon vinted leboncoin aliexpress temu shein ebay boursorama revolut lydia course shop",
            "docs sheets slides drive office word excel notion calendar agenda note carnet livre book news teams zoom slack classroom recette sante",
            "settings reglages parametres clock horloge calculat file fichier browser navigateur chrome firefox meteo weather recorder store vending search socle maree"};

    private static final class Card {
        int theme;
        final List<String> keys = new ArrayList<>();
        final RectF now = new RectF(), from = new RectF(), to = new RectF();
    }

    private final Drawer.Host host;
    private final Shelf shelf;
    private final List<Card> cards = new ArrayList<>();
    private int open = -1;
    private float t = 1, move = 1;
    private ValueAnimator run;
    int ink, bottom;

    static String name(int theme) {
        return new String[]{Ui.t("Pour toi", "For you"), Ui.t("Discuter", "Social"), Ui.t("Musique et vidéo", "Music & video"), Ui.t("Jeux", "Games"), "Photos",
                Ui.t("Se déplacer", "Travel"), Ui.t("Achats et argent", "Shopping & money"), Ui.t("Travail et lecture", "Work & reading"), Ui.t("Outils", "Tools"), Ui.t("Autres", "Other")}[theme];
    }

    static int of(App a) {
        ApplicationInfo i = a.info == null ? null : a.info.getApplicationInfo();
        if (i != null) switch (i.category) {
            case ApplicationInfo.CATEGORY_GAME: return 3;
            case ApplicationInfo.CATEGORY_AUDIO:
            case ApplicationInfo.CATEGORY_VIDEO: return 2;
            case ApplicationInfo.CATEGORY_IMAGE: return 4;
            case ApplicationInfo.CATEGORY_SOCIAL: return 1;
            case ApplicationInfo.CATEGORY_MAPS: return 5;
            case ApplicationInfo.CATEGORY_NEWS:
            case ApplicationInfo.CATEGORY_PRODUCTIVITY: return 7;
            default:
        }
        // Début de mot seulement : « tv » ne doit pas attraper « activité ».
        String s = " " + (a.sort + " " + a.pkg().toLowerCase(java.util.Locale.ROOT)).replaceAll("[^a-z0-9]+", " ");
        for (int n = 1; n < WORDS.length; n++) for (String w : WORDS[n].split(" ")) if (s.contains(" " + w)) return n;
        return i != null && (i.flags & ApplicationInfo.FLAG_SYSTEM) != 0 ? 8 : MORE;
    }

    Themes(Context c, Drawer.Host h) {
        super(c);
        host = h;
        setVerticalScrollBarEnabled(false);
        setClipToPadding(false);
        shelf = new Shelf(c);
        addView(shelf, new LayoutParams(-1, -2));
    }

    void fill() {
        List<Card> was = new ArrayList<>(cards);
        int theme = open < 0 || open >= was.size() ? -1 : was.get(open).theme;
        cards.clear();
        Card[] all = new Card[MORE + 1];
        for (int i = 0; i <= MORE; i++) {
            all[i] = new Card();
            all[i].theme = i;
        }
        for (App a : Apps.often(4)) all[0].keys.add(a.key);
        // Dans chaque thème, les plus ouvertes d'abord : ce sont elles qu'on voit sans déplier.
        for (App a : Apps.often(Apps.all.size())) all[of(a)].keys.add(a.key);
        open = -1;
        for (Card k : all) if (!k.keys.isEmpty() && (k.theme > 0 || Prefs.on("suggest"))) {
            if (k.theme == theme) open = cards.size();
            cards.add(k);
        }
        shelf.fill();
    }

    void refresh() {
        for (int i = 0; i < shelf.getChildCount(); i++) shelf.getChildAt(i).invalidate();
        shelf.invalidate();
    }

    void home() {
        open = -1;
        move = 1;
        scrollTo(0, 0);
        shelf.requestLayout();
    }

    /** Avancée de l'ouverture : les cartes montent l'une après l'autre. */
    void at(float v) {
        if (t == v) return;
        t = v;
        shelf.place();
    }

    int cards() { return cards.size(); }

    void toggle(int n) {
        int card = open == n ? -1 : n;
        for (Card k : cards) k.from.set(k.now);
        open = card;
        if (run != null) run.cancel();
        move = 0;
        shelf.requestLayout();
        if (!Ui.motion()) {
            move = 1;
            return;
        }
        run = ValueAnimator.ofFloat(0, 1);
        run.setDuration(Ui.time(480));
        run.setInterpolator(Ui.TIDE);
        run.addUpdateListener(a -> {
            move = (float) a.getAnimatedValue();
            shelf.place();
        });
        run.start();
        if (card >= 0) post(() -> {
            RectF r = cards.get(card).to;
            int see = getHeight() - bottom - Ui.px(20);
            if (r.bottom - getScrollY() > see || r.top < getScrollY()) smoothScrollTo(0, Math.round(Math.max(0, Math.min(r.top - Ui.dp(30), r.bottom - see))));
        });
    }

    private final class Shelf extends ViewGroup {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF r = new RectF();
        private final GestureDetector taps;

        Shelf(Context c) {
            super(c);
            setWillNotDraw(false);
            setClipChildren(false);
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }

                @Override public boolean onSingleTapUp(MotionEvent e) {
                    for (int i = 0; i < cards.size(); i++) {
                        r.set(cards.get(i).now);
                        r.top -= Ui.dp(26);
                        if (!r.contains(e.getX(), e.getY())) continue;
                        Ui.tick(Shelf.this, false);
                        toggle(i);
                        return true;
                    }
                    return false;
                }
            });
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) { return taps.onTouchEvent(e); }

        void fill() {
            int n = 0;
            for (Card k : cards) for (String key : k.keys) {
                TileView v = (TileView) getChildAt(n++);
                if (v == null) {
                    v = new TileView(getContext(), Item.app(key));
                    addView(v);
                } else if (!v.item.key.equals(key)) v.item = Item.app(key);
                v.ink = ink;
                host.bind(v);
            }
            while (getChildCount() > n) removeViewAt(getChildCount() - 1);
            requestLayout();
            invalidate();
        }

        private int columns() { return Prefs.i("drawerCols"); }

        /** Calcule la place de chaque carte et rend la hauteur totale. */
        private float plan(float w) {
            float gap = Ui.dp(14), side = Ui.dp(16), cw = (w - side * 2 - gap) / 2, head = Ui.dp(30), ch = cw * .98f, y = Ui.dp(4);
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < cards.size(); i++) if (i != open) order.add(i);
            // La carte dépliée prend toute la largeur, au début de sa rangée.
            if (open >= 0) order.add(open / 2 * 2, open);
            int col = 0;
            for (int i : order) {
                RectF o = cards.get(i).to;
                if (i == open) {
                    int rows = (cards.get(i).keys.size() + columns() - 1) / columns();
                    o.set(side, y + head, w - side, y + head + rows * (Icons.size() + Ui.dp(40)) + Ui.dp(12));
                    y = o.bottom + gap / 2;
                    continue;
                }
                float x = side + col * (cw + gap);
                o.set(x, y + head, x + cw, y + head + ch);
                if (col == 1) y = o.bottom + gap / 2;
                col = 1 - col;
            }
            if (col == 1) y += head + ch + gap / 2;
            return y;
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            setMeasuredDimension(w, Math.round(plan(w)) + bottom);
            int n = 0;
            for (int i = 0; i < cards.size(); i++) {
                Card k = cards.get(i);
                for (int j = 0; j < k.keys.size() && n < getChildCount(); j++) {
                    TileView v = (TileView) getChildAt(n++);
                    boolean seen = i == open || j < (k.keys.size() > 4 ? 3 : 4);
                    v.setVisibility(seen ? VISIBLE : GONE);
                    if (!seen) continue;
                    v.label = i == open;
                    float cw = i == open ? (k.to.width() - Ui.dp(12)) / columns() : k.to.width() * .44f, ch = i == open ? Icons.size() + Ui.dp(40) : k.to.height() * .44f;
                    v.measure(MeasureSpec.makeMeasureSpec(Math.round(cw), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.round(ch), MeasureSpec.EXACTLY));
                }
            }
        }

        @Override protected void onLayout(boolean changed, int l, int t, int ri, int b) {
            int n = 0;
            for (int i = 0; i < cards.size(); i++) {
                Card k = cards.get(i);
                for (int j = 0; j < k.keys.size() && n < getChildCount(); j++) {
                    View v = getChildAt(n++);
                    if (v.getVisibility() == GONE) continue;
                    int c = i == open ? columns() : 2, w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
                    float px = i == open ? Ui.dp(6) : k.to.width() * .06f, py = px;
                    int x = Math.round(k.to.left + px + j % c * w), y = Math.round(k.to.top + py + j / c * h);
                    v.layout(x, y, x + w, y + h);
                    ((TileView) v).refresh();
                }
            }
            place();
        }

        void place() {
            int n = 0;
            for (int i = 0; i < cards.size(); i++) {
                Card k = cards.get(i);
                if (k.from.isEmpty()) k.from.set(k.to);
                k.now.set(Ui.mix(k.from.left, k.to.left, move), Ui.mix(k.from.top, k.to.top, move), Ui.mix(k.from.right, k.to.right, move), Ui.mix(k.from.bottom, k.to.bottom, move));
                float rise = rise(i), e = Ui.clamp(t * 1.6f - i * .05f);
                for (int j = 0; j < k.keys.size() && n < getChildCount(); j++) {
                    TileView v = (TileView) getChildAt(n++);
                    if (v.getVisibility() == GONE) continue;
                    v.setTranslationX(k.now.left - k.to.left);
                    v.setTranslationY(k.now.top - k.to.top + rise);
                    // Dans une carte qui se déplie, les nouvelles icônes éclosent à la suite.
                    float s = i == open && move < 1 ? Ui.span(move, Math.min(.5f, j * .035f), Math.min(.5f, j * .035f) + .5f) : 1;
                    v.base(s * Ui.mix(.5f, 1, e));
                }
            }
            invalidate();
        }

        private float rise(int i) { return (1 - t) * Ui.dp(60 + 46 * (i / 2) + 22 * (i % 2)); }

        @Override protected void onDraw(Canvas c) {
            for (int i = 0; i < cards.size(); i++) {
                Card k = cards.get(i);
                r.set(k.now);
                r.offset(0, rise(i));
                Glass.draw(c, r, Ui.dp(26), ink, .1f, 1);
                p.setColor(ink);
                p.setTextSize(Ui.dp(14));
                c.drawText(name(k.theme), r.left + Ui.dp(8), r.top - Ui.dp(8), p);
                p.setTextSize(Ui.dp(12));
                p.setColor(Ui.alpha(ink, .55f));
                String s = i == open ? Ui.t("Replier", "Close") : String.valueOf(k.keys.size());
                c.drawText(s, r.right - Ui.dp(8) - p.measureText(s), r.top - Ui.dp(8), p);
                if (i == open || k.keys.size() <= 4) continue;
                // Le reste du thème, en tout petit dans le dernier coin.
                float w = r.width(), cell = w * .44f, x = r.left + w * .06f + cell, y = r.top + w * .06f + r.height() * .44f, m = Math.min(cell * .86f, Icons.size()) * .44f, g = m * .24f;
                float x0 = x + (cell - m * 2 - g) / 2, y0 = y + (r.height() * .44f - m * 2 - g) / 2;
                p.setColor(0xFFFFFFFF);
                for (int j = 0; j < 4 && j + 3 < k.keys.size(); j++) {
                    App a = Apps.by.get(k.keys.get(j + 3));
                    if (a == null || a.icon == null) continue;
                    float mx = x0 + j % 2 * (m + g), my = y0 + j / 2 * (m + g);
                    c.drawBitmap(a.icon, null, new RectF(mx, my, mx + m, my + m), p);
                }
            }
        }
    }
}

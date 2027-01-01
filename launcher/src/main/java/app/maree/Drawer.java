package app.maree;

import android.annotation.SuppressLint;
import android.app.SearchManager;
import android.content.Context;
import android.content.Intent;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Le tiroir : toutes les applis, la recherche et l'alphabet. Il suit le doigt à la montée comme à la descente. */
@SuppressLint("ViewConstructor")
final class Drawer extends FrameLayout {
    interface Host { void bind(TileView v); void depth(float t); void failed(); void noted(); }

    private final Host host;
    private final LinearLayout box;
    private final EditText search;
    private final PageView often;
    private final TextView web;
    private final GridView grid;
    private final Letters letters;
    private final Galaxy galaxy;
    private final Themes themes;
    private final Tabs tabs;
    static final int GALAXY = 0, THEMES = 1, GRID = 2;
    private int view = -1;
    private char lit;
    /** Arrivée d'une vue quand on en change, tiroir déjà ouvert. */
    private final Spring turn = new Spring(120, false, .002f, v -> at(this.p.value));
    private List<App> list = new ArrayList<>();
    private final Spring p = new Spring(260, false, .001f, this::at);
    private final int slop;
    private float downX, downY, grip;
    private boolean dragging, blocked;
    private VelocityTracker speed;
    private int ink;

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return list.size(); }
        @Override public Object getItem(int i) { return list.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View old, ViewGroup parent) {
            TileView v = (TileView) old;
            if (v == null) v = new TileView(getContext(), Item.app(""));
            int h = Icons.size() + Ui.px(42);
            if (v.getLayoutParams() == null || v.getLayoutParams().height != h) v.setLayoutParams(new AbsListView.LayoutParams(-1, h));
            v.item = Item.app(list.get(i).key);
            v.ink = ink;
            host.bind(v);
            v.refresh();
            // En recherche, la première est celle que la touche Entrée ouvre.
            v.setBackground(i == 0 && search.length() > 0 ? Ui.round(Ui.alpha(Ui.accent(getContext()), .28f), 22) : null);
            v.setAlpha(lit == 0 || lit == list.get(i).letter() ? 1 : .25f);
            return v;
        }
    };

    static String[] views() { return new String[]{Ui.t("Galaxie", "Galaxy"), Ui.t("Thèmes", "Themes"), Ui.t("Grille", "Grid")}; }

    Drawer(Context c, Host h) {
        super(c);
        host = h;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setVisibility(GONE);
        box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        grid = new GridView(c);
        search = new EditText(c);
        search.setSingleLine();
        search.setTextSize(16);
        search.setHint(Ui.t("Rechercher une appli", "Search apps"));
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setPadding(Ui.px(20), 0, Ui.px(20), 0);
        search.setOnEditorActionListener((v, a, e) -> {
            if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (search.length() == 0) return true;
            if (list.isEmpty()) web();
            else if (grid.getChildCount() > 0) grid.getChildAt(0).performClick();
            return true;
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void afterTextChanged(Editable s) { fill(); }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, Ui.px(48));
        sp.setMargins(Ui.px(18), Ui.px(12), Ui.px(18), Ui.px(8));
        box.addView(search, sp);
        often = new PageView(c, 0, 4, 1);
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, 0);
        op.setMargins(Ui.px(14), 0, Ui.px(14), Ui.px(6));
        box.addView(often, op);
        web = new TextView(c);
        web.setGravity(Gravity.CENTER);
        web.setTextSize(15);
        web.setPadding(Ui.px(20), Ui.px(16), Ui.px(20), Ui.px(16));
        web.setOnClickListener(v -> web());
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, -2);
        wp.setMargins(Ui.px(18), Ui.px(20), Ui.px(18), 0);
        box.addView(web, wp);
        FrameLayout body = new FrameLayout(c);
        grid.setClipToPadding(false);
        grid.setVerticalScrollBarEnabled(false);
        grid.setSelector(android.R.color.transparent);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setAdapter(adapter);
        body.addView(grid, new LayoutParams(-1, -1));
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { }
            @Override public void onScroll(AbsListView v, int a, int b, int n) { curve(); }
        });
        galaxy = new Galaxy(c, h);
        body.addView(galaxy, new LayoutParams(-1, -1));
        themes = new Themes(c, h);
        body.addView(themes, new LayoutParams(-1, -1));
        letters = new Letters(c, this::jump);
        body.addView(letters, new LayoutParams(Ui.px(150), -1, Gravity.END));
        box.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        addView(box, new LayoutParams(-1, -1));
        tabs = new Tabs(c, views(), n -> {
            Prefs.set("drawerView", n);
            host.noted();
            fill();
            // La nouvelle vue se déploie comme à l'ouverture du tiroir.
            turn.set(0);
            turn.to(1);
        });
        addView(tabs, new LayoutParams(Ui.px(300), Ui.px(48), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        turn.set(1);
    }

    /** Vue affichée : une recherche se lit toujours en grille. */
    private int mode() { return search.length() > 0 ? GRID : Prefs.i("drawerView"); }

    private View shownView() { return view == GALAXY ? galaxy : view == THEMES ? themes : grid; }

    /** Applique les réglages. */
    void dress(int top, int bottom) {
        Context c = getContext();
        ink = Prefs.i("drawerAlpha") < 45 ? 0xFFFFFFFF : Ui.text(c);
        setBackground(Ui.round(Ui.alpha(Prefs.i("drawerAlpha") < 45 ? 0xFF070B0E : Ui.back(c), Prefs.i("drawerAlpha") / 100f * (Ui.blurs(c) ? .72f : 1)), 0));
        box.setPadding(0, top, 0, 0);
        search.setTextColor(ink);
        search.setHintTextColor(Ui.alpha(ink, .5f));
        search.setBackground(Ui.round(Ui.alpha(ink, .08f), 24));
        often.setBackground(Ui.round(Ui.alpha(ink, .06f), 24));
        web.setTextColor(Ui.on(Ui.accent(c)));
        web.setBackground(Ui.touch(c, Ui.accent(c), 24));
        grid.setNumColumns(Prefs.i("drawerCols"));
        grid.setPadding(Ui.px(10), Ui.px(4), Ui.px(side() ? 26 : 10), bottom + Ui.px(78));
        letters.ink = ink;
        letters.accent = Ui.accent(c);
        letters.setPadding(0, 0, 0, bottom);
        ((LayoutParams) letters.getLayoutParams()).bottomMargin = bottom + Ui.px(66);
        galaxy.ink = themes.ink = tabs.ink = ink;
        galaxy.bottom = themes.bottom = bottom + Ui.px(74);
        tabs.accent = Ui.accent(c);
        ((LayoutParams) tabs.getLayoutParams()).bottomMargin = bottom + Ui.px(14);
        tabs.set(Prefs.i("drawerView"), false);
        fill();
    }

    private static boolean side() { return Prefs.on("letters") && Prefs.i("drawerSort") == 0; }

    void fill() {
        String q = search.getText().toString().trim();
        view = mode();
        grid.setVisibility(view == GRID ? VISIBLE : INVISIBLE);
        galaxy.setVisibility(view == GALAXY ? VISIBLE : INVISIBLE);
        themes.setVisibility(view == THEMES ? VISIBLE : INVISIBLE);
        letters.setVisibility(view == GRID && side() && q.isEmpty() ? VISIBLE : GONE);
        tabs.animate().cancel();
        tabs.animate().translationY(q.isEmpty() ? 0 : Ui.dp(140)).setDuration(Ui.time(260)).setInterpolator(Ui.TIDE);
        lit = 0;
        if (view == GALAXY) galaxy.fill(Apps.often(Apps.all.size()));
        if (view == THEMES) themes.fill();
        list = Apps.find(q);
        adapter.notifyDataSetChanged();
        if (!q.isEmpty()) pop();
        StringBuilder s = new StringBuilder();
        if (q.isEmpty()) for (App a : list) if (s.indexOf(String.valueOf(a.letter())) < 0) s.append(a.letter());
        letters.all = s.toString();
        letters.invalidate();
        web.setVisibility(!q.isEmpty() && list.isEmpty() ? VISIBLE : GONE);
        web.setText(Ui.t("Chercher « " + q + " » sur le web", "Search “" + q + "” on the web"));
        boolean show = view == GRID && q.isEmpty() && Prefs.on("suggest") && !Apps.all.isEmpty();
        often.setVisibility(show ? VISIBLE : GONE);
        if (!show) return;
        int cols = Prefs.i("drawerCols");
        often.cols = cols;
        often.getLayoutParams().height = Icons.size() + Ui.px(42);
        often.removeAllViews();
        List<App> l = Apps.often(cols);
        for (int i = 0; i < l.size(); i++) {
            TileView v = new TileView(getContext(), Item.app(l.get(i).key));
            v.item.x = i;
            v.setTag(v.item);
            v.ink = ink;
            host.bind(v);
            v.refresh();
            often.addView(v);
        }
    }

    /** Les résultats rebondissent à chaque lettre tapée. */
    private void pop() {
        if (!Ui.motion()) return;
        grid.post(() -> {
            for (int i = 0; i < Math.min(12, grid.getChildCount()); i++) {
                View v = grid.getChildAt(i);
                v.animate().cancel();
                v.setTranslationY(Ui.dp(26));
                v.animate().translationY(0).setStartDelay(Ui.time(i * 18)).setDuration(Ui.time(320)).setInterpolator(new android.view.animation.OvershootInterpolator(1.8f));
            }
        });
    }

    /** Les rangées se courbent et rapetissent en passant sous les bords. */
    private void curve() {
        int h = grid.getHeight() - grid.getPaddingBottom() + Ui.px(50);
        for (int i = 0; i < grid.getChildCount(); i++) {
            TileView v = (TileView) grid.getChildAt(i);
            float m = v.getTop() + v.getHeight() / 2f, half = v.getHeight() / 2f;
            float over = grid.canScrollVertically(-1) ? 1 - Ui.span(m, -half * .6f, half * 1.1f) : 0, under = grid.canScrollVertically(1) ? Ui.span(m, h - half * 1.6f, h + half * .6f) : 0;
            float k = Math.max(over, under);
            v.setCameraDistance(Ui.dp(5000));
            v.setRotationX((over > under ? 1 : -1) * 48 * k);
            v.base(1 - .3f * k);
        }
    }

    /** Une icône vient d'être prête. */
    void refresh() {
        for (int i = 0; i < galaxy.getChildCount(); i++) galaxy.getChildAt(i).invalidate();
        themes.refresh();
        for (int i = 0; i < grid.getChildCount(); i++) grid.getChildAt(i).invalidate();
        for (int i = 0; i < often.getChildCount(); i++) often.getChildAt(i).invalidate();
    }

    private void jump(char c) {
        lit = c;
        // Les applis de cette lettre restent allumées, les autres s'effacent tant que le doigt est posé.
        for (int i = 0; i < grid.getChildCount(); i++) {
            TileView v = (TileView) grid.getChildAt(i);
            boolean on = c == 0 || v.app() != null && v.app().letter() == c;
            v.animate().alpha(on ? 1 : .25f).setStartDelay(0).setDuration(120);
        }
        if (c == 0) return;
        for (int i = 0; i < list.size(); i++) if (list.get(i).letter() == c) {
            grid.setSelection(i);
            grid.post(adapter::notifyDataSetChanged);
            return;
        }
    }

    private void web() {
        try {
            getContext().startActivity(new Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, search.getText().toString().trim()));
        } catch (RuntimeException e) {
            host.failed();
        }
    }

    boolean shown() { return p.target > 0 || p.value > 0; }

    boolean open() { return p.target == 1; }

    private void ready() {
        if (getVisibility() == VISIBLE) return;
        if (search.length() > 0) search.setText("");
        else fill();
        grid.setSelection(0);
        galaxy.home();
        themes.home();
        turn.set(1);
        setVisibility(VISIBLE);
    }

    /** Suit le doigt depuis l'accueil. */
    void pull(float dy) {
        ready();
        p.set(Ui.clamp(-dy / (getRootView().getHeight() * .55f)));
    }

    void pulled(float v) { settle(v); }

    private void settle(float v) {
        float s = -v / getRootView().getHeight();
        boolean up = Math.abs(s) > .3f ? s > 0 : p.value > .4f;
        if (up) show(s, Prefs.on("keyboard"));
        else hide(s);
    }

    void show(boolean typing) {
        ready();
        show(p.speed, typing || Prefs.on("keyboard"));
    }

    private void show(float v, boolean typing) {
        p.to(1, v, () -> {
            if (!typing || p.target != 1) return;
            search.requestFocus();
            getContext().getSystemService(InputMethodManager.class).showSoftInput(search, 0);
        });
    }

    void hide() { hide(p.speed); }

    private void hide(float v) {
        // La vue compte, pas la position : ramené tout en bas par le doigt, le tiroir est invisible mais encore posé sur l'accueil.
        if (getVisibility() != VISIBLE) return;
        quiet();
        p.to(0, v, this::gone);
    }

    void drop() {
        if (getVisibility() != VISIBLE) return;
        quiet();
        p.set(0);
        gone();
    }

    private void gone() {
        if (p.target != 0) return;
        galaxy.rest();
        setVisibility(GONE);
    }

    private void quiet() {
        search.clearFocus();
        getContext().getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
    }

    private void at(float t) {
        host.depth(t);
        setAlpha(Ui.span(t, .02f, .45f));
        int h = getHeight() > 0 ? getHeight() : getRootView().getHeight();
        // La galaxie se déroule sur place ; les autres vues montent du bas.
        box.setTranslationY((1 - t) * h * (view == GALAXY ? .1f : .38f));
        float in = t * turn.value;
        if (view == GALAXY) galaxy.at(in);
        if (view == THEMES) themes.at(in);
        shownView().setAlpha(Ui.span(turn.value, 0, .35f));
        tabs.setAlpha(t);
        tabs.setScaleX(Ui.mix(.7f, 1, t));
        tabs.setScaleY(Ui.mix(.7f, 1, t));
        // Chaque rangée arrive un peu après la précédente.
        int cols = Math.max(1, Prefs.i("drawerCols"));
        for (int i = 0; i < grid.getChildCount(); i++) grid.getChildAt(i).setTranslationY((1 - in) * (i / cols + 1) * Ui.dp(26));
        search.setScaleX(Ui.mix(.86f, 1, t));
    }

    @Override public boolean hasOverlappingRendering() { return false; }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            dragging = false;
            blocked = false;
            if (speed != null) speed.recycle();
            speed = VelocityTracker.obtain();
        }
        if (speed == null) return false;
        speed.addMovement(e);
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE && !blocked) {
            float dx = e.getX() - downX, dy = e.getY() - downY;
            if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) || dy < -slop) blocked = true;
            else if (dy > slop) {
                boolean top = !shownView().canScrollVertically(-1) || downY < ((View) grid.getParent()).getTop();
                if (!top) blocked = true;
                else {
                    dragging = true;
                    grip = e.getY();
                    quiet();
                    return true;
                }
            }
        }
        return false;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (speed == null) return true;
        speed.addMovement(e);
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_MOVE) {
            if (!dragging && e.getY() - downY > slop) {
                dragging = true;
                grip = e.getY();
            }
            if (dragging) p.set(Ui.clamp(1 - (e.getY() - grip) / (getHeight() * .55f)));
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            speed.computeCurrentVelocity(1000);
            if (dragging) settle(speed.getYVelocity());
            dragging = false;
        }
        return true;
    }
}

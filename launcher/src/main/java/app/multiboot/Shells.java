package app.multiboot;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

/** Les bureaux : GNOME, mosaïque, et la famille à menu (Xfce, Plasma, Cinnamon). */
final class Shells {
    static final int BAR = 40;

    static View build(Home h) {
        switch (h.distro.layout) {
            case GNOME_SIDE: case GNOME_DASH: return gnome(h);
            case TILING: return tiling(h);
            default: return classic(h);
        }
    }

    // GNOME : barre noire, dock, et la vue des applis

    private static View gnome(Home h) {
        boolean side = h.distro.layout == Distro.Layout.GNOME_SIDE;
        LinearLayout all = Ui.column(h);
        FrameLayout bar = new FrameLayout(h);
        bar.setBackgroundColor(h.distro.panel);
        TextView activities = Ui.text(h, h.getString(R.string.activities), 14, Color.WHITE, h.distro.font);
        activities.setGravity(Gravity.CENTER);
        activities.setPadding(Ui.dp(h, 14), 0, Ui.dp(h, 14), 0);
        activities.setBackground(Ui.touch(null, Ui.dp(h, 14)));
        activities.setOnClickListener(v -> h.toggleApps());
        bar.addView(activities, Ui.at(Ui.WRAP, Ui.MATCH, Gravity.START));
        bar.addView(h.time("EEEdMMMHHmm", 14), Ui.at(Ui.WRAP, Ui.MATCH, Gravity.CENTER));
        bar.addView(h.battery(), Ui.at(Ui.WRAP, Ui.MATCH, Gravity.END));
        all.addView(bar, Ui.MATCH, Ui.dp(h, BAR));

        LinearLayout body = side ? Ui.row(h) : Ui.column(h);
        View grid = Ui.button(h, side ? new Glyph(h.distro, Color.WHITE, Ui.dp(h, 30)) : new Glyph(Glyph.GRID, Color.WHITE, Ui.dp(h, 30)), h.getString(R.string.all_apps), v -> h.toggleApps());
        int cell = Ui.dp(h, side ? 60 : 52);
        LinearLayout icons = side ? Ui.column(h) : Ui.row(h);
        Ui.live(icons, () -> {
            icons.removeAllViews();
            for (Apps.App a : Apps.favorites()) icons.addView(Ui.icon(h, a, side ? 7 : 5), cell, cell);
            icons.addView(terminal(h, 30), cell, cell);
            if (side) icons.addView(linux(h, 30), cell, cell);
        });
        LinearLayout dock = side ? Ui.column(h) : Ui.row(h);
        FrameLayout stage = h.stage();
        if (side) {
            dock.setGravity(Gravity.CENTER_HORIZONTAL);
            dock.setBackgroundColor(0xB3140A12);
            ScrollView s = new ScrollView(h);
            s.setVerticalScrollBarEnabled(false);
            s.addView(icons);
            dock.addView(s, Ui.lp(Ui.WRAP, 0, 1));
            dock.addView(grid, cell, cell);
            body.addView(dock, Ui.dp(h, 64), Ui.MATCH);
            body.addView(stage, Ui.lp(0, Ui.MATCH, 1));
        } else {
            dock.setBackground(Ui.box(0xE6303036, Ui.dp(h, 22)));
            dock.setPadding(Ui.dp(h, 6), Ui.dp(h, 5), Ui.dp(h, 6), Ui.dp(h, 5));
            dock.addView(strip(h, icons), Ui.lp(Ui.WRAP, Ui.WRAP, 1));
            // Hors de la partie qui défile, pour rester visible
            dock.addView(linux(h, 30), cell, cell);
            dock.addView(grid, cell, cell);
            body.setGravity(Gravity.CENTER_HORIZONTAL);
            body.addView(stage, Ui.lp(Ui.MATCH, 0, 1));
            LinearLayout.LayoutParams p = Ui.lp(Ui.WRAP, Ui.WRAP, 0);
            p.setMargins(Ui.dp(h, 10), 0, Ui.dp(h, 10), Ui.dp(h, 10));
            body.addView(dock, p);
        }
        all.addView(body, Ui.lp(Ui.MATCH, 0, 1));
        return all;
    }

    /** La vue des applis de GNOME, posée sur le bureau à côté du dock. */
    static View overview(Home h) {
        LinearLayout l = Ui.column(h);
        l.setBackgroundColor(h.distro.surface);
        l.setClickable(true);
        EditText search = search(h, Ui.dp(h, 24));
        LinearLayout.LayoutParams p = Ui.lp(Ui.MATCH, Ui.dp(h, 48), 0);
        p.setMargins(Ui.dp(h, 20), Ui.dp(h, 14), Ui.dp(h, 20), Ui.dp(h, 8));
        l.addView(search, p);
        GridView g = new GridView(h);
        g.setNumColumns(GridView.AUTO_FIT);
        g.setColumnWidth(Ui.dp(h, 78));
        g.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        g.setPadding(Ui.dp(h, 8), 0, Ui.dp(h, 8), Ui.dp(h, 16));
        g.setClipToPadding(false);
        AppList a = new AppList(h, AppList.GRID);
        a.bind(g, search);
        l.addView(empty(h, a));
        l.addView(g, Ui.lp(Ui.MATCH, 0, 1));
        return l;
    }

    // Arch : une barre, des fenêtres côte à côte, tout au clavier

    private static View tiling(Home h) {
        LinearLayout all = Ui.column(h);
        FrameLayout bar = new FrameLayout(h);
        bar.setBackgroundColor(h.distro.panel);
        LinearLayout left = Ui.row(h);
        left.addView(Ui.button(h, new Glyph(h.distro, h.distro.accent, Ui.dp(h, 18)), h.getString(R.string.menu), h::desktopMenu), Ui.dp(h, 46), Ui.MATCH);
        FrameLayout content = new FrameLayout(h);
        View[] spaces = {workspace(h), finder(h)};
        TextView[] tabs = new TextView[2];
        for (int i = 0; i < 2; i++) {
            int n = i;
            tabs[i] = Ui.text(h, String.valueOf(i + 1), 14, Color.WHITE, R.font.mono);
            tabs[i].setGravity(Gravity.CENTER);
            tabs[i].setContentDescription(h.getString(R.string.workspace, i + 1));
            tabs[i].setOnClickListener(v -> h.space(n));
            left.addView(tabs[i], Ui.dp(h, 42), Ui.MATCH);
            content.addView(spaces[i], Ui.MATCH, Ui.MATCH);
        }
        h.spaces = n -> {
            for (int i = 0; i < 2; i++) {
                spaces[i].setVisibility(i == n ? View.VISIBLE : View.GONE);
                tabs[i].setTextColor(i == n ? h.distro.accent : 0xFF9AA3B0);
                GradientDrawable under = Ui.box(i == n ? 0x331793D1 : 0, 0);
                tabs[i].setBackground(Ui.touch(under, 0));
                tabs[i].setSelected(i == n);
            }
        };
        h.spaces.accept(h.space);
        bar.addView(left, Ui.at(Ui.WRAP, Ui.MATCH, Gravity.START));
        bar.addView(h.time("HHmm", 14), Ui.at(Ui.WRAP, Ui.MATCH, Gravity.CENTER));
        bar.addView(h.battery(), Ui.at(Ui.WRAP, Ui.MATCH, Gravity.END));
        all.addView(bar, Ui.MATCH, Ui.dp(h, BAR));
        all.addView(content, Ui.lp(Ui.MATCH, 0, 1));
        return all;
    }

    private static View workspace(Home h) {
        LinearLayout l = Ui.column(h);
        l.setPadding(Ui.dp(h, 5), Ui.dp(h, 5), Ui.dp(h, 5), Ui.dp(h, 5));
        TermView term = new TermView(h, h.term());
        l.addView(tile(h, term, true), Ui.lp(Ui.MATCH, 0, 1));
        LinearLayout icons = Ui.row(h);
        int cell = Ui.dp(h, 62);
        Ui.live(icons, () -> {
            icons.removeAllViews();
            for (Apps.App a : Apps.favorites()) icons.addView(Ui.icon(h, a, 9), cell, cell);
            icons.addView(linux(h, 30), cell, cell);
        });
        FrameLayout holder = new FrameLayout(h);
        holder.setBackgroundColor(h.distro.termBg);
        holder.addView(strip(h, icons), Ui.at(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        View favorites = tile(h, holder, false);
        l.addView(favorites, Ui.MATCH, Ui.WRAP);
        return l;
    }

    /** Les applis à la façon de fzf : le texte tapé en bas, le premier résultat s'ouvre avec Entrée. */
    private static View finder(Home h) {
        LinearLayout in = Ui.column(h);
        in.setBackgroundColor(h.distro.termBg);
        ListView list = new ListView(h);
        list.setDivider(null);
        list.setPadding(Ui.dp(h, 6), Ui.dp(h, 6), Ui.dp(h, 6), 0);
        EditText search = Ui.field(h, h.getString(R.string.search), R.font.mono);
        search.setBackground(null);
        search.setPadding(Ui.dp(h, 14), 0, Ui.dp(h, 14), 0);
        AppList a = new AppList(h, AppList.TEXT);
        TextView count = Ui.text(h, "", 13, 0xFF9AA3B0, R.font.mono);
        count.setPadding(Ui.dp(h, 14), Ui.dp(h, 8), 0, 0);
        a.bind(list, search);
        a.after = () -> count.setText(a.shown.size() + "/" + Apps.all.size());
        in.addView(list, Ui.lp(Ui.MATCH, 0, 1));
        in.addView(count, Ui.MATCH, Ui.WRAP);
        in.addView(search, Ui.MATCH, Ui.dp(h, 52));
        LinearLayout l = Ui.column(h);
        l.setPadding(Ui.dp(h, 5), Ui.dp(h, 5), Ui.dp(h, 5), Ui.dp(h, 5));
        l.addView(tile(h, in, true), Ui.MATCH, Ui.MATCH);
        return l;
    }

    private static View tile(Home h, View inside, boolean active) {
        FrameLayout f = new FrameLayout(h);
        int line = Ui.dp(h, 2), r = Ui.dp(h, 8);
        GradientDrawable g = Ui.box(h.distro.termBg, r);
        g.setStroke(line, active ? h.distro.accent : 0xFF3A4252);
        f.setBackground(g);
        f.setClipToOutline(true);
        f.setPadding(line, line, line, line);
        f.addView(inside, Ui.MATCH, inside instanceof TermView || inside instanceof LinearLayout ? Ui.MATCH : Ui.WRAP);
        LinearLayout.LayoutParams p = Ui.lp(Ui.MATCH, Ui.MATCH, 0);
        p.setMargins(Ui.dp(h, 4), Ui.dp(h, 4), Ui.dp(h, 4), Ui.dp(h, 4));
        FrameLayout gap = new FrameLayout(h);
        gap.addView(f, new FrameLayout.LayoutParams(p));
        return gap;
    }

    // Xfce, Plasma, Cinnamon : un panneau et un menu à catégories

    private static View classic(Home h) {
        Distro.Layout kind = h.distro.layout;
        boolean top = kind == Distro.Layout.XFCE, floating = kind == Distro.Layout.PLASMA;
        LinearLayout all = Ui.column(h);
        LinearLayout panel = Ui.row(h);
        int tall = Ui.dp(h, top ? 44 : 54), r = floating ? Ui.dp(h, 14) : 0;
        panel.setBackground(Ui.box(h.distro.panel, r));
        View start = Ui.button(h, new Glyph(h.distro, kind == Distro.Layout.CINNAMON ? h.distro.accent : Color.WHITE, Ui.dp(h, 24)),
                h.getString(R.string.menu), v -> h.toggleApps());
        panel.addView(start, Ui.dp(h, 54), Ui.MATCH);
        if (floating) {
            LinearLayout icons = Ui.row(h);
            Ui.live(icons, () -> {
                icons.removeAllViews();
                for (Apps.App a : Apps.favorites()) icons.addView(Ui.icon(h, a, 8), tall, tall);
                icons.addView(terminal(h, 26), tall, tall);
            });
            panel.addView(linux(h, 26), Ui.dp(h, 50), Ui.MATCH);
            panel.addView(strip(h, icons), Ui.lp(0, Ui.WRAP, 1));
        } else {
            panel.addView(terminal(h, 24), Ui.dp(h, 50), Ui.MATCH);
            panel.addView(linux(h, 24), Ui.dp(h, 50), Ui.MATCH);
            panel.addView(new View(h), Ui.lp(0, 1, 1));
        }
        View battery = h.battery(), clock = h.time("HHmm", 14);
        panel.addView(top ? clock : battery, Ui.WRAP, Ui.MATCH);
        // Plasma a déjà sa grande horloge sur le bureau
        if (!floating) panel.addView(top ? battery : clock, Ui.WRAP, Ui.MATCH);

        FrameLayout stage = h.stage();
        if (floating) {
            LinearLayout widget = Ui.column(h);
            widget.addView(h.time("HHmm", 76));
            widget.addView(h.time("EEEEdMMMM", 19));
            stage.addView(widget, Ui.at(Ui.WRAP, Ui.WRAP, Gravity.CENTER_HORIZONTAL | Gravity.TOP));
            widget.setPadding(0, Ui.dp(h, 56), 0, 0);
        } else {
            // Icônes sur le bureau, de haut en bas puis colonne suivante
            Columns icons = new Columns(h);
            Ui.live(icons, () -> {
                icons.removeAllViews();
                for (Apps.App a : Apps.favorites()) icons.addView(desktopIcon(h, a));
            });
            stage.addView(icons, Ui.MATCH, Ui.MATCH);
        }
        LinearLayout.LayoutParams p = Ui.lp(Ui.MATCH, tall, 0);
        if (floating) p.setMargins(Ui.dp(h, 10), 0, Ui.dp(h, 10), Ui.dp(h, 10));
        if (top) all.addView(panel, p);
        all.addView(stage, Ui.lp(Ui.MATCH, 0, 1));
        if (!top) all.addView(panel, p);
        return all;
    }

    private static View desktopIcon(Home h, Apps.App a) {
        LinearLayout l = Ui.column(h);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.setPadding(Ui.dp(h, 4), Ui.dp(h, 8), Ui.dp(h, 4), Ui.dp(h, 4));
        l.setBackground(Ui.touch(null, Ui.dp(h, 8)));
        ImageView i = new ImageView(h);
        Apps.icon(a, i);
        l.addView(i, Ui.dp(h, 50), Ui.dp(h, 50));
        TextView t = Ui.text(h, a.label, 13, Color.WHITE, h.distro.font);
        t.setShadowLayer(Ui.dp(h, 3), 0, Ui.dp(h, 1), 0xCC000000);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(0, Ui.dp(h, 5), 0, 0);
        t.setGravity(Gravity.CENTER);
        l.addView(t);
        l.setOnClickListener(v -> h.launch(a));
        l.setOnLongClickListener(v -> { h.appMenu(a, l); return true; });
        return l;
    }

    /** Le menu des applis : catégories d'un côté, applis de l'autre, collé au panneau. */
    static View menu(Home h) {
        boolean top = h.distro.layout == Distro.Layout.XFCE;
        LinearLayout l = Ui.column(h);
        int r = Ui.dp(h, top ? 6 : 14);
        GradientDrawable g = Ui.box(h.distro.surface, r);
        g.setStroke(Math.max(1, Ui.dp(h, 1)), 0x26FFFFFF);
        l.setBackground(g);
        l.setClipToOutline(true);
        l.setClickable(true);
        EditText search = search(h, Ui.dp(h, 8));
        LinearLayout.LayoutParams sp = Ui.lp(Ui.MATCH, Ui.dp(h, 46), 0);
        sp.setMargins(Ui.dp(h, 10), Ui.dp(h, 10), Ui.dp(h, 10), Ui.dp(h, 6));

        LinearLayout middle = Ui.row(h);
        LinearLayout side = Ui.column(h);
        ListView list = new ListView(h);
        list.setDivider(null);
        AppList a = new AppList(h, AppList.ROWS);
        Ui.live(side, () -> {
            side.removeAllViews();
            for (int i = 0; i < Apps.CATEGORIES.length; i++) {
                int n = i;
                if (i > Apps.ALL && Apps.in(i).isEmpty()) continue;
                TextView t = Ui.text(h, h.getString(Apps.CATEGORIES[i]), 14, Color.WHITE, h.distro.font);
                t.setGravity(Gravity.CENTER_VERTICAL);
                t.setPadding(Ui.dp(h, 12), 0, Ui.dp(h, 6), 0);
                t.setTag(n);
                t.setOnClickListener(v -> { a.category = n; search.setText(""); mark(h, side, n); list.setSelection(0); });
                side.addView(t, Ui.MATCH, Ui.dp(h, 46));
            }
            mark(h, side, a.category);
        });
        ScrollView scroll = new ScrollView(h);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(side);
        middle.addView(scroll, Ui.dp(h, 116), Ui.MATCH);
        LinearLayout right = Ui.column(h);
        a.bind(list, search);
        right.addView(empty(h, a));
        right.addView(list, Ui.lp(Ui.MATCH, 0, 1));
        middle.addView(right, Ui.lp(0, Ui.MATCH, 1));
        middle.setPadding(Ui.dp(h, 8), 0, Ui.dp(h, 8), 0);

        LinearLayout foot = Ui.row(h);
        foot.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        foot.setBackgroundColor(0x14FFFFFF);
        int cell = Ui.dp(h, 50);
        foot.addView(Ui.button(h, new Glyph(Glyph.TERMINAL, Color.WHITE, Ui.dp(h, 22)), h.getString(R.string.terminal), v -> h.openTerminal()), cell, cell);
        foot.addView(Ui.button(h, new Glyph(Glyph.GEAR, Color.WHITE, Ui.dp(h, 22)), h.getString(R.string.grub_android), v -> h.androidSettings()), cell, cell);
        foot.addView(Ui.button(h, new Glyph(Glyph.POWER, h.distro.accent, Ui.dp(h, 22)), h.getString(R.string.change), v -> h.grub()), cell, cell);

        l.addView(search, sp);
        l.addView(middle, Ui.lp(Ui.MATCH, 0, 1));
        l.addView(foot, Ui.MATCH, Ui.WRAP);
        return l;
    }

    private static void mark(Home h, LinearLayout side, int category) {
        for (int i = 0; i < side.getChildCount(); i++) {
            View v = side.getChildAt(i);
            boolean on = v.getTag().equals(category);
            v.setSelected(on);
            v.setBackground(Ui.touch(on ? Ui.box((h.distro.accent & 0xFFFFFF) | 0x59000000, Ui.dp(h, 7)) : null, Ui.dp(h, 7)));
        }
    }

    // Morceaux partagés

    private static EditText search(Home h, float radius) {
        EditText e = Ui.field(h, h.getString(R.string.search), h.distro.font);
        e.setBackground(Ui.box(0x1FFFFFFF, radius));
        Glyph g = new Glyph(Glyph.SEARCH, 0xB3FFFFFF, Ui.dp(h, 20));
        e.setCompoundDrawablesRelativeWithIntrinsicBounds(g, null, null, null);
        e.setCompoundDrawablePadding(Ui.dp(h, 10));
        e.setPadding(Ui.dp(h, 14), 0, Ui.dp(h, 14), 0);
        return e;
    }

    private static TextView empty(Home h, AppList a) {
        TextView t = Ui.text(h, h.getString(R.string.no_app), 15, 0xCCFFFFFF, h.distro.font);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(h, 12), Ui.dp(h, 24), Ui.dp(h, 12), Ui.dp(h, 24));
        t.setVisibility(View.GONE);
        a.after = () -> t.setVisibility(Apps.loaded && a.shown.isEmpty() && !a.query.trim().isEmpty() ? View.VISIBLE : View.GONE);
        return t;
    }

    private static View terminal(Home h, int size) {
        return Ui.button(h, new Glyph(Glyph.TERMINAL, Color.WHITE, Ui.dp(h, size)), h.getString(R.string.terminal), v -> h.openTerminal());
    }

    private static View linux(Home h, int size) {
        return Ui.button(h, new Glyph(Glyph.LINUX, Color.WHITE, Ui.dp(h, size)), h.getString(R.string.l_title, Linux.real(h.distro).label), v -> h.linux());
    }

    private static HorizontalScrollView strip(Home h, LinearLayout icons) {
        HorizontalScrollView s = new HorizontalScrollView(h);
        s.setHorizontalScrollBarEnabled(false);
        s.addView(icons);
        return s;
    }

    /** Range ses enfants de haut en bas, puis passe à la colonne suivante. */
    static final class Columns extends android.view.ViewGroup {
        Columns(Home h) { super(h); setPadding(Ui.dp(h, 8), Ui.dp(h, 10), Ui.dp(h, 8), Ui.dp(h, 10)); }

        @Override protected void onMeasure(int w, int h) {
            int cw = MeasureSpec.makeMeasureSpec(Ui.dp(getContext(), 84), MeasureSpec.EXACTLY);
            int ch = MeasureSpec.makeMeasureSpec(Ui.dp(getContext(), 92), MeasureSpec.EXACTLY);
            for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(cw, ch);
            setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
        }

        @Override protected void onLayout(boolean c, int l, int t, int r, int b) {
            int cw = Ui.dp(getContext(), 84), ch = Ui.dp(getContext(), 92);
            int rows = Math.max(1, (b - t - getPaddingTop() - getPaddingBottom()) / ch);
            for (int i = 0; i < getChildCount(); i++) {
                int x = getPaddingLeft() + i / rows * cw, y = getPaddingTop() + i % rows * ch;
                getChildAt(i).layout(x, y, x + cw, y + ch);
            }
        }
    }
}

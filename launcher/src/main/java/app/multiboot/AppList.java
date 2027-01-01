package app.multiboot;

import android.graphics.Color;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Les applis d'une catégorie, filtrées par un champ de recherche : en grille, en lignes ou en texte. */
final class AppList extends BaseAdapter {
    static final int GRID = 0, ROWS = 1, TEXT = 2;
    private final Home h;
    private final int style;
    int category = Apps.ALL;
    String query = "";
    List<Apps.App> shown = new ArrayList<>();
    Runnable after = () -> {};

    AppList(Home h, int style) { this.h = h; this.style = style; }

    void bind(AbsListView list, EditText search) {
        list.setAdapter(this);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setOnItemClickListener((p, v, i, id) -> h.launch(shown.get(i)));
        list.setOnItemLongClickListener((p, v, i, id) -> { h.appMenu(shown.get(i), v); return true; });
        Ui.live(list, this::update);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) { query = e.toString(); update(); }
        });
        // Entrée ouvre le premier résultat
        search.setOnEditorActionListener((v, action, key) -> {
            if (key != null && key.getAction() != android.view.KeyEvent.ACTION_DOWN) return true;
            if (!query.trim().isEmpty() && !shown.isEmpty()) h.launch(shown.get(0));
            return true;
        });
    }

    void update() {
        // Une recherche porte toujours sur toutes les applis
        shown = Apps.plain(query).isEmpty() ? Apps.in(category) : Apps.search(Apps.all, query);
        notifyDataSetChanged();
        after.run();
    }

    @Override public int getCount() { return shown.size(); }
    @Override public Object getItem(int i) { return shown.get(i); }
    @Override public long getItemId(int i) { return i; }

    @Override public View getView(int i, View old, ViewGroup parent) {
        Apps.App a = shown.get(i);
        LinearLayout l = (LinearLayout) old;
        if (l == null) {
            l = style == GRID ? Ui.column(h) : Ui.row(h);
            l.setBackground(Ui.touch(null, Ui.dp(h, 12)));
            int icon = Ui.dp(h, style == GRID ? 52 : 34);
            TextView t = Ui.text(h, "", style == GRID ? 12.5f : 15, Color.WHITE, h.distro.font);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setMaxLines(1);
            if (style == GRID) {
                l.setGravity(Gravity.CENTER_HORIZONTAL);
                l.setPadding(Ui.dp(h, 4), Ui.dp(h, 10), Ui.dp(h, 4), Ui.dp(h, 10));
                l.addView(new ImageView(h), icon, icon);
                t.setGravity(Gravity.CENTER);
                t.setPadding(0, Ui.dp(h, 7), 0, 0);
                l.addView(t, Ui.MATCH, Ui.WRAP);
            } else {
                l.setPadding(Ui.dp(h, 10), 0, Ui.dp(h, 10), 0);
                l.setMinimumHeight(Ui.dp(h, style == TEXT ? 44 : 50));
                if (style == ROWS) l.addView(new ImageView(h), icon, icon);
                else l.addView(Ui.text(h, "", 15, h.distro.accent, R.font.mono), Ui.dp(h, 20), Ui.WRAP);
                t.setPadding(Ui.dp(h, style == ROWS ? 12 : 0), 0, 0, 0);
                l.addView(t, Ui.lp(0, Ui.WRAP, 1));
            }
        }
        if (style == TEXT) {
            ((TextView) l.getChildAt(0)).setText(i == 0 ? ">" : "");
            l.setBackground(Ui.touch(i == 0 ? Ui.box(0x1FFFFFFF, Ui.dp(h, 4)) : null, Ui.dp(h, 4)));
        } else {
            Apps.icon(a, (ImageView) l.getChildAt(0));
        }
        ((TextView) l.getChildAt(1)).setText(a.label);
        return l;
    }
}

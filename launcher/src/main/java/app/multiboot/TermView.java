package app.multiboot;

import android.graphics.Color;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

/** L'écran du terminal : la sortie, l'invite, les applis proposées et les touches qui manquent au clavier. */
final class TermView extends LinearLayout {
    private final Home h;
    private final Term t;
    private final ScrollView scroll;
    private final TextView out, above, prompt;
    final EditText input;
    private final LinearLayout keys, found;
    private final View suggestions;
    private int back = 0;

    TermView(Home h, Term t) {
        super(h);
        this.h = h; this.t = t;
        setOrientation(VERTICAL);
        setBackgroundColor(t.d.termBg);
        int pad = Ui.dp(h, 10);

        LinearLayout page = Ui.column(h);
        page.setPadding(pad, pad, pad, pad);
        out = Ui.text(h, "", 13, Term.WHITE, R.font.mono);
        out.setTextIsSelectable(true);
        page.addView(out, Ui.MATCH, Ui.WRAP);

        // L'invite de Kali tient sur deux lignes : la première va au-dessus de la saisie
        above = Ui.text(h, "", 13, Term.WHITE, R.font.mono);
        page.addView(above, Ui.MATCH, Ui.WRAP);
        LinearLayout line = Ui.row(h);
        line.setGravity(Gravity.BOTTOM);
        prompt = Ui.text(h, "", 13, Term.WHITE, R.font.mono);
        line.addView(prompt, Ui.WRAP, Ui.WRAP);
        input = Ui.field(h, "", R.font.mono);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setTypeface(Ui.font(h, R.font.mono));
        input.setTextSize(13);
        input.setTextColor(Color.WHITE);
        input.setBackground(null);
        input.setPadding(0, 0, 0, 0);
        input.setContentDescription(h.getString(R.string.terminal));
        line.addView(input, Ui.lp(0, Ui.WRAP, 1));
        page.addView(line, Ui.MATCH, Ui.WRAP);
        // Toucher n'importe où sous le texte ouvre le clavier
        View rest = new View(h);
        rest.setMinimumHeight(Ui.dp(h, 24));
        rest.setOnClickListener(v -> Ui.keyboard(input, true));
        page.addView(rest, Ui.lp(Ui.MATCH, 0, 1));

        scroll = new ScrollView(h);
        scroll.setFillViewport(true);
        scroll.addView(page);
        addView(scroll, Ui.lp(Ui.MATCH, 0, 1));

        found = Ui.row(h);
        found.setPadding(pad / 2, 0, pad / 2, 0);
        HorizontalScrollView strip = new HorizontalScrollView(h);
        strip.setHorizontalScrollBarEnabled(false);
        strip.addView(found);
        suggestions = strip;
        strip.setVisibility(GONE);
        addView(strip, Ui.MATCH, Ui.WRAP);

        keys = Ui.row(h);
        keys.setBackgroundColor(0x26FFFFFF);
        keys.setVisibility(GONE);
        for (String k : new String[]{"TAB", "↑", "↓", "^C", "/", "-", "|", "~"}) {
            TextView b = Ui.text(h, k, 14, Color.WHITE, R.font.mono);
            b.setGravity(Gravity.CENTER);
            b.setBackground(Ui.touch(null, 0));
            b.setOnClickListener(v -> key(k));
            keys.addView(b, Ui.lp(0, Ui.dp(h, 44), 1));
        }
        addView(keys, Ui.MATCH, Ui.WRAP);

        input.setOnFocusChangeListener((v, on) -> { keys.setVisibility(on ? VISIBLE : GONE); bottom(); });
        input.setOnEditorActionListener((v, action, e) -> {
            if (e == null || e.getAction() == KeyEvent.ACTION_DOWN) enter();
            return true;
        });
        // Clavier physique
        input.setOnKeyListener((v, code, e) -> {
            String k = code == KeyEvent.KEYCODE_TAB ? "TAB" : code == KeyEvent.KEYCODE_DPAD_UP ? "↑" : code == KeyEvent.KEYCODE_DPAD_DOWN ? "↓"
                    : code == KeyEvent.KEYCODE_C && e.isCtrlPressed() ? "^C" : null;
            if (k == null) return false;
            if (e.getAction() == KeyEvent.ACTION_DOWN) key(k);
            return true;
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) { suggest(e.toString()); }
        });
        refresh();
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); t.changed = this::refresh; refresh(); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); t.changed = () -> {}; }

    void enter() {
        if (t.running != null) return;
        String l = input.getText().toString();
        input.setText("");
        back = 0;
        t.run(l);
    }

    private void type(String s) { input.setText(s); input.setSelection(s.length()); }

    private void key(String k) {
        int n = t.history.size();
        switch (k) {
            case "TAB": type(t.complete(input.getText().toString())); break;
            case "↑": if (back < n) type(t.history.get(n - ++back)); break;
            case "↓": if (back > 0) type(--back == 0 ? "" : t.history.get(n - back)); break;
            case "^C": if (t.running != null) t.stop(); else type(""); break;
            default:
                int a = Math.max(0, input.getSelectionStart()), b = Math.max(0, input.getSelectionEnd());
                input.getText().replace(Math.min(a, b), Math.max(a, b), k);
        }
    }

    private void suggest(String s) {
        found.removeAllViews();
        String q = s.startsWith("open ") ? s.substring(5) : s;
        if (Apps.plain(q).length() >= 2) {
            List<Apps.App> l = Apps.search(Apps.all, q);
            for (Apps.App a : l.subList(0, Math.min(5, l.size()))) {
                TextView b = Ui.text(h, a.label, 13, Color.WHITE, R.font.mono);
                b.setGravity(Gravity.CENTER);
                b.setPadding(Ui.dp(h, 14), 0, Ui.dp(h, 14), 0);
                b.setBackground(Ui.touch(Ui.box(0x26FFFFFF, Ui.dp(h, 6)), Ui.dp(h, 6)));
                b.setOnClickListener(v -> { type(""); h.launch(a); });
                LayoutParams p = Ui.lp(Ui.WRAP, Ui.dp(h, 40), 0);
                p.setMargins(Ui.dp(h, 4), Ui.dp(h, 4), Ui.dp(h, 4), Ui.dp(h, 4));
                found.addView(b, p);
            }
        }
        suggestions.setVisibility(found.getChildCount() == 0 ? GONE : VISIBLE);
    }

    private void refresh() {
        out.setText(t.out);
        // La dernière ligne vide ferait un trou avant l'invite
        int n = t.out.length();
        if (n > 0 && t.out.charAt(n - 1) == '\n') out.setText(t.out.subSequence(0, n - 1));
        out.setVisibility(n == 0 ? GONE : VISIBLE);
        CharSequence p = t.running != null ? "" : t.prompt();
        int cut = p.toString().indexOf('\n');
        above.setVisibility(cut < 0 ? GONE : VISIBLE);
        above.setText(cut < 0 ? "" : p.subSequence(0, cut));
        prompt.setText(p.subSequence(cut + 1, p.length()));
        bottom();
    }

    private void bottom() { scroll.post(() -> scroll.scrollTo(0, Integer.MAX_VALUE / 2)); }
}

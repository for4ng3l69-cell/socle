package app.volet;

import android.app.Activity;
import android.util.TypedValue;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** What the settings pages are made of. */
abstract class Page extends Activity {
    /** An empty page that scrolls, clear of the phone's bars. */
    LinearLayout page() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(24);
        page.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        setContentView(frame(scroll));
        View root = findViewById(android.R.id.content);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            android.graphics.Insets bars = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        boolean night = (getResources().getConfiguration().uiMode & 0x30) == 0x20;
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(night ? 0 : light, light);
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        return page;
    }

    /** What goes around the part that scrolls; nothing unless a page says so. */
    View frame(ScrollView scroll) { return scroll; }

    Button button(LinearLayout page, int label, int top) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(52));
        p.topMargin = dp(top);
        page.addView(b, p);
        return b;
    }

    interface Switched { void switched(boolean on); }

    Switch toggle(LinearLayout page, int label, boolean value, Switched switched) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        s.setChecked(value);
        s.setOnCheckedChangeListener((b, on) -> switched.switched(on));
        page.addView(s, new LinearLayout.LayoutParams(-1, dp(48)));
        return s;
    }

    interface Chosen { void chosen(int i); }

    void choices(LinearLayout page, int selected, Chosen chosen, int... labels) {
        RadioGroup g = new RadioGroup(this);
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            RadioButton b = new RadioButton(this);
            b.setId(View.generateViewId());
            b.setText(labels[i]);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            g.addView(b, new RadioGroup.LayoutParams(-1, dp(48)));
            if (i == selected) g.check(b.getId());
            b.setOnClickListener(v -> chosen.chosen(index));
        }
        page.addView(g);
    }

    TextView text(LinearLayout to, String s, int size, boolean strong, int top) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(getResources().getColorStateList(resolve(android.R.attr.textColorPrimary), getTheme()));
        if (strong) t.setTypeface(Parts.MEDIUM);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(top);
        to.addView(t, p);
        return t;
    }

    int resolve(int attr) {
        TypedValue v = new TypedValue();
        getTheme().resolveAttribute(attr, v, true);
        return v.resourceId;
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}

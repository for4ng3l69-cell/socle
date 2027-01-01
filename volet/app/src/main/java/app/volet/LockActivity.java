package app.volet;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;

/** Everything that can be changed on the lock screen, under two small live pictures of it. */
public class LockActivity extends Page {
    private static final int PHOTO = 2;

    private LinearLayout minis, photoOnly, backgrounds;
    private TextView noMinis;
    private final Runnable redraw = this::draw;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed = (p, key) -> {
        // Several changes in a row, as from a slider, make one drawing.
        Shell.MAIN.removeCallbacks(redraw);
        Shell.MAIN.postDelayed(redraw, 90);
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = page();

        head(page, R.string.lock_background);
        backgrounds = row(page);
        photoOnly = new LinearLayout(this);
        photoOnly.setOrientation(LinearLayout.VERTICAL);
        page.addView(photoOnly);
        level(photoOnly, Skin.PHOTO_BLUR);
        level(page, Skin.DARKEN);
        flag(page, Skin.MOVING);

        head(page, R.string.lock_clock);
        choice(page, Skin.CLOCK, false);
        choice(page, Skin.FONT, true);
        choice(page, Skin.CLOCK_COLOR, true);
        level(page, Skin.CLOCK_SIZE);
        choice(page, Skin.PLACE, true);
        flag(page, Skin.DATE);
        flag(page, Skin.BATTERY);
        words(page);

        head(page, R.string.h_content);
        flag(page, Skin.NOTICES);
        flag(page, Skin.DETAILS);
        flag(page, Skin.MUSIC);
        flag(page, Skin.HINT);
        choice(page, Skin.LEFT, true);
        choice(page, Skin.RIGHT, true);

        head(page, R.string.h_keys);
        choice(page, Skin.SHAPE, true);
        choice(page, Skin.PRESS, true);
        choice(page, Skin.AUTO, true);
        flag(page, Skin.SHUFFLE);
        flag(page, Skin.HIDE_LINE);
        flag(page, Skin.BUZZ);

        head(page, R.string.h_motion);
        choice(page, Skin.WAKE, true);
        choice(page, Skin.LEAVE, true);
        choice(page, Skin.SPEED, true);

        head(page, R.string.h_behavior);
        flag(page, Skin.DIRECT);
        flag(page, Skin.DOUBLE_TAP);
        flag(page, Skin.AOD);
        text(page, getString(R.string.aod_about), 13, false, 0).setAlpha(.75f);

        button(page, R.string.lock_reset, 28).setOnClickListener(v -> {
            SharedPreferences.Editor e = Prefs.of(this).edit();
            // "lock" itself says whether the lock screen is on: that stays.
            for (String key : Prefs.of(this).getAll().keySet()) if (key.startsWith("lock") && !key.equals("lock")) e.remove(key);
            e.apply();
            recreate();
        });
        Prefs.of(this).registerOnSharedPreferenceChangeListener(changed);
    }

    /** The pictures stay in sight while the settings scroll below. */
    @Override View frame(ScrollView scroll) {
        LinearLayout all = new LinearLayout(this);
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        all.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setGravity(Gravity.CENTER);
        top.setPadding(dp(16), dp(12), dp(16), dp(4));
        minis = new LinearLayout(this);
        minis.setGravity(Gravity.CENTER);
        top.addView(minis, new LinearLayout.LayoutParams(-1, -2));
        noMinis = text(top, getString(R.string.minis_off), 14, false, 0);
        Button full = button(top, R.string.lock_preview, 6);
        full.setOnClickListener(v -> {
            if (PanelService.running()) PanelService.previewLock();
            else Toast.makeText(this, R.string.s_first, Toast.LENGTH_LONG).show();
        });
        all.addView(top, wide ? new LinearLayout.LayoutParams(0, -1, 1) : new LinearLayout.LayoutParams(-1, -2));
        all.addView(scroll, wide ? new LinearLayout.LayoutParams(0, -1, 1) : new LinearLayout.LayoutParams(-1, 0, 1));
        return all;
    }

    @Override protected void onResume() { super.onResume(); draw(); }

    @Override protected void onDestroy() {
        Prefs.of(this).unregisterOnSharedPreferenceChangeListener(changed);
        Shell.MAIN.removeCallbacks(redraw);
        super.onDestroy();
    }

    private void draw() {
        if (isDestroyed()) return;
        boolean photo = Prefs.lockStyle(this) == LockLook.PHOTO;
        photoOnly.setVisibility(photo ? View.VISIBLE : View.GONE);
        backgrounds();
        Controls controls = PanelService.reader();
        noMinis.setVisibility(controls == null ? View.VISIBLE : View.GONE);
        minis.removeAllViews();
        if (controls == null) return;
        for (int i = 0; i < 2; i++) {
            LockView v = new LockView(this, controls, STILL, Skin.DETAILS.on(this), true, PanelService.lockedByPattern());
            v.pose(i);
            Mini m = new Mini(this, v);
            m.setContentDescription(getString(i == 0 ? R.string.mini_home : R.string.mini_keys));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.leftMargin = p.rightMargin = dp(10);
            minis.addView(m, p);
        }
    }

    private static final LockView.Host STILL = new LockView.Host() {
        @Override public boolean wantsKeys() { return false; }
        @Override public boolean loose() { return false; }
        @Override public void code(String digits) { }
        @Override public void pattern(int[] cells) { }
        @Override public void screenOffNow() { }
        @Override public void phoneLock() { }
        @Override public void open(Notice n) { }
        @Override public void camera() { }
    };

    /** The lock screen at its real size, drawn small. */
    @SuppressLint("ViewConstructor")
    private static final class Mini extends ViewGroup {
        private final LockView inside;
        private final int w, h;
        private final float scale;

        Mini(Context c, LockView inside) {
            super(c);
            this.inside = inside;
            android.view.WindowMetrics screen = c.getSystemService(android.view.WindowManager.class).getMaximumWindowMetrics();
            w = screen.getBounds().width();
            h = screen.getBounds().height();
            float dp = getResources().getDisplayMetrics().density;
            scale = Math.min(.34f, 250 * dp / h);
            Insets i = screen.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            inside.setInsets(i.left, i.top, i.right, i.bottom);
            inside.setPivotX(0);
            inside.setPivotY(0);
            inside.setScaleX(scale);
            inside.setScaleY(scale);
            inside.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            addView(inside);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 18 * dp); }
            });
            setClipToOutline(true);
        }

        @Override protected void onMeasure(int a, int b) {
            inside.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
            setMeasuredDimension(Math.round(w * scale), Math.round(h * scale));
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) { inside.layout(0, 0, w, h); }
        @Override public boolean onInterceptTouchEvent(MotionEvent e) { return true; }
    }

    // ---- Kinds of settings

    private void head(LinearLayout page, int title) { text(page, getString(title), 20, true, page.getChildCount() == 0 ? 0 : 30); }

    private LinearLayout row(LinearLayout page) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        LinearLayout row = new LinearLayout(this);
        scroll.addView(row);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(6);
        page.addView(scroll, p);
        return row;
    }

    private interface Picked { void picked(int i); }

    private TextView chip(LinearLayout row, String label, Picked picked, int i) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(56));
        t.setPadding(dp(16), 0, dp(16), 0);
        t.setClickable(true);
        t.setFocusable(true);
        t.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo n) {
                super.onInitializeAccessibilityNodeInfo(v, n);
                n.setClassName(RadioButton.class.getName());
                n.setCheckable(true);
                n.setChecked(v.isSelected());
            }
        });
        t.setOnClickListener(v -> picked.picked(i));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(48));
        p.rightMargin = dp(8);
        row.addView(t, p);
        return t;
    }

    private void paint(TextView t, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(24));
        g.setColor(on ? Prefs.COLORS[Prefs.color(this)] : 0x1F7F8FA8);
        t.setBackground(g);
        t.setTextColor(on ? 0xFFFFFFFF : getColor(resolve(android.R.attr.textColorPrimary)));
        t.setSelected(on);
    }

    private void choice(LinearLayout page, Skin.Choice c, boolean titled) {
        if (titled) text(page, getString(c.title), 15, true, 14);
        LinearLayout row = row(page);
        for (int i = 0; i < c.labels.length; i++) chip(row, getString(c.labels[i]), chosen -> {
            Prefs.of(this).edit().putInt(c.key, chosen).apply();
            for (int k = 0; k < row.getChildCount(); k++) paint((TextView) row.getChildAt(k), k == chosen);
        }, i);
        int now = c.of(this);
        for (int k = 0; k < row.getChildCount(); k++) paint((TextView) row.getChildAt(k), k == now);
    }

    /** Each background on its own button. */
    private void backgrounds() {
        int now = Prefs.lockStyle(this);
        if (backgrounds.getChildCount() == 0) for (int style : LockLook.ORDER) chip(backgrounds, getString(LockLook.NAMES[style]), s -> {
            if (s == LockLook.PHOTO) pickPhoto(); else Prefs.of(this).edit().putInt("lockStyle", s).apply();
        }, style);
        for (int k = 0; k < LockLook.ORDER.length; k++) {
            TextView t = (TextView) backgrounds.getChildAt(k);
            int style = LockLook.ORDER[k];
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, LockLook.sample(style));
            g.setCornerRadius(dp(24));
            if (style == now) g.setStroke(dp(3), getColor(resolve(android.R.attr.textColorPrimary)));
            t.setBackground(g);
            t.setTextColor(0xFFFFFFFF);
            t.setShadowLayer(dp(3), 0, 0, 0xB0000000);
            t.setSelected(style == now);
        }
    }

    private void flag(LinearLayout page, Skin.Flag f) { toggle(page, f.title, f.on(this), on -> Prefs.of(this).edit().putBoolean(f.key, on).apply()); }

    private void level(LinearLayout page, Skin.Level l) {
        TextView title = text(page, label(l, l.of(this)), 15, true, 14);
        SeekBar bar = new SeekBar(this);
        bar.setMin(l.min);
        bar.setMax(l.max);
        bar.setProgress(l.of(this));
        bar.setContentDescription(getString(l.title));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                title.setText(label(l, v));
                if (user) Prefs.of(LockActivity.this).edit().putInt(l.key, v).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        page.addView(bar, new LinearLayout.LayoutParams(-1, dp(48)));
    }

    private String label(Skin.Level l, int v) { return getString(l.title) + "  ·  " + v + " %"; }

    private void words(LinearLayout page) {
        text(page, getString(R.string.words), 15, true, 14);
        EditText e = new EditText(this);
        e.setHint(R.string.words_hint);
        e.setSingleLine();
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});
        e.setText(Prefs.of(this).getString(Skin.WORDS, ""));
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { Prefs.of(LockActivity.this).edit().putString(Skin.WORDS, s.toString()).apply(); }
        });
        page.addView(e, new LinearLayout.LayoutParams(-1, -2));
    }

    // ---- The photo

    private void pickPhoto() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PHOTO);
        } catch (RuntimeException e) { photoDone(false); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PHOTO || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri from = data.getData();
        new Thread(() -> {
            boolean ok;
            try { LockLook.keepPhoto(getApplicationContext(), from); ok = true; } catch (IOException | RuntimeException e) { ok = false; }
            boolean kept = ok;
            Shell.MAIN.post(() -> photoDone(kept));
        }).start();
    }

    private void photoDone(boolean ok) {
        if (ok) Prefs.of(this).edit().putInt("lockStyle", LockLook.PHOTO).apply();
        else Toast.makeText(this, R.string.photo_failed, Toast.LENGTH_LONG).show();
    }
}

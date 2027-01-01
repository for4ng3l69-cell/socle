package app.volet;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;

import rikka.shizuku.Shizuku;

/** Setup and settings. */
public class MainActivity extends Activity {
    private static final String SHIZUKU = "moe.shizuku.privileged.api";
    private static final int ASK = 1, PHOTO = 2;

    private final Shizuku.OnBinderReceivedListener received = this::update;
    private final Shizuku.OnBinderDeadListener dead = this::update;
    private final Shizuku.OnRequestPermissionResultListener answered = (code, result) -> {
        if (code != ASK) return;
        if (result == PackageManager.PERMISSION_GRANTED) enable();
        else message = getString(R.string.s_denied);
        update();
    };

    private TextView status;
    private Button main, off;
    private View rights;
    private boolean working;
    private String message;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(24);
        page.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener((v, i) -> {
            android.graphics.Insets bars = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(scroll);
        boolean night = (getResources().getConfiguration().uiMode & 0x30) == 0x20;
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(night ? 0 : light, light);
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);

        text(page, getString(R.string.app), 34, true, 0);
        text(page, getString(R.string.intro), 16, false, 4);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(14));
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(24));
        shape.setColor(0x1F7F8FA8);
        card.setBackground(shape);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(20);
        page.addView(card, p);
        status = text(card, "", 16, false, 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        rights = text(card, getString(R.string.rights), 13, false, 10);
        rights.setAlpha(.75f);
        main = new Button(this);
        main.setAllCaps(false);
        main.setTextColor(0xFFFFFFFF);
        main.setBackgroundTintList(ColorStateList.valueOf(Prefs.COLORS[Prefs.color(this)]));
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(-1, dp(56));
        wide.topMargin = dp(12);
        card.addView(main, wide);
        off = new Button(this, null, android.R.attr.borderlessButtonStyle);
        off.setAllCaps(false);
        off.setText(R.string.b_disable);
        off.setOnClickListener(v -> {
            working = true;
            update();
            if (Shell.ready()) Setup.disable(this, this::finished);
            else { PanelService.turnOff(); finished(true, ""); }
        });
        card.addView(off, new LinearLayout.LayoutParams(-1, dp(48)));

        text(page, getString(R.string.h_zone), 18, true, 28);
        choices(page, Prefs.wholeWidth(this) ? 1 : 0, i -> Prefs.of(this).edit().putBoolean("whole", i == 1).apply(),
                R.string.zone_right, R.string.zone_all);
        text(page, getString(R.string.zone_about), 13, false, 4).setAlpha(.75f);

        Switch notices = toggle(page, R.string.notices, Prefs.notices(this), on -> Prefs.of(this).edit().putBoolean("notices", on).apply());
        ((LinearLayout.LayoutParams) notices.getLayoutParams()).topMargin = dp(12);
        text(page, getString(R.string.notices_about), 13, false, 0).setAlpha(.75f);

        TextView blurTitle = text(page, "", 18, true, 24);
        SeekBar blur = new SeekBar(this);
        blur.setMax(Prefs.MAX_BLUR);
        blur.setProgress(Prefs.blur(this));
        blur.setContentDescription(getString(R.string.h_blur));
        blurTitle.setText(blurLabel(blur.getProgress()));
        blur.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) { blurTitle.setText(blurLabel(v)); if (user) Prefs.of(MainActivity.this).edit().putInt("blur", v).apply(); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        page.addView(blur, new LinearLayout.LayoutParams(-1, dp(48)));
        toggle(page, R.string.blur_compat, Prefs.compatBlur(this), on -> Prefs.of(this).edit().putBoolean("compat", on).apply());
        text(page, getString(R.string.blur_about), 13, false, 0).setAlpha(.75f);

        text(page, getString(R.string.h_lock), 18, true, 28);
        toggle(page, R.string.lock_on, Prefs.lock(this), on -> Prefs.of(this).edit().putBoolean("lock", on).apply());
        text(page, getString(R.string.lock_about), 13, false, 0).setAlpha(.75f);
        Button preview = new Button(this);
        preview.setAllCaps(false);
        preview.setText(R.string.lock_preview);
        preview.setOnClickListener(v -> {
            if (PanelService.running()) PanelService.previewLock();
            else Toast.makeText(this, R.string.s_first, Toast.LENGTH_LONG).show();
        });
        LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(-1, dp(52));
        row.topMargin = dp(10);
        page.addView(preview, row);
        toggle(page, R.string.lock_details, Prefs.lockDetails(this), on -> Prefs.of(this).edit().putBoolean("lockDetails", on).apply());
        text(page, getString(R.string.lock_background), 15, true, 10);
        choices(page, Prefs.lockStyle(this), i -> {
            if (i == LockLook.PHOTO) pickPhoto(); else Prefs.of(this).edit().putInt("lockStyle", i).apply();
        }, R.string.aurora, R.string.ember, R.string.ocean, R.string.forest, R.string.photo);
        text(page, getString(R.string.lock_clock), 15, true, 10);
        choices(page, Prefs.lockClock(this), i -> Prefs.of(this).edit().putInt("lockClock", i).apply(), R.string.clock_line, R.string.clock_stack);

        text(page, getString(R.string.h_color), 18, true, 24);
        choices(page, Prefs.color(this), i -> {
            Prefs.of(this).edit().putInt("color", i).apply();
            main.setBackgroundTintList(ColorStateList.valueOf(Prefs.COLORS[i]));
        }, R.string.blue, R.string.green, R.string.orange, R.string.violet);

        Shizuku.addBinderReceivedListenerSticky(received);
        Shizuku.addBinderDeadListener(dead);
        Shizuku.addRequestPermissionResultListener(answered);
    }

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

    @Override protected void onDestroy() {
        Shizuku.removeBinderReceivedListener(received);
        Shizuku.removeBinderDeadListener(dead);
        Shizuku.removeRequestPermissionResultListener(answered);
        super.onDestroy();
    }

    @Override protected void onResume() { super.onResume(); update(); }

    private void update() {
        boolean on = PanelService.running() && Setup.enabled(this);
        boolean shizuku = Shell.running();
        boolean installed = getPackageManager().getLaunchIntentForPackage(SHIZUKU) != null;
        int fix = installed ? R.string.b_open : R.string.b_install;
        main.setEnabled(!working);
        off.setEnabled(!working);
        off.setVisibility(on ? View.VISIBLE : View.GONE);
        rights.setVisibility(on ? View.GONE : View.VISIBLE);
        if (on && Shell.ready() && !Setup.listening(this)) {
            status.setText(R.string.s_listen);
            main.setText(R.string.b_listen);
            main.setOnClickListener(v -> { working = true; update(); Setup.listen(this, this::finished); });
        } else if (on) {
            status.setText(Shell.ready() ? R.string.s_on : R.string.s_on_stopped);
            main.setText(shizuku ? R.string.b_try : fix);
            main.setOnClickListener(v -> { if (Shell.running()) PanelService.show(); else openShizuku(); });
        } else if (shizuku) {
            status.setText(R.string.s_ready);
            main.setText(R.string.b_enable);
            main.setOnClickListener(v -> ask());
        } else {
            status.setText(installed ? R.string.s_stopped : R.string.s_missing);
            main.setText(fix);
            main.setOnClickListener(v -> openShizuku());
        }
        if (working) status.setText(R.string.s_working);
        else if (message != null) status.setText(message);
    }

    private void openShizuku() {
        Intent app = getPackageManager().getLaunchIntentForPackage(SHIZUKU);
        try {
            startActivity(app != null ? app : new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")));
        } catch (RuntimeException ignored) { }
    }

    private void ask() {
        message = null;
        try {
            if (Shell.ready()) enable();
            // After a firm "no", Shizuku doesn't ask again.
            else if (Shizuku.shouldShowRequestPermissionRationale()) message = getString(R.string.s_denied);
            else Shizuku.requestPermission(ASK);
        } catch (RuntimeException ignored) { }
        update();
    }

    private void enable() {
        working = true;
        update();
        Setup.enable(this, this::finished);
    }

    private void finished(boolean ok, String output) {
        // Android needs a moment to start or stop the service.
        Shell.MAIN.postDelayed(() -> {
            working = false;
            message = ok ? null : getString(R.string.s_failed, output);
            update();
        }, 1200);
    }

    private String blurLabel(int v) { return getString(R.string.h_blur) + "  ·  " + v * 100 / Prefs.MAX_BLUR + " %"; }

    private interface Switched { void switched(boolean on); }

    private Switch toggle(LinearLayout page, int label, boolean value, Switched switched) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        s.setChecked(value);
        s.setOnCheckedChangeListener((b, on) -> switched.switched(on));
        page.addView(s, new LinearLayout.LayoutParams(-1, dp(48)));
        return s;
    }

    private interface Chosen { void chosen(int i); }

    private void choices(LinearLayout page, int selected, Chosen chosen, int... labels) {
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

    private TextView text(LinearLayout to, String s, int size, boolean strong, int top) {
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

    private int resolve(int attr) {
        TypedValue v = new TypedValue();
        getTheme().resolveAttribute(attr, v, true);
        return v.resourceId;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}

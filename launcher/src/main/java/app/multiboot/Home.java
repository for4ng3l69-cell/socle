package app.multiboot;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;

/** L'écran d'accueil : pose le bureau du système choisi, et par-dessus les applis, le terminal ou les menus. */
public class Home extends Activity implements Term.Host {
    private static final int APPS = 1, TERMINAL = 2;
    /** Le terminal survit à une rotation. */
    private static Term session;

    Distro distro;
    int space;
    IntConsumer spaces = n -> {};
    private FrameLayout root, shell, screen;
    /** Zone libre du bureau, sans le panneau ni le dock : c'est là que s'ouvrent les applis et le terminal. */
    private FrameLayout stage;
    private View overlay, menu, grub, guide, topFill, bottomFill;
    Linux linux;
    private int kind, level = 100;
    private long asked;
    private final List<TextView> batteries = new ArrayList<>();
    private final BroadcastReceiver power = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int max = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            level = max <= 0 ? 0 : i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / max;
            for (TextView t : batteries) show(t);
        }
    };

    private SharedPreferences prefs() { return getSharedPreferences("home", MODE_PRIVATE); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Apps.start(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        topFill = new View(this);
        bottomFill = new View(this);
        screen = new FrameLayout(this);
        shell = new FrameLayout(this);
        root.addView(topFill, Ui.at(Ui.MATCH, 0, Gravity.TOP));
        root.addView(bottomFill, Ui.at(Ui.MATCH, 0, Gravity.BOTTOM));
        screen.addView(shell);
        root.addView(screen);
        setContentView(root);
        linux = new Linux(this);
        bars();
        root.setOnApplyWindowInsetsListener((v, i) -> { insets(i); return i; });
        distro = Distro.of(prefs().getString("distro", null));
        if (distro == null) grub(); else desktop();
    }

    @SuppressWarnings("deprecation")
    private void bars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c == null) return;
            c.hide(WindowInsets.Type.statusBars());
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        } else {
            root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    @SuppressWarnings("deprecation")
    private void insets(WindowInsets i) {
        int top = 0, bottom, nav, left, right;
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets s = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            top = i.getInsets(WindowInsets.Type.displayCutout()).top;
            nav = s.bottom;
            bottom = Math.max(nav, i.getInsets(WindowInsets.Type.ime()).bottom);
            left = s.left;
            right = s.right;
        } else {
            if (Build.VERSION.SDK_INT >= 28 && i.getDisplayCutout() != null) top = i.getDisplayCutout().getSafeInsetTop();
            nav = i.getStableInsetBottom();
            bottom = i.getSystemWindowInsetBottom();
            left = i.getSystemWindowInsetLeft();
            right = i.getSystemWindowInsetRight();
        }
        screen.setPadding(left, top, right, bottom);
        height(topFill, top);
        height(bottomFill, nav);
    }

    private static void height(View v, int h) {
        if (v.getLayoutParams().height == h) return;
        v.getLayoutParams().height = h;
        v.requestLayout();
    }

    @Override protected void onStart() {
        super.onStart();
        registerReceiver(power, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    }

    @Override protected void onStop() {
        super.onStop();
        unregisterReceiver(power);
    }

    @Override public void onWindowFocusChanged(boolean on) {
        super.onWindowFocusChanged(on);
        if (on) bars();
    }

    /** Le bouton Accueil ramène au bureau nu. */
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        closeMenu();
        closeGuide();
        if (distro != null && grub != null) { drop(grub); grub = null; }
        close();
        if (distro != null) space(0);
    }

    /** Un écran d'accueil ne se quitte pas : Retour ferme ce qui est ouvert. */
    @SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (menu != null) closeMenu();
        else if (guide != null) closeGuide();
        else if (grub != null) {
            if (distro != null) { drop(grub); grub = null; }
            else if (!isDefault()) super.onBackPressed();
        } else if (overlay != null) close();
        else if (space != 0) space(0);
        else if (!isDefault()) super.onBackPressed();
    }

    // Choix du système

    @Override public void grub() {
        closeMenu();
        closeGuide();
        close();
        if (grub != null) drop(grub);
        Ui.keyboard(root, false);
        grub = Grub.menu(this);
        screen.addView(grub, Ui.MATCH, Ui.MATCH);
        topFill.setBackgroundColor(Color.BLACK);
    }

    void boot(Distro d) {
        if (d != distro || session == null) session = null;
        distro = d;
        prefs().edit().putString("distro", d.id).apply();
        View old = grub;
        if (ValueAnimator.areAnimatorsEnabled()) {
            View[] s = new View[1];
            s[0] = Grub.splash(this, d, () -> { drop(s[0]); if (grub == s[0]) grub = null; });
            grub = s[0];
            screen.addView(grub, Ui.MATCH, Ui.MATCH);
        } else grub = null;
        drop(old);
        desktop();
    }

    private void desktop() {
        batteries.clear();
        spaces = n -> {};
        space = 0;
        stage = null;
        overlay = null;
        kind = 0;
        shell.removeAllViews();
        root.setBackground(new Wall(distro));
        shell.addView(Shells.build(this), Ui.MATCH, Ui.MATCH);
        boolean floating = distro.layout == Distro.Layout.PLASMA, below = distro.layout == Distro.Layout.CINNAMON;
        topFill.setBackgroundColor(floating || below ? 0 : distro.panel);
        bottomFill.setBackgroundColor(below ? distro.panel : distro.layout == Distro.Layout.GNOME_SIDE ? 0xB3140A12 : 0);
    }

    void space(int n) {
        if (space != n) Ui.keyboard(root, false);
        space = n;
        spaces.accept(n);
    }

    // Morceaux de bureau

    @SuppressLint("ClickableViewAccessibility")
    FrameLayout stage() {
        stage = new FrameLayout(this);
        GestureDetector g = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public void onLongPress(MotionEvent e) { desktopMenu(e.getRawX(), e.getRawY()); }
            @Override public boolean onFling(MotionEvent a, MotionEvent b, float x, float y) {
                if (Math.abs(y) < Math.abs(x) || overlay != null) return false;
                if (y < 0) toggleApps(); else notifications();
                return true;
            }
        });
        stage.setOnTouchListener((v, e) -> g.onTouchEvent(e));
        return stage;
    }

    TextView time(String skeleton, float sp) {
        TextView t = Ui.clock(this, skeleton, sp, distro.font);
        if (sp > 40) t.setIncludeFontPadding(false);
        else if (sp < 16) {
            t.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
            t.setBackground(Ui.touch(null, Ui.dp(this, 14)));
            t.setOnClickListener(v -> notifications());
        }
        return t;
    }

    TextView battery() {
        TextView t = Ui.text(this, "", 13, Color.WHITE, distro.font);
        t.setGravity(Gravity.CENTER);
        t.setCompoundDrawablePadding(Ui.dp(this, 6));
        t.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 12), 0);
        t.setBackground(Ui.touch(null, Ui.dp(this, 14)));
        t.setOnClickListener(v -> notifications());
        batteries.add(t);
        show(t);
        return t;
    }

    private void show(TextView t) {
        Glyph g = new Glyph(Glyph.BATTERY, Color.WHITE, Ui.dp(this, 20));
        g.level = level;
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(g, null, null, null);
        t.setText(getString(R.string.percent, level));
        t.setContentDescription(getString(R.string.battery, level));
    }

    /** Pas d'API publique pour ça ; si le téléphone refuse, un glissé depuis le haut marche toujours. */
    @SuppressLint({"WrongConstant", "PrivateApi"})
    private void notifications() {
        try {
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(getSystemService("statusbar"));
        } catch (ReflectiveOperationException | RuntimeException e) {
            android.util.Log.i("Multiboot", "panneau de notifications inaccessible");
        }
    }

    // Ce qui s'ouvre par-dessus le bureau

    void toggleApps() {
        if (kind == APPS) { close(); return; }
        close();
        if (distro.layout == Distro.Layout.TILING) { space(1); return; }
        boolean gnome = distro.layout == Distro.Layout.GNOME_SIDE || distro.layout == Distro.Layout.GNOME_DASH;
        if (gnome) open(APPS, Shells.overview(this), 0);
        else open(APPS, Shells.menu(this), 8);
    }

    void openTerminal() {
        if (kind == TERMINAL) { close(); return; }
        close();
        if (distro.layout == Distro.Layout.TILING) { space(0); return; }
        LinearLayout w = Ui.column(this);
        GradientDrawable g = Ui.box(distro.termBg, Ui.dp(this, 10));
        g.setStroke(Math.max(1, Ui.dp(this, 1)), 0x33FFFFFF);
        w.setBackground(g);
        w.setClipToOutline(true);
        w.setClickable(true);
        FrameLayout bar = new FrameLayout(this);
        bar.setBackgroundColor(distro.surface | 0xFF000000);
        TextView title = Ui.text(this, getString(R.string.terminal), 14, Color.WHITE, distro.font);
        bar.addView(title, Ui.at(Ui.WRAP, Ui.WRAP, Gravity.CENTER));
        bar.addView(Ui.button(this, new Glyph(Glyph.CLOSE, Color.WHITE, Ui.dp(this, 22)), getString(R.string.close), v -> close()),
                Ui.at(Ui.dp(this, 48), Ui.dp(this, 44), Gravity.END));
        w.addView(bar, Ui.MATCH, Ui.dp(this, 44));
        TermView t = new TermView(this, term());
        w.addView(t, Ui.lp(Ui.MATCH, 0, 1));
        open(TERMINAL, w, 6);
        t.input.post(() -> Ui.keyboard(t.input, true));
    }

    private void open(int what, View v, int margin) {
        FrameLayout.LayoutParams p = Ui.at(Ui.MATCH, Ui.MATCH, Gravity.CENTER);
        int m = Ui.dp(this, margin);
        p.setMargins(m, m, m, m);
        // Sur une tablette, une fenêtre reste une fenêtre
        int wide = Ui.dp(this, 560);
        if (margin > 0 && stage.getWidth() > wide) {
            p.width = wide;
            p.gravity = what == APPS ? Gravity.START : Gravity.CENTER;
        }
        overlay = v;
        kind = what;
        stage.addView(v, p);
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        v.setAlpha(0);
        v.setTranslationY(Ui.dp(this, distro.layout == Distro.Layout.XFCE ? -16 : 24));
        v.animate().alpha(1).translationY(0).setDuration(180).setInterpolator(new android.view.animation.DecelerateInterpolator());
    }

    void close() {
        if (overlay == null) return;
        Ui.keyboard(root, false);
        drop(overlay);
        overlay = null;
        kind = 0;
    }

    private static void drop(View v) {
        if (v == null) return;
        v.animate().cancel();
        if (v.getParent() != null) ((FrameLayout) v.getParent()).removeView(v);
    }

    Term term() {
        if (session == null || session.d != distro) session = new Term(getApplicationContext(), distro, new Relay());
        relay = this;
        return session;
    }

    /** Le terminal gardé en mémoire parle toujours à l'écran du moment. */
    private static Home relay;
    private static final class Relay implements Term.Host {
        @Override public void launch(Apps.App a) { if (relay != null) relay.launch(a); }
        @Override public void uninstall(Apps.App a) { if (relay != null) relay.uninstall(a); }
        @Override public void store(String q) { if (relay != null) relay.store(q); }
        @Override public void grub() { if (relay != null) relay.grub(); }
        @Override public void exit() { if (relay != null) relay.exit(); }
        @Override public void linux() { if (relay != null) relay.linux(); }
    }

    @Override protected void onDestroy() {
        if (relay == this) relay = null;
        linux.end();
        super.onDestroy();
    }

    @Override public void exit() {
        session = null;
        if (distro.layout == Distro.Layout.TILING) desktop(); else close();
    }

    // La vraie distribution, dans Termux

    FrameLayout root() { return root; }

    @Override public void linux() { closeMenu(); linux.tap(); }

    void linuxGuide() {
        closeGuide();
        if (distro == null || grub != null) return;
        Ui.keyboard(root, false);
        FrameLayout back = new FrameLayout(this);
        back.setBackgroundColor(0x99000000);
        back.setOnClickListener(v -> closeGuide());
        int m = Ui.dp(this, 14);
        back.setPadding(m, m, m, m);
        int wide = Ui.dp(this, 480);
        back.addView(linux.guide(), Ui.at(root.getWidth() > wide ? wide : Ui.MATCH, Ui.WRAP, Gravity.CENTER));
        guide = back;
        screen.addView(back, Ui.MATCH, Ui.MATCH);
    }

    void closeGuide() {
        drop(guide);
        guide = null;
    }

    @Override public void onRequestPermissionsResult(int request, String[] names, int[] results) {
        if (request == Linux.REQUEST) linux.answered();
    }

    // Menus contextuels

    void desktopMenu(View anchor) {
        int[] at = new int[2];
        anchor.getLocationInWindow(at);
        desktopMenu(at[0], at[1] + anchor.getHeight());
    }

    private void desktopMenu(float x, float y) {
        List<Object[]> l = new ArrayList<>();
        l.add(new Object[]{getString(R.string.change), (Runnable) this::grub});
        l.add(new Object[]{getString(R.string.all_apps), (Runnable) () -> { if (kind != APPS) toggleApps(); }});
        l.add(new Object[]{getString(R.string.terminal), (Runnable) () -> { if (kind != TERMINAL) openTerminal(); }});
        l.add(new Object[]{getString(R.string.l_title, Linux.real(distro).label), (Runnable) this::linux});
        if (!isDefault()) l.add(new Object[]{getString(R.string.grub_default), (Runnable) this::askDefault});
        l.add(new Object[]{getString(R.string.grub_android), (Runnable) this::androidSettings});
        popup(l, x, y);
    }

    void appMenu(Apps.App a, View anchor) {
        List<Object[]> l = new ArrayList<>();
        for (ShortcutInfo s : shortcuts(a)) {
            CharSequence name = s.getShortLabel();
            if (name != null) l.add(new Object[]{name.toString(), (Runnable) () -> start(() ->
                    getSystemService(LauncherApps.class).startShortcut(s, null, null))});
        }
        boolean pinned = Apps.pinned(a);
        l.add(new Object[]{getString(pinned ? R.string.unpin : R.string.pin), (Runnable) () -> Apps.pin(a, !pinned)});
        l.add(new Object[]{getString(R.string.info), (Runnable) () -> start(() ->
                getSystemService(LauncherApps.class).startAppDetailsActivity(a.name, a.user, null, null))});
        if (!a.system) l.add(new Object[]{getString(R.string.uninstall), (Runnable) () -> uninstall(a)});
        int[] at = new int[2];
        anchor.getLocationInWindow(at);
        popup(l, at[0] + anchor.getWidth() / 2f, at[1] + anchor.getHeight() * .8f);
    }

    /** Raccourcis de l'appli ; Android ne les donne qu'à l'écran d'accueil par défaut. */
    private List<ShortcutInfo> shortcuts(Apps.App a) {
        try {
            LauncherApps s = getSystemService(LauncherApps.class);
            if (!s.hasShortcutHostPermission()) return Collections.emptyList();
            LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery().setPackage(a.name.getPackageName()).setActivity(a.name)
                    .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST);
            List<ShortcutInfo> l = s.getShortcuts(q, a.user);
            return l == null ? Collections.emptyList() : l.subList(0, Math.min(4, l.size()));
        } catch (RuntimeException e) {
            // Profil verrouillé ou en pause
            return Collections.emptyList();
        }
    }

    private void popup(List<Object[]> items, float x, float y) {
        closeMenu();
        FrameLayout back = new FrameLayout(this);
        back.setOnClickListener(v -> closeMenu());
        LinearLayout l = Ui.column(this);
        l.setClickable(true);
        float r = Ui.dp(this, distro.layout == Distro.Layout.XFCE || distro.layout == Distro.Layout.TILING ? 5 : 12);
        GradientDrawable g = Ui.box(distro.surface | 0xFF000000, r);
        g.setStroke(Math.max(1, Ui.dp(this, 1)), distro.layout == Distro.Layout.TILING ? distro.accent : 0x33FFFFFF);
        l.setBackground(g);
        l.setElevation(Ui.dp(this, 8));
        int pad = Ui.dp(this, 5);
        l.setPadding(pad, pad, pad, pad);
        for (Object[] i : items) {
            TextView t = Ui.text(this, (String) i[0], 15, Color.WHITE, distro.font);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 18), 0);
            t.setBackground(Ui.touch(null, Ui.dp(this, 7)));
            t.setOnClickListener(v -> { closeMenu(); ((Runnable) i[1]).run(); });
            l.addView(t, Ui.MATCH, Ui.dp(this, 48));
        }
        // Mesuré d'abord, pour tenir entier à l'écran
        l.measure(View.MeasureSpec.makeMeasureSpec(Ui.dp(this, 280), View.MeasureSpec.AT_MOST), 0);
        Rect in = new Rect(screen.getPaddingLeft(), screen.getPaddingTop(), root.getWidth() - screen.getPaddingRight(), root.getHeight() - screen.getPaddingBottom());
        int edge = Ui.dp(this, 8);
        FrameLayout.LayoutParams p = Ui.at(l.getMeasuredWidth(), Ui.WRAP, Gravity.TOP | Gravity.START);
        p.leftMargin = Math.max(in.left + edge, Math.min((int) x, in.right - edge - l.getMeasuredWidth()));
        p.topMargin = Math.max(in.top + edge, Math.min((int) y, in.bottom - edge - l.getMeasuredHeight()));
        back.addView(l, p);
        menu = back;
        root.addView(back, Ui.MATCH, Ui.MATCH);
    }

    private void closeMenu() {
        drop(menu);
        menu = null;
    }

    // Vers le reste du téléphone

    @Override public void launch(Apps.App a) {
        if (Apps.open(a)) { closeMenu(); if (kind == APPS) close(); }
        else sorry();
    }

    private void sorry() { Toast.makeText(this, R.string.cant_open, Toast.LENGTH_SHORT).show(); }

    void start(Runnable r) {
        try {
            r.run();
        } catch (ActivityNotFoundException | SecurityException | IllegalStateException e) {
            sorry();
        }
    }

    @Override public void uninstall(Apps.App a) {
        start(() -> startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.name.getPackageName())).putExtra(Intent.EXTRA_USER, a.user)));
    }

    /** Cherche dans le magasin du téléphone, quel qu'il soit. */
    @Override public void store(String query) {
        start(() -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(query) + "&c=apps")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
    }

    void androidSettings() {
        closeMenu();
        start(() -> startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
    }

    boolean isDefault() {
        ResolveInfo r = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
    }

    @SuppressWarnings("deprecation")
    void askDefault() {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager m = getSystemService(RoleManager.class);
            if (m != null && m.isRoleAvailable(RoleManager.ROLE_HOME)) {
                asked = SystemClock.elapsedRealtime();
                start(() -> startActivityForResult(m.createRequestRoleIntent(RoleManager.ROLE_HOME), 1));
                return;
            }
        }
        start(() -> startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)));
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        // Après deux refus, Android répond non sans rien afficher : on ouvre alors ses réglages.
        if (result != RESULT_OK && SystemClock.elapsedRealtime() - asked < 400) start(() -> startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)));
    }

    @Override protected void onResume() {
        super.onResume();
        // Le choix « écran d'accueil » disparaît une fois fait
        if (grub instanceof android.widget.ScrollView) grub();
        // Termux vient peut-être d'être installé
        if (guide != null) linuxGuide();
    }
}

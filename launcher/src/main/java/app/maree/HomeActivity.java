package app.maree;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.UserHandle;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.util.SizeF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** L'écran d'accueil. */
public final class HomeActivity extends Activity implements Apps.Watcher, Workspace.Host, Root.Host, FolderPanel.Host, Drawer.Host {
    private static final int HOST = 1024, BIND = 1, SETUP = 2;
    /** Au-delà, on considère que l'appli ne s'ouvrira pas. */
    private static final long PATIENCE = 6000;

    Root root;
    Workspace home;
    Drawer drawer;
    FolderPanel folder;
    CoverView cover;
    Board board;
    private LinearLayout bar;
    private Popup popup;
    private TileView gone;
    private Falling gravity;
    SidePanel side;
    private Swirl swirl;
    private int blurred;
    private Sheet sheet;
    private boolean editing, resumed, stopped, left, aside, ready;
    private int seen, top, bottom;
    private float drawerAt, folderAt, coverAt;
    private AppWidgetHost widgets;
    private AppWidgetManager manager;
    private int pending = -1;
    private AppWidgetProviderInfo pendingInfo;
    private LauncherApps launcher;
    private Handler starter;
    private final Runnable late = this::late;

    private final LauncherApps.Callback changes = new LauncherApps.Callback() {
        @Override public void onPackageRemoved(String p, UserHandle u) {
            for (String k : board.keys()) if (k.startsWith(p + "/")) board.remove(k);
            board.trim();
            keep();
            Apps.load(HomeActivity.this);
        }
        @Override public void onPackageAdded(String p, UserHandle u) { Apps.load(HomeActivity.this); }
        @Override public void onPackageChanged(String p, UserHandle u) {
            // L'icône a pu changer avec la mise à jour.
            for (App a : Apps.all) if (a.pkg().equals(p)) a.splash = 0;
            Apps.load(HomeActivity.this);
        }
        @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { Apps.load(HomeActivity.this); }
        @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { Apps.load(HomeActivity.this); }
    };

    private final BroadcastReceiver clock = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { tick(); }
    };

    private final BroadcastReceiver unlock = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { 
            if (!resumed || cover.shown() || drawer.shown() || gravity != null) return;
            home.enter();
            splash(home.getWidth() / 2f, home.getHeight(), 1);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Apps.open(this);
        WidgetBox.frozen = false;
        launcher = getSystemService(LauncherApps.class);
        manager = AppWidgetManager.getInstance(this);
        widgets = new AppWidgetHost(getApplicationContext(), HOST);
        HandlerThread t = new HandlerThread("ouverture", Process.THREAD_PRIORITY_DISPLAY);
        t.start();
        starter = new Handler(t.getLooper());
        board = read();

        root = new Root(this, this);
        home = new Workspace(this, this);
        root.home(home);
        root.addView(home, new FrameLayout.LayoutParams(-1, -1));
        bar();
        side = new SidePanel(this, new SidePanel.Host() {
            @Override public boolean panelAllowed() { return ready && !editing && !cover.shown() && gravity == null && popup == null; }

            @Override public void picked(App a, RectF from) {
                if (!Prefs.on("floating") || !floating(a, from)) launch(a, from, null);
            }
        });
        root.addView(side, new FrameLayout.LayoutParams(-1, -1));
        folder = new FolderPanel(this, this);
        root.addView(folder, new FrameLayout.LayoutParams(-1, -1));
        drawer = new Drawer(this, this);
        root.addView(drawer, new FrameLayout.LayoutParams(-1, -1));
        cover = new CoverView(this, v -> {
            coverAt = v;
            deep();
        });
        // Toujours au-dessus, même des menus.
        cover.setElevation(Ui.dp(40));
        cover.setOutlineProvider(null);
        root.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            top = i.getSystemWindowInsetTop();
            bottom = i.getStableInsetBottom();
            root.top(top);
            home.top = top;
            home.bottom = bottom;
            home.requestLayout();
            drawer.dress(top, bottom);
            bar.setPadding(Ui.px(8), Ui.px(8), Ui.px(8), Ui.px(14) + bottom);
            return i;
        });
        Apps.watcher = this;
        launcher.registerCallback(changes);
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(clock, f);
        registerReceiver(unlock, new IntentFilter(Intent.ACTION_USER_PRESENT));
        seen = Prefs.version;
        dress();
        Apps.load(this);
        if (!Apps.all.isEmpty()) apps();
        if (b == null) mood(getIntent());
    }

    @Override protected void onDestroy() {
        launcher.unregisterCallback(changes);
        unregisterReceiver(clock);
        unregisterReceiver(unlock);
        if (Apps.watcher == this) Apps.watcher = null;
        starter.getLooper().quitSafely();
        super.onDestroy();
    }

    @Override protected void onStart() {
        super.onStart();
        try {
            widgets.startListening();
        } catch (RuntimeException e) {
            // Un widget trop lourd ne doit pas empêcher l'accueil de s'afficher.
        }
        if (seen != Prefs.version) renew();
        else Frost.look(this, home::refresh);
        tick();
    }

    @Override protected void onStop() {
        super.onStop();
        stopped = true;
        side.drop();
        if (swirl != null) swirl.finish();
        root.removeCallbacks(late);
        root.cancel();
        if (gravity != null) gravity.finish(false);
        Ripple.stop();
        if (popup != null) popup.close();
        // On ne voit plus l'accueil : tout se range sans animation.
        drawer.drop();
        folder.close(false);
        try {
            widgets.stopListening();
        } catch (RuntimeException e) {
            // Déjà arrêté
        }
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (aside && stopped) {
            cover.step(false);
            left = true;
        } else if (aside) cover.drop();
        aside = false;
        if (left) back();
        else if (stopped && ready && !cover.shown()) home.enter();
        left = stopped = false;
        stir();
    }

    @Override protected void onPause() {
        super.onPause();
        resumed = false;
        left = cover.shown() && !aside;
        cover.rest();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.hasExtra("mood")) {
            close();
            mood(i);
            return;
        }
        if (!Intent.ACTION_MAIN.equals(i.getAction())) return;
        // Sécurité : rien d'invisible ne reste devant l'accueil.
        if (!drawer.shown()) drawer.drop();
        // Bouton accueil alors qu'on y est déjà : retour à la première page.
        if (!stopped && !cover.shown()) {
            boolean busy = close();
            if (!busy) home.go(Prefs.i("homePage"), true);
        } else if (cover.shown() && resumed) back();
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        // Jour ou nuit : les applis changent aussi de couleur de démarrage.
        for (App a : Apps.all) a.splash = 0;
        Prefs.version++;
        if (!stopped) renew();
    }

    @SuppressLint("MissingSuperCall")
    @Override public void onBackPressed() {
        if (cover.shown()) back();
        else close();
    }

    /** Ferme ce qui est ouvert ; faux si rien ne l'était. */
    private boolean close() {
        if (gravity != null) gravity.finish(true);
        else if (side.shown()) side.close();
        else if (popup != null) popup.close();
        else if (sheet != null && sheet.getParent() != null) sheet.close();
        else if (folder.shown()) folder.close(true);
        else if (drawer.shown()) drawer.hide();
        else if (editing) edit();
        else return false;
        return true;
    }

    // --- Disposition ---

    private Board read() {
        Board b = null;
        try {
            String s = getSharedPreferences("board", MODE_PRIVATE).getString("board", null);
            if (s != null) b = Board.load(new org.json.JSONObject(s));
        } catch (org.json.JSONException | RuntimeException e) {
            // Disposition illisible : on repart de celle d'origine.
        }
        if (b == null) b = new Board(Prefs.i("cols"), Prefs.i("rows"), Prefs.i("dock"));
        b.fit(Prefs.i("cols"), Prefs.i("rows"), Prefs.i("dock"));
        return b;
    }

    void keep() {
        try {
            getSharedPreferences("board", MODE_PRIVATE).edit().putString("board", board.save().toString()).apply();
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Première fois : une horloge, un grand dossier, quelques applis et le dock. */
    private void first() {
        Item c = Item.of(Item.CLOCK, board.cols, 2);
        board.add(c, 0);
        List<String> dock = new ArrayList<>();
        Intent[] want = {new Intent(Intent.ACTION_DIAL), new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org")), new Intent("android.media.action.STILL_IMAGE_CAMERA")};
        for (Intent i : want) {
            android.content.ComponentName n = i.resolveActivity(getPackageManager());
            if (n == null) continue;
            for (App a : Apps.all) if (a.mine && a.pkg().equals(n.getPackageName()) && !dock.contains(a.key)) {
                dock.add(a.key);
                break;
            }
        }
        List<App> rest = new ArrayList<>();
        for (App a : Apps.all) if (!dock.contains(a.key) && !a.pkg().equals(getPackageName())) rest.add(a);
        while (dock.size() < board.dock && !rest.isEmpty()) dock.add(rest.remove(0).key);
        for (int n = 0; n < Math.min(board.dock, dock.size()); n++) board.drop(Item.app(dock.get(n)), Board.DOCK, n, 0);
        // Le reste, sauf ce que le grand dossier rassemble : les applis du téléphone lui-même.
        Item big = Item.of(Item.FOLDER, 2, 2);
        big.title = Ui.t("Outils", "Tools");
        for (App a : new ArrayList<>(rest)) {
            boolean system = a.info != null && (a.info.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
            if (system && big.in.size() < 9 && rest.size() > 6) {
                big.in.add(a.key);
                rest.remove(a);
            }
        }
        if (big.in.size() > 1) board.add(big, 0);
        else for (String k : big.in) board.add(Item.app(k), 0);
        int room = board.cols * (board.rows - 3);
        for (App a : rest) if (room-- > 0) board.add(Item.app(a.key), 0);
    }

    @Override public void apps() {
        boolean fresh = board.items.isEmpty() && !Apps.all.isEmpty();
        if (fresh) first();
        // Retire ce qui n'est plus installé, sans toucher à ce qui est seulement indisponible.
        for (String k : board.keys()) if (!Apps.by.containsKey(k) && !k.contains("#") && !installed(k.split("/")[0])) board.remove(k);
        if (Prefs.on("allOnHome")) {
            java.util.Set<String> has = board.keys();
            for (App a : Apps.all) if (!has.contains(a.key) && !Apps.hidden(a)) board.add(Item.app(a.key), fresh ? 0 : 1);
        }
        keep();
        home.sync(board);
        drawer.fill();
        if (!ready) {
            ready = true;
            side.invalidate();
            home.go(Prefs.i("homePage"), false);
            home.post(home::enter);
            root.postDelayed(this::offer, 1500);
        }
    }

    private boolean installed(String pkg) {
        try {
            getPackageManager().getApplicationInfo(pkg, 0);
            return true;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    @Override public void icons() {
        home.refresh();
        drawer.refresh();
    }

    /** Un réglage a changé : tout se remet en place. */
    private void renew() {
        seen = Prefs.version;
        if (gravity != null) gravity.finish(false);
        board = read();
        home.clear();
        dress();
        if (ready) {
            Apps.restyle(this);
            apps();
        }
    }

    private void dress() {
        int ink = 0xFFFFFFFF, want = Prefs.i("labelColor");
        if (want == 2) ink = 0xFF14181A;
        else if (want == 3) ink = Ui.blend(Ui.accent(this), Color.WHITE, .55f);
        else if (want == 0 && Build.VERSION.SDK_INT >= 31) try {
            WallpaperColors w = WallpaperManager.getInstance(this).getWallpaperColors(WallpaperManager.FLAG_SYSTEM);
            if (w != null && (w.getColorHints() & WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0) ink = 0xFF14181A;
        } catch (RuntimeException e) {
            // Couleurs inconnues : le blanc avec son ombre va partout.
        }
        home.ink = ink;
        side.claim();
        if (Prefs.on("statusBar")) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        drawer.dress(top, bottom);
        bars();
        home.requestLayout();
        Frost.look(this, home::refresh);
    }

    /** Icônes de la barre d'état claires ou sombres selon ce qu'il y a dessous. */
    private void bars() {
        boolean light = drawerAt > .5f ? Prefs.i("drawerAlpha") >= 45 && !Ui.dark(this) : home.ink != 0xFFFFFFFF;
        int f = root.getSystemUiVisibility(), l = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        int now = light ? f | l : f & ~l;
        if (now != f) root.setSystemUiVisibility(now);
    }

    private void tick() {
        if (board == null) return;
        for (Item i : board.items) if (i.type == Item.CLOCK && home.view(i) != null) home.view(i).invalidate();
    }

    // --- Vues de l'accueil ---

    @Override public View view(Item i) {
        if (i.type == Item.WIDGET) return widget(i);
        if (i.type == Item.CLOCK) {
            ClockView c = new ClockView(this);
            c.key = i.key;
            c.setOnClickListener(v -> {
                if (editing) menu(v, i);
                else if (i.key.equals("battery")) go(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY));
                else if (i.key.equals("date") || i.key.equals("day")) go(new Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/" + System.currentTimeMillis())));
                else go(new Intent(AlarmClock.ACTION_SHOW_ALARMS));
            });
            c.setOnLongClickListener(v -> hold(v, i, null, false));
            return c;
        }
        TileView v = new TileView(this, i);
        v.setOnClickListener(x -> tap(v));
        v.setOnLongClickListener(x -> hold(v, v.item, null, false));
        return v;
    }

    @Override public void refresh(View v, Item i) {
        if (v instanceof ClockView) {
            ((ClockView) v).ink = home.ink;
            ((ClockView) v).key = i.key;
            ((ClockView) v).lean = i.y == 0 ? 1 : 0;
            v.invalidate();
        }
        if (!(v instanceof TileView)) return;
        TileView t = (TileView) v;
        t.item = i;
        t.ink = home.ink;
        t.label = i.page != Board.DOCK && Prefs.on("labels");
        t.refresh();
    }

    /** Le tiroir a noté un choix lui-même : rien à remettre en place. */
    @Override public void noted() { seen = Prefs.version; }

    /** Tuiles du tiroir et des dossiers. */
    @Override public void bind(TileView v) { bind(v, null); }

    @Override public void bind(TileView v, Item inside) {
        v.setOnClickListener(x -> tap(v));
        v.setOnLongClickListener(x -> hold(v, v.item, inside, inside == null));
        v.refresh();
    }

    private void tap(TileView v) {
        if (v.item.type == Item.FOLDER) {
            RectF where = new RectF();
            String direct = editing ? null : v.direct(where);
            App a = direct == null ? null : Apps.by.get(direct);
            if (a != null) launch(a, Ui.inside(v, where, root), v);
            else folder.open(v, Ui.inside(v, v.iconBox(), root));
        } else if (editing && !drawer.shown() && !folder.shown()) menu(v, v.item);
        else if (v.app() != null) launch(v.app(), Ui.inside(v, v.iconBox(), root), v);
        else say(Ui.t("Appli indisponible pour l'instant", "App unavailable right now"));
    }

    private boolean hold(View v, Item i, Item from, boolean fresh) {
        if (cover.shown() || root.dragging()) return false;
        Ui.tick(v, true);
        if (!Prefs.on("locked")) {
            Root.Drag d = new Root.Drag();
            d.from = v;
            d.folder = from;
            d.fresh = fresh;
            d.item = fresh || from != null ? Item.app(i.key) : i;
            root.arm(d);
        }
        if (!editing) menu(v, i);
        return true;
    }

    // --- Ouverture des applis ---

    /**
     * L'écran se couvre d'abord, l'appli démarre ensuite, sur un autre fil. Le démarrage d'une appli occupe le
     * téléphone entier : le lancer en même temps que l'animation la ferait saccader.
     */
    void launch(App a, RectF from, TileView tile) {
        if (cover.shown() || a.info == null) return;
        Apps.used(a);
        Rect bounds = new Rect(Math.round(from.left), Math.round(from.top), Math.round(from.right), Math.round(from.bottom));
        root.removeCallbacks(late);
        if (Prefs.i("open") == Opening.NONE || !Ui.motion()) {
            starter.post(() -> start(a, bounds, false));
            return;
        }
        int want = Prefs.i("cover");
        int color = want == 1 ? a.color : want == 2 ? Ui.accent(this) : a.splash != 0 ? a.splash : a.color;
        away(tile, a);
        cover.open(a, from, round(from), color, a.icon, () -> {
            starter.post(() -> start(a, bounds, true));
            root.postDelayed(late, PATIENCE);
        });
        // Sur le fil des ouvertures : prioritaire, et terminé avant que l'appli ne démarre.
        if (want == 0 && a.splash == 0) starter.post(() -> {
            int c = Apps.splash(this, a);
            Apps.main.post(() -> { if (cover.app == a) cover.color(c); });
        });
        Apps.work.execute(() -> {
            Bitmap big = Icons.large(this, a, Math.round(CoverView.big()));
            Apps.main.post(() -> {
                if (cover.app == a) cover.icon(big);
            });
        });
    }

    /** Le téléphone accepte-t-il les applis en fenêtre ? */
    static boolean windows(Context c) {
        return c.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
                || android.provider.Settings.Global.getInt(c.getContentResolver(), "enable_freeform_support", 0) != 0;
    }

    /** Ouvre l'appli dans une petite fenêtre au-dessus de l'accueil ; faux si le téléphone ne sait pas le faire. */
    private boolean floating(App a, RectF from) {
        if (a.info == null || !windows(this)) return false;
        int w = root.getWidth(), h = root.getHeight();
        Rect r = new Rect(Math.round(w * .11f), Math.round(h * .16f), Math.round(w * .89f), Math.round(h * .74f));
        ActivityOptions o = ActivityOptions.makeBasic();
        o.setLaunchBounds(r);
        Bundle b = o.toBundle();
        // 5 : fenêtre libre. Sans effet là où Android l'ignore.
        b.putInt("android.activity.windowingMode", 5);
        try {
            launcher.startMainActivity(a.info.getComponentName(), a.info.getUser(), r, b);
            Apps.used(a);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static float round(RectF r) { return r.width() * (Prefs.i("shape") == 0 ? .5f * Prefs.i("radius") / 100f : .5f); }

    private void start(App a, Rect from, boolean covered) {
        try {
            ActivityOptions o = ActivityOptions.makeCustomAnimation(this, R.anim.app_in, R.anim.hold);
            Bundle b = o.toBundle();
            // Le logo est déjà à l'écran : Android ne montre que la couleur, sinon on le verrait deux fois. 0 : sans logo, 1 : avec.
            if (Build.VERSION.SDK_INT >= 31) b.putInt("android.activity.splashScreenStyle", covered ? 0 : 1);
            launcher.startMainActivity(a.info.getComponentName(), a.info.getUser(), from, b);
        } catch (RuntimeException e) {
            Apps.main.post(() -> {
                say(Ui.t("Impossible d'ouvrir " + a.label, "Can't open " + a.label));
                back();
            });
        }
    }

    /** L'appli n'est jamais apparue : on rend la main au lieu de laisser l'écran couvert. */
    private void late() {
        if (stopped || !cover.shown()) return;
        if (!resumed) {
            // Quelque chose est devant : une petite fenêtre, ou une appli très lente qui se fermera ici plus tard.
            away(null, null);
            cover.step(true);
            aside = true;
            return;
        }
        String name = cover.app == null ? "" : cover.app.label;
        say(Ui.t(name + " ne répond pas", name + " isn't responding"));
        back();
    }

    /** Referme la couverture vers l'icône, là où elle se trouve maintenant. */
    private void back() {
        root.removeCallbacks(late);
        if (!cover.shown()) return;
        if (!Prefs.on("closing")) {
            cover.drop();
            away(null, null);
            return;
        }
        away(null, null);
        RectF to = cover.app == null ? null : find(cover.app);
        cover.close(to, to == null ? 0 : round(to), () -> {
            away(null, null);
            // L'icône retombe dans l'eau.
            if (to != null) splash(to.centerX(), to.centerY(), .8f);
        });
    }

    /** Une onde sur l'accueil, et sur le fond d'écran s'il est vivant. */
    @Override public void splash(float x, float y, float power) {
        Ripple.go(home, x, y, power);
        try {
            if (root.getWindowToken() != null) WallpaperManager.getInstance(this).sendWallpaperCommand(root.getWindowToken(), WallpaperManager.COMMAND_TAP, Math.round(x), Math.round(y), 0, null);
        } catch (RuntimeException e) {
            // Fond d'écran qui ne répond pas aux gestes
        }
    }

    @Override public void landed(float x, float y) { splash(x, y, .5f); }

    void gravity() {
        if (gravity != null || !ready || !Ui.motion() || editing || drawer.shown() || folder.shown()) return;
        Ripple.stop();
        gravity = new Falling(this, home, top, bottom, () -> {
            Falling g = gravity;
            gravity = null;
            root.post(() -> root.removeView(g));
        });
        root.addView(gravity, new FrameLayout.LayoutParams(-1, -1));
        say(Ui.t("Penche le téléphone, pousse les icônes, touche pour ranger", "Tilt the phone, push the icons, tap to tidy up"));
    }

    private void stir() {
        if (board != null) for (Item i : board.items) if (i.type == Item.CLOCK && home.view(i) != null) ((ClockView) home.view(i)).stir();
    }

    private void away(TileView t, App a) {
        if (gone != null) gone.away(null);
        gone = t;
        if (t != null) t.away(a.key);
    }

    /** Place de l'appli sur l'accueil ; sa tuile se vide en attendant l'icône. */
    private RectF find(App a) {
        if (drawer.shown() || folder.shown() || home.pages.isEmpty()) return null;
        for (PageView p : new PageView[]{home.current(), home.dock}) for (int n = 0; n < p.getChildCount(); n++) {
            if (!(p.getChildAt(n) instanceof TileView)) continue;
            TileView t = (TileView) p.getChildAt(n);
            RectF in = t.item.type == Item.FOLDER ? t.item.in.contains(a.key) ? t.boxOf(a.key) : null : t.item.key.equals(a.key) ? t.iconBox() : null;
            if (in == null) continue;
            // Place au repos, sans le recul de l'accueil pendant l'animation.
            in.offset(t.getLeft() + p.getLeft(), t.getTop() + p.getTop());
            away(t, a);
            return in;
        }
        return null;
    }

    private void go(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            failed();
        }
    }

    @Override public void failed() { say(Ui.t("Aucune appli pour ça sur ce téléphone", "No app for that on this phone")); }

    void say(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    /** L'accueil recule quand quelque chose passe devant. */
    @Override public void depth(float t) {
        drawerAt = t;
        deep();
    }

    @Override public void folderDepth(float t) {
        folderAt = t;
        deep();
    }

    private void deep() {
        float a = Math.max(drawerAt, coverAt), all = Math.max(a, folderAt * .6f), s = 1 - .1f * all;
        home.setScaleX(s);
        home.setScaleY(s);
        home.setAlpha(1 - Ui.span(drawerAt, 0, .6f) - folderAt * (1 - drawerAt));
        // Rien à dessiner sous un tiroir ou une couverture pleine.
        home.setVisibility(drawerAt > .98f || coverAt > .995f ? View.INVISIBLE : View.VISIBLE);
        bars();
        blur(Math.max(drawerAt, folderAt));
    }

    /** Floute le fond d'écran derrière le tiroir et les dossiers. Par paliers : chaque changement coûte une mise en page. */
    private void blur(float t) {
        if (Build.VERSION.SDK_INT < 31) return;
        int step = Ui.blurs(this) ? Math.round(Ui.clamp(t) * 4) : 0;
        if (step == blurred) return;
        blurred = step;
        WindowManager.LayoutParams l = getWindow().getAttributes();
        l.setBlurBehindRadius(Ui.px(9) * step);
        if (step > 0) l.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
        else l.flags &= ~WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
        getWindow().setAttributes(l);
    }

    @Override public void renamed() {
        keep();
        home.refresh();
    }

    @Override public void closed(TileView t) {
        folderAt = 0;
        deep();
    }

    // --- Gestes ---

    @Override public void pull(float dy) { drawer.pull(dy); }

    @Override public void pulled(float v) { drawer.pulled(v); }

    @Override public boolean editing() { return editing; }

    @Override public void page(int p) {
        try {
            WallpaperManager w = WallpaperManager.getInstance(this);
            int n = home.pages.size();
            w.setWallpaperOffsetSteps(n > 1 ? 1f / (n - 1) : 1, 1);
            if (root.getWindowToken() != null) w.setWallpaperOffsets(root.getWindowToken(), n > 1 ? p / (float) (n - 1) : .5f, .5f);
        } catch (RuntimeException e) {
            // Certains fonds animés le refusent.
        }
    }

    static String[] gestures() {
        return new String[]{Ui.t("Rien", "Nothing"), Ui.t("Tiroir", "App drawer"), Ui.t("Recherche", "Search"), Ui.t("Notifications", "Notifications"),
                Ui.t("Organiser", "Edit home"), Ui.t("Réglages de Marée", "Marée settings"), Ui.t("Gravité", "Gravity")};
    }

    @Override public void gesture(int action) {
        if (cover.shown()) return;
        switch (action) {
            case 1: drawer.show(false); break;
            case 2: drawer.show(true); break;
            case 3: shade(); break;
            case 4: if (!editing) edit(); break;
            case 5: settings(null); break;
            case 6: gravity(); break;
            default:
        }
    }

    @SuppressLint({"WrongConstant", "PrivateApi"})
    private void shade() {
        try {
            Object s = getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(s);
        } catch (ReflectiveOperationException | RuntimeException e) {
            say(Ui.t("Ton téléphone n'autorise pas ce geste", "Your phone doesn't allow this gesture"));
        }
    }

    // --- Organisation de l'accueil ---

    private void bar() {
        bar = new LinearLayout(this);
        bar.setVisibility(View.GONE);
        Object[][] all = {{Ui.t("Widgets", "Widgets"), R.drawable.ic_widget, (Runnable) this::pick}, {Ui.t("Fonds", "Wallpapers"), R.drawable.ic_wall, (Runnable) this::walls},
                {Ui.t("Icônes", "Icons"), R.drawable.ic_shape, (Runnable) () -> settings("icons")}, {Ui.t("Effets", "Effects"), R.drawable.ic_wave, (Runnable) () -> settings("motion")},
                {Ui.t("Réglages", "Settings"), R.drawable.ic_tune, (Runnable) () -> settings(null)}};
        for (Object[] x : all) {
            TextView t = new TextView(this);
            t.setText((String) x[0]);
            t.setTextColor(Color.WHITE);
            t.setTextSize(12);
            t.setMaxLines(1);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.px(10), 0, Ui.px(10));
            Drawable d = getDrawable((int) x[1]);
            d.setBounds(0, 0, Ui.px(26), Ui.px(26));
            t.setCompoundDrawables(null, d, null, null);
            t.setCompoundDrawablePadding(Ui.px(7));
            t.setBackground(Ui.touch(this, 0, 20));
            t.setOnClickListener(v -> ((Runnable) x[2]).run());
            bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    }

    private void settings(String part) { startActivity(new Intent(this, SettingsActivity.class).putExtra("part", part).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }

    /** Entre ou sort du mode organisation. */
    @Override public void edit() {
        editing = !editing;
        WidgetBox.frozen = editing;
        home.edit(editing);
        side.invalidate();
        bar.animate().cancel();
        if (editing) {
            bar.setVisibility(View.VISIBLE);
            bar.setTranslationY(Ui.dp(160));
            bar.setAlpha(1);
            for (int i = 0; i < bar.getChildCount(); i++) {
                View v = bar.getChildAt(i);
                if (!Ui.motion()) continue;
                v.setTranslationY(Ui.dp(50));
                v.animate().translationY(0).setStartDelay(Ui.time(40 * i)).setDuration(Ui.time(420)).setInterpolator(Ui.TIDE);
            }
            bar.animate().translationY(0).setDuration(Ui.time(320)).setInterpolator(Ui.TIDE).withEndAction(null);
        } else bar.animate().translationY(Ui.dp(160)).alpha(0).setDuration(Ui.time(220)).withEndAction(() -> bar.setVisibility(View.GONE));
    }

    private Sheet sheet(String title, View body, int height) {
        sheet = new Sheet(this, title, body, height, bottom);
        sheet.show(root);
        return sheet;
    }

    /** Ouvre l'aperçu d'Android pour le fond vivant : lui seul peut le poser. */
    static void living(Activity a) {
        try {
            a.startActivity(new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                    new android.content.ComponentName(a, SeaWallpaper.class)));
        } catch (RuntimeException e) {
            Toast.makeText(a, Ui.t("Ton téléphone n'accepte pas les fonds vivants", "Your phone doesn't support live wallpapers"), Toast.LENGTH_SHORT).show();
        }
    }

    /** Une ambiance choisie dans les réglages : son fond d'écran arrive ici, sous les icônes. */
    private void mood(Intent i) {
        int n = i.getIntExtra("mood", -1);
        i.removeExtra("mood");
        if (n >= 0 && n < Moods.count()) root.postDelayed(() -> wear(n), 200);
    }

    private void wear(int n) {
        if (isDestroyed()) return;
        if (!ready) {
            root.postDelayed(() -> wear(n), 200);
            return;
        }
        if (seen != Prefs.version) renew();
        arrange(Moods.cards(n));
        home.go(0, false);
        wall(Moods.wall(n));
    }

    /** Pose les cartes en haut de la première page ; ce qui s'y trouvait se décale, rien ne se perd. */
    void arrange(String... cards) {
        boolean had = false;
        for (Item i : board.items) had |= i.type == Item.CLOCK && !i.key.isEmpty();
        if (cards.length == 0 && !had) return;
        List<Item> put = new ArrayList<>();
        int x = 0, y = 0;
        for (String k : cards) {
            Item i = Item.card(k);
            i.w = Math.min(i.w, board.cols);
            if (x + i.w > board.cols) {
                x = 0;
                y += 2;
            }
            if (y + 2 > board.rows) break;
            i.x = x;
            i.y = y;
            x += i.w;
            put.add(i);
        }
        // Retour à une ambiance sans cartes : l'horloge ordinaire reprend sa place.
        if (cards.length == 0) put.add(Item.of(Item.CLOCK, board.cols, 2));
        board.items.removeIf(i -> i.type == Item.CLOCK);
        List<Item> moved = new ArrayList<>();
        for (Item i : board.items) for (Item k : put) if (i.hits(0, k.x, k.y, k.w, k.h)) {
            moved.add(i);
            break;
        }
        board.items.removeAll(moved);
        board.items.addAll(put);
        for (Item i : moved) board.add(i, 0);
        change();
    }

    /** Une seule fois : propose l'ambiance de la vidéo. */
    private void offer() {
        if (Prefs.on("offered") || stopped || isDestroyed() || editing || drawer.shown() || folder.shown()) return;
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.setPadding(Ui.px(20), 0, Ui.px(20), Ui.px(16));
        ImageView i = new ImageView(this);
        i.setScaleType(ImageView.ScaleType.CENTER_CROP);
        i.setBackground(Ui.round(0, 26));
        i.setClipToOutline(true);
        Walls.thumb(Moods.wall(0), i::setImageBitmap);
        l.addView(i, new LinearLayout.LayoutParams(Ui.px(150), Ui.px(290)));
        TextView t = new TextView(this);
        t.setText(Ui.t("Coucher de soleil, cartes de verre, icônes en verre sombre. Tes applis restent, elles se décalent un peu.", "Sunset, glass cards, dark glass icons. Your apps stay, they just shift a little."));
        t.setTextColor(Ui.faint(this));
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.px(14), 0, Ui.px(14));
        l.addView(t);
        Sheet[] s = new Sheet[1];
        TextView go = new TextView(this);
        go.setText(Ui.t("Mettre cette ambiance", "Use this look"));
        go.setTextSize(16);
        go.setGravity(Gravity.CENTER);
        go.setTextColor(Ui.on(Ui.accent(this)));
        go.setBackground(Ui.touch(this, Ui.accent(this), 26));
        go.setOnClickListener(v -> {
            s[0].close();
            Moods.dress(0);
            wear(0);
        });
        l.addView(go, new LinearLayout.LayoutParams(-1, Ui.px(52)));
        s[0] = sheet(Ui.t("Nouveau : Crépuscule", "New: Dusk"), l, 0);
        // Noté une fois refermé par la personne, pas si Android relance l'accueil au même moment.
        s[0].addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { }
            @Override public void onViewDetachedFromWindow(View v) {
                if (isChangingConfigurations() || isDestroyed() || Prefs.on("offered")) return;
                boolean same = seen == Prefs.version;
                Prefs.set("offered", 1);
                if (same) noted();
            }
        });
    }

    /** Change le fond d'écran : la spirale d'abord, la vraie pose ensuite, pour que l'animation reste fluide. */
    void wall(int n) {
        if (swirl != null) swirl.finish();
        if (!Ui.motion() || stopped || root.getWidth() == 0) {
            pose(n, null);
            return;
        }
        int w = root.getWidth(), h = root.getHeight();
        Apps.work.execute(() -> {
            Bitmap b = Walls.bitmap(w, h, n);
            Apps.main.post(() -> {
                if (isDestroyed() || swirl != null) return;
                Swirl[] s = new Swirl[1];
                s[0] = swirl = new Swirl(this, b, () -> {
                    swirl = null;
                    pose(n, s[0]);
                });
                root.addView(swirl, 0, new FrameLayout.LayoutParams(-1, -1));
                swirl.go();
                home.enter();
            });
        });
    }

    private void pose(int n, View over) {
        Prefs.set("sea", n);
        java.util.function.Consumer<Boolean> done = ok -> {
            if (!ok) say(Ui.t("Ton téléphone a refusé ce fond d'écran", "Your phone refused this wallpaper"));
            if (over != null) over.animate().alpha(0).setStartDelay(200).setDuration(350).withEndAction(() -> root.post(() -> root.removeView(over)));
            Prefs.version++;
            if (!stopped && !isDestroyed()) renew();
        };
        if (SeaWallpaper.active(this) && n < Walls.DRAWN) {
            // La mer garde la main et change seulement de couleurs.
            SeaWallpaper.refresh();
            done.accept(true);
        } else Walls.apply(this, n, done);
    }

    private void walls() {
        LinearLayout l = new LinearLayout(this);
        l.setPadding(Ui.px(16), 0, Ui.px(16), Ui.px(8));
        Sheet[] s = new Sheet[1];
        TextView sea = new TextView(this);
        sea.setText(Ui.t("Marée\nvivante", "Living\ntide"));
        sea.setGravity(Gravity.CENTER);
        sea.setTextColor(Color.WHITE);
        sea.setTypeface(android.graphics.Typeface.create("sans-serif-black", 0));
        sea.setTextSize(17);
        Walls.thumb(Prefs.i("sea"), b -> sea.setBackground(new android.graphics.drawable.BitmapDrawable(getResources(), b)));
        sea.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(22)); }
        });
        sea.setClipToOutline(true);
        sea.setOnClickListener(v -> {
            s[0].close();
            living(this);
        });
        LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(Ui.px(120), Ui.px(208));
        q.setMargins(Ui.px(8), 0, Ui.px(8), 0);
        l.addView(sea, q);
        for (int k = 0; k < Walls.SETS.length; k++) {
            // Les images d'abord.
            int n = (k + Walls.DRAWN) % Walls.SETS.length, which = n;
            ImageView i = new ImageView(this);
            i.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Walls.thumb(n, i::setImageBitmap);
            i.setContentDescription(Ui.t("Fond d'écran ", "Wallpaper ") + (n + 1));
            i.setBackground(Ui.round(0, 22));
            i.setClipToOutline(true);
            i.setOnClickListener(v -> {
                s[0].close();
                if (editing) edit();
                wall(which);
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.px(104), Ui.px(208));
            p.setMargins(Ui.px(8), 0, Ui.px(8), 0);
            l.addView(i, p);
        }
        TextView more = new TextView(this);
        more.setText(Ui.t("Mes photos\net autres", "My photos\nand more"));
        more.setGravity(Gravity.CENTER);
        more.setTextColor(Ui.text(this));
        more.setBackground(Ui.touch(this, Ui.card(this), 22));
        more.setOnClickListener(v -> {
            s[0].close();
            go(Intent.createChooser(new Intent(Intent.ACTION_SET_WALLPAPER), null));
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.px(120), Ui.px(208));
        p.setMargins(Ui.px(8), 0, Ui.px(8), 0);
        l.addView(more, p);
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        h.addView(l);
        s[0] = sheet(Ui.t("Fonds d'écran", "Wallpapers"), h, 0);
    }

    // --- Déplacements ---

    @Override public void lifted(Root.Drag d) {
        if (popup != null) popup.close();
        if (folder.shown()) folder.close(true);
        if (drawer.shown()) drawer.hide();
        home.extra(true);
    }

    @Override public void dropped(Root.Drag d) {
        boolean ok = false;
        if (!d.nowhere) {
            if (d.into != null && d.into != d.item && board.items.contains(d.into)) {
                if (d.folder != d.into) {
                    if (d.folder != null) board.take(d.folder, d.item.key);
                    if (board.items.contains(d.into)) board.merge(d.item, d.into);
                    ok = true;
                }
            } else {
                // Une appli déjà sur l'accueil ne s'y ajoute pas deux fois quand toutes y sont déjà.
                if (d.fresh && Prefs.on("allOnHome")) board.remove(d.item.key);
                ok = board.drop(d.item, d.page, d.x, d.y);
                if (ok && d.folder != null) {
                    Item f = d.folder;
                    board.take(f, d.item.key);
                } else if (!ok) say(Ui.t("Pas assez de place ici", "Not enough room here"));
            }
        }
        done(d, d.into != null && ok ? null : home.view(d.item) != null || ok ? d.item : null);
    }

    private void done(Root.Drag d, Item land) {
        board.trim();
        keep();
        home.extra(false);
        home.sync(board);
        if (d.from != null) d.from.setVisibility(View.VISIBLE);
        root.land(land == null ? null : home.view(land));
        if (d.into != null && home.view(d.into) != null) {
            View v = home.view(d.into);
            v.setScaleX(.8f);
            v.setScaleY(.8f);
            v.animate().scaleX(1).scaleY(1).setDuration(Ui.time(360)).setInterpolator(new android.view.animation.OvershootInterpolator(2.5f));
        }
    }

    @Override public void removed(Root.Drag d) {
        if (d.folder != null) board.take(d.folder, d.item.key);
        else drop(d.item);
        done(d, null);
    }

    private void drop(Item i) {
        board.items.remove(i);
        if (i.type == Item.WIDGET) widgets.deleteAppWidgetId(i.widget);
        if (i.type <= Item.FOLDER && Prefs.on("allOnHome")) say(Ui.t("Pour ne plus voir une appli, masque-la : elle reviendrait sinon", "To get rid of an app, hide it: otherwise it comes back"));
    }

    private void change() {
        board.trim();
        keep();
        home.sync(board);
    }

    // --- Menu d'un appui long ---

    private void menu(View v, Item i) {
        if (popup != null) popup.close();
        Popup p = new Popup(this);
        App a = i.type == Item.APP ? Apps.by.get(i.key) : null;
        boolean onHome = board.items.contains(i);
        if (a != null) {
            shortcuts(p, a);
            if (p.count() > 0) p.line();
            if (windows(this)) p.add(icon(R.drawable.ic_size), Ui.t("Ouvrir en fenêtre", "Open in a window"), false, () -> {
                if (!floating(a, Ui.inside(v, v instanceof TileView ? ((TileView) v).iconBox() : new RectF(0, 0, v.getWidth(), v.getHeight()), root))) launch(a, Ui.inside(v, root), null);
            });
            if (!onHome && !board.keys().contains(a.key)) p.add(icon(R.drawable.ic_add), Ui.t("Ajouter à l'accueil", "Add to home"), false, () -> {
                board.add(Item.app(a.key), home.page());
                change();
                say(Ui.t("Ajoutée", "Added"));
            });
            p.add(icon(R.drawable.ic_info), Ui.t("Infos de l'appli", "App info"), false, () -> {
                try {
                    launcher.startAppDetailsActivity(a.info.getComponentName(), a.info.getUser(), null, null);
                } catch (RuntimeException e) {
                    failed();
                }
            });
            p.add(icon(R.drawable.ic_edit), Ui.t("Renommer", "Rename"), false, () -> ask(Ui.t("Nom de l'appli", "App name"), a.label, s -> {
                Apps.rename(a, s);
                home.refresh();
                drawer.fill();
            }));
            p.add(icon(R.drawable.ic_hide), Ui.t("Masquer", "Hide"), false, () -> {
                Apps.hide(a, true);
                seen = Prefs.version;
                board.remove(a.key);
                change();
                drawer.fill();
                say(Ui.t("Masquée. Tape son nom entier dans la recherche pour la retrouver.", "Hidden. Type its full name in search to find it."));
            });
        }
        if (i.type == Item.FOLDER) {
            boolean big = !i.single();
            p.add(icon(R.drawable.ic_size), big ? Ui.t("Petit dossier", "Small folder") : Ui.t("Grand dossier", "Large folder"), false, () -> {
                if (i.page == Board.DOCK) say(Ui.t("Sors-le du dock pour l'agrandir", "Move it out of the dock first"));
                else if (!board.resize(i, big ? 1 : 2, big ? 1 : 2)) say(Ui.t("Pas assez de place sur cette page", "Not enough room on this page"));
                change();
            });
            p.add(icon(R.drawable.ic_edit), Ui.t("Renommer", "Rename"), false, () -> ask(Ui.t("Nom du dossier", "Folder name"), i.title, s -> {
                i.title = s.trim();
                change();
            }));
        }
        if (i.type == Item.CLOCK) p.add(icon(R.drawable.ic_shape), Ui.t("Autre style", "Next style"), false, () -> {
            if (!i.key.isEmpty()) {
                i.key = Item.CARDS[(java.util.Arrays.asList(Item.CARDS).indexOf(i.key) + 1) % Item.CARDS.length];
                change();
                home.refresh();
                return;
            }
            Prefs.set("clock", (Prefs.i("clock") + 1) % ClockView.names().length);
            seen = Prefs.version;
            tick();
        });
        if (i.type >= Item.WIDGET) {
            size(p, i, Ui.t("Plus large", "Wider"), 1, 0);
            size(p, i, Ui.t("Moins large", "Narrower"), -1, 0);
            size(p, i, Ui.t("Plus haut", "Taller"), 0, 1);
            size(p, i, Ui.t("Moins haut", "Shorter"), 0, -1);
        }
        if (onHome) p.add(icon(R.drawable.ic_close), Ui.t("Retirer de l'accueil", "Remove from home"), false, () -> {
            Dust.blow(root, Root.picture(v), Ui.inside(v, root));
            drop(i);
            change();
        });
        if (a != null && a.info != null && (a.info.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0) p.add(icon(R.drawable.ic_bin), Ui.t("Désinstaller", "Uninstall"), true, () ->
                go(new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", a.pkg(), null)).putExtra(Intent.EXTRA_USER, a.info.getUser())));
        popup = p;
        RectF from = Ui.inside(v, v instanceof TileView ? ((TileView) v).iconBox() : new RectF(0, 0, v.getWidth(), v.getHeight()), root);
        p.show(root, from, top, bottom, () -> { if (popup == p) popup = null; });
    }

    private void size(Popup p, Item i, String name, int w, int h) {
        if (i.w + w < 1 || i.h + h < 1 || i.w + w > board.cols || i.h + h > board.rows) return;
        p.add(icon(R.drawable.ic_size), name, false, () -> {
            if (!board.resize(i, i.w + w, i.h + h)) say(Ui.t("Pas assez de place sur cette page", "Not enough room on this page"));
            change();
        });
    }

    private Drawable icon(int id) {
        Drawable d = getDrawable(id).mutate();
        d.setTint(Ui.text(this));
        return d;
    }

    /** Raccourcis de l'appli ; Android ne les donne qu'au lanceur par défaut. */
    private void shortcuts(Popup p, App a) {
        try {
            if (!launcher.hasShortcutHostPermission()) return;
            LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery().setPackage(a.pkg()).setActivity(a.info.getComponentName())
                    .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST);
            List<ShortcutInfo> l = launcher.getShortcuts(q, a.info.getUser());
            if (l == null) return;
            l = new ArrayList<>(l);
            l.sort((x, y) -> x.isDynamic() == y.isDynamic() ? Integer.compare(x.getRank(), y.getRank()) : x.isDynamic() ? 1 : -1);
            for (ShortcutInfo s : l.subList(0, Math.min(4, l.size()))) {
                if (!s.isEnabled() || s.getShortLabel() == null) continue;
                p.add(launcher.getShortcutIconDrawable(s, getResources().getDisplayMetrics().densityDpi), s.getShortLabel(), false, () -> {
                    try {
                        launcher.startShortcut(s, null, null);
                    } catch (RuntimeException e) {
                        failed();
                    }
                });
            }
        } catch (RuntimeException e) {
            // Profil verrouillé ou téléphone qui démarre : pas de raccourcis cette fois.
        }
    }

    private void ask(String title, String now, java.util.function.Consumer<String> done) {
        EditText e = new EditText(this);
        e.setText(now);
        e.setSingleLine();
        e.setSelectAllOnFocus(true);
        FrameLayout f = new FrameLayout(this);
        f.setPadding(Ui.px(20), Ui.px(8), Ui.px(20), 0);
        f.addView(e);
        AlertDialog d = new AlertDialog.Builder(this, Ui.dark(this) ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle(title).setView(f)
                .setPositiveButton(Ui.t("Enregistrer", "Save"), (x, w) -> done.accept(e.getText().toString())).setNegativeButton(Ui.t("Annuler", "Cancel"), null).create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        e.requestFocus();
    }

    // --- Widgets ---

    private View widget(Item i) {
        WidgetBox box = new WidgetBox(this);
        box.setPadding(Ui.px(6), Ui.px(6), Ui.px(6), Ui.px(6));
        box.setOnLongClickListener(v -> hold(v, i, null, false));
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(i.widget);
        if (info == null) {
            TextView t = new TextView(this);
            t.setText(Ui.t("Widget indisponible", "Widget unavailable"));
            t.setGravity(Gravity.CENTER);
            t.setTextColor(Color.WHITE);
            t.setBackground(Ui.round(0x33FFFFFF, 24));
            box.addView(t, new FrameLayout.LayoutParams(-1, -1));
            return box;
        }
        AppWidgetHostView v = widgets.createView(getApplicationContext(), i.widget, info);
        v.setPadding(0, 0, 0, 0);
        box.addView(v, new FrameLayout.LayoutParams(-1, -1));
        box.addOnLayoutChangeListener((x, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l == or - ol && b - t == ob - ot) return;
            float k = getResources().getDisplayMetrics().density;
            int w = Math.round((r - l) / k) - 12, h = Math.round((b - t) / k) - 12;
            if (Build.VERSION.SDK_INT >= 31) v.updateAppWidgetSize(new Bundle(), Collections.singletonList(new SizeF(w, h)));
            else v.updateAppWidgetSize(null, w, h, w, h);
        });
        return box;
    }

    /** Choix d'un widget. */
    private void pick() {
        List<Object[]> rows = new ArrayList<>();
        for (AppWidgetProviderInfo w : manager.getInstalledProviders()) {
            String app;
            try {
                app = String.valueOf(getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(w.provider.getPackageName(), 0)));
            } catch (android.content.pm.PackageManager.NameNotFoundException e) {
                continue;
            }
            rows.add(new Object[]{w, w.loadLabel(getPackageManager()), app});
        }
        rows.sort((x, y) -> Apps.plain(x[2] + " " + x[1]).compareTo(Apps.plain(y[2] + " " + y[1])));
        rows.add(0, new Object[]{null, Ui.t("Horloge", "Clock"), "Marée", Item.of(Item.CLOCK, board.cols, 2)});
        String[] names = {Ui.t("Batterie", "Battery"), Ui.t("Cadran de verre", "Glass dial"), Ui.t("Date", "Date"), Ui.t("Heure carrée", "Square clock"), Ui.t("Journée", "Day curve")};
        for (int n = 0; n < names.length; n++) rows.add(n + 1, new Object[]{null, names[n], "Marée", Item.card(Item.CARDS[n])});
        ListView l = new ListView(this);
        l.setDivider(null);
        l.setVerticalScrollBarEnabled(false);
        Sheet[] s = new Sheet[1];
        l.setAdapter(new android.widget.BaseAdapter() {
            @Override public int getCount() { return rows.size(); }
            @Override public Object getItem(int n) { return rows.get(n); }
            @Override public long getItemId(int n) { return n; }
            @Override public View getView(int n, View old, ViewGroup parent) {
                LinearLayout r = new LinearLayout(HomeActivity.this);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(Ui.px(24), Ui.px(10), Ui.px(24), Ui.px(10));
                Object[] x = rows.get(n);
                AppWidgetProviderInfo w = (AppWidgetProviderInfo) x[0];
                ImageView i = new ImageView(HomeActivity.this);
                i.setPadding(Ui.px(8), Ui.px(8), Ui.px(8), Ui.px(8));
                i.setBackground(Ui.round(Ui.alpha(Ui.text(HomeActivity.this), .08f), 18));
                r.addView(i, new LinearLayout.LayoutParams(Ui.px(108), Ui.px(76)));
                if (w == null) i.setImageDrawable(icon(R.drawable.ic_clock));
                else Apps.work.execute(() -> {
                    Drawable d = null;
                    try {
                        d = w.loadPreviewImage(HomeActivity.this, 0);
                        if (d == null) d = w.loadIcon(HomeActivity.this, 0);
                    } catch (RuntimeException | OutOfMemoryError e) {
                        // Aperçu illisible : la case reste vide.
                    }
                    Drawable ok = d;
                    Apps.main.post(() -> i.setImageDrawable(ok));
                });
                int[] c = w == null ? new int[]{((Item) x[3]).w, ((Item) x[3]).h} : span(w);
                TextView t = new TextView(HomeActivity.this);
                android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(String.valueOf(x[1]));
                b.append("\n").append(String.valueOf(x[2])).append(" · ").append(c[0] + " × " + c[1]);
                int cut = String.valueOf(x[1]).length();
                b.setSpan(new android.text.style.ForegroundColorSpan(Ui.faint(HomeActivity.this)), cut, b.length(), 0);
                b.setSpan(new android.text.style.RelativeSizeSpan(.85f), cut, b.length(), 0);
                t.setText(b);
                t.setTextSize(16);
                t.setTextColor(Ui.text(HomeActivity.this));
                t.setPadding(Ui.px(16), 0, 0, 0);
                r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                return r;
            }
        });
        l.setOnItemClickListener((p, v, n, id) -> {
            s[0].close();
            AppWidgetProviderInfo w = (AppWidgetProviderInfo) rows.get(n)[0];
            if (w == null) put((Item) rows.get(n)[3]);
            else bind(w);
        });
        s[0] = sheet(Ui.t("Ajouter un widget", "Add a widget"), l, root.getHeight() * 7 / 10);
    }

    private int[] span(AppWidgetProviderInfo w) {
        PageView p = home.current();
        int x = (int) Math.ceil(w.minWidth / Math.max(1, p.cellW())), y = (int) Math.ceil(w.minHeight / Math.max(1, p.cellH()));
        return new int[]{Math.max(1, Math.min(board.cols, x)), Math.max(1, Math.min(board.rows, y))};
    }

    private void put(Item i) {
        board.add(i, home.page());
        change();
        home.go(i.page, true);
    }

    private void bind(AppWidgetProviderInfo w) {
        pending = widgets.allocateAppWidgetId();
        pendingInfo = w;
        try {
            if (manager.bindAppWidgetIdIfAllowed(pending, w.getProfile(), w.provider, null)) setup();
            else startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, w.provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, w.getProfile()), BIND);
        } catch (RuntimeException e) {
            abandon();
        }
    }

    private void setup() {
        boolean optional = Build.VERSION.SDK_INT >= 28 && (pendingInfo.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0;
        if (pendingInfo.configure == null || optional) settle();
        else try {
            widgets.startAppWidgetConfigureActivityForResult(this, pending, 0, SETUP, null);
        } catch (RuntimeException e) {
            settle();
        }
    }

    private void settle() {
        int[] c = span(pendingInfo);
        Item i = Item.of(Item.WIDGET, c[0], c[1]);
        i.widget = pending;
        pending = -1;
        put(i);
    }

    private void abandon() {
        if (pending != -1) widgets.deleteAppWidgetId(pending);
        pending = -1;
        say(Ui.t("Widget non ajouté", "Widget not added"));
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (pending == -1) return;
        if (result != RESULT_OK) abandon();
        else if (request == BIND) setup();
        else if (request == SETUP) settle();
    }
}

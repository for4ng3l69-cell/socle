package app.socle;

import static app.socle.T.t;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    static final int HOME = 0, PICK_MODEL = 1, PICK_REGION = 2, RESULTS = 3, JOB = 4, SETTINGS = 5, LIBRARY = 6, INFO = 7, CHECK = 8, GUIDE = 9;
    static final int OFFICIAL = 0, ALTERNATIVE = 1, RECOVERY = 2;
    private static final int ASK_STORAGE = 1, ASK_NOTES = 2, PICK_FOLDER = 3, PICK_FILE = 4;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(8);
    private Palette p;
    private Phones phones;
    private Typeface display;
    /** Tout l'écran, barres du système comprises ; root évite ces barres. */
    private FrameLayout shell, root;

    /** Une seule ouverture animée par démarrage de l'appli. */
    static boolean welcome = true;
    IntroView intro;
    /** Téléphone de l'accueil, où l'animation d'ouverture vient se poser. */
    private PhoneView phone;
    /** Dernier choix affiché par chaque sélecteur, pour faire glisser le repère. */
    private static final Map<String, Integer> picked = new java.util.HashMap<>();
    private float touchX, touchY;
    private boolean starred;
    /** Écran reconstruit par Android : il réapparaît tel quel, sans se rejouer. */
    private boolean quiet;

    int screen = HOME;
    String model = "", region = "";
    int kind = OFFICIAL;
    /** ROM dont le guide est affiché, et écran d'où il a été ouvert. */
    Job guided;
    private int before;
    /** Invalide les réponses réseau arrivées après un changement d'écran. */
    private int request;
    private Job waiting;
    /** Dernière ROM trouvée pour ce téléphone, affichée sur l'accueil. */
    static final Map<String, String> latest = new java.util.concurrent.ConcurrentHashMap<>();

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        int t = Settings.theme(base);
        if (t == Settings.SYSTEM) return;
        Configuration c = new Configuration();
        c.uiMode = t == Settings.DARK ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
        applyOverrideConfiguration(c);
    }

    @Override protected void onCreate(Bundle saved) {
        setTheme(R.style.App);
        getTheme().applyStyle(Palette.style(Settings.color(this)), true);
        super.onCreate(saved);
        p = new Palette(this);
        phones = new Phones(this);
        display = getResources().getFont(R.font.bricolage);
        root = new FrameLayout(this);
        root.setBackgroundColor(p.bg);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets b = i.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
                v.setPadding(b.left, b.top, b.right, b.bottom);
            } else {
                v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                        i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            }
            return i;
        });
        shell = new FrameLayout(this);
        shell.setBackgroundColor(p.bg);
        shell.addView(root, new FrameLayout.LayoutParams(-1, -1));
        setContentView(shell);

        recall();
        if (saved != null) {
            kind = saved.getInt("kind", OFFICIAL);
            model = saved.getString("model", model);
            region = saved.getString("region", region);
        }
        Updater.refresh(this, false);
        Job j = DownloadService.current(this);
        boolean job = j != null && (getIntent().getBooleanExtra("job", false) || j.state == Job.RUNNING || j.state == Job.CHECKING);
        int back = saved == null ? HOME : saved.getInt("screen", HOME);
        // Le guide et le fichier contrôlé ne survivent pas à une fermeture de l'appli.
        if (back == GUIDE || back == CHECK) back = SETTINGS;
        boolean first = welcome;
        welcome = false;
        if (saved == null && arrive(getIntent())) return;
        if (saved == null && first && Motion.on()) intro();
        quiet = saved != null;
        show(back >= SETTINGS ? back : job ? JOB : HOME);
        quiet = false;
        if (saved == null) return;
        restore(saved.getInt("scroll", 0));
        WipeView.play(shell);
    }

    /** Animation d'ouverture, par-dessus l'appli qui travaille déjà. */
    private void intro() {
        final View decor = getWindow().getDecorView();
        final int bars = decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(bars & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        getWindow().setNavigationBarColor(getColor(R.color.icon_bg));
        // Le nouvel an se fête une fois par jour ; ensuite, l'ouverture habituelle revient.
        java.time.LocalDate day = Fireworks.today.get();
        int year = Fireworks.year(day);
        if (day.toString().equals(Settings.party(this))) year = 0;
        else if (year > 0) Settings.party(this, day.toString());
        intro = new IntroView(this, p, display, year, () -> phone, () -> {
            decor.setSystemUiVisibility(bars);
            getWindow().setNavigationBarColor(p.bg);
            ViewGroup body = body(root.getChildAt(0));
            if (body != null) Motion.cascade(body, phone);
        }, () -> {
            final View done = intro;
            intro = null;
            if (phone != null) phone.setVisibility(View.VISIBLE);
            shell.post(() -> shell.removeView(done));
        });
        shell.addView(intro, new FrameLayout.LayoutParams(-1, -1));
        final IntroView v = intro;
        if (Build.VERSION.SDK_INT >= 31) {
            getSplashScreen().setOnExitAnimationListener(splash -> {
                splash.remove();
                v.start();
            });
            // Android ne montre pas toujours son écran de démarrage.
            v.postDelayed(v::start, 600);
        } else {
            v.post(v::start);
        }
    }

    /** Recrée l'écran après un changement de couleur, de thème ou de langue. */
    private void restart() {
        WipeView.keep(shell, touchX, touchY);
        recreate();
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        touchX = e.getX();
        touchY = e.getY();
        return super.dispatchTouchEvent(e);
    }

    private static ScrollView scroller(View page) {
        if (page instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) page).getChildCount(); i++) {
            View v = ((ViewGroup) page).getChildAt(i);
            if (v instanceof ScrollView) return (ScrollView) v;
        }
        return null;
    }

    private static ViewGroup body(View page) {
        ScrollView s = scroller(page);
        return s == null ? null : (ViewGroup) s.getChildAt(0);
    }

    /** Remet la page à la hauteur où elle était. */
    private void restore(final int y) {
        final ScrollView s = scroller(root.getChildAt(0));
        if (y == 0 || s == null) return;
        s.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                s.getViewTreeObserver().removeOnPreDrawListener(this);
                s.scrollTo(0, y);
                return true;
            }
        });
    }

    /** Ouverture depuis une notification. */
    private boolean arrive(Intent i) {
        String phone = i.getStringExtra("phone");
        if (phone != null && phone.indexOf('|') > 0) {
            model = phone.substring(0, phone.indexOf('|'));
            region = phone.substring(phone.indexOf('|') + 1);
            kind = OFFICIAL;
            show(RESULTS);
        } else if (i.getBooleanExtra("library", false)) {
            show(LIBRARY);
        } else {
            return false;
        }
        return true;
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("kind", kind);
        b.putString("model", model);
        b.putString("region", region);
        b.putInt("screen", screen);
        ScrollView s = scroller(root.getChildAt(0));
        b.putInt("scroll", s == null ? 0 : s.getScrollY());
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (arrive(i)) return;
        if (i.getBooleanExtra("job", false) && DownloadService.current(this) != null) show(JOB);
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        pool.shutdownNow();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (screen == HOME) super.onBackPressed();
        else show(screen == GUIDE ? before : screen == LIBRARY || screen == INFO || screen == CHECK ? SETTINGS : HOME);
    }

    void show(int s) {
        request++;
        final View old = root.getChildAt(0);
        // Même écran après un réglage : seul ce qui a changé bouge.
        final boolean same = old != null && s == screen, forward = depth(s) >= depth(screen);
        final ScrollView from = scroller(old);
        final int y = same && from != null ? from.getScrollY() : 0;
        screen = s;
        phone = null;
        main.removeCallbacksAndMessages(null);
        View v = s == HOME ? home() : s == PICK_MODEL ? picker(true) : s == PICK_REGION ? picker(false)
                : s == RESULTS ? results() : s == SETTINGS ? settings() : s == LIBRARY ? library() : s == INFO ? info()
                : s == CHECK ? check() : s == GUIDE ? guide() : job();
        root.getOverlay().clear();
        root.removeAllViews();
        root.addView(v, new FrameLayout.LayoutParams(-1, -1));
        if (s != PICK_MODEL && s != PICK_REGION) {
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(), 0);
        }
        ViewGroup body = body(v);
        if (same) {
            restore(y);
        } else if (intro == null && !quiet) {
            Motion.swap(root, old, v, forward);
            if (body != null) Motion.cascade(body, null);
        }
        if (s == RESULTS) Motion.alive(body);
    }

    private static int depth(int s) {
        return s == HOME ? 0 : s == GUIDE ? 3 : s == LIBRARY || s == INFO || s == CHECK ? 2 : 1;
    }

    private boolean isThisPhone() {
        return Phones.brandHere() != null && model.equals(Phones.thisModel());
    }

    private String brand() { return phones.brand(model); }

    private boolean official() { return kind == OFFICIAL; }

    /** Celle du téléphone s'il est de la même marque, sinon la plus probable. */
    private String defaultRegion() {
        String here = Phones.thisRegion();
        return brand().equals(Phones.brandHere()) && !here.isEmpty() ? here : Phones.guessRegion(brand());
    }

    /** Auto : toujours ce téléphone à l'ouverture. Manuel : le dernier choix, sans détection. */
    private void recall() {
        android.content.SharedPreferences prefs = getSharedPreferences("phone", 0);
        boolean auto = Settings.auto(this) && Phones.brandHere() != null;
        String chosen = prefs.getString("model", "");
        model = auto ? Phones.thisModel() : chosen;
        // Une région enregistrée avec un autre téléphone ne vaut pas pour celui-ci.
        region = auto && !chosen.isEmpty() && !chosen.equals(model) ? defaultRegion() : prefs.getString("region", defaultRegion());
    }

    private void choose(String m) {
        String before = brand();
        model = m;
        String kept = Saved.region(this, m);
        if (kept != null && !kept.isEmpty()) region = kept;
        else if (!before.equals(brand())) region = defaultRegion();
        if (official() && !Phones.hasOfficial(brand())) kind = ALTERNATIVE;
        remember();
    }

    // ---- Accueil ----

    private static final String HOME_TAG = "home";

    private View home() {
        LinearLayout page = column();
        page.setTag(HOME_TAG);
        page.addView(header(null));
        LinearLayout body = column();
        body.setPadding(dp(24), dp(8), dp(24), dp(24));

        Job j = DownloadService.current(this);
        if (Updater.found != null) body.addView(banner(t("New version of Socle"), t("Update to %s", Updater.found.version), () -> show(SETTINGS)), box(-1, -2, 0, 12));
        else if (Updater.state == Updater.CHECKING) awaitUpdate();
        if (j != null) body.addView(jobBanner(j), box(-1, -2, 0, 12));

        final PhoneView pv = new PhoneView(this, p);
        float level = model.isEmpty() ? 0 : .3f;
        // Déjà rempli si l'accueil était affiché, ou si l'ouverture s'en charge.
        pv.rest(intro != null || quiet || root.getChildCount() > 0 && root.getChildAt(0).getTag() == HOME_TAG ? level : 0, level);
        if (intro != null) pv.setVisibility(View.INVISIBLE);
        pv.setOnClickListener(x -> pv.shake());
        pv.setSoundEffectsEnabled(false);
        phone = pv;
        body.addView(pv, box(-1, dp(196), 12, 24));
        TextView name = title(model.isEmpty() ? t("Which phone?") : phones.name(model), 32);
        name.setGravity(Gravity.CENTER);
        body.addView(name);
        TextView sub = text(model.isEmpty() ? t("Samsung, Xiaomi, Pixel, Nothing, OnePlus or Motorola")
                : isThisPhone() ? t("Detected: this phone") : t("Another phone"), 15, p.muted);
        sub.setGravity(Gravity.CENTER);
        body.addView(sub, box(-1, -2, 4, 0));
        TextView newest = text("", 15, p.accent);
        newest.setGravity(Gravity.CENTER);
        body.addView(newest, box(-1, -2, 4, model.isEmpty() ? 20 : 4));
        if (Settings.auto(this) && official() && isThisPhone() && Search.watchable(brand())) newest(newest);
        else newest.setVisibility(View.GONE);
        if (isThisPhone()) Alerts.own(this, model, region);
        if (!model.isEmpty()) {
            final boolean kept = Saved.has(this, model);
            View star = link(kept ? "★  " + t("Saved phone") : "☆  " + t("Save this phone"), () -> {
                Saved.set(this, model, region, !kept);
                starred = true;
                show(HOME);
            });
            if (starred) Motion.pop(star);
            starred = false;
            body.addView(star, box(-1, -2, 0, 12));
        }

        LinearLayout group = card();
        group.addView(row(t("Model"), model.isEmpty() ? t("Choose") : model, () -> show(PICK_MODEL)));
        if (official() && Phones.hasRegions(brand())) {
            group.addView(divider());
            group.addView(row(t("Region"), phones.region(region), () -> show(PICK_REGION)));
        }
        body.addView(group, box(-1, -2, 0, 16));
        body.addView(segments("kind", kind, i -> { kind = i; show(HOME); }, t("Official"), t("Alternative"), "TWRP"), box(-1, -2, 0, 10));
        body.addView(text(official() ? Phones.hasOfficial(brand()) ? t("The original firmware, from %s's servers.", maker()) : t("%s doesn't publish its ROMs.", maker())
                : kind == ALTERNATIVE ? t("LineageOS, crDroid, /e/OS or GrapheneOS, depending on the model.")
                : t("TWRP replaces the phone's recovery. It makes backups and installs alternative ROMs."), 14, p.muted), box(-1, -2, 0, 8));
        if (Phones.brandHere() != null && !isThisPhone()) {
            body.addView(link(model.isEmpty() ? t("Detect this phone") : t("Back to this phone"), () -> {
                model = Phones.thisModel();
                region = defaultRegion();
                if (official() && !Phones.hasOfficial(brand())) kind = ALTERNATIVE;
                remember();
                show(HOME);
            }));
        }
        page.addView(scroll(body), new LinearLayout.LayoutParams(-1, 0, 1));
        page.addView(footer(button(kind == RECOVERY ? t("Find TWRP") : t("Find the ROM"), true, () -> show(model.isEmpty() ? PICK_MODEL : RESULTS))));
        return page;
    }

    private String maker() {
        return Phones.maker(brand());
    }

    private View jobBanner(Job j) {
        int more = Queue.all(this).size();
        String state = j.state == Job.RUNNING && !j.waiting ? t("Downloading") + " · " + Text.percent(j.progress())
                : j.state == Job.PAUSED || j.state == Job.FAILED ? DownloadService.status(j) + " · " + Text.percent(j.progress()) : DownloadService.status(j);
        if (more > 0) state += " · " + t("%s more after it", more);
        return banner(j.device, state, () -> show(JOB));
    }

    private View banner(String head, String detail, Runnable r) {
        LinearLayout b = column();
        b.setPadding(dp(18), dp(14), dp(18), dp(14));
        b.setBackground(ripple(p.tint, 18));
        b.addView(text(head, 16, p.ink));
        b.addView(text(detail, 14, p.accent));
        click(b, r);
        Motion.press(b);
        return b;
    }

    /** Réaffiche l'accueil si une nouvelle version de l'appli vient d'être trouvée. */
    private void awaitUpdate() {
        main.postDelayed(() -> {
            if (screen != HOME) return;
            if (Updater.found != null) show(HOME);
            else if (Updater.state == Updater.CHECKING) awaitUpdate();
        }, 500);
    }

    /** Recherche automatique : la dernière ROM de ce téléphone, sans rien toucher. */
    private void newest(final TextView t) {
        final String m = model, r = region, key = m + "|" + r;
        if (latest.containsKey(key)) {
            t.setText(latest.get(key));
            return;
        }
        t.setText(t("Looking for the latest ROM…"));
        final String brand = brand(), code = phones.codename(m);
        final int token = request;
        pool.execute(() -> {
            Release l = null;
            try {
                l = Search.latest(brand, m, code, r);
            } catch (IOException ignored) {
                // Simple aperçu : la recherche complète expliquera le problème.
            }
            final Release top = l;
            main.post(() -> {
                if (token != request) return;
                if (top == null) {
                    t.setVisibility(View.GONE);
                    return;
                }
                String s = installed(top) ? t("You already have the latest ROM") : t("Latest ROM: %s", headline(top));
                latest.put(key, s);
                Motion.say(t, s);
            });
        });
    }

    private View segments(String name, int selected, java.util.function.IntConsumer pick, String... labels) {
        LinearLayout s = new LinearLayout(this);
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            final boolean on = i == selected;
            TextView t = text(labels[i], 15, on ? p.ink : p.muted);
            t.setGravity(Gravity.CENTER);
            t.setBackground(ripple(Color.TRANSPARENT, 12));
            t.setMinHeight(dp(48));
            t.setSelected(on);
            click(t, () -> { if (!on) pick.accept(k); });
            s.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        // Le repère glisse de l'ancien choix au nouveau.
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(4), dp(4), dp(4), dp(4));
        f.setBackground(shape(p.line, 16));
        final View pill = new View(this);
        pill.setBackground(shape(p.surface, 12));
        f.addView(pill, new FrameLayout.LayoutParams(0, 0));
        f.addView(s, new FrameLayout.LayoutParams(-1, -2));
        final Integer from = picked.put(name, selected);
        s.addOnLayoutChangeListener((v, l, top, r, b, ol, ot, or, ob) -> {
            if (r - l == or - ol && b - top == ob - ot) return;
            final View to = s.getChildAt(selected);
            if (to == null) return;
            pill.setLayoutParams(new FrameLayout.LayoutParams(to.getWidth(), s.getHeight()));
            pill.setTranslationX(to.getLeft());
            pill.post(pill::requestLayout);
            if (or == 0 && from != null && from != selected && from < s.getChildCount() && Motion.on()) {
                pill.setTranslationX(s.getChildAt(from).getLeft());
                pill.animate().translationX(to.getLeft()).setDuration(320).setInterpolator(new android.view.animation.OvershootInterpolator(1.1f));
            }
        });
        return f;
    }

    private void remember() {
        android.content.SharedPreferences.Editor e = getSharedPreferences("phone", 0).edit();
        if (Saved.has(this, model)) Saved.set(this, model, region, true);
        // Rien à retenir pour le téléphone lui-même : la détection reste à jour toute seule.
        if (isThisPhone() && Settings.auto(this)) e.remove("model"); else e.putString("model", model);
        if (isThisPhone() && region.equals(Phones.thisRegion())) e.remove("region"); else e.putString("region", region);
        e.apply();
    }

    // ---- Choix du modèle ou de la région ----

    private View picker(final boolean models) {
        LinearLayout page = column();
        page.addView(header(models ? t("Model") : t("Region")));
        final boolean xiaomi = brand().equals(Phones.XIAOMI);
        final EditText q = new EditText(this);
        q.setHint(models ? "Galaxy A54, Redmi Note 13, Pixel 9" : xiaomi ? t("Country or area") : t("Country, carrier or CSC code"));
        q.setHintTextColor(p.muted);
        q.setTextColor(p.ink);
        q.setTextSize(17);
        q.setSingleLine(true);
        q.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        q.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        q.setBackground(shape(p.surface, 16));
        q.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams ql = box(-1, -2, 4, 8);
        ql.leftMargin = ql.rightMargin = dp(24);
        page.addView(q, ql);
        TextView help = text(models ? t("The exact model number is in Settings › About phone.")
                : xiaomi ? t("Choose the phone's original region. Switching can brick it.")
                : t("The CSC is in Settings › About phone › Software information."), 13, p.muted);
        LinearLayout.LayoutParams hl = box(-1, -2, 0, 8);
        hl.leftMargin = hl.rightMargin = dp(26);
        page.addView(help, hl);

        final Map<String, String> source = models ? phones.models : new java.util.LinkedHashMap<>(phones.regions(brand()));
        if (!models) source.replaceAll((k, v) -> t(v));
        final List<String> kept = new ArrayList<>();
        if (models) for (String k : Saved.all(this)) kept.add(k.substring(0, k.indexOf('|')));
        final List<String> codes = new ArrayList<>();
        final BaseAdapter a = new BaseAdapter() {
            @Override public int getCount() { return codes.size(); }
            @Override public Object getItem(int i) { return codes.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) {
                LinearLayout r = (LinearLayout) v;
                if (r == null) {
                    r = column();
                    r.setPadding(dp(26), dp(12), dp(26), dp(12));
                    r.addView(text("", 17, p.ink));
                    r.addView(text("", 14, p.muted));
                }
                String code = codes.get(i), name = source.get(code);
                ((TextView) r.getChildAt(0)).setText(name == null ? t("Use “%s”", code) : (kept.contains(code) ? "★ " : "") + name);
                ((TextView) r.getChildAt(1)).setText(name == null ? t("Not in the list: check it carefully") : code);
                r.getChildAt(1).setVisibility(code.equals(name) || code.startsWith("_") ? View.GONE : View.VISIBLE);
                return r;
            }
        };
        final Runnable filter = () -> {
            codes.clear();
            codes.addAll(match(source, q.getText().toString(), models, !models && xiaomi, m -> Phones.maker(phones.brand(m))));
            // Les téléphones enregistrés passent devant les autres.
            for (int i = kept.size() - 1; i >= 0; i--) if (codes.remove(kept.get(i))) codes.add(0, kept.get(i));
            a.notifyDataSetChanged();
        };
        q.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { filter.run(); }
        });
        filter.run();
        ListView l = new ListView(this);
        l.setDivider(null);
        l.setSelector(ripple(Color.TRANSPARENT, 0));
        l.setAdapter(a);
        l.setOnItemClickListener((x, v, i, id) -> {
            if (models) {
                choose(codes.get(i));
            } else {
                region = codes.get(i);
                remember();
            }
            show(HOME);
        });
        Motion.list(l);
        page.addView(l, new LinearLayout.LayoutParams(-1, 0, 1));
        q.requestFocus();
        return page;
    }

    /** maker : marque d'une référence, pour que « Samsung » trouve aussi les Galaxy. */
    static List<String> match(Map<String, String> source, String query, boolean models, boolean closed, java.util.function.Function<String, String> maker) {
        String[] words = plain(query).trim().split("\\s+");
        String whole = String.join(" ", words);
        List<String> out = new ArrayList<>(), named = new ArrayList<>(), byMaker = new ArrayList<>();
        for (Map.Entry<String, String> e : source.entrySet()) {
            String hay = plain(e.getValue() + " " + e.getKey()), brand = models ? plain(maker.apply(e.getKey())) : "";
            boolean found = true, made = models;
            for (String w : words) {
                found &= hay.contains(w);
                made &= hay.contains(w) || brand.startsWith(w);
            }
            if (hay.contains(whole)) out.add(e.getKey()); else if (found) named.add(e.getKey()); else if (made) byMaker.add(e.getKey());
        }
        // D'abord ce qui est tapé tel quel, puis tous les mots, puis la marque seule.
        out.addAll(named);
        out.addAll(byMaker);
        String code = query.trim().toUpperCase(Locale.ROOT).split("/", 2)[0];
        if (models && code.matches("[A-Z][0-9]{3}[A-Z0-9]{1,3}")) code = "SM-" + code;
        boolean valid = code.matches(models ? "[A-Z]{2,3}-[A-Z0-9]{4,8}" : "[A-Z0-9]{3}");
        if (valid && !closed && !source.containsKey(code)) out.add(0, code);
        return out;
    }

    private static String plain(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    // ---- Résultats ----

    private View results() {
        LinearLayout page = column();
        page.addView(header(phones.name(model)));
        LinearLayout body = column();
        body.setPadding(dp(24), dp(4), dp(24), dp(32));
        page.addView(scroll(body), new LinearLayout.LayoutParams(-1, 0, 1));

        if (kind == ALTERNATIVE) {
            alternatives(body);
            return page;
        }
        if (kind == RECOVERY) {
            twrp(body);
            return page;
        }
        if (!Phones.hasOfficial(brand())) {
            empty(body, t("No official source"), t("%s doesn't publish its ROMs, and Socle doesn't use unofficial copies.", maker()),
                    t("See alternative ROMs"), () -> { kind = ALTERNATIVE; show(RESULTS); });
            return page;
        }
        if (brand().equals(Phones.PIXEL)) {
            pixel(page, body);
            return page;
        }
        busy(body, t("Searching %s", maker()));
        final int token = request;
        if (brand().equals(Phones.XIAOMI)) {
            xiaomi(body, token);
            return page;
        }
        final String m = model, asked = region;
        final String code = brand().equals(Phones.NOTHING) ? phones.codename(m) : null;
        pool.execute(() -> {
            List<Release> list = null;
            IOException error = null;
            String used = asked;
            try {
                Search.Found f = code == null ? Search.samsung(m, asked) : new Search.Found(Search.finder.nothing(code), asked);
                list = f.list;
                used = f.region;
            } catch (IOException e) {
                error = e;
            }
            final String reg = used;
            final List<Release> l = list;
            final IOException err = error;
            main.post(() -> {
                if (token != request) return;
                body.removeAllViews();
                if (l != null) releases(body, l, reg);
                else if (err instanceof Fus.NotFound && code == null) {
                    empty(body, t("Nothing for this region"), t("Samsung has no ROM for the %s in %s.", model, phones.region(region)), t("Try other regions"), () -> scan(body));
                } else if (err instanceof Fus.NotFound) {
                    empty(body, t("No full ROM yet"), t("The brand hasn't published a complete ROM for this model, only partial updates."),
                            t("See alternative ROMs"), () -> { kind = ALTERNATIVE; show(RESULTS); });
                } else {
                    offline(body, err);
                }
            });
        });
        return page;
    }

    private void xiaomi(final LinearLayout body, final int token) {
        final String code = phones.codename(model);
        pool.execute(() -> {
            Map<String, List<Release>> found = null;
            IOException error = null;
            try {
                found = Search.finder.xiaomi(code);
            } catch (IOException e) {
                error = e;
            }
            final Map<String, List<Release>> f = found;
            final IOException err = error;
            main.post(() -> {
                if (token != request) return;
                body.removeAllViews();
                if (f == null && err instanceof Fus.NotFound) {
                    empty(body, t("No ROM found"), t("The Xiaomi ROM catalog doesn't include this model."), t("Change model"), () -> show(PICK_MODEL));
                } else if (f == null) {
                    offline(body, err);
                } else if (f.containsKey(region)) {
                    if (isThisPhone() && !Phones.thisRegion().isEmpty() && !region.equals(Phones.thisRegion())) {
                        body.addView(notice(t("Your phone's region is %s. Installing a ROM from another region can brick it if its bootloader is locked.", phones.region(Phones.thisRegion()))), box(-1, -2, 0, 16));
                    }
                    releases(body, f.get(region), region);
                } else {
                    body.addView(text(t("Nothing for region %s. Available for:", phones.region(region)), 15, p.muted), box(-1, -2, 0, 16));
                    choices(body, f.keySet());
                }
            });
        });
    }

    /** La page de Google reste cachée, sauf si l'utilisateur doit d'abord accepter ses conditions. */
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private void pixel(final LinearLayout page, final LinearLayout body) {
        final String code = phones.codename(model);
        final int token = request;
        final View scroll = page.getChildAt(1);
        busy(body, t("Searching Google"));
        final LinearLayout wall = column();
        wall.setVisibility(View.INVISIBLE);
        wall.addView(text(t("Google asks you to accept its terms before giving access to its ROMs. Read them, then tap the button at the bottom of this page. You only need to do this once."),
                14, p.ink), box(-1, -2, 0, 12));
        ((LinearLayout.LayoutParams) wall.getChildAt(0).getLayoutParams()).setMarginStart(dp(24));
        ((LinearLayout.LayoutParams) wall.getChildAt(0).getLayoutParams()).setMarginEnd(dp(24));
        final WebView web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        final boolean[] state = {false, false}; // page chargée, réponse affichée
        final Runnable fail = () -> {
            if (token != request || state[1]) return;
            state[1] = true;
            page.removeView(wall);
            scroll.setVisibility(View.VISIBLE);
            body.removeAllViews();
            offline(body, null);
        };
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("https".equals(u.getScheme()) && "developers.google.com".equals(u.getHost())) return false;
                // Les conditions et le reste s'ouvrent dans le navigateur, pas dans cette page.
                if (r.isForMainFrame() && r.hasGesture()) open(u);
                return true;
            }
            @Override public void onPageFinished(WebView v, String url) { state[0] = true; }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) fail.run();
            }
        });
        wall.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        page.addView(wall, new LinearLayout.LayoutParams(-1, 0, 1));
        wall.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { }
            @Override public void onViewDetachedFromWindow(View v) { main.post(web::destroy); }
        });
        web.loadUrl(Pixel.PAGE);
        main.postDelayed(() -> { if (!state[0]) fail.run(); }, 45000);
        main.postDelayed(new Runnable() {
            int emptyReads;

            @Override public void run() {
                if (token != request || state[1]) return;
                final Runnable again = this;
                web.evaluateJavascript(Pixel.script(code), answer -> {
                    if (token != request || state[1]) return;
                    List<Release> list = decode(answer);
                    if (!list.isEmpty()) {
                        state[1] = true;
                        android.webkit.CookieManager.getInstance().flush();
                        page.removeView(wall);
                        scroll.setVisibility(View.VISIBLE);
                        body.removeAllViews();
                        releases(body, list, region);
                        return;
                    }
                    // Page chargée mais sans lien : les conditions restent à accepter.
                    if (state[0] && ++emptyReads == 3) {
                        scroll.setVisibility(View.GONE);
                        wall.setVisibility(View.VISIBLE);
                    }
                    main.postDelayed(again, 700);
                });
            }
        }, 700);
    }

    /** WebView renvoie la chaîne JSON elle-même encodée en JSON. */
    static List<Release> decode(String answer) {
        try {
            Object s = new org.json.JSONTokener(String.valueOf(answer)).nextValue();
            return s instanceof String ? Pixel.parse((String) s) : new ArrayList<>();
        } catch (org.json.JSONException | IOException e) {
            return new ArrayList<>();
        }
    }

    private void open(Uri u) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (ActivityNotFoundException ignored) {
            // Aucun navigateur : rien à ouvrir.
        }
    }

    private void offline(LinearLayout body, IOException err) {
        empty(body, t("Can't reach the server"), (err instanceof Http.Status ? err.getMessage() + ". " : "")
                + t("Check your connection, then try again."), t("Try again"), () -> show(RESULTS));
    }

    private void choices(LinearLayout body, java.util.Collection<String> codes) {
        LinearLayout group = card();
        for (final String c : phones.regions(brand()).keySet()) {
            if (!codes.contains(c)) continue;
            if (group.getChildCount() > 0) group.addView(divider());
            group.addView(row(t(phones.regions(brand()).get(c)), c.startsWith("_") ? t("View") : c, () -> { region = c; remember(); show(RESULTS); }));
        }
        body.addView(group);
    }

    /** Interroge en même temps tous les projets qui peuvent connaître ce téléphone. */
    private void alternatives(final LinearLayout body) {
        final String code = phones.customCode(model);
        final List<String> sources = new ArrayList<>();
        if (phones.lineage(model) != null) sources.add(Custom.LINEAGE);
        if (brand().equals(Phones.PIXEL)) sources.add(0, Custom.GRAPHENE);
        if (!code.isEmpty()) Collections.addAll(sources, Custom.CRDROID, Custom.E);
        if (sources.isEmpty()) {
            noAlternative(body);
            return;
        }
        busy(body, t("Searching %s", TextUtils.join(", ", sources)));
        final int token = request;
        final Map<String, List<Release>> found = new java.util.HashMap<>();
        final List<String> down = new ArrayList<>();
        final int[] left = {sources.size()};
        for (final String s : sources) {
            pool.execute(() -> {
                List<Release> list = null;
                boolean failed = false;
                try {
                    list = Search.finder.custom(s, code);
                } catch (Fus.NotFound ignored) {
                    // Ce projet ne connaît pas l'appareil.
                } catch (IOException | RuntimeException e) {
                    failed = true;
                }
                final List<Release> l = list;
                final boolean f = failed;
                main.post(() -> {
                    if (token != request) return;
                    if (l != null) found.put(s, l);
                    if (f) down.add(s);
                    if (--left[0] > 0) return;
                    body.removeAllViews();
                    if (found.isEmpty() && !down.isEmpty()) offline(body, null);
                    else if (found.isEmpty()) noAlternative(body);
                    else alternatives(body, sources, found, down);
                });
            });
        }
    }

    private void noAlternative(LinearLayout body) {
        empty(body, t("No alternative ROM"), t("None of the projects Socle knows supports the %s. A ROM made for a similar model could brick the phone.", model), null, null);
    }

    private void alternatives(LinearLayout body, List<String> sources, Map<String, List<Release>> found, List<String> down) {
        List<String> notes = new ArrayList<>();
        String[] los = phones.lineage(model);
        if (los != null && "0".equals(los[2])) notes.add(t("The manufacturer doesn't officially allow unlocking this model, and no alternative ROM can be installed without unlocking."));
        if (los != null && !los[1].isEmpty()) notes.add(t("For LineageOS, the phone must be on the official Android %s firmware before installing.", los[1]));
        if (!down.isEmpty()) notes.add(t("Couldn't reach %s. Try again later.", TextUtils.join(", ", down)));
        if (!notes.isEmpty()) body.addView(notice(TextUtils.join("\n\n", notes)), box(-1, -2, 0, 16));
        List<Release> older = new ArrayList<>();
        boolean first = true;
        for (String s : sources) {
            List<Release> l = found.get(s);
            if (l == null) continue;
            hero(body, l.get(0), about(s), first, region);
            older.addAll(l.subList(1, l.size()));
            first = false;
        }
        older(body, older, region, t("Previous versions"));
    }

    private String about(String source) {
        switch (source) {
            case Custom.GRAPHENE: return t("Privacy and security first");
            case Custom.CRDROID: return t("Lots of customization options");
            case Custom.E: return t("Android without Google");
            default: return t("Clean, close to stock Android");
        }
    }

    private void twrp(final LinearLayout body) {
        final String folder = phones.twrp(model);
        if (folder.isEmpty()) {
            empty(body, t("No official TWRP"), t("TWRP doesn't support the %s. A version made for a similar model could brick the phone.", model), null, null);
            return;
        }
        busy(body, t("Searching %s", "TWRP"));
        final int token = request;
        pool.execute(() -> {
            List<Release> list = null;
            IOException error = null;
            try {
                list = Custom.twrpFor(Search.finder.custom(Custom.TWRP, folder), phones.twrpHow(model).startsWith("o"));
            } catch (IOException e) {
                error = e;
            }
            final List<Release> l = list;
            final IOException err = error;
            main.post(() -> {
                if (token != request) return;
                body.removeAllViews();
                if (err instanceof Fus.NotFound) {
                    empty(body, t("No official TWRP"), t("TWRP no longer offers a file for the %s.", model), null, null);
                } else if (l == null) {
                    offline(body, err);
                } else {
                    String warn = t("To install TWRP, you must unlock the phone, which erases everything on it.");
                    String os = l.get(0).patch;
                    if (!os.isEmpty()) warn += "\n\n" + t("This version was made for Android %s. On a newer Android, it may not be able to read your files.", os);
                    body.addView(notice(warn), box(-1, -2, 0, 16));
                    hero(body, l.get(0), t("Latest version"), true, region);
                    older(body, l.subList(1, l.size()), region, t("Previous versions"));
                }
            });
        });
    }

    private void releases(LinearLayout body, final List<Release> list, final String reg) {
        body.addView(text(brand().equals(Phones.PIXEL) ? t("Google factory image") + " · " + phones.codename(model)
                : brand().equals(Phones.NOTHING) ? t("Links listed by Nothing Archive, files on Google's servers. Newer partial updates may exist.")
                : brand().equals(Phones.XIAOMI) ? list.get(0).device : reg.equals(region) ? phones.region(reg)
                : t("%s, which also covers %s", phones.region(reg), t(String.valueOf(phones.regions.get(region)))), 15, p.muted), box(-1, -2, 0, 16));
        Release top = list.get(0);
        hero(body, top, top.beta ? t("Beta version") : installed(top) ? t("Latest version, already installed") : t("Latest version"), true, reg);
        if (Search.watchable(brand()) && !Settings.alerts(this)) {
            final TextView bell = (TextView) link(t("Alert me when a new one comes out"), null);
            click(bell, () -> {
                if (!isThisPhone() && !Saved.has(this, model)) Saved.set(this, model, region, true);
                alerts(true);
                bell.setText(t("Alerts are on. Socle checks once a day."));
                bell.setClickable(false);
            });
            body.addView(bell);
        }
        older(body, list.subList(1, list.size()), reg, brand().equals(Phones.XIAOMI) ? t("Other files") : t("Previous versions"));
    }

    private void hero(LinearLayout body, final Release top, String kicker, boolean primary, final String reg) {
        LinearLayout hero = card();
        hero.setPadding(dp(20), dp(20), dp(20), dp(20));
        hero.addView(text(kicker, 14, p.accent));
        hero.addView(title(headline(top), 22), box(-1, -2, 4, 2));
        String d = detail(top);
        if (!d.isEmpty()) hero.addView(text(d, 14, p.muted));
        hero.addView(button(t("View and download"), primary, () -> sheet(top, reg)), box(-1, -2, 18, 0));
        body.addView(hero, box(-1, -2, 0, 12));
    }

    private void older(LinearLayout body, List<Release> list, final String reg, String name) {
        if (list.isEmpty()) return;
        body.addView(text(name, 14, p.muted), box(-1, -2, 16, 10));
        LinearLayout group = card();
        for (final Release r : list) {
            if (group.getChildCount() > 0) group.addView(divider());
            LinearLayout row = column();
            row.setPadding(dp(18), dp(14), dp(18), dp(14));
            row.setBackground(ripple(Color.TRANSPARENT, 0));
            row.addView(text(headline(r) + (installed(r) ? " · " + t("installed") : ""), 16, p.ink));
            String d = detail(r);
            if (!d.isEmpty()) row.addView(text(d, 13, p.muted));
            click(row, () -> sheet(r, reg));
            group.addView(row);
        }
        body.addView(group);
    }

    /** Active ou coupe les alertes, en demandant s'il le faut le droit d'afficher des notifications. */
    private void alerts(boolean on) {
        Alerts.set(this, on);
        if (on) askNotes();
    }

    private void askNotes() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, ASK_NOTES);
        }
    }

    private String headline(Release r) {
        String w = r.when();
        if (!r.rom.isEmpty()) return r.version;
        if (!r.os.isEmpty()) return r.os + (w.isEmpty() ? "" : " · " + w);
        return w.isEmpty() ? r.pda() : w.substring(0, 1).toUpperCase(Locale.ROOT) + w.substring(1);
    }

    private String detail(Release r) {
        if (r.rom.equals(Custom.TWRP)) return (r.items.get(0).name.endsWith(".tar") ? t("File for Odin") : t("Image file")) + (r.date.isEmpty() ? "" : " · " + Text.day(r.date));
        if (!r.rom.isEmpty()) return Text.day(r.date) + (r.size() > 0 ? " · " + Text.size(r.size()) : "") + (r.patch.isEmpty() ? "" : " · " + t("patched %s", Text.day(r.patch)));
        if (brand().equals(Phones.NOTHING)) return r.version + (r.beta ? " · " + t("beta") : "");
        if (brand().equals(Phones.PIXEL)) return r.version + (r.patch.isEmpty() ? "" : " · " + r.patch);
        if (brand().equals(Phones.XIAOMI)) {
            return r.version + (r.beta ? " · " + t("beta") : "") + " · " + (r.computer ? t("with a computer") : t("from the phone"));
        }
        int b = Release.binary(r.pda());
        return r.pda() + (b < 0 ? "" : " · " + t("binary %s", b));
    }

    private boolean installed(Release r) {
        if (!r.rom.isEmpty() || !isThisPhone()) return false;
        if (brand().equals(Phones.NOTHING)) return Build.DISPLAY.replace('_', '-').contains(r.version);
        return r.pda().equals(Build.VERSION.INCREMENTAL) || brand().equals(Phones.PIXEL) && r.version.equals(Build.ID);
    }

    /** Cherche le modèle dans toutes les régions connues. */
    private void scan(final LinearLayout body) {
        body.removeAllViews();
        busy(body, t("Searching %s regions", phones.regions.size()));
        final int token = ++request;
        final String m = model;
        final List<String> found = Collections.synchronizedList(new ArrayList<>());
        final int[] left = {phones.regions.size(), 0};
        for (final String csc : phones.regions.keySet()) {
            pool.execute(() -> {
                boolean failed = false;
                if (token == request) {
                    try {
                        Fus.versionXml(m, csc);
                        found.add(csc);
                    } catch (Fus.NotFound ignored) {
                    } catch (IOException e) {
                        failed = true;
                    }
                }
                final boolean f = failed;
                main.post(() -> {
                    if (f) left[1]++;
                    if (--left[0] == 0 && token == request) scanned(body, found, left[1]);
                });
            });
        }
    }

    private void scanned(LinearLayout body, List<String> found, int failures) {
        body.removeAllViews();
        if (found.isEmpty()) {
            boolean net = failures > phones.regions.size() / 2;
            empty(body, net ? t("Can't reach the server") : t("No ROM found"), net ? t("Check your connection, then try again.")
                    : t("Check the model number %s: a single letter makes a difference.", model),
                    net ? t("Try again") : t("Change model"), () -> { if (net) scan(body); else show(PICK_MODEL); });
            return;
        }
        body.addView(text(t("Available in these regions"), 15, p.muted), box(-1, -2, 0, 16));
        choices(body, found);
    }

    /** Détails d'une version avant de lancer le téléchargement. */
    private void sheet(final Release r, final String reg) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final LinearLayout s = column();
        s.setPadding(dp(24), dp(26), dp(24), dp(24));
        GradientDrawable bg = shape(p.surface, 0);
        float c = dp(28);
        bg.setCornerRadii(new float[]{c, c, c, c, 0, 0, 0, 0});
        s.setBackground(bg);
        s.addView(title(headline(r), 26));
        s.addView(text(phones.name(model) + " · " + model, 15, p.muted), box(-1, -2, 2, 18));
        final LinearLayout facts = column();
        s.addView(facts, box(-1, -2, 0, 20));
        final LinearLayout actions = column();
        s.addView(actions);
        Motion.alive(facts);
        Motion.alive(actions);
        ScrollView sv = new ScrollView(this);
        sv.addView(s);
        d.setContentView(sv);
        Window w = d.getWindow();
        w.setLayout(-1, -2);
        w.setGravity(Gravity.BOTTOM);
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setNavigationBarColor(p.surface);
        w.setWindowAnimations(R.style.Sheet);
        d.show();

        fact(facts, t("Version"), r.pda());
        if (r.rom.isEmpty()) {
            if (Phones.hasRegions(brand())) fact(facts, t("Region"), phones.region(reg));
            fact(facts, t("Installation"), guideFor(r).equals(Guide.MIUI) || guideFor(r).equals(Guide.NOTHING) ? t("From the phone") : t("With a computer"));
        } else {
            fact(facts, t("Installation"), t("With a computer, on an unlocked phone"));
        }
        if (r.size() > 0) {
            if (r.items.size() > 1) fact(facts, t("Files"), t("The ROM and %s installation files", r.items.size() - 1));
            ready(d, reg, facts, actions, r, r.items, headline(r));
            return;
        }
        busy(actions, t("Checking the size"));
        final String m = model;
        pool.execute(() -> {
            Job.Item item = null;
            String error = null;
            try {
                item = new Job.Item();
                if (r.items.isEmpty()) {
                    Fus.Info info = Search.finder.inform(m, reg, r.version);
                    item.name = info.plainName();
                    item.size = info.size;
                } else {
                    Job.Item from = r.items.get(0);
                    item.name = from.name;
                    item.url = from.url;
                    item.sum = from.sum;
                    Search.finder.complete(item);
                }
            } catch (Fus.NotFound e) {
                item = null;
                error = t("Samsung no longer offers this version for download.");
            } catch (IOException e) {
                item = null;
                error = t("Couldn't prepare the download: %s", e.getMessage());
            }
            final Job.Item i = item;
            final String err = error;
            main.post(() -> {
                if (!d.isShowing()) return;
                actions.removeAllViews();
                if (i == null) {
                    actions.addView(notice(err));
                    return;
                }
                ready(d, reg, facts, actions, r, Collections.singletonList(i), headline(r));
            });
        });
    }

    private void ready(final Dialog d, final String reg, LinearLayout facts, LinearLayout actions, final Release r,
                       final List<Job.Item> items, final String label) {
        long size = 0;
        for (Job.Item i : items) size += i.size;
        long free = Store.free(this);
        fact(facts, t("Size"), Text.size(size));
        if (free >= 0) fact(facts, t("Free space"), Text.size(free));
        int mine = isThisPhone() && brand().equals(Phones.SAMSUNG) ? Release.binary(Build.VERSION.INCREMENTAL) : -1;
        if (official() && mine > Release.binary(r.pda())) {
            actions.addView(notice(t("Your phone is on binary %s. Samsung blocks going back to a version with a lower binary.", mine)),
                    box(-1, -2, 0, 16));
        }
        if (free >= 0 && free < size + 300_000_000L) {
            actions.addView(notice(t("You need %s more free space.", Text.size(size + 300_000_000L - free))));
            return;
        }
        final boolean mobile = Settings.wifiOnly(this) && DownloadService.isMetered(this);
        final Job now = DownloadService.current(this);
        final boolean busy = now != null && now.state != Job.DONE && now.state != Job.SCHEDULED;
        java.util.function.BiConsumer<Boolean, Long> go = (any, at) -> {
            d.dismiss();
            Job j = new Job();
            j.device = phones.name(model);
            j.model = model;
            j.region = reg;
            j.version = r.version;
            j.label = label;
            j.official = r.rom.isEmpty();
            j.guide = guideFor(r);
            j.link = linkFor(r);
            j.anyNetwork = any;
            j.at = at;
            j.night = at > 0;
            for (Job.Item i : items) {
                Job.Item k = new Job.Item();
                k.name = i.name;
                k.url = i.url;
                k.sum = i.sum;
                k.size = i.size;
                j.items.add(k);
            }
            launch(j);
        };
        actions.addView(button(busy ? t("Add to the queue") : mobile ? t("Download on Wi-Fi") : t("Download %s", Text.size(size)), true, () -> go.accept(false, 0L)));
        if (mobile) actions.addView(link(t("Use mobile data"), () -> go.accept(true, 0L)), box(-1, -2, 6, 0));
        LinearLayout more = new LinearLayout(this);
        more.addView(link(t("Download later"), () -> new android.app.TimePickerDialog(this, (x, h, min) -> go.accept(false, Night.next(h, min)), 1, 0, true).show()),
                new LinearLayout.LayoutParams(0, -2, 1));
        more.addView(link(t("How to install"), () -> {
            d.dismiss();
            Job j = new Job();
            j.device = phones.name(model);
            j.model = model;
            j.guide = guideFor(r);
            j.link = linkFor(r);
            j.items.addAll(items);
            openGuide(j);
        }), new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(more, box(-1, -2, 6, 0));
        TextView t = text(busy ? t("It will start after the current download.")
                : mobile ? t("You're not on Wi-Fi. The download will start as soon as you are.") : t("Wi-Fi is recommended."), 13, p.muted);
        t.setGravity(Gravity.CENTER);
        actions.addView(t, box(-1, -2, 8, 0));
    }

    private String guideFor(Release r) {
        if (r.rom.isEmpty()) return Guide.forOfficial(brand(), r.computer);
        return r.rom.equals(Custom.TWRP) ? Guide.TWRP + phones.twrpHow(model) : r.rom.equals(Custom.GRAPHENE) ? Guide.GRAPHENE : Guide.CUSTOM;
    }

    /** Page d'aide officielle du projet, pour ce modèle quand elle existe. */
    private String linkFor(Release r) {
        String code = phones.customCode(model);
        switch (r.rom) {
            case Custom.LINEAGE: return "https://wiki.lineageos.org/devices/" + code + "/install/";
            case Custom.E: return "https://doc.e.foundation/devices/" + code;
            case Custom.GRAPHENE: return "https://grapheneos.org/install/web";
            case Custom.TWRP: return phones.twrpPage(model);
            default: return r.link.startsWith("https://") ? r.link : "";
        }
    }

    private void launch(Job j) {
        if (Store.mustAskStorage(this)) {
            waiting = j;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, ASK_STORAGE);
            return;
        }
        askNotes();
        if (DownloadService.submit(this, j)) android.widget.Toast.makeText(this, t("Added to the queue"), android.widget.Toast.LENGTH_SHORT).show();
        show(JOB);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code != ASK_STORAGE || waiting == null) return;
        Job j = waiting;
        waiting = null;
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) launch(j);
        else new AlertDialog.Builder(this).setMessage(t("Without storage access, the ROM can't be saved."))
                .setPositiveButton(t("Got it"), null).show();
    }

    // ---- Téléchargement ----

    private View job() {
        final Job j = DownloadService.current(this);
        LinearLayout page = column();
        page.addView(header(""));
        LinearLayout body = column();
        body.setPadding(dp(24), 0, dp(24), dp(24));
        page.addView(scroll(body), new LinearLayout.LayoutParams(-1, 0, 1));
        final LinearLayout foot = column();
        foot.setPadding(dp(24), dp(8), dp(24), dp(16));
        page.addView(foot);

        final PhoneView pv = new PhoneView(this, p);
        body.addView(pv, box(-1, dp(270), 8, 26));
        final TextView big = title("", 52), sub = text("", 16, p.ink), more = text("", 14, p.muted);
        for (TextView t : new TextView[]{big, sub, more}) {
            t.setGravity(Gravity.CENTER);
            body.addView(t, box(-1, -2, 0, 6));
        }
        final LinearLayout extra = column(), queue = column();
        body.addView(extra, box(-1, -2, 18, 0));
        Motion.alive(extra);
        Motion.alive(foot);
        body.addView(queue);
        queue(queue);

        main.post(new Runnable() {
            int last = -1;

            @Override public void run() {
                if (screen != JOB) return;
                if (DownloadService.job != j) { show(DownloadService.job == null ? HOME : JOB); return; }
                pv.set(j.progress(), j.state == Job.RUNNING);
                if (j.state == Job.RUNNING || j.state == Job.PAUSED) big.setText(Text.percent(j.progress()));
                if (j.state == Job.RUNNING) {
                    more.setText(t("%s of %s", Text.size(j.received()), Text.size(j.total()))
                            + (j.speed > 0 ? " · " + Text.size(j.speed) + t("/s") : ""));
                    sub.setText(DownloadService.status(j));
                } else if (j.state == Job.CHECKING) {
                    long size = j.items.get(Math.min(j.index, j.items.size() - 1)).size;
                    more.setText(Text.percent(size == 0 ? 0 : Math.min(1f, (float) j.checked / size)) + " · " + t("checking that the file is intact"));
                }
                int now = j.waiting ? j.night && !DownloadService.plugged ? -3 : -2 : j.state;
                if (now != last) {
                    if (now == Job.DONE) pv.finish(last >= 0);
                    if (last != -1) Motion.pop(big);
                    last = now;
                    state(j, big, sub, more, extra, foot);
                }
                main.postDelayed(this, 400);
            }
        });
        return page;
    }

    private void state(final Job j, TextView big, TextView sub, TextView more, LinearLayout extra, LinearLayout foot) {
        extra.removeAllViews();
        foot.removeAllViews();
        big.setTextSize(j.state == Job.RUNNING || j.state == Job.PAUSED ? 52 : 34);
        Runnable stop = () -> new AlertDialog.Builder(this).setTitle(t("Cancel this download?"))
                .setMessage(t("What has been downloaded so far will be deleted.")).setNegativeButton(t("Keep downloading"), null)
                .setPositiveButton(t("Cancel download"), (d, w) -> { DownloadService.cancel(this); show(HOME); }).show();
        switch (j.state) {
            case Job.RUNNING:
            case Job.CHECKING:
                if (j.state == Job.CHECKING) {
                    big.setText(t("Verifying"));
                    sub.setText(j.device);
                }
                if (j.waiting && j.night && !DownloadService.plugged) foot.addView(button(t("Continue without the charger"), true, () -> {
                    j.night = false;
                    Store.save(this, j);
                }), box(-1, -2, 0, 10));
                else if (j.waiting) foot.addView(button(t("Use mobile data"), true, () -> {
                    j.anyNetwork = true;
                    Store.save(this, j);
                }), box(-1, -2, 0, 10));
                foot.addView(button(t("Pause"), false, () -> DownloadService.pause(this)));
                foot.addView(link(t("Cancel download"), stop));
                break;
            case Job.SCHEDULED:
                big.setText(Text.hour(j.at));
                sub.setText(t("Download scheduled"));
                more.setText(j.device + " · " + Text.size(j.total()) + "\n" + t("It will start if the phone is charging. You can close Socle."));
                foot.addView(button(t("Start now"), true, () -> DownloadService.prefer(this, j)));
                foot.addView(link(t("Cancel download"), stop));
                break;
            case Job.PAUSED:
                sub.setText(t("Paused"));
                more.setText(j.device + " · " + t("%s of %s", Text.size(j.received()), Text.size(j.total())));
                foot.addView(button(t("Resume"), true, () -> DownloadService.start(this, j)));
                foot.addView(link(t("Cancel download"), stop));
                break;
            case Job.FAILED:
                big.setText(t("Interrupted"));
                sub.setText(j.error);
                more.setText(j.device + " · " + t("%s received", Text.percent(j.progress())));
                foot.addView(button(t("Resume"), true, () -> DownloadService.start(this, j)));
                foot.addView(link(t("Cancel download"), stop));
                break;
            default:
                big.setText(j.guide.startsWith(Guide.TWRP) ? t("File ready") : t("ROM ready"));
                sub.setText(j.device + " · " + j.label);
                more.setText(t("File complete and verified"));
                LinearLayout c = card();
                c.setPadding(dp(18), dp(16), dp(18), dp(16));
                c.addView(text(Store.place(this, j.items.get(0).uri), 14, p.muted));
                for (Job.Item i : j.items) c.addView(text(i.name, 14, p.ink), box(-1, -2, 6, 0));
                extra.addView(c);
                if (!j.help.isEmpty()) extra.addView(text(j.help, 14, p.muted), box(-1, -2, 16, 0));
                if (j.guide.isEmpty()) foot.addView(button(t("Open downloads"), true, this::downloads));
                else {
                    foot.addView(button(t("How to install"), true, () -> openGuide(j)));
                    foot.addView(link(t("Open downloads"), this::downloads));
                }
                foot.addView(link(t("Done"), () -> { DownloadService.cancel(this); show(HOME); }));
        }
    }

    /** Téléchargements suivants, avec de quoi les lancer tout de suite ou les retirer. */
    private void queue(final LinearLayout q) {
        q.removeAllViews();
        List<Job> all = Queue.all(this);
        if (all.isEmpty()) return;
        q.addView(text(t("Up next"), 14, p.muted), box(-1, -2, 28, 10));
        for (int i = 0; i < all.size(); i++) {
            final Job j = all.get(i);
            final int k = i;
            LinearLayout c = card();
            c.setPadding(dp(18), dp(14), dp(18), dp(4));
            c.addView(text(j.device, 16, p.ink));
            c.addView(text(j.label + " · " + Text.size(j.total()) + (j.received() > 0 ? " · " + Text.percent(j.progress()) : "")
                    + (j.at > System.currentTimeMillis() ? " · " + Text.hour(j.at) : ""), 13, p.muted));
            LinearLayout acts = new LinearLayout(this);
            acts.addView(link(t("Start now"), () -> {
                Job n = Queue.remove(this, k);
                if (n != null) DownloadService.prefer(this, n);
                show(JOB);
            }), new LinearLayout.LayoutParams(0, -2, 1));
            acts.addView(link(t("Remove"), () -> {
                Job n = Queue.remove(this, k);
                if (n != null) for (Job.Item x : n.items) Store.delete(this, x.uri);
                queue(q);
            }), new LinearLayout.LayoutParams(0, -2, 1));
            c.addView(acts, box(-1, -2, 4, 0));
            q.addView(c, box(-1, -2, 0, 10));
        }
    }

    // ---- Guide d'installation ----

    void openGuide(Job j) {
        guided = j;
        before = screen;
        show(GUIDE);
    }

    private View guide() {
        final Job j = guided;
        LinearLayout page = page(t("How to install"));
        LinearLayout body = (LinearLayout) page.getTag();
        final List<Guide.Step> steps = Guide.steps(j.guide, phones.brand(j.model), phones.bootKeys(j.model), phones.recoveryKeys(j.model), j.items.get(0).name);
        final android.content.SharedPreferences prefs = getSharedPreferences("guide", 0);
        final String key = j.model + "|" + j.guide;
        body.addView(text(j.device + " · " + j.model, 15, p.muted), box(-1, -2, 0, 4));
        final TextView count = title("", 20);
        body.addView(count, box(-1, -2, 0, 10));
        final ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(steps.size() * 100);
        bar.setProgressTintList(ColorStateList.valueOf(p.accent));
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        body.addView(bar, box(-1, dp(8), 0, 16));
        final int[] done = {prefs.getInt(key, 0)};
        final Runnable tally = () -> {
            int n = Integer.bitCount(done[0]);
            count.setText(n == steps.size() ? t("All done") : t("%s of %s steps done", n, steps.size()));
            bar.setProgress(n * 100, Motion.on());
        };
        done[0] &= (1 << steps.size()) - 1;
        tally.run();
        for (int i = 0; i < steps.size(); i++) {
            final Guide.Step s = steps.get(i);
            final int bit = 1 << i;
            final LinearLayout c = card();
            c.setPadding(dp(18), dp(18), dp(18), dp(18));
            LinearLayout top = new LinearLayout(this);
            top.setGravity(Gravity.CENTER_VERTICAL);
            final ImageView icon = new ImageView(this);
            icon.setScaleType(ImageView.ScaleType.CENTER);
            top.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));
            TextView name = title((i + 1) + ". " + s.title, 18);
            name.setPadding(dp(14), 0, 0, 0);
            top.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            c.addView(top);
            TextView what = text(s.text, 15, p.muted);
            what.setTextIsSelectable(true);
            c.addView(what, box(-1, -2, 12, 0));
            if (!s.warn.isEmpty()) c.addView(notice(s.warn), box(-1, -2, 12, 0));
            final TextView tick = (TextView) link("", null);
            final Runnable paint = () -> {
                boolean on = (done[0] & bit) != 0;
                icon.setImageResource(on ? R.drawable.ic_g_done : ICONS[s.icon]);
                icon.setColorFilter(on ? p.onAccent : p.accent);
                icon.setBackground(shape(on ? p.accent : p.tint, 16));
                tick.setText(on ? t("Done. Tap to undo") : t("Mark as done"));
            };
            paint.run();
            c.setAlpha((done[0] & bit) != 0 ? .6f : 1);
            click(tick, () -> {
                done[0] ^= bit;
                prefs.edit().putInt(key, done[0]).apply();
                paint.run();
                tally.run();
                float fade = (done[0] & bit) != 0 ? .6f : 1;
                if (Motion.on()) c.animate().alpha(fade).setStartDelay(0).setDuration(260); else c.setAlpha(fade);
                Motion.pop(icon);
                if (done[0] == (1 << steps.size()) - 1) Motion.pop(count);
            });
            tick.setBackground(ripple(p.tint, 14));
            Motion.press(tick);
            c.addView(tick, box(-1, -2, 14, 0));
            body.addView(c, box(-1, -2, 0, 12));
        }
        if (j.link.startsWith("https://")) body.addView(button(t("Open the project's guide"), true, () -> open(Uri.parse(j.link))), box(-1, -2, 8, 0));
        body.addView(text(t("Method names and menus can change slightly from one model to another. If something doesn't match, stop and look it up for your exact model."), 13, p.muted), box(-1, -2, 16, 0));
        return page;
    }

    private static final int[] ICONS = {R.drawable.ic_g_save, R.drawable.ic_g_computer, R.drawable.ic_g_unlock, R.drawable.ic_g_keys,
            R.drawable.ic_g_flash, R.drawable.ic_g_phone, R.drawable.ic_g_wait, R.drawable.ic_g_file};

    // ---- Contrôle d'un fichier ----

    private Uri checked;
    private String checkedName = "";

    private View check() {
        final LinearLayout page = page(t("Check a file"));
        final LinearLayout body = (LinearLayout) page.getTag();
        body.addView(text(t("See whether a ROM already on your phone is complete, before you install it."), 15, p.muted), box(-1, -2, 0, 16));
        LinearLayout group = card();
        group.addView(row(t("File"), checked == null ? t("Choose") : checkedName, () -> {
            try {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK_FILE);
            } catch (ActivityNotFoundException e) {
                android.widget.Toast.makeText(this, t("No file app found"), android.widget.Toast.LENGTH_LONG).show();
            }
        }));
        body.addView(group, box(-1, -2, 0, 12));
        final EditText sum = new EditText(this);
        sum.setHint(t("Expected checksum (optional)"));
        sum.setHintTextColor(p.muted);
        sum.setTextColor(p.ink);
        sum.setTextSize(15);
        sum.setSingleLine(true);
        sum.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        sum.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        sum.setBackground(shape(p.surface, 16));
        sum.setPadding(dp(18), dp(16), dp(18), dp(16));
        body.addView(sum, box(-1, -2, 0, 16));
        final LinearLayout result = column();
        if (checked != null) body.addView(button(t("Check"), true, () -> inspect(result, sum.getText().toString())));
        Motion.alive(result);
        body.addView(result, box(-1, -2, 16, 0));
        return page;
    }

    private void inspect(final LinearLayout result, String typed) {
        final int token = ++request;
        final Uri u = checked;
        final String name = checkedName, want = typed.trim().isEmpty() ? Library.sum(this, name) : typed;
        result.removeAllViews();
        busy(result, t("Reading the file"));
        final TextView line = (TextView) result.getChildAt(1);
        pool.execute(() -> {
            Verify.Report r = null;
            String error = "";
            try (android.os.ParcelFileDescriptor f = getContentResolver().openFileDescriptor(u, "r");
                 java.io.FileInputStream in = new java.io.FileInputStream(f.getFileDescriptor())) {
                final long size = f.getStatSize();
                if (size <= 0) throw new IOException(t("This file can't be read from here. Copy it to your phone first."));
                r = Verify.inspect(in.getChannel(), name, want, new Engine.Progress() {
                    long last;

                    @Override public void at(long offset) {
                        if (System.nanoTime() - last < 200_000_000L) return;
                        last = System.nanoTime();
                        main.post(() -> { if (token == request) line.setText(t("Reading the file") + " · " + Text.percent(Math.min(1, (float) offset / size))); });
                    }

                    @Override public boolean stopped() { return token != request; }
                });
            } catch (IOException | RuntimeException e) {
                error = e.getMessage() == null ? t("Unexpected error") : e.getMessage();
            }
            final Verify.Report done = r;
            final String err = error;
            main.post(() -> {
                if (token != request) return;
                result.removeAllViews();
                if (done == null) {
                    result.addView(notice(err));
                    return;
                }
                LinearLayout c = card();
                c.setPadding(dp(18), dp(18), dp(18), dp(18));
                TextView head = title(done.verdict == Verify.OK ? t("File intact") : done.verdict == Verify.BAD ? t("Damaged file") : t("Can't tell"), 24);
                head.setTextColor(done.verdict == Verify.OK ? p.accent : done.verdict == Verify.BAD ? p.warn : p.ink);
                c.addView(head);
                c.addView(text(done.why, 15, p.ink), box(-1, -2, 6, 12));
                for (String[] h : new String[][]{{"SHA-256", done.sha256}, {"MD5", done.md5}}) {
                    c.addView(text(h[0], 13, p.muted), box(-1, -2, 6, 0));
                    TextView v = text(h[1], 13, p.ink);
                    v.setTypeface(Typeface.MONOSPACE);
                    v.setTextIsSelectable(true);
                    c.addView(v);
                }
                result.addView(c);
            });
        });
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        Uri u = data == null ? null : data.getData();
        if (result != RESULT_OK || u == null) return;
        if (code == PICK_FOLDER) {
            try {
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                Settings.folder(this, u.toString());
            } catch (SecurityException e) {
                android.widget.Toast.makeText(this, t("Android doesn't allow this folder. Choose another one."), android.widget.Toast.LENGTH_LONG).show();
            }
            show(SETTINGS);
        } else if (code == PICK_FILE) {
            checked = u;
            checkedName = String.valueOf(u.getLastPathSegment()).replaceFirst(".*[/:]", "");
            try (android.database.Cursor q = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (q != null && q.moveToFirst() && q.getString(0) != null) checkedName = q.getString(0);
            } catch (RuntimeException ignored) {
                // Le nom tiré de l'adresse suffira.
            }
            show(CHECK);
        }
    }

    private void downloads() {
        try {
            startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS));
        } catch (ActivityNotFoundException e) {
            android.widget.Toast.makeText(this, t("Open your files app, then Download"), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    // ---- Paramètres ----

    private LinearLayout page(String name) {
        LinearLayout page = column();
        page.addView(header(name));
        LinearLayout body = column();
        body.setPadding(dp(24), dp(8), dp(24), dp(32));
        page.addView(scroll(body), new LinearLayout.LayoutParams(-1, 0, 1));
        page.setTag(body);
        return page;
    }

    private void section(LinearLayout body, String name) {
        body.addView(text(name, 14, p.muted), box(-1, -2, 24, 10));
    }

    private View settings() {
        LinearLayout page = page(t("Settings"));
        LinearLayout body = (LinearLayout) page.getTag();

        final LinearLayout update = card();
        body.addView(update);
        main.post(new Runnable() {
            String last = "";

            @Override public void run() {
                if (screen != SETTINGS) return;
                String now = Updater.state + Updater.error + (Updater.state == Updater.LOADING ? Updater.percent : "");
                if (!now.equals(last)) {
                    last = now;
                    update(update);
                }
                main.postDelayed(this, 250);
            }
        });

        section(body, t("Language"));
        body.addView(segments("lang", Settings.french(this) ? 1 : 0, i -> {
            Settings.french(this, i == 1);
            latest.clear();
            restart();
        }, "English", "Français"));

        section(body, t("ROM search"));
        final boolean auto = Settings.auto(this);
        body.addView(segments("auto", auto ? 0 : 1, i -> {
            Settings.auto(this, i == 0);
            if (i == 0) {
                getSharedPreferences("phone", 0).edit().clear().apply();
                recall();
            } else {
                remember();
            }
            show(SETTINGS);
        }, t("Automatic"), t("Manual")), box(-1, -2, 0, 10));
        body.addView(text(auto ? t("Socle detects your phone and looks for its latest ROM when it opens.")
                : t("You choose the model and region. Socle only searches when you ask."), 14, p.muted));

        LinearLayout news = card();
        news.addView(toggle(t("New ROM alerts"), t("Once a day, for this phone and your saved phones"), Settings.alerts(this), this::alerts));
        body.addView(news, box(-1, -2, 14, 0));

        section(body, t("Downloads"));
        LinearLayout net = card();
        net.addView(toggle(t("Wi-Fi only"), t("Saves your mobile data"), Settings.wifiOnly(this), v -> Settings.wifiOnly(this, v)));
        net.addView(divider());
        int n = Library.all(this).size();
        net.addView(row(t("My ROMs"), n == 0 ? t("None") : String.valueOf(n), () -> show(LIBRARY)));
        net.addView(divider());
        final String folder = Settings.folder(this);
        net.addView(row(t("Folder"), Store.place(this, folder), () -> {
            if (folder.isEmpty()) {
                pickFolder();
                return;
            }
            new AlertDialog.Builder(this).setTitle(t("Download folder")).setMessage(Store.place(this, folder))
                    .setPositiveButton(t("Change"), (x, y) -> pickFolder())
                    .setNegativeButton(t("Use Download › %s", Store.FOLDER), (x, y) -> { Settings.folder(this, ""); show(SETTINGS); }).show();
        }));
        net.addView(divider());
        net.addView(row(t("Check a file"), t("Open"), () -> show(CHECK)));
        body.addView(net);

        section(body, t("Appearance"));
        body.addView(segments("theme", Settings.theme(this), i -> {
            Settings.theme(this, i);
            restart();
        }, t("System"), t("Light"), t("Dark")));
        body.addView(colors(), box(-1, -2, 12, 0));

        section(body, t("Help"));
        LinearLayout help = card();
        help.addView(row(t("Phone info"), t("View"), () -> show(INFO)));
        help.addView(divider());
        help.addView(row(t("Report a problem"), "GitHub", () -> open(Uri.parse(Updater.REPO + "/issues"))));
        help.addView(divider());
        help.addView(row(t("Source code"), "GitHub", () -> open(Uri.parse(Updater.REPO))));
        body.addView(help);

        LinearLayout by = column();
        by.setPadding(dp(16), dp(14), dp(16), dp(14));
        by.setBackground(ripple(Color.TRANSPARENT, 18));
        TextView made = text(t("An app by"), 13, p.muted), who = title("@" + Updater.OWNER, 20);
        made.setGravity(Gravity.CENTER);
        who.setGravity(Gravity.CENTER);
        by.addView(made);
        by.addView(who, box(-1, -2, 2, 0));
        click(by, () -> open(Uri.parse("https://github.com/" + Updater.OWNER)));
        body.addView(by, box(-1, -2, 28, 0));
        return page;
    }

    private void pickFolder() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK_FOLDER);
        } catch (ActivityNotFoundException e) {
            android.widget.Toast.makeText(this, t("No file app found"), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private View colors() {
        LinearLayout l = new LinearLayout(this);
        String[] names = {t("Green"), t("Blue"), t("Violet"), t("Phone's color")};
        int now = Settings.color(this);
        for (int i = 0; i < (Build.VERSION.SDK_INT >= 31 ? 4 : 3); i++) {
            final int k = i;
            TextView dot = text(i == now ? "✓" : "", 20, p.bg);
            dot.setGravity(Gravity.CENTER);
            int c = i == Settings.DYNAMIC ? getColor(p.dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600) : getColor(Palette.accentOf(i));
            dot.setBackground(ripple(c, 24));
            TextView name = text(names[i], 13, i == now ? p.ink : p.muted);
            name.setGravity(Gravity.CENTER);
            LinearLayout one = column();
            one.setGravity(Gravity.CENTER_HORIZONTAL);
            one.setPadding(0, dp(8), 0, dp(8));
            one.addView(dot, new LinearLayout.LayoutParams(dp(48), dp(48)));
            one.addView(name, box(-1, -2, 6, 0));
            one.setSelected(i == now);
            one.setBackground(ripple(Color.TRANSPARENT, 16));
            click(one, () -> {
                if (k == Settings.color(this)) return;
                Settings.color(this, k);
                restart();
            });
            Motion.press(one);
            l.addView(one, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return l;
    }

    private void update(LinearLayout c) {
        c.removeAllViews();
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        int s = Updater.state;
        Updater.Update u = Updater.found;
        c.addView(title("Socle " + Updater.installed(this), 20));
        String line = s == Updater.CHECKING || s == Updater.IDLE ? t("Checking for updates…") : s == Updater.CURRENT ? t("Up to date")
                : s == Updater.FAILED ? t("Couldn't check for updates") : s == Updater.LOADING ? t("Downloading") + " · " + Updater.percent + "%"
                : t("Version %s is available", u.version);
        c.addView(text(line, 15, s == Updater.CURRENT || s == Updater.AVAILABLE ? p.accent : p.muted), box(-1, -2, 2, 0));
        if (!Updater.error.isEmpty()) c.addView(notice(Updater.error), box(-1, -2, 12, 0));
        if (s == Updater.AVAILABLE) c.addView(button(t("Update"), true, () -> Updater.begin(this)), box(-1, -2, 14, 0));
        else if (s == Updater.FAILED) c.addView(button(t("Try again"), false, () -> Updater.refresh(this, true)), box(-1, -2, 14, 0));
        else if (s == Updater.CURRENT) {
            View again = link(t("Check again"), () -> Updater.refresh(this, true));
            ((TextView) again).setGravity(Gravity.CENTER_VERTICAL);
            c.addView(again);
        }
    }

    private View toggle(String label, String why, boolean on, java.util.function.Consumer<Boolean> set) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setMinimumHeight(dp(64));
        l.setPadding(dp(18), dp(10), dp(14), dp(10));
        LinearLayout t = column();
        t.addView(text(label, 16, p.ink));
        t.addView(text(why, 13, p.muted));
        l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        Switch s = new Switch(this);
        s.setChecked(on);
        s.setContentDescription(label);
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(st, new int[]{p.accent, p.dark ? 0xFFB9C6C1 : 0xFFFFFFFF}));
        s.setTrackTintList(new ColorStateList(st, new int[]{p.accent, p.muted}));
        s.setOnCheckedChangeListener((x, v) -> set.accept(v));
        l.addView(s, new LinearLayout.LayoutParams(-2, dp(48)));
        l.setBackground(ripple(Color.TRANSPARENT, 0));
        l.setOnClickListener(x -> s.toggle());
        // Pour TalkBack, seul l'interrupteur compte.
        l.setFocusable(false);
        l.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return l;
    }

    private View library() {
        LinearLayout page = page(t("My ROMs"));
        LinearLayout body = (LinearLayout) page.getTag();
        List<Job> all = Library.all(this);
        if (all.isEmpty()) {
            empty(body, t("No ROMs yet"), t("ROMs you download will appear here."), t("Find a ROM"), () -> show(HOME));
            return page;
        }
        long sum = 0, free = Store.free(this);
        for (Job j : all) sum += j.total();
        body.addView(text(free < 0 ? t("%s used", Text.size(sum)) : t("%s used · %s free", Text.size(sum), Text.size(free)), 15, p.muted), box(-1, -2, 0, 16));
        for (final Job j : all) {
            LinearLayout c = card();
            c.setPadding(dp(18), dp(16), dp(18), dp(6));
            c.addView(title(j.device, 20));
            c.addView(text(j.label + " · " + Text.size(j.total()), 14, p.muted), box(-1, -2, 2, 0));
            LinearLayout acts = new LinearLayout(this);
            if (!j.guide.isEmpty()) acts.addView(link(t("How to install"), () -> openGuide(j)), new LinearLayout.LayoutParams(0, -2, 1));
            else if (!j.help.isEmpty()) acts.addView(link(t("How to install"), () -> new AlertDialog.Builder(this).setTitle(t("Install this ROM"))
                    .setMessage(j.help).setPositiveButton(t("Got it"), null).show()), new LinearLayout.LayoutParams(0, -2, 1));
            acts.addView(link(t("Delete"), () -> new AlertDialog.Builder(this).setTitle(t("Delete this ROM?"))
                    .setMessage(t("%s will be freed up.", Text.size(j.total()))).setNegativeButton(t("Keep"), null)
                    .setPositiveButton(t("Delete"), (d, w) -> {
                        Job now = DownloadService.current(this);
                        if (now != null && now.state == Job.DONE && now.items.get(0).uri.equals(j.items.get(0).uri)) DownloadService.cancel(this);
                        Library.delete(this, j);
                        show(LIBRARY);
                    }).show()), new LinearLayout.LayoutParams(0, -2, 1));
            c.addView(acts, box(-1, -2, 8, 0));
            body.addView(c, box(-1, -2, 0, 12));
        }
        body.addView(link(t("Open downloads"), this::downloads));
        return page;
    }

    private View info() {
        LinearLayout page = page(t("Phone info"));
        LinearLayout body = (LinearLayout) page.getTag();
        Map<String, String> m = new java.util.LinkedHashMap<>();
        boolean known = Phones.brandHere() != null;
        m.put(t("Name"), known ? phones.name(Phones.thisModel()) : Build.MANUFACTURER + " " + Build.MODEL);
        m.put(t("Model number"), known ? Phones.thisModel() : Build.MODEL);
        m.put(t("Codename"), Build.DEVICE);
        if (!Phones.thisRegion().isEmpty()) m.put(t("Region"), phones.region(Phones.thisRegion()));
        m.put(t("Android"), Build.VERSION.RELEASE);
        m.put(t("Security patch"), Text.day(Build.VERSION.SECURITY_PATCH));
        m.put(t("Version"), Build.VERSION.INCREMENTAL);
        int b = Phones.SAMSUNG.equals(Phones.brandHere()) ? Release.binary(Build.VERSION.INCREMENTAL) : -1;
        if (b >= 0) m.put(t("Binary"), String.valueOf(b));
        if (Store.free(this) >= 0) m.put(t("Free space"), Text.size(Store.free(this)));
        LinearLayout c = card();
        c.setPadding(dp(18), dp(10), dp(18), dp(10));
        StringBuilder all = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) {
            fact(c, e.getKey(), e.getValue());
            all.append(e.getKey()).append(" : ").append(e.getValue()).append('\n');
        }
        body.addView(c, box(-1, -2, 0, 16));
        body.addView(button(t("Copy"), false, () -> {
            getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("Phone", all.toString().trim()));
            // Android 13 et plus affiche déjà sa propre confirmation.
            if (Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(this, t("Copied"), android.widget.Toast.LENGTH_SHORT).show();
        }));
        body.addView(text(t("Handy when asking for help. Nothing is sent."), 13, p.muted), box(-1, -2, 12, 0));
        return page;
    }

    // ---- Briques d'interface ----

    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** Sur tablette, le contenu garde une largeur lisible. */
    private ScrollView scroll(View v) {
        ScrollView s = new ScrollView(this);
        s.setVerticalScrollBarEnabled(false);
        s.addView(v, new FrameLayout.LayoutParams(wide(), -2, Gravity.CENTER_HORIZONTAL));
        return s;
    }

    private int wide() {
        int w = getResources().getDisplayMetrics().widthPixels;
        return w > dp(600) ? dp(560) : -1;
    }

    private View footer(View v) {
        FrameLayout f = new FrameLayout(this);
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(wide(), -2, Gravity.CENTER_HORIZONTAL);
        l.setMargins(dp(24), dp(8), dp(24), dp(16));
        f.addView(v, l);
        return f;
    }

    private View header(String name) {
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setMinimumHeight(dp(64));
        if (name == null) {
            h.setPadding(dp(24), dp(8), dp(12), 0);
            h.addView(title("Socle", 20), new LinearLayout.LayoutParams(0, -2, 1));
            ImageView menu = new ImageView(this);
            menu.setImageResource(R.drawable.ic_settings);
            menu.setColorFilter(p.ink);
            menu.setScaleType(ImageView.ScaleType.CENTER);
            menu.setContentDescription(t("Settings"));
            menu.setBackground(ripple(Color.TRANSPARENT, 24));
            click(menu, () -> show(SETTINGS));
            Motion.press(menu);
            h.addView(menu, new LinearLayout.LayoutParams(dp(48), dp(48)));
            return h;
        }
        h.setPadding(dp(10), dp(8), dp(24), 0);
        TextView back = text("←", 24, p.ink);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription(t("Back"));
        back.setBackground(ripple(Color.TRANSPARENT, 24));
        click(back, this::onBackPressed);
        Motion.press(back);
        h.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView t = title(name, 24);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(6), 0, 0, 0);
        h.addView(t);
        return h;
    }

    private TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    private TextView title(String s, float sp) {
        TextView t = text(s, sp, p.ink);
        t.setTypeface(display);
        t.setFontVariationSettings("'wght' 650, 'opsz' " + Math.min(96, sp));
        t.setLineSpacing(0, 1f);
        t.setLetterSpacing(-.015f);
        if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        return t;
    }

    private View button(String s, boolean primary, Runnable r) {
        TextView t = text(s, 17, primary ? p.onAccent : p.ink);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(56));
        t.setBackground(ripple(primary ? p.accent : p.line, 18));
        click(t, r);
        Motion.press(t);
        return t;
    }

    private View link(String s, Runnable r) {
        TextView t = text(s, 15, p.accent);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48));
        t.setBackground(ripple(Color.TRANSPARENT, 14));
        click(t, r);
        Motion.press(t);
        return t;
    }

    private View row(String label, String value, Runnable r) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setMinimumHeight(dp(56));
        l.setPadding(dp(18), dp(8), dp(18), dp(8));
        l.setBackground(ripple(Color.TRANSPARENT, 0));
        l.addView(text(label, 16, p.muted));
        TextView v = text(value, 16, p.ink);
        v.setGravity(Gravity.END);
        v.setPadding(dp(16), 0, 0, 0);
        l.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
        click(l, r);
        return l;
    }

    private void fact(LinearLayout l, String k, String v) {
        LinearLayout r = new LinearLayout(this);
        r.setPadding(0, dp(6), 0, dp(6));
        r.addView(text(k, 15, p.muted));
        TextView t = text(v, 15, p.ink);
        t.setGravity(Gravity.END);
        t.setPadding(dp(16), 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        l.addView(r);
    }

    private LinearLayout card() {
        LinearLayout l = column();
        l.setBackground(shape(p.surface, 20));
        l.setClipToOutline(true);
        return l;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(p.line);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, Math.max(1, dp(.75f)));
        l.leftMargin = dp(18);
        v.setLayoutParams(l);
        return v;
    }

    private View notice(String s) {
        TextView t = text(s, 14, p.warn);
        t.setPadding(dp(16), dp(14), dp(16), dp(14));
        t.setBackground(shape((p.warn & 0xFFFFFF) | 0x1F000000, 16));
        return t;
    }

    private void busy(LinearLayout l, String s) {
        PhoneView b = new PhoneView(this, p);
        b.scan();
        l.addView(b, box(-1, dp(88), 28, 14));
        TextView t = text(s, 15, p.muted);
        t.setGravity(Gravity.CENTER);
        l.addView(t, box(-1, -2, 0, 24));
    }

    private void empty(LinearLayout l, String head, String why, String action, Runnable r) {
        l.addView(title(head, 26), box(-1, -2, 36, 8));
        l.addView(text(why, 16, p.muted), box(-1, -2, 0, 24));
        if (action != null) l.addView(button(action, true, r));
    }

    private LinearLayout.LayoutParams box(int w, int h, int top, int bottom) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h);
        l.topMargin = dp(top);
        l.bottomMargin = dp(bottom);
        return l;
    }

    private GradientDrawable shape(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private RippleDrawable ripple(int color, float radius) {
        return new RippleDrawable(ColorStateList.valueOf((p.ink & 0xFFFFFF) | 0x22000000),
                shape(color, radius), shape(Color.WHITE, radius));
    }

    private static void click(View v, Runnable r) {
        v.setFocusable(true);
        if (r != null) v.setOnClickListener(x -> r.run());
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View h, android.view.accessibility.AccessibilityNodeInfo i) {
                super.onInitializeAccessibilityNodeInfo(h, i);
                i.setClassName("android.widget.Button");
            }
        });
    }
}

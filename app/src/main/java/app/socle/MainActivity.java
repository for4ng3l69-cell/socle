package app.socle;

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
    static final int HOME = 0, PICK_MODEL = 1, PICK_REGION = 2, RESULTS = 3, JOB = 4, SETTINGS = 5, LIBRARY = 6, INFO = 7;

    /** Remplaçable pour les tests : les recherches réseau passent toutes par là. */
    interface Finder {
        List<Release> official(String model, String region) throws IOException;
        List<Release> lineage(String codename) throws IOException;
        Map<String, List<Release>> xiaomi(String codename) throws IOException;
        Fus.Info inform(String model, String region, String version) throws IOException;
        long size(String url) throws IOException;
    }

    static Finder finder = new Finder() {
        @Override public List<Release> official(String m, String r) throws IOException { return Fus.history(m, r); }
        @Override public List<Release> lineage(String c) throws IOException { return Lineage.builds(c); }
        @Override public Map<String, List<Release>> xiaomi(String c) throws IOException { return Xiaomi.find(c); }
        @Override public long size(String u) throws IOException { return Http.size(u); }
        @Override public Fus.Info inform(String m, String r, String v) throws IOException { return new Fus().inform(m, r, v); }
    };

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(8);
    private Palette p;
    private Phones phones;
    private Typeface display;
    private FrameLayout root;

    int screen = HOME;
    String model = "", region = "";
    boolean official = true;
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
        setContentView(root);

        recall();
        if (saved != null) {
            official = saved.getBoolean("official", true);
            model = saved.getString("model", model);
            region = saved.getString("region", region);
        }
        Updater.refresh(this, false);
        Job j = DownloadService.current(this);
        boolean job = j != null && (getIntent().getBooleanExtra("job", false) || j.state == Job.RUNNING || j.state == Job.CHECKING);
        int back = saved == null ? HOME : saved.getInt("screen", HOME);
        show(back >= SETTINGS ? back : job ? JOB : HOME);
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putBoolean("official", official);
        b.putString("model", model);
        b.putString("region", region);
        b.putInt("screen", screen);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getBooleanExtra("job", false) && DownloadService.current(this) != null) show(JOB);
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        pool.shutdownNow();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (screen == HOME) super.onBackPressed();
        else show(screen == LIBRARY || screen == INFO ? SETTINGS : HOME);
    }

    void show(int s) {
        request++;
        screen = s;
        main.removeCallbacksAndMessages(null);
        View v = s == HOME ? home() : s == PICK_MODEL ? picker(true) : s == PICK_REGION ? picker(false)
                : s == RESULTS ? results() : s == SETTINGS ? settings() : s == LIBRARY ? library() : s == INFO ? info() : job();
        root.removeAllViews();
        root.addView(v, new FrameLayout.LayoutParams(-1, -1));
        if (s != PICK_MODEL && s != PICK_REGION) {
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(), 0);
        }
        v.setAlpha(0);
        v.animate().alpha(1).setDuration(160);
    }

    private boolean isThisPhone() {
        return Phones.brandHere() != null && model.equals(Phones.thisModel());
    }

    private String brand() { return phones.brand(model); }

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
        if (!before.equals(brand())) region = defaultRegion();
        remember();
    }

    // ---- Accueil ----

    private View home() {
        LinearLayout page = column();
        page.addView(header(null));
        LinearLayout body = column();
        body.setPadding(dp(24), dp(8), dp(24), dp(24));

        Job j = DownloadService.current(this);
        if (Updater.found != null) body.addView(banner("Nouvelle version de Socle", "Mettre à jour vers " + Updater.found.version, () -> show(SETTINGS)), box(-1, -2, 0, 12));
        else if (Updater.state == Updater.CHECKING) awaitUpdate();
        if (j != null) body.addView(jobBanner(j), box(-1, -2, 0, 20));

        PhoneView pv = new PhoneView(this, p);
        pv.set(model.isEmpty() ? 0 : .3f, false);
        body.addView(pv, box(-1, dp(196), 12, 24));
        TextView name = title(model.isEmpty() ? "Quel téléphone ?" : phones.name(model), 32);
        name.setGravity(Gravity.CENTER);
        body.addView(name);
        TextView sub = text(model.isEmpty() ? "Samsung, Xiaomi, Redmi, POCO ou Pixel"
                : isThisPhone() ? "Détecté : c'est ce téléphone" : "Autre téléphone", 15, p.muted);
        sub.setGravity(Gravity.CENTER);
        body.addView(sub, box(-1, -2, 4, 0));
        TextView newest = text("", 15, p.accent);
        newest.setGravity(Gravity.CENTER);
        body.addView(newest, box(-1, -2, 4, 24));
        if (Settings.auto(this) && official && isThisPhone() && !brand().equals(Phones.PIXEL)) newest(newest);

        LinearLayout group = card();
        group.addView(row("Modèle", model.isEmpty() ? "Choisir" : model, () -> show(PICK_MODEL)));
        // Les ROM Pixel et LineageOS sont les mêmes partout.
        if (official && !brand().equals(Phones.PIXEL)) {
            group.addView(divider());
            group.addView(row("Région", phones.region(region), () -> show(PICK_REGION)));
        }
        body.addView(group, box(-1, -2, 0, 16));
        body.addView(segments(official ? 0 : 1, i -> { official = i == 0; show(HOME); }, "Officielle", "Alternative"), box(-1, -2, 0, 10));
        body.addView(text(official ? "Le firmware d'origine, depuis les serveurs de " + maker() + "."
                : "LineageOS : un Android libre, pour certains modèles.", 14, p.muted), box(-1, -2, 0, 8));
        if (Phones.brandHere() != null && !isThisPhone()) {
            body.addView(link(model.isEmpty() ? "Détecter ce téléphone" : "Revenir à ce téléphone", () -> {
                model = Phones.thisModel();
                region = defaultRegion();
                remember();
                show(HOME);
            }));
        }
        page.addView(scroll(body), new LinearLayout.LayoutParams(-1, 0, 1));
        page.addView(footer(button("Chercher la ROM", true, () -> show(model.isEmpty() ? PICK_MODEL : RESULTS))));
        return page;
    }

    private String maker() {
        return brand().equals(Phones.PIXEL) ? "Google" : brand().equals(Phones.XIAOMI) ? "Xiaomi" : "Samsung";
    }

    private View jobBanner(Job j) {
        String state = j.state == Job.DONE ? "ROM prête" : j.state == Job.PAUSED ? "En pause · " + Text.percent(j.progress())
                : j.state == Job.FAILED ? "Interrompu · " + Text.percent(j.progress())
                : j.state == Job.CHECKING ? "Vérification" : "Téléchargement · " + Text.percent(j.progress());
        return banner(j.device, state, () -> show(JOB));
    }

    private View banner(String head, String detail, Runnable r) {
        LinearLayout b = column();
        b.setPadding(dp(18), dp(14), dp(18), dp(14));
        b.setBackground(ripple(p.tint, 18));
        b.addView(text(head, 16, p.ink));
        b.addView(text(detail, 14, p.accent));
        click(b, r);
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
        t.setText("Recherche de la dernière ROM…");
        final boolean xiaomi = brand().equals(Phones.XIAOMI);
        final String code = phones.codename(m);
        final int token = request;
        pool.execute(() -> {
            List<Release> l = null;
            try {
                l = xiaomi ? finder.xiaomi(code).get(r) : lookup(m, r).list;
            } catch (IOException ignored) {
                // Simple aperçu : la recherche complète expliquera le problème.
            }
            final Release top = l == null || l.isEmpty() ? null : l.get(0);
            main.post(() -> {
                if (token != request) return;
                if (top == null) {
                    t.setText("");
                    return;
                }
                String s = installed(top) ? "Tu as déjà la dernière ROM" : "Dernière ROM : " + headline(top);
                latest.put(key, s);
                t.setText(s);
            });
        });
    }

    private static final class Found {
        final List<Release> list;
        final String region;
        Found(List<Release> l, String r) { list = l; region = r; }
    }

    /** ROM Samsung de cette région, ou de la région européenne commune qui la remplace. */
    private static Found lookup(String m, String r) throws IOException {
        try {
            return new Found(finder.official(m, r), r);
        } catch (Fus.NotFound e) {
            String other = Fus.fallback(r);
            if (other == null) throw e;
            return new Found(finder.official(m, other), other);
        }
    }

    private View segments(int selected, java.util.function.IntConsumer pick, String... labels) {
        LinearLayout s = new LinearLayout(this);
        s.setPadding(dp(4), dp(4), dp(4), dp(4));
        s.setBackground(shape(p.line, 16));
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            final boolean on = i == selected;
            TextView t = text(labels[i], 15, on ? p.ink : p.muted);
            t.setGravity(Gravity.CENTER);
            t.setBackground(ripple(on ? p.surface : Color.TRANSPARENT, 12));
            t.setMinHeight(dp(48));
            t.setSelected(on);
            click(t, () -> { if (!on) pick.accept(k); });
            s.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return s;
    }

    private void remember() {
        android.content.SharedPreferences.Editor e = getSharedPreferences("phone", 0).edit();
        // Rien à retenir pour le téléphone lui-même : la détection reste à jour toute seule.
        if (isThisPhone() && Settings.auto(this)) e.remove("model"); else e.putString("model", model);
        if (isThisPhone() && region.equals(Phones.thisRegion())) e.remove("region"); else e.putString("region", region);
        e.apply();
    }

    // ---- Choix du modèle ou de la région ----

    private View picker(final boolean models) {
        LinearLayout page = column();
        page.addView(header(models ? "Modèle" : "Région"));
        final boolean xiaomi = brand().equals(Phones.XIAOMI);
        final EditText q = new EditText(this);
        q.setHint(models ? "Galaxy A54, Redmi Note 13, Pixel 9" : xiaomi ? "Pays ou zone" : "Pays, opérateur ou code CSC");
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
        TextView help = text(models ? "La référence exacte est dans Paramètres › À propos du téléphone."
                : xiaomi ? "Choisis la région d'origine du téléphone. En changer peut le bloquer."
                : "Le CSC est dans Paramètres › À propos du téléphone › Informations sur le logiciel.", 13, p.muted);
        LinearLayout.LayoutParams hl = box(-1, -2, 0, 8);
        hl.leftMargin = hl.rightMargin = dp(26);
        page.addView(help, hl);

        final Map<String, String> source = models ? phones.models : phones.regions(brand());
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
                ((TextView) r.getChildAt(0)).setText(name == null ? "Utiliser « " + code + " »" : name);
                ((TextView) r.getChildAt(1)).setText(name == null ? "Hors liste, à saisir sans erreur" : code);
                r.getChildAt(1).setVisibility(code.equals(name) || code.startsWith("_") ? View.GONE : View.VISIBLE);
                return r;
            }
        };
        final Runnable filter = () -> {
            codes.clear();
            codes.addAll(match(source, q.getText().toString(), models, !models && xiaomi));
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
        page.addView(l, new LinearLayout.LayoutParams(-1, 0, 1));
        q.requestFocus();
        return page;
    }

    static List<String> match(Map<String, String> source, String query, boolean models, boolean closed) {
        String[] words = plain(query).trim().split("\\s+");
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : source.entrySet()) {
            String hay = plain(e.getValue() + " " + e.getKey());
            boolean ok = true;
            for (String w : words) ok &= hay.contains(w);
            if (ok) out.add(e.getKey());
        }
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

        final String[] los = official ? null : phones.lineage(model);
        if (!official && los == null) {
            empty(body, "Pas de ROM alternative", "LineageOS ne prend pas en charge le " + model
                    + ". Une ROM faite pour un modèle voisin pourrait bloquer le téléphone.", null, null);
            return page;
        }
        if (official && brand().equals(Phones.PIXEL)) {
            pixel(page, body);
            return page;
        }
        busy(body, "Recherche chez " + (official ? maker() : "LineageOS"));
        final int token = request;
        if (official && brand().equals(Phones.XIAOMI)) {
            xiaomi(body, token);
            return page;
        }
        final String m = model, asked = region;
        final boolean off = official;
        pool.execute(() -> {
            List<Release> list = null;
            IOException error = null;
            String used = asked;
            try {
                Found f = off ? lookup(m, asked) : new Found(finder.lineage(los[0]), asked);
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
                if (l != null) releases(body, l, los, reg);
                else if (err instanceof Fus.NotFound && official) {
                    empty(body, "Rien pour cette région", "Samsung ne publie pas de ROM pour le " + model + " en "
                            + phones.region(region) + ".", "Essayer les autres régions", () -> scan(body));
                } else if (err instanceof Fus.NotFound) {
                    empty(body, "Aucune version disponible", "LineageOS ne propose plus de version pour ce modèle.", null, null);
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
                found = finder.xiaomi(code);
            } catch (IOException e) {
                error = e;
            }
            final Map<String, List<Release>> f = found;
            final IOException err = error;
            main.post(() -> {
                if (token != request) return;
                body.removeAllViews();
                if (f == null && err instanceof Fus.NotFound) {
                    empty(body, "Aucune ROM trouvée", "Le catalogue des ROM Xiaomi ne contient pas ce modèle.", "Changer de modèle", () -> show(PICK_MODEL));
                } else if (f == null) {
                    offline(body, err);
                } else if (f.containsKey(region)) {
                    if (isThisPhone() && !Phones.thisRegion().isEmpty() && !region.equals(Phones.thisRegion())) {
                        body.addView(notice("Ton téléphone est en version " + phones.region(Phones.thisRegion())
                                + ". Installer celle d'une autre région peut le bloquer si son bootloader est verrouillé."), box(-1, -2, 0, 16));
                    }
                    releases(body, f.get(region), null, region);
                } else {
                    body.addView(text("Rien pour la région " + phones.region(region) + ". Disponible pour :", 15, p.muted), box(-1, -2, 0, 16));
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
        busy(body, "Recherche chez Google");
        final LinearLayout wall = column();
        wall.setVisibility(View.INVISIBLE);
        wall.addView(text("Google demande d'accepter ses conditions avant de donner accès à ses ROM. Lis-les, puis touche le bouton en bas de cette page. C'est à faire une seule fois.",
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
                        releases(body, list, null, region);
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
        empty(body, "Serveur injoignable", (err instanceof Http.Status ? err.getMessage() + ". " : "")
                + "Vérifie ta connexion, puis réessaie.", "Réessayer", () -> show(RESULTS));
    }

    private void choices(LinearLayout body, java.util.Collection<String> codes) {
        LinearLayout group = card();
        for (final String c : phones.regions(brand()).keySet()) {
            if (!codes.contains(c)) continue;
            if (group.getChildCount() > 0) group.addView(divider());
            group.addView(row(phones.regions(brand()).get(c), c.startsWith("_") ? "Voir" : c, () -> { region = c; remember(); show(RESULTS); }));
        }
        body.addView(group);
    }

    private void releases(LinearLayout body, final List<Release> list, String[] los, final String reg) {
        body.addView(text(!official ? "LineageOS · " + los[0] : brand().equals(Phones.PIXEL) ? "Image d'usine Google · " + phones.codename(model)
                : brand().equals(Phones.XIAOMI) ? list.get(0).device : reg.equals(region) ? phones.region(reg)
                : phones.region(reg) + ", qui couvre aussi " + phones.regions.get(region), 15, p.muted), box(-1, -2, 0, 16));
        if (los != null) {
            List<String> notes = new ArrayList<>();
            if ("0".equals(los[2])) notes.add("Le constructeur ne permet pas de déverrouiller officiellement ce modèle : sans déverrouillage, LineageOS ne s'installe pas.");
            if (!los[1].isEmpty()) notes.add("Le téléphone doit avoir le firmware officiel d'Android " + los[1] + " avant l'installation.");
            if (!notes.isEmpty()) body.addView(notice(TextUtils.join("\n\n", notes)), box(-1, -2, 0, 16));
        }
        Release top = list.get(0);
        LinearLayout hero = card();
        hero.setPadding(dp(20), dp(20), dp(20), dp(20));
        hero.addView(text(top.beta ? "Version bêta" : installed(top) ? "Dernière version, déjà installée" : "Dernière version", 14, p.accent));
        hero.addView(title(headline(top), 22), box(-1, -2, 4, 2));
        hero.addView(text(detail(top), 14, p.muted), box(-1, -2, 0, 18));
        hero.addView(button("Voir et télécharger", true, () -> sheet(top, reg)));
        body.addView(hero);
        if (list.size() == 1) return;
        body.addView(text(brand().equals(Phones.XIAOMI) && official ? "Autres fichiers" : "Versions précédentes", 14, p.muted), box(-1, -2, 28, 10));
        LinearLayout group = card();
        for (int i = 1; i < list.size(); i++) {
            final Release r = list.get(i);
            if (i > 1) group.addView(divider());
            LinearLayout row = column();
            row.setPadding(dp(18), dp(14), dp(18), dp(14));
            row.setBackground(ripple(Color.TRANSPARENT, 0));
            row.addView(text(headline(r) + (installed(r) ? " · installée" : ""), 16, p.ink));
            row.addView(text(detail(r), 13, p.muted));
            click(row, () -> sheet(r, reg));
            group.addView(row);
        }
        body.addView(group);
    }

    private String headline(Release r) {
        String w = r.when();
        if (!official) return r.version + " · " + Text.day(r.date);
        if (!r.os.isEmpty()) return r.os + (w.isEmpty() ? "" : " · " + w);
        return w.isEmpty() ? r.pda() : w.substring(0, 1).toUpperCase(Locale.ROOT) + w.substring(1);
    }

    private String detail(Release r) {
        if (!official) return Text.size(r.size()) + (r.patch.isEmpty() ? "" : " · correctifs du " + Text.day(r.patch));
        if (brand().equals(Phones.PIXEL)) return r.version + (r.patch.isEmpty() ? "" : " · " + r.patch);
        if (brand().equals(Phones.XIAOMI)) {
            return r.version + (r.beta ? " · bêta" : "") + (r.computer ? " · avec un ordinateur" : " · depuis le téléphone");
        }
        int b = Release.binary(r.pda());
        return r.pda() + (b < 0 ? "" : " · binaire " + b);
    }

    private boolean installed(Release r) {
        return official && isThisPhone() && (r.pda().equals(Build.VERSION.INCREMENTAL)
                || brand().equals(Phones.PIXEL) && r.version.equals(Build.ID));
    }

    /** Cherche le modèle dans toutes les régions connues. */
    private void scan(final LinearLayout body) {
        body.removeAllViews();
        busy(body, "Recherche dans " + phones.regions.size() + " régions");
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
            empty(body, net ? "Serveur injoignable" : "Aucune ROM trouvée", net ? "Vérifie ta connexion, puis réessaie."
                    : "Vérifie la référence " + model + " : une seule lettre change tout.",
                    net ? "Réessayer" : "Changer de modèle", () -> { if (net) scan(body); else show(PICK_MODEL); });
            return;
        }
        body.addView(text("Disponible dans ces régions", 15, p.muted), box(-1, -2, 0, 16));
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
        ScrollView sv = new ScrollView(this);
        sv.addView(s);
        d.setContentView(sv);
        Window w = d.getWindow();
        w.setLayout(-1, -2);
        w.setGravity(Gravity.BOTTOM);
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setNavigationBarColor(p.surface);
        d.show();

        if (official) {
            fact(facts, "Version", r.pda());
            if (!brand().equals(Phones.PIXEL)) fact(facts, "Région", phones.region(reg));
            if (!brand().equals(Phones.SAMSUNG)) fact(facts, "Installation", r.computer ? "Avec un ordinateur" : "Depuis le téléphone");
        } else {
            fact(facts, "Fichiers", r.items.size() == 1 ? "La ROM" : "La ROM et " + (r.items.size() - 1) + " fichier(s) d'installation");
            ready(d, reg, facts, actions, r, r.items, r.version + " du " + Text.day(r.date));
            return;
        }
        busy(actions, "Lecture de la taille");
        final String m = model;
        pool.execute(() -> {
            Job.Item item = null;
            String error = null;
            try {
                item = new Job.Item();
                if (r.items.isEmpty()) {
                    Fus.Info info = finder.inform(m, reg, r.version);
                    item.name = info.plainName();
                    item.size = info.size;
                } else {
                    Job.Item from = r.items.get(0);
                    item.name = from.name;
                    item.url = from.url;
                    item.sum = from.sum;
                    item.size = finder.size(from.url);
                }
            } catch (Fus.NotFound e) {
                item = null;
                error = "Samsung ne propose plus cette version au téléchargement.";
            } catch (IOException e) {
                item = null;
                error = "Impossible de préparer le téléchargement : " + e.getMessage();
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
        long free = Store.free();
        fact(facts, "Taille", Text.size(size));
        if (free >= 0) fact(facts, "Espace libre", Text.size(free));
        int mine = isThisPhone() && brand().equals(Phones.SAMSUNG) ? Release.binary(Build.VERSION.INCREMENTAL) : -1;
        if (official && mine > Release.binary(r.pda())) {
            actions.addView(notice("Ton téléphone est au binaire " + mine + ". Samsung empêche de réinstaller une version au binaire inférieur."),
                    box(-1, -2, 0, 16));
        }
        if (free >= 0 && free < size + 300_000_000L) {
            actions.addView(notice("Il manque " + Text.size(size + 300_000_000L - free) + " d'espace libre."));
            return;
        }
        final boolean mobile = Settings.wifiOnly(this) && DownloadService.isMetered(this);
        java.util.function.Consumer<Boolean> go = any -> {
            d.dismiss();
            Job j = new Job();
            j.device = phones.name(model);
            j.model = model;
            j.region = reg;
            j.version = r.version;
            j.label = label;
            j.official = official;
            j.help = help(r);
            j.anyNetwork = any;
            for (Job.Item i : items) {
                Job.Item k = new Job.Item();
                k.name = i.name;
                k.url = i.url;
                k.sum = i.sum;
                k.size = i.size;
                j.items.add(k);
            }
            replace(j);
        };
        actions.addView(button(mobile ? "Télécharger en Wi-Fi" : "Télécharger " + Text.size(size), true, () -> go.accept(false)));
        if (mobile) actions.addView(link("Utiliser les données mobiles", () -> go.accept(true)), box(-1, -2, 6, 0));
        TextView t = text(mobile ? "Tu n'es pas en Wi-Fi : le téléchargement démarrera dès que tu y seras." : "Le Wi-Fi est conseillé.", 13, p.muted);
        t.setGravity(Gravity.CENTER);
        actions.addView(t, box(-1, -2, 12, 0));
    }

    private String help(Release r) {
        if (!official) return "Il faut déverrouiller le téléphone, ce qui efface tout son contenu"
                + (brand().equals(Phones.SAMSUNG) ? " et désactive Samsung Knox définitivement" : "") + ". Suis le guide de LineageOS pour ce modèle exact.";
        if (brand().equals(Phones.PIXEL)) return "Pour l'installer, il faut un ordinateur, l'outil fastboot et un bootloader déverrouillé. Le déverrouillage efface tout le téléphone : sauvegarde tes données avant.";
        if (brand().equals(Phones.XIAOMI)) return r.computer
                ? "Pour l'installer, il faut un ordinateur, l'outil Mi Flash et un bootloader déverrouillé. L'installation efface le téléphone. Dans Mi Flash, évite « clean all and lock » si la région change."
                : "Sur le même modèle et la même région : Paramètres › À propos du téléphone › version du système, touche 10 fois le logo, puis menu ⋮ › Choisir le package. Sauvegarde tes données avant.";
        return "Pour l'installer, il faut un ordinateur et le logiciel Odin. L'installation peut effacer le téléphone : sauvegarde tes données avant.";
    }

    private void replace(final Job j) {
        Job old = DownloadService.current(this);
        if (old == null || old.state == Job.DONE) {
            launch(j);
            return;
        }
        new AlertDialog.Builder(this).setTitle("Remplacer le téléchargement en cours ?")
                .setMessage("Celui du " + old.device + " (" + Text.percent(old.progress()) + ") sera supprimé.")
                .setNegativeButton("Garder", null)
                .setPositiveButton("Remplacer", (x, y) -> { DownloadService.cancel(this); launch(j); }).show();
    }

    private void launch(Job j) {
        if (Store.mustAskStorage(this)) {
            waiting = j;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
        }
        DownloadService.start(this, j);
        show(JOB);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code != 1 || waiting == null) return;
        Job j = waiting;
        waiting = null;
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) launch(j);
        else new AlertDialog.Builder(this).setMessage("Sans accès au stockage, la ROM ne peut pas être enregistrée.")
                .setPositiveButton("Compris", null).show();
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
        final LinearLayout extra = column();
        body.addView(extra, box(-1, -2, 18, 0));

        main.post(new Runnable() {
            int last = -1;

            @Override public void run() {
                if (screen != JOB) return;
                if (DownloadService.job != j) { show(HOME); return; }
                pv.set(j.progress(), j.state == Job.RUNNING);
                if (j.state == Job.RUNNING || j.state == Job.PAUSED) big.setText(Text.percent(j.progress()));
                if (j.state == Job.RUNNING) {
                    more.setText(Text.size(j.received()) + " sur " + Text.size(j.total())
                            + (j.speed > 0 ? " · " + Text.size(j.speed) + "/s" : ""));
                    sub.setText(j.waiting ? "En attente du Wi-Fi" : Text.left(j));
                } else if (j.state == Job.CHECKING) {
                    long size = j.items.get(Math.min(j.index, j.items.size() - 1)).size;
                    more.setText(Text.percent(size == 0 ? 0 : Math.min(1f, (float) j.checked / size)) + " · contrôle que le fichier est intact");
                }
                int now = j.waiting ? -2 : j.state;
                if (now != last) {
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
        Runnable stop = () -> new AlertDialog.Builder(this).setTitle("Abandonner ce téléchargement ?")
                .setMessage("Ce qui a déjà été reçu sera supprimé.").setNegativeButton("Continuer", null)
                .setPositiveButton("Abandonner", (d, w) -> { DownloadService.cancel(this); show(HOME); }).show();
        switch (j.state) {
            case Job.RUNNING:
            case Job.CHECKING:
                if (j.state == Job.CHECKING) {
                    big.setText("Vérification");
                    sub.setText(j.device);
                }
                if (j.waiting) foot.addView(button("Utiliser les données mobiles", true, () -> {
                    j.anyNetwork = true;
                    Store.save(this, j);
                }), box(-1, -2, 0, 10));
                foot.addView(button("Mettre en pause", false, () -> DownloadService.pause(this)));
                foot.addView(link("Abandonner", stop));
                break;
            case Job.PAUSED:
                sub.setText("En pause");
                more.setText(j.device + " · " + Text.size(j.received()) + " sur " + Text.size(j.total()));
                foot.addView(button("Reprendre", true, () -> DownloadService.start(this, j)));
                foot.addView(link("Abandonner", stop));
                break;
            case Job.FAILED:
                big.setText("Interrompu");
                sub.setText(j.error);
                more.setText(j.device + " · " + Text.percent(j.progress()) + " reçus");
                foot.addView(button("Reprendre", true, () -> DownloadService.start(this, j)));
                foot.addView(link("Abandonner", stop));
                break;
            default:
                big.setText("ROM prête");
                sub.setText(j.device + " · " + j.label);
                more.setText("Fichier complet et vérifié");
                LinearLayout c = card();
                c.setPadding(dp(18), dp(16), dp(18), dp(16));
                c.addView(text("Téléchargements › " + Store.FOLDER, 14, p.muted));
                for (Job.Item i : j.items) c.addView(text(i.name, 14, p.ink), box(-1, -2, 6, 0));
                extra.addView(c);
                if (!j.help.isEmpty()) extra.addView(text(j.help, 14, p.muted), box(-1, -2, 16, 0));
                foot.addView(button("Ouvrir les téléchargements", true, this::downloads));
                foot.addView(link("Terminer", () -> { DownloadService.cancel(this); show(HOME); }));
        }
    }

    private void downloads() {
        try {
            startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS));
        } catch (ActivityNotFoundException e) {
            android.widget.Toast.makeText(this, "Ouvre Mes fichiers, puis Téléchargements", android.widget.Toast.LENGTH_LONG).show();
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
        LinearLayout page = page("Paramètres");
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

        section(body, "Recherche de la ROM");
        final boolean auto = Settings.auto(this);
        body.addView(segments(auto ? 0 : 1, i -> {
            Settings.auto(this, i == 0);
            if (i == 0) {
                getSharedPreferences("phone", 0).edit().clear().apply();
                recall();
            } else {
                remember();
            }
            show(SETTINGS);
        }, "Automatique", "Manuelle"), box(-1, -2, 0, 10));
        body.addView(text(auto ? "Socle reconnaît ton téléphone et cherche sa dernière ROM dès l'ouverture."
                : "Tu choisis le modèle et la région. Rien n'est cherché sans toi.", 14, p.muted));

        section(body, "Téléchargement");
        LinearLayout net = card();
        net.addView(toggle("Wi-Fi uniquement", "Évite d'utiliser ton forfait mobile", Settings.wifiOnly(this), v -> Settings.wifiOnly(this, v)));
        net.addView(divider());
        int n = Library.all(this).size();
        net.addView(row("Mes ROM", n == 0 ? "Aucune" : String.valueOf(n), () -> show(LIBRARY)));
        body.addView(net);

        section(body, "Apparence");
        body.addView(segments(Settings.theme(this), i -> {
            Settings.theme(this, i);
            recreate();
        }, "Système", "Clair", "Sombre"));

        section(body, "Aide");
        LinearLayout help = card();
        help.addView(row("Infos du téléphone", "Voir", () -> show(INFO)));
        help.addView(divider());
        help.addView(row("Signaler un problème", "GitHub", () -> open(Uri.parse(Updater.REPO + "/issues"))));
        help.addView(divider());
        help.addView(row("Code source", "GitHub", () -> open(Uri.parse(Updater.REPO))));
        body.addView(help);

        LinearLayout by = column();
        by.setPadding(dp(16), dp(14), dp(16), dp(14));
        by.setBackground(ripple(Color.TRANSPARENT, 18));
        TextView made = text("Une appli créée par", 13, p.muted), who = title("@" + Updater.OWNER, 20);
        made.setGravity(Gravity.CENTER);
        who.setGravity(Gravity.CENTER);
        by.addView(made);
        by.addView(who, box(-1, -2, 2, 0));
        click(by, () -> open(Uri.parse("https://github.com/" + Updater.OWNER)));
        body.addView(by, box(-1, -2, 28, 0));
        return page;
    }

    private void update(LinearLayout c) {
        c.removeAllViews();
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        int s = Updater.state;
        Updater.Update u = Updater.found;
        c.addView(title("Socle " + Updater.installed(this), 20));
        String line = s == Updater.CHECKING || s == Updater.IDLE ? "Recherche d'une mise à jour…" : s == Updater.CURRENT ? "À jour"
                : s == Updater.FAILED ? "Impossible de vérifier les mises à jour" : s == Updater.LOADING ? "Téléchargement · " + Updater.percent + " %"
                : "La version " + u.version + " est disponible";
        c.addView(text(line, 15, s == Updater.CURRENT || s == Updater.AVAILABLE ? p.accent : p.muted), box(-1, -2, 2, 0));
        if (!Updater.error.isEmpty()) c.addView(notice(Updater.error), box(-1, -2, 12, 0));
        if (s == Updater.AVAILABLE) c.addView(button("Mettre à jour", true, () -> Updater.begin(this)), box(-1, -2, 14, 0));
        else if (s == Updater.FAILED) c.addView(button("Réessayer", false, () -> Updater.refresh(this, true)), box(-1, -2, 14, 0));
        else if (s == Updater.CURRENT) {
            View again = link("Vérifier à nouveau", () -> Updater.refresh(this, true));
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
        LinearLayout page = page("Mes ROM");
        LinearLayout body = (LinearLayout) page.getTag();
        List<Job> all = Library.all(this);
        if (all.isEmpty()) {
            empty(body, "Aucune ROM", "Les ROM que tu télécharges apparaîtront ici.", "Chercher une ROM", () -> show(HOME));
            return page;
        }
        long sum = 0, free = Store.free();
        for (Job j : all) sum += j.total();
        body.addView(text(Text.size(sum) + (free < 0 ? "" : " utilisés · " + Text.size(free) + " libres"), 15, p.muted), box(-1, -2, 0, 16));
        for (final Job j : all) {
            LinearLayout c = card();
            c.setPadding(dp(18), dp(16), dp(18), dp(6));
            c.addView(title(j.device, 20));
            c.addView(text(j.label + " · " + Text.size(j.total()), 14, p.muted), box(-1, -2, 2, 0));
            LinearLayout acts = new LinearLayout(this);
            if (!j.help.isEmpty()) acts.addView(link("Comment installer", () -> new AlertDialog.Builder(this).setTitle("Installer cette ROM")
                    .setMessage(j.help).setPositiveButton("Compris", null).show()), new LinearLayout.LayoutParams(0, -2, 1));
            acts.addView(link("Supprimer", () -> new AlertDialog.Builder(this).setTitle("Supprimer cette ROM ?")
                    .setMessage(Text.size(j.total()) + " seront libérés sur le téléphone.").setNegativeButton("Garder", null)
                    .setPositiveButton("Supprimer", (d, w) -> {
                        Job now = DownloadService.current(this);
                        if (now != null && now.state == Job.DONE && now.items.get(0).uri.equals(j.items.get(0).uri)) DownloadService.cancel(this);
                        Library.delete(this, j);
                        show(LIBRARY);
                    }).show()), new LinearLayout.LayoutParams(0, -2, 1));
            c.addView(acts, box(-1, -2, 8, 0));
            body.addView(c, box(-1, -2, 0, 12));
        }
        body.addView(link("Ouvrir les téléchargements", this::downloads));
        return page;
    }

    private View info() {
        LinearLayout page = page("Infos du téléphone");
        LinearLayout body = (LinearLayout) page.getTag();
        Map<String, String> m = new java.util.LinkedHashMap<>();
        boolean known = Phones.brandHere() != null;
        m.put("Nom", known ? phones.name(Phones.thisModel()) : Build.MANUFACTURER + " " + Build.MODEL);
        m.put("Référence", known ? Phones.thisModel() : Build.MODEL);
        m.put("Nom de code", Build.DEVICE);
        if (!Phones.thisRegion().isEmpty()) m.put("Région", phones.region(Phones.thisRegion()));
        m.put("Android", Build.VERSION.RELEASE);
        m.put("Correctifs", Text.day(Build.VERSION.SECURITY_PATCH));
        m.put("Version", Build.VERSION.INCREMENTAL);
        int b = Phones.SAMSUNG.equals(Phones.brandHere()) ? Release.binary(Build.VERSION.INCREMENTAL) : -1;
        if (b >= 0) m.put("Binaire", String.valueOf(b));
        if (Store.free() >= 0) m.put("Espace libre", Text.size(Store.free()));
        LinearLayout c = card();
        c.setPadding(dp(18), dp(10), dp(18), dp(10));
        StringBuilder all = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) {
            fact(c, e.getKey(), e.getValue());
            all.append(e.getKey()).append(" : ").append(e.getValue()).append('\n');
        }
        body.addView(c, box(-1, -2, 0, 16));
        body.addView(button("Copier", false, () -> {
            getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("Téléphone", all.toString().trim()));
            // Android 13 et plus affiche déjà sa propre confirmation.
            if (Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(this, "Copié", android.widget.Toast.LENGTH_SHORT).show();
        }));
        body.addView(text("Pratique pour demander de l'aide. Rien n'est envoyé.", 13, p.muted), box(-1, -2, 12, 0));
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
            menu.setContentDescription("Paramètres");
            menu.setBackground(ripple(Color.TRANSPARENT, 24));
            click(menu, () -> show(SETTINGS));
            h.addView(menu, new LinearLayout.LayoutParams(dp(48), dp(48)));
            return h;
        }
        h.setPadding(dp(10), dp(8), dp(24), 0);
        TextView back = text("←", 24, p.ink);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Retour");
        back.setBackground(ripple(Color.TRANSPARENT, 24));
        click(back, this::onBackPressed);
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
        return t;
    }

    private View link(String s, Runnable r) {
        TextView t = text(s, 15, p.accent);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48));
        t.setBackground(ripple(Color.TRANSPARENT, 14));
        click(t, r);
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
        ProgressBar b = new ProgressBar(this);
        b.setIndeterminateTintList(ColorStateList.valueOf(p.accent));
        l.addView(b, box(-1, dp(36), 32, 14));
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
        v.setOnClickListener(x -> r.run());
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View h, android.view.accessibility.AccessibilityNodeInfo i) {
                super.onInitializeAccessibilityNodeInfo(h, i);
                i.setClassName("android.widget.Button");
            }
        });
    }
}

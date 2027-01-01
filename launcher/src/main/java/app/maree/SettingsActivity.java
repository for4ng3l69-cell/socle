package app.maree;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Tous les réglages, avec un aperçu qui bouge en direct. */
public final class SettingsActivity extends Activity {
    private static final int SAVE = 1, LOAD = 2, ROLE = 3;
    private static final int[] ACCENTS = {0, 0xFF0B8A83, 0xFF2F6FED, 0xFF7A5AE0, 0xFFD6457F, 0xFFE5603B, 0xFFE0A100, 0xFF3D9A50, 0xFF5B6770};

    private LinearLayout body;
    private Preview preview;
    private ScrollView scroll;
    private FrameLayout head;
    private String part = "moods";
    private LinearLayout tabs;
    private LinearLayout card;
    /** Une ambiance a changé les couleurs : à refaire au retour, pas pendant que l'accueil s'anime. */
    private boolean stale;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Apps.open(this);
        if (Apps.all.isEmpty()) {
            Apps.load(this);
            waitForApps();
        }
        String want = b != null ? b.getString("part") : getIntent().getStringExtra("part");
        if (want != null) part = want;
        build();
    }

    /** Réglages ouverts avant l'accueil : l'aperçu se remplit dès que la liste des applis arrive. */
    private void waitForApps() {
        Apps.main.postDelayed(() -> {
            if (isDestroyed()) return;
            if (Apps.all.isEmpty()) waitForApps();
            else preview.render();
        }, 150);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getStringExtra("part") != null) show(i.getStringExtra("part"));
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putString("part", part);
    }

    @Override protected void onResume() {
        super.onResume();
        if (stale) {
            recreate();
            return;
        }
        show(part); // Un accès a pu être donné entre-temps.
    }

    private void build() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Ui.back(this));
        page.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | (Ui.dark(this) ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));
        head = new FrameLayout(this);
        preview = new Preview(this);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(Ui.px(142), Ui.px(276), Gravity.CENTER);
        pp.topMargin = Ui.px(10);
        pp.bottomMargin = Ui.px(12);
        head.addView(preview, pp);
        page.addView(head, new LinearLayout.LayoutParams(-1, -2));
        tabs = new LinearLayout(this);
        tabs.setPadding(Ui.px(12), 0, Ui.px(12), 0);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(tabs);
        page.addView(hs, new LinearLayout.LayoutParams(-1, Ui.px(48)));
        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        page.setOnApplyWindowInsetsListener((v, i) -> {
            page.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), 0);
            scroll.setPadding(0, 0, 0, i.getSystemWindowInsetBottom() + Ui.px(24));
            return i;
        });
        setContentView(page);
    }

    private static final String[] PARTS = {"moods", "home", "icons", "motion", "colors", "drawer", "gestures", "more"};

    private static String[] titles() {
        return new String[]{Ui.t("Ambiances", "Moods"), Ui.t("Accueil", "Home"), Ui.t("Icônes", "Icons"), Ui.t("Animations", "Animations"), Ui.t("Couleurs", "Colours"),
                Ui.t("Tiroir", "App drawer"), Ui.t("Gestes", "Gestures"), Ui.t("Plus", "More")};
    }

    private void show(String which) {
        boolean same = which.equals(part) && body.getChildCount() > 0;
        int y = scroll.getScrollY();
        part = which;
        tabs.removeAllViews();
        for (int i = 0; i < PARTS.length; i++) {
            String p = PARTS[i];
            TextView t = chip(titles()[i], p.equals(part));
            t.setOnClickListener(v -> show(p));
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, Ui.px(38), 0);
            l.setMargins(Ui.px(4), Ui.px(5), Ui.px(4), Ui.px(5));
            tabs.addView(t, l);
            if (p.equals(part)) t.post(() -> ((HorizontalScrollView) tabs.getParent()).smoothScrollTo(t.getLeft() - Ui.px(80), 0));
        }
        body.removeAllViews();
        switch (part) {
            case "moods": moods(); break;
            case "icons": icons(); break;
            case "motion": motion(); break;
            case "colors": colors(); break;
            case "drawer": drawer(); break;
            case "gestures": gestures(); break;
            case "more": more(); break;
            default: home();
        }
        scroll.scrollTo(0, same ? y : 0);
        if (same || !Ui.motion()) return;
        for (int i = 0; i < body.getChildCount(); i++) {
            View v = body.getChildAt(i);
            v.setAlpha(0);
            v.setTranslationY(Ui.dp(28));
            v.animate().alpha(1).translationY(0).setStartDelay(Ui.time(45 * i)).setDuration(Ui.time(380)).setInterpolator(Ui.TIDE);
        }
    }

    // --- Pages ---

    private void invite() {
        if (isDefault()) return;
        card(null);
        button(Ui.t("Faire de Marée l'accueil de ton téléphone", "Make Marée your home screen"), this::becomeDefault);
    }

    private void moods() {
        invite();
        card(Ui.t("Tout changer d'un geste", "Change everything at once"));
        for (int r = 0; r < Moods.count(); r += 3) {
            LinearLayout l = new LinearLayout(this);
            l.setPadding(Ui.px(8), Ui.px(4), Ui.px(8), Ui.px(4));
            for (int n = r; n < r + 3; n++) {
                int which = n;
                TextView t = text(Moods.name(n), 15, Color.WHITE);
                t.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
                t.setShadowLayer(Ui.dp(3), 0, Ui.dp(1), 0x80000000);
                t.setGravity(Gravity.CENTER);
                Walls.thumb(Moods.wall(n), b -> t.setBackground(new android.graphics.drawable.BitmapDrawable(getResources(), b)));
                t.setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(20)); }
                });
                t.setClipToOutline(true);
                t.setOnClickListener(v -> {
                    Ui.tick(v, true);
                    Moods.dress(which);
                    // L'accueil passe devant pour montrer le changement.
                    startActivity(new Intent(this, HomeActivity.class).putExtra("mood", which).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    stale = true;
                });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.px(120), 1);
                p.setMargins(Ui.px(5), Ui.px(2), Ui.px(5), Ui.px(2));
                l.addView(t, p);
            }
            card.addView(l);
        }
        card(Ui.t("Vivant", "Alive"));
        row(Ui.t("Fond d'écran « Marée vivante »", "“Living tide” wallpaper"), SeaWallpaper.active(this)
                ? Ui.t("Actif. Il prend les couleurs de l'ambiance choisie.", "On. It takes the colours of your mood.")
                : Ui.t("La mer penche avec le téléphone et répond au doigt", "The sea tilts with your phone and answers your touch"), () -> HomeActivity.living(this));
        toggle(Ui.t("Verre", "Glass"), Ui.t("Reflets et bords lumineux sur le dock, les dossiers et les cartes", "Sheen and bright edges on the dock, folders and cards"), "glass");
        toggle(Ui.t("Ondes", "Ripples"), Build.VERSION.SDK_INT >= 33 ? Ui.t("Les icônes ondulent quand une appli se referme ou que tu touches l'écran", "Icons ripple when an app closes or you tap the screen")
                : Ui.t("Demande Android 13 ou plus", "Needs Android 13 or later"), "ripple");
        toggle(Ui.t("Flou", "Blur"), Build.VERSION.SDK_INT >= 31 ? Ui.t("Derrière le tiroir et les dossiers, si le téléphone le permet", "Behind the drawer and folders, if your phone allows it")
                : Ui.t("Demande Android 12 ou plus", "Needs Android 12 or later"), "blur");
    }

    private void home() {
        invite();
        card(Ui.t("Grille", "Grid"));
        slider(Ui.t("Colonnes", "Columns"), "cols", 3, 7, "");
        slider(Ui.t("Lignes", "Rows"), "rows", 4, 9, "");
        slider(Ui.t("Applis dans le dock", "Dock apps"), "dock", 3, 7, "");
        card(Ui.t("Disposition", "Layout"));
        toggle(Ui.t("Toutes les applis sur l'accueil", "All apps on the home screen"), Ui.t("Chaque nouvelle appli s'y range toute seule", "New apps land there on their own"), "allOnHome");
        toggle(Ui.t("Pages en boucle", "Looping pages"), Ui.t("Après la dernière page, la première", "After the last page, the first"), "loop");
        toggle(Ui.t("Verrouiller la disposition", "Lock the layout"), Ui.t("Plus rien ne se déplace par erreur", "Nothing moves by accident"), "locked");
        toggle(Ui.t("Barre d'état", "Status bar"), Ui.t("Heure et batterie en haut de l'accueil", "Time and battery at the top"), "statusBar");
        card(Ui.t("Noms des applis", "App names"));
        toggle(Ui.t("Afficher les noms", "Show names"), null, "labels");
        slider(Ui.t("Taille", "Size"), "labelSize", 9, 17, "");
        choice(Ui.t("Couleur", "Colour"), "labelColor", Ui.t("Auto", "Auto"), Ui.t("Blanc", "White"), Ui.t("Noir", "Black"), Ui.t("Thème", "Theme"));
        card(Ui.t("Panneau du bord", "Edge panel"));
        choice(null, "side", Ui.t("Aucun", "None"), Ui.t("À gauche", "Left"), Ui.t("À droite", "Right"));
        toggle(Ui.t("Ouvrir en fenêtre flottante", "Open in a floating window"), HomeActivity.windows(this) ? Ui.t("Les applis du panneau s'ouvrent par-dessus l'accueil", "Panel apps open on top of the home screen")
                : Ui.t("Ton téléphone ne le permet pas : elles s'ouvrent en plein écran", "Your phone doesn't allow it: they open full screen"), "floating");
        card(Ui.t("Horloge et repères", "Clock and markers"));
        choice(Ui.t("Horloge", "Clock"), "clock", ClockView.names());
        choice(Ui.t("Repère de page", "Page marker"), "indicator", Ui.t("Points", "Dots"), Ui.t("Trait", "Line"), Ui.t("Aucun", "None"), Ui.t("Recherche", "Search"));
    }

    private void icons() {
        card(Ui.t("Forme", "Shape"));
        choice(null, "shape", Ui.t("Arrondi", "Rounded"), Ui.t("Cercle", "Circle"), Ui.t("Galet", "Pebble"), Ui.t("Goutte", "Drop"), Ui.t("Fleur", "Flower"), Ui.t("Hexagone", "Hexagon"), Ui.t("Feuille", "Leaf"));
        if (Prefs.i("shape") == 0) slider(Ui.t("Arrondi", "Roundness"), "radius", 0, 100, " %");
        slider(Ui.t("Taille", "Size"), "iconSize", 70, 135, " %");
        card(Ui.t("Style", "Style"));
        choice(null, "iconStyle", Ui.t("D'origine", "Original"), Ui.t("Thème", "Themed"), Ui.t("Verre", "Glass"), Ui.t("Noir et blanc", "Mono"), Ui.t("Verre sombre", "Dark glass"));
        Map<String, String> packs = Icons.packs(this);
        String now = Prefs.pack().isEmpty() ? Ui.t("Aucun", "None") : packs.getOrDefault(Prefs.pack(), Ui.t("Désinstallé", "Uninstalled"));
        row(Ui.t("Pack d'icônes", "Icon pack"), packs.isEmpty() ? Ui.t("Installe un pack depuis le Play Store pour le choisir ici", "Install a pack from the Play Store to pick it here") : now, () -> {
            if (packs.isEmpty()) return;
            List<String> ids = new ArrayList<>(packs.keySet()), names = new ArrayList<>(packs.values());
            ids.add(0, "");
            names.add(0, Ui.t("Aucun", "None"));
            dialog().setTitle(Ui.t("Pack d'icônes", "Icon pack")).setItems(names.toArray(new String[0]), (d, n) -> {
                Prefs.setPack(ids.get(n));
                changed(true);
            }).show();
        });
        card(Ui.t("Pastilles de notification", "Notification badges"));
        choice(null, "badges", Ui.t("Aucune", "None"), Ui.t("Point", "Dot"), Ui.t("Nombre", "Number"));
        if (Prefs.on("badges") && !listening()) row(Ui.t("Autoriser l'accès aux notifications", "Allow notification access"),
                Ui.t("Android le demande pour les compter. Marée ne lit pas leur contenu.", "Android requires it to count them. Marée doesn't read their content."),
                () -> go(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
    }

    private void motion() {
        card(Ui.t("Ouverture d'une appli", "Opening an app"));
        choice(null, "open", Opening.names());
        choice(Ui.t("Couleur", "Colour"), "cover", Ui.t("Celle de l'appli", "The app's own"), Ui.t("Celle de l'icône", "The icon's"), Ui.t("Thème", "Theme"));
        choice(Ui.t("Démarrage", "Start"), "launch", Ui.t("Plus fluide", "Smoothest"), Ui.t("Plus rapide", "Fastest"));
        toggle(Ui.t("Garder le logo à l'écran", "Keep the logo on screen"), Ui.t("Certains téléphones et certaines applis montrent aussi le leur : tu le verrais deux fois", "Some phones and apps show their own too: you would see it twice"), "logo");
        toggle(Ui.t("Animation au retour", "Animation on return"), Ui.t("L'appli se referme dans son icône", "The app closes into its icon"), "closing");
        card(Ui.t("Changement de page", "Page turns"));
        choice(null, "effect", Effects.names());
        card(Ui.t("Arrivée des icônes", "Icon entrance"));
        choice(null, "enter", Ui.t("Aucune", "None"), Ui.t("Éclosion", "Bloom"), Ui.t("Montée", "Rise"), Ui.t("Bulles", "Bubbles"));
        card(Ui.t("Toucher", "Feel"));
        slider(Ui.t("Vitesse", "Speed"), "speed", 50, 200, " %");
        slider(Ui.t("Rebond", "Bounce"), "bounce", 0, 100, " %");
        toggle(Ui.t("Vibrations légères", "Light vibration"), null, "haptic");
        if (!Ui.motion()) row(Ui.t("Les animations sont coupées sur ce téléphone", "Animations are off on this phone"),
                Ui.t("Réactive-les dans l'accessibilité ou les options pour développeurs", "Turn them back on in accessibility or developer options"), () -> go(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
    }

    private void colors() {
        card(Ui.t("Couleur du thème", "Theme colour"));
        LinearLayout l = new LinearLayout(this);
        l.setPadding(Ui.px(14), Ui.px(4), Ui.px(14), Ui.px(14));
        for (int c : ACCENTS) {
            View v = new View(this);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            if (c == 0) {
                d.setGradientType(GradientDrawable.SWEEP_GRADIENT);
                d.setColors(new int[]{0xFFE5603B, 0xFFE0A100, 0xFF3D9A50, 0xFF2F6FED, 0xFF7A5AE0, 0xFFE5603B});
            } else d.setColor(c);
            if (Prefs.i("accent") == c) d.setStroke(Ui.px(3), Ui.text(this));
            v.setBackground(d);
            v.setContentDescription(c == 0 ? Ui.t("Couleur automatique", "Automatic colour") : String.format("#%06X", c & 0xFFFFFF));
            v.setOnClickListener(x -> {
                Prefs.set("accent", c);
                changed(true);
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.px(42), Ui.px(42));
            p.setMargins(Ui.px(5), 0, Ui.px(5), 0);
            l.addView(v, p);
        }
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        h.addView(l);
        card.addView(h);
        choice(Ui.t("Apparence", "Appearance"), "dark", Ui.t("Auto", "Auto"), Ui.t("Clair", "Light"), Ui.t("Sombre", "Dark"));
        card("Dock");
        choice(null, "dockStyle", Ui.t("Invisible", "Invisible"), Ui.t("Capsule", "Pill"), Ui.t("Pleine largeur", "Full width"), Ui.t("Thème", "Theme"), Ui.t("Compact", "Compact"));
        if (Prefs.on("dockStyle")) slider(Ui.t("Opacité", "Opacity"), "dockAlpha", 5, 100, " %");
        card(Ui.t("Dossiers et tiroir", "Folders and drawer"));
        slider(Ui.t("Opacité des dossiers", "Folder opacity"), "folderAlpha", 5, 100, " %");
        slider(Ui.t("Opacité du tiroir", "Drawer opacity"), "drawerAlpha", 0, 100, " %");
    }

    private void drawer() {
        card(Ui.t("Vue", "View"));
        choice(null, "drawerView", Drawer.views());
        card(Ui.t("Contenu", "Content"));
        slider(Ui.t("Colonnes", "Columns"), "drawerCols", 3, 7, "");
        choice(Ui.t("Ordre", "Order"), "drawerSort", "A–Z", Ui.t("Les plus ouvertes", "Most opened"), Ui.t("Les plus récentes", "Newest"));
        toggle(Ui.t("Applis favorites en haut", "Favourite apps on top"), Ui.t("Celles que tu ouvres le plus. Ce compte reste sur ton téléphone.", "The ones you open most. This stays on your phone."), "suggest");
        toggle(Ui.t("Alphabet sur le côté", "Side alphabet"), null, "letters");
        toggle(Ui.t("Clavier à l'ouverture", "Keyboard on open"), null, "keyboard");
        List<App> hidden = new ArrayList<>();
        for (App a : Apps.all) if (Apps.hidden(a)) hidden.add(a);
        card(Ui.t("Applis masquées", "Hidden apps"));
        if (hidden.isEmpty()) row(Ui.t("Aucune", "None"), Ui.t("Appuie longtemps sur une appli pour la masquer", "Long-press an app to hide it"), null);
        for (App a : hidden) row(a.label, Ui.t("Toucher pour la réafficher", "Tap to show it again"), () -> {
            Apps.hide(a, false);
            show(part);
        });
    }

    private void gestures() {
        card(null);
        gesture(Ui.t("Glisser vers le haut", "Swipe up"), "gUp");
        gesture(Ui.t("Glisser vers le bas", "Swipe down"), "gDown");
        gesture(Ui.t("Toucher deux fois", "Double tap"), "gTap");
        gesture(Ui.t("Pincer", "Pinch"), "gPinch");
        gesture(Ui.t("Écarter deux doigts", "Spread two fingers"), "gSpread");
    }

    private void gesture(String name, String key) {
        row(name, HomeActivity.gestures()[Prefs.i(key)], () -> dialog().setTitle(name).setItems(HomeActivity.gestures(), (d, n) -> {
            Prefs.set(key, n);
            show(part);
        }).show());
    }

    private void more() {
        card(Ui.t("Sauvegarde", "Backup"));
        row(Ui.t("Enregistrer dans un fichier", "Save to a file"), Ui.t("Réglages et disposition", "Settings and layout"), () ->
                ask(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE, "maree.json"), SAVE));
        row(Ui.t("Reprendre un fichier", "Restore from a file"), Ui.t("Remplace les réglages actuels", "Replaces the current settings"), () ->
                ask(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), LOAD));
        card(Ui.t("Repartir de zéro", "Start over"));
        row(Ui.t("Réglages d'origine", "Default settings"), Ui.t("La disposition reste", "Keeps your layout"), () -> sure(Ui.t("Remettre tous les réglages d'origine ?", "Reset every setting?"), () -> {
            Prefs.reset(this);
            recreate();
        }));
        row(Ui.t("Disposition d'origine", "Default layout"), Ui.t("Les réglages restent", "Keeps your settings"), () -> sure(Ui.t("Effacer la disposition de l'accueil ?", "Clear the home layout?"), () -> {
            getSharedPreferences("board", MODE_PRIVATE).edit().clear().commit();
            Prefs.version++;
        }));
        card(Ui.t("À propos", "About"));
        row("Marée 4.2", Ui.t("Aucun accès à Internet, aucune publicité, aucun compte", "No Internet access, no ads, no account"), null);
        if (isDefault()) row(Ui.t("Changer d'accueil", "Change home app"), null, () -> go(new Intent(Settings.ACTION_HOME_SETTINGS)));
    }

    // --- Éléments ---

    private void changed(boolean rebuild) {
        preview.render();
        if (rebuild) show(part);
    }

    private void card(String title) {
        if (title != null) {
            TextView t = new TextView(this);
            t.setText(title);
            t.setTextSize(13);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            t.setTextColor(Ui.faint(this));
            t.setPadding(Ui.px(30), Ui.px(18), Ui.px(30), Ui.px(8));
            body.addView(t);
        }
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(Ui.card(this), 24));
        card.setClipToOutline(true);
        card.setPadding(0, Ui.px(8), 0, Ui.px(8));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.setMargins(Ui.px(16), title == null ? Ui.px(12) : 0, Ui.px(16), 0);
        body.addView(card, l);
    }

    private TextView text(String s, float size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private TextView chip(String s, boolean on) {
        int a = Ui.accent(this);
        TextView t = text(s, 14, on ? Ui.on(a) : Ui.text(this));
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.px(16), 0, Ui.px(16), 0);
        t.setBackground(Ui.touch(this, on ? a : Ui.alpha(Ui.text(this), .07f), 19));
        t.setSelected(on);
        return t;
    }

    private void button(String s, Runnable go) {
        TextView t = text(s, 16, Ui.on(Ui.accent(this)));
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setBackground(Ui.touch(this, Ui.accent(this), 18));
        t.setOnClickListener(v -> go.run());
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, Ui.px(54));
        l.setMargins(Ui.px(10), Ui.px(2), Ui.px(10), Ui.px(2));
        card.addView(t, l);
    }

    private LinearLayout names(String name, String detail) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.addView(text(name, 16, Ui.text(this)));
        if (detail != null) l.addView(text(detail, 13, Ui.faint(this)));
        return l;
    }

    private void row(String name, String detail, Runnable go) {
        LinearLayout l = names(name, detail);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setMinimumHeight(Ui.px(56));
        l.setPadding(Ui.px(20), Ui.px(8), Ui.px(20), Ui.px(8));
        if (go != null) {
            l.setBackground(Ui.touch(this, 0, 12));
            l.setOnClickListener(v -> go.run());
        }
        card.addView(l);
    }

    private void toggle(String name, String detail, String key) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setMinimumHeight(Ui.px(56));
        l.setPadding(Ui.px(20), Ui.px(8), Ui.px(16), Ui.px(8));
        l.addView(names(name, detail), new LinearLayout.LayoutParams(0, -2, 1));
        Switch s = new Switch(this);
        s.setChecked(Prefs.on(key));
        s.setClickable(false);
        s.setFocusable(false);
        int a = Ui.accent(this), off = Ui.alpha(Ui.text(this), .3f);
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(st, new int[]{a, Ui.dark(this) ? 0xFFB9C0C2 : 0xFFFFFFFF}));
        s.setTrackTintList(new ColorStateList(st, new int[]{Ui.alpha(a, .5f), off}));
        l.addView(s);
        l.setBackground(Ui.touch(this, 0, 12));
        l.setOnClickListener(v -> {
            s.toggle();
            Prefs.set(key, s.isChecked() ? 1 : 0);
            Ui.tick(v, false);
            changed(false);
        });
        card.addView(l);
    }

    private void slider(String name, String key, int min, int max, String unit) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(Ui.px(20), Ui.px(10), Ui.px(20), Ui.px(6));
        LinearLayout top = new LinearLayout(this);
        top.addView(text(name, 16, Ui.text(this)), new LinearLayout.LayoutParams(0, -2, 1));
        TextView value = text(Prefs.i(key) + unit, 15, Ui.accent(this));
        value.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        top.addView(value);
        l.addView(top);
        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        s.setProgress(Prefs.i(key) - min);
        s.setContentDescription(name);
        s.setProgressTintList(ColorStateList.valueOf(Ui.accent(this)));
        s.setThumbTintList(ColorStateList.valueOf(Ui.accent(this)));
        s.setPadding(Ui.px(6), Ui.px(12), Ui.px(6), Ui.px(12));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int n, boolean user) {
                if (!user) return;
                Prefs.set(key, n + min);
                value.setText(n + min + unit);
                if (max - min < 12) Ui.tick(b, false);
                preview.render();
            }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        l.addView(s, new LinearLayout.LayoutParams(-1, -2));
        card.addView(l);
    }

    private void choice(String name, String key, String... all) {
        if (name != null) {
            TextView t = text(name, 16, Ui.text(this));
            t.setPadding(Ui.px(20), Ui.px(10), Ui.px(20), 0);
            card.addView(t);
        }
        LinearLayout l = new LinearLayout(this);
        l.setPadding(Ui.px(14), Ui.px(8), Ui.px(14), Ui.px(8));
        for (int i = 0; i < all.length; i++) {
            int n = i;
            TextView t = chip(all[i], Prefs.i(key) == i);
            t.setOnClickListener(v -> {
                Prefs.set(key, n);
                Ui.tick(v, false);
                // Seuls ces réglages en font apparaître d'autres.
                boolean more = key.equals("shape") || key.equals("dockStyle") || key.equals("badges") || key.equals("dark");
                if (key.equals("dark")) {
                    recreate();
                    return;
                }
                for (int k = 0; k < l.getChildCount(); k++) {
                    TextView c = (TextView) l.getChildAt(k);
                    boolean on = c == v;
                    c.setTextColor(on ? Ui.on(Ui.accent(this)) : Ui.text(this));
                    c.setBackground(Ui.touch(this, on ? Ui.accent(this) : Ui.alpha(Ui.text(this), .07f), 19));
                    c.setSelected(on);
                }
                if (Ui.motion()) {
                    v.setScaleX(.86f);
                    v.setScaleY(.86f);
                    v.animate().scaleX(1).scaleY(1).setDuration(Ui.time(320)).setInterpolator(new android.view.animation.OvershootInterpolator(3));
                }
                changed(more);
                if (key.equals("open") || key.equals("launch") || key.equals("cover")) preview.open();
                if (key.equals("effect")) preview.swipe();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, Ui.px(38));
            p.setMargins(Ui.px(4), 0, Ui.px(4), 0);
            l.addView(t, p);
        }
        // « Aucune » reste en dernier, même quand de nouvelles ouvertures s'ajoutent.
        if (key.equals("open")) {
            View none = l.getChildAt(Opening.NONE);
            l.removeView(none);
            l.addView(none);
        }
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        h.addView(l);
        card.addView(h);
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, Ui.dark(this) ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert);
    }

    private void sure(String what, Runnable go) {
        dialog().setMessage(what).setPositiveButton(Ui.t("Oui", "Yes"), (d, n) -> go.run()).setNegativeButton(Ui.t("Annuler", "Cancel"), null).show();
    }

    // --- Système ---

    private boolean isDefault() {
        ResolveInfo r = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo.packageName.equals(getPackageName());
    }

    private void becomeDefault() {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager m = getSystemService(RoleManager.class);
            if (m != null && m.isRoleAvailable(RoleManager.ROLE_HOME)) {
                ask(m.createRequestRoleIntent(RoleManager.ROLE_HOME), ROLE);
                return;
            }
        }
        go(new Intent(Settings.ACTION_HOME_SETTINGS));
    }

    private boolean listening() {
        String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(new ComponentName(this, Notes.class).flattenToString());
    }

    private void go(Intent i) {
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            say(Ui.t("Ton téléphone n'a pas cet écran", "Your phone doesn't have this screen"));
        }
    }

    private void ask(Intent i, int code) {
        try {
            startActivityForResult(i, code);
        } catch (RuntimeException e) {
            say(Ui.t("Ton téléphone n'a pas cet écran", "Your phone doesn't have this screen"));
        }
    }

    private void say(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (request == ROLE) {
            if (result == RESULT_OK) startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        try {
            if (request == SAVE) save(data.getData());
            else restore(data.getData());
        } catch (IOException | JSONException | RuntimeException e) {
            say(request == SAVE ? Ui.t("Le fichier n'a pas pu être enregistré", "The file couldn't be saved") : Ui.t("Ce fichier n'est pas une sauvegarde de Marée", "This file isn't a Marée backup"));
        }
    }

    private void save(Uri to) throws IOException, JSONException {
        String board = getSharedPreferences("board", MODE_PRIVATE).getString("board", null);
        JSONObject o = new JSONObject().put("maree", 1).put("look", Prefs.save());
        if (board != null) o.put("board", new JSONObject(board));
        try (OutputStream s = getContentResolver().openOutputStream(to, "wt")) {
            s.write(o.toString().getBytes(StandardCharsets.UTF_8));
        }
        say(Ui.t("Sauvegarde enregistrée", "Backup saved"));
    }

    private void restore(Uri from) throws IOException, JSONException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (InputStream s = getContentResolver().openInputStream(from)) {
            byte[] x = new byte[8192];
            for (int n = s.read(x); n > 0 && b.size() < 4_000_000; n = s.read(x)) b.write(x, 0, n);
        }
        JSONObject o = new JSONObject(b.toString("UTF-8"));
        JSONObject look = o.getJSONObject("look"), board = o.optJSONObject("board");
        if (board != null) {
            // Vérifie le tout avant de remplacer quoi que ce soit.
            Board.load(board);
            getSharedPreferences("board", MODE_PRIVATE).edit().putString("board", board.toString()).commit();
        }
        Prefs.restore(this, look);
        say(Ui.t("Réglages repris", "Settings restored"));
        recreate();
    }
}

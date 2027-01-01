package app.maree;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** L'accueil entier, avec des applis factices ; écrit des captures si -Dshots=dossier. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "fr-rFR-w400dp-h860dp-xhdpi")
public final class HomeTest {
    private ActivityController<HomeActivity> c;
    private HomeActivity a;
    private long down;

    static final String[] NAMES = {"Agenda", "Appareil photo", "Banque", "Calculatrice", "Carnet", "Cinéma", "Courses", "Fichiers", "Galerie", "Horloge", "Livres",
            "Messages", "Météo", "Musique", "Navigateur", "Notes", "Plans", "Podcasts", "Recettes", "Santé", "Téléphone", "Trains", "Vélo", "Vidéos"};

    @Before public void apps() {
        Context x = RuntimeEnvironment.getApplication();
        // Des images à 60 par seconde, au rythme de l'horloge du test.
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        Prefs.load(x);
        Prefs.set("accent", 0xFF0B8A83);
        Prefs.set("offered", 1);
        List<App> l = new ArrayList<>();
        for (int i = 0; i < NAMES.length; i++) {
            App p = new App();
            p.key = "app.n" + i + "/.Main";
            p.label = NAMES[i];
            p.sort = Apps.plain(NAMES[i]);
            p.icon = icon(x, i);
            p.color = Icons.main(p.icon);
            l.add(p);
        }
        l.sort((p, q) -> p.sort.compareTo(q.sort));
        Apps.put(l);
    }

    static Bitmap icon(Context x, int i) {
        float[] hsv = {i * 47 % 360, i % 5 == 0 ? .12f : .62f, .93f};
        Bitmap f = Bitmap.createBitmap(216, 216, Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(i % 5 == 0 ? 0xFF2B3A42 : Color.WHITE);
        switch (i % 4) {
            case 0: k.drawCircle(108, 108, 36, p); break;
            case 1: k.drawRoundRect(72, 72, 144, 144, 18, 18, p); break;
            case 2: k.drawRoundRect(70, 90, 146, 126, 18, 18, p); k.drawCircle(108, 108, 30, p); break;
            default: p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(15); k.drawCircle(108, 108, 32, p);
        }
        return Icons.render(new AdaptiveIconDrawable(new ColorDrawable(Color.HSVToColor(hsv)), new BitmapDrawable(x.getResources(), f)), Icons.style(x), 168);
    }

    private void open() throws Exception {
        List<App> all = Apps.all;
        c = Robolectric.buildActivity(HomeActivity.class).setup();
        a = c.get();
        // Le chargement réel ne trouve aucune appli ici : on attend sa fin, puis on remet les nôtres.
        for (int i = 0; i < 200 && !Apps.all.isEmpty(); i++) {
            Thread.sleep(5);
            settle(16);
        }
        Apps.put(all);
        a.board = new Board(Prefs.i("cols"), Prefs.i("rows"), Prefs.i("dock"));
        a.board.add(Item.of(Item.CLOCK, a.board.cols, 2), 0);
        Item f = Item.of(Item.FOLDER, 2, 2);
        for (int i = 0; i < 11; i++) f.in.add(all.get(i + 8).key);
        a.board.add(f, 0);
        for (int i = 0; i < 8; i++) a.board.add(Item.app(all.get(i).key), 0);
        a.board.add(Item.app(all.get(20).key), 1);
        a.board.add(Item.app(all.get(21).key), 1);
        for (int i = 0; i < a.board.dock; i++) a.board.drop(Item.app(all.get(i + 16).key), Board.DOCK, i, 0);
        a.home.sync(a.board);
        a.keep();
        a.drawer.fill();
        settle(900);
    }

    static void settle(int ms) {
        for (int i = 0; i < ms; i += 16) Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
    }

    private void touch(int action, float x, float y) {
        long t = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) down = t;
        MotionEvent e = MotionEvent.obtain(down, t, action, x, y, 0);
        a.root.dispatchTouchEvent(e);
        e.recycle();
    }

    private void swipe(float x1, float y1, float x2, float y2) {
        touch(MotionEvent.ACTION_DOWN, x1, y1);
        for (int i = 1; i <= 8; i++) {
            settle(16);
            touch(MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * i / 8, y1 + (y2 - y1) * i / 8);
        }
        touch(MotionEvent.ACTION_UP, x2, y2);
    }

    private RectF tile(Item i) { return Ui.inside(a.home.view(i), a.root); }

    private Item app(int page, int n) {
        for (Item i : a.board.items) if (i.page == page && i.type == Item.APP && n-- == 0) return i;
        throw new AssertionError();
    }

    private void shot(View v, String name) throws Exception {
        String dir = System.getProperty("shots", "");
        if (dir.isEmpty()) return;
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(b);
        if (a != null && v == a.root) Walls.draw(k, v.getWidth(), v.getHeight(), 0);
        v.draw(k);
        new File(dir).mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    @Test public void homeAndPages() throws Exception {
        open();
        shot(a.root, "accueil");
        assertEquals(2, a.home.pages.size());
        swipe(700, 900, 200, 900);
        settle(60);
        shot(a.root, "page");
        settle(1500);
        assertEquals(1, a.home.page());
        // Pas de page au-delà de la dernière.
        swipe(700, 900, 200, 900);
        settle(1500);
        assertEquals(1, a.home.page());
        swipe(200, 900, 700, 900);
        settle(1500);
        assertEquals(0, a.home.page());
    }

    @Test public void everyPageEffectEndsStraight() throws Exception {
        for (int fx = 0; fx < Effects.names().length; fx++) for (int loop = 0; loop < 2; loop++) {
            Prefs.set("effect", fx);
            Prefs.set("loop", loop);
            open();
            swipe(700, 900, 200, 900);
            settle(50);
            if (loop == 0) shot(a.root, "effet-" + fx);
            settle(1800);
            PageView p = a.home.pages.get(1);
            assertEquals(View.VISIBLE, p.getVisibility());
            assertEquals(View.INVISIBLE, a.home.pages.get(0).getVisibility());
            assertEquals(0, p.getTranslationX(), .01f);
            assertEquals(1, p.getAlpha(), .01f);
            assertEquals(0, p.getRotationY(), .01f);
            for (int i = 0; i < p.getChildCount(); i++) assertEquals(0, p.getChildAt(i).getTranslationX(), .01f);
            c.pause().stop().destroy();
        }
    }

    @Test public void drawerFollowsTheFinger() throws Exception {
        open();
        touch(MotionEvent.ACTION_DOWN, 400, 1300);
        settle(16);
        touch(MotionEvent.ACTION_MOVE, 400, 1200);
        settle(16);
        touch(MotionEvent.ACTION_MOVE, 400, 900);
        assertTrue(a.drawer.shown());
        assertEquals(View.VISIBLE, a.drawer.getVisibility());
        shot(a.root, "tiroir-suit");
        settle(16);
        touch(MotionEvent.ACTION_MOVE, 400, 600);
        settle(16);
        touch(MotionEvent.ACTION_UP, 400, 600);
        settle(900);
        assertTrue(a.drawer.open());
        shot(a.root, "tiroir");
        a.onBackPressed();
        settle(1200);
        assertFalse(a.drawer.shown());
        assertEquals(1, a.home.getAlpha(), .01f);
        assertEquals(View.VISIBLE, a.home.getVisibility());
    }

    @Test public void folderOpensFromItsTile() throws Exception {
        open();
        Item f = null;
        for (Item i : a.board.items) if (i.type == Item.FOLDER) f = i;
        TileView v = (TileView) a.home.view(f);
        a.folder.open(v, Ui.inside(v, v.iconBox(), a.root));
        settle(110);
        shot(a.root, "dossier-ouvre");
        settle(900);
        shot(a.root, "dossier");
        a.onBackPressed();
        settle(1200);
        assertEquals(View.VISIBLE, v.getVisibility());
        assertEquals(View.GONE, a.folder.getVisibility());
        assertEquals(1, a.home.getAlpha(), .01f);
    }

    @Test public void dragMovesMergesAndRemoves() throws Exception {
        open();
        Item one = app(0, 0), two = app(0, 1);
        RectF r = tile(one), q = tile(two);
        // Appui long : le menu.
        touch(MotionEvent.ACTION_DOWN, r.centerX(), r.centerY());
        settle(700);
        shot(a.root, "menu");
        // Puis le doigt part : l'icône le suit, jusque sur sa voisine.
        touch(MotionEvent.ACTION_MOVE, r.centerX() + 60, r.centerY() + 40);
        assertTrue(a.root.dragging());
        settle(300);
        touch(MotionEvent.ACTION_MOVE, q.centerX(), q.centerY() - 20);
        settle(300);
        shot(a.root, "deplace");
        touch(MotionEvent.ACTION_UP, q.centerX(), q.centerY() - 20);
        settle(900);
        assertEquals(Item.FOLDER, two.type);
        assertFalse(a.board.items.contains(one));
        assertFalse(a.root.dragging());
        // Vers une case libre.
        Item three = app(0, 0);
        r = tile(three);
        int page = three.page;
        touch(MotionEvent.ACTION_DOWN, r.centerX(), r.centerY());
        settle(700);
        touch(MotionEvent.ACTION_MOVE, r.centerX() + 60, r.centerY() + 40);
        settle(200);
        touch(MotionEvent.ACTION_MOVE, 100, 1350);
        settle(200);
        touch(MotionEvent.ACTION_UP, 100, 1350);
        settle(900);
        assertEquals(page, three.page);
        assertEquals(0, three.x);
        assertEquals(5, three.y);
        assertEquals(View.VISIBLE, a.home.view(three).getVisibility());
        // Et dehors.
        r = tile(three);
        touch(MotionEvent.ACTION_DOWN, r.centerX(), r.centerY());
        settle(700);
        touch(MotionEvent.ACTION_MOVE, r.centerX() + 60, r.centerY());
        settle(200);
        touch(MotionEvent.ACTION_MOVE, 400, 60);
        settle(400);
        touch(MotionEvent.ACTION_UP, 400, 60);
        settle(900);
        assertFalse(a.board.items.contains(three));
        assertEquals(2, a.home.pages.size());
        shot(a.root, "apres");
    }

    @Test public void editingShowsTheBar() throws Exception {
        open();
        a.edit();
        settle(900);
        shot(a.root, "organiser");
        assertTrue(a.editing());
        a.onBackPressed();
        settle(900);
        assertFalse(a.editing());
        for (int i = 0; i < a.home.current().getChildCount(); i++) assertEquals(0, a.home.current().getChildAt(i).getRotation(), .01f);
    }

    /** À la fin, chaque style couvre tout l'écran de la même couleur : l'appli apparaît sans que ça se voie. */
    @Test public void everyOpeningCoversTheScreen() throws Exception {
        int w = 400, h = 860;
        RectF from = new RectF(40, 600, 100, 660);
        Bitmap icon = Apps.all.get(3).icon;
        for (int s = 0; s < Opening.names().length; s++) {
            if (s == Opening.NONE) continue;
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Opening o = new Opening();
            o.draw(new Canvas(b), s, 1, from, w, h, icon, 0xFF3366AA, 20, 112, 1);
            for (int y = 0; y < h; y += 7) for (int x = 0; x < w; x += 7)
                if (Math.abs(x - 200) > 60 || Math.abs(y - 430) > 60) assertEquals("style " + s + " en " + x + "," + y, 0xFF3366AA, b.getPixel(x, y));
            assertEquals(0xFF3366AA, b.getPixel(w - 1, h - 1));
            // Au départ, seule l'icône est là.
            b.eraseColor(0);
            o.draw(new Canvas(b), s, 0, from, w, h, icon, 0xFF3366AA, 20, 112, 1);
            assertNotEquals(0, b.getPixel(70, 630));
            assertEquals("style " + s, 0, b.getPixel(200, 100));
        }
        if (System.getProperty("shots", "").isEmpty()) return;
        open();
        for (int s = 0; s < Opening.names().length; s++) if (s != Opening.NONE) for (int k = 1; k <= 3; k++) {
            Bitmap b = Bitmap.createBitmap(a.root.getWidth(), a.root.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas x = new Canvas(b);
            Walls.draw(x, b.getWidth(), b.getHeight(), 0);
            a.root.draw(x);
            Item i = app(0, 1);
            TileView v = (TileView) a.home.view(i);
            RectF r = Ui.inside(v, v.iconBox(), a.root);
            new Opening().draw(x, s, k * .25f, r, b.getWidth(), b.getHeight(), v.app().icon, v.app().color, r.width() * .29f, CoverView.big(), 1);
            try (FileOutputStream f = new FileOutputStream(new File(System.getProperty("shots"), "ouverture-" + s + "-" + k + ".png"))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, f);
            }
        }
    }

    @Test public void coverStartsTheAppOnceThenFolds() throws Exception {
        open();
        int[] n = {0};
        TileView v = (TileView) a.home.view(app(0, 0));
        a.cover.open(v.app(), Ui.inside(v, v.iconBox(), a.root), 20, 0xFF112233, v.app().icon, () -> n[0]++);
        settle(60);
        assertEquals("l'animation passe d'abord", 0, n[0]);
        settle(900);
        assertEquals(1, n[0]);
        assertTrue(a.cover.shown());
        // L'écran couvert ne laisse rien passer.
        swipe(400, 1300, 400, 500);
        assertFalse(a.drawer.shown());
        // Départ, puis retour.
        c.pause().stop();
        c.restart().start().resume();
        settle(1200);
        assertFalse(a.cover.shown());
        assertEquals(View.VISIBLE, a.home.getVisibility());
        assertEquals(1, a.home.getScaleX(), .001f);
        assertEquals(1, n[0]);
    }

    /** Une appli plus lente que le délai de sécurité se referme quand même dans son icône. */
    @Test public void slowAppsStillFoldBack() throws Exception {
        for (boolean dialog : new boolean[]{false, true}) {
            open();
            TileView v = (TileView) a.home.view(app(0, 0));
            App slow = v.app();
            java.lang.reflect.Method late = HomeActivity.class.getDeclaredMethod("late");
            late.setAccessible(true);
            a.cover.open(slow, Ui.inside(v, v.iconBox(), a.root), 20, 0xFF112233, slow.icon, () -> { });
            settle(900);
            c.pause();
            late.invoke(a);
            assertFalse(a.cover.shown());
            assertEquals(View.VISIBLE, a.home.getVisibility());
            if (!dialog) c.stop().restart().start();
            c.resume();
            assertEquals("fermeture seulement si l'appli a vraiment pris l'écran", !dialog, a.cover.shown());
            settle(1200);
            assertFalse(a.cover.shown());
            assertNull(a.cover.app);
            assertEquals(1, a.home.getScaleX(), .001f);
            c.pause().stop().destroy();
        }
    }

    @Test public void searchForgivesAccentsAndHidesHiddenApps() throws Exception {
        open();
        assertEquals("Météo", Apps.find("mete").get(0).label);
        assertEquals("Appareil photo", Apps.find("pho").get(0).label);
        App b = Apps.find("banque").get(0);
        Apps.hide(b, true);
        assertFalse(Apps.find("").contains(b));
        assertTrue(Apps.find("ban").isEmpty());
        assertEquals(b, Apps.find("Banque").get(0));
        Apps.hide(b, false);
    }

    @Test public void iconShapesAndStyles() throws Exception {
        Context x = RuntimeEnvironment.getApplication();
        Bitmap all = Bitmap.createBitmap(7 * 130, 5 * 130, Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(all);
        k.drawColor(0xFF4E7F8C);
        for (int s = 0; s < 7; s++) for (int y = 0; y < 5; y++) {
            Prefs.set("shape", s);
            Prefs.set("iconStyle", y % 4);
            k.drawBitmap(icon(x, s + y * 3), null, new RectF(s * 130 + 10, y * 130 + 10, s * 130 + 120, y * 130 + 120), new Paint(Paint.FILTER_BITMAP_FLAG));
        }
        String dir = System.getProperty("shots", "");
        if (dir.isEmpty()) return;
        try (FileOutputStream o = new FileOutputStream(new File(dir, "formes.png"))) {
            all.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    @Test public void iconPacksAreRead() throws Exception {
        org.xmlpull.v1.XmlPullParser p = org.xmlpull.v1.XmlPullParserFactory.newInstance().newPullParser();
        p.setInput(new java.io.StringReader("<resources><item component=\"ComponentInfo{a.b/a.b.C}\" drawable=\"x\"/><item component=\"ComponentInfo{a.b/.D}\" drawable=\"y\"/><item component=\":BROWSER\" drawable=\"z\"/><calendar/></resources>"));
        java.util.Map<String, String> m = Icons.filter(p);
        assertEquals("x", m.get("a.b/a.b.C"));
        assertEquals("y", m.get("a.b/a.b.D"));
        assertEquals(2, m.size());
    }

    @Test public void settingsOpenOnEveryPage() throws Exception {
        for (String dark : new String[]{"1", "2"}) for (String p : new String[]{"moods", "home", "icons", "motion", "colors", "drawer", "gestures", "more"}) {
            Prefs.set("dark", Integer.parseInt(dark));
            SettingsActivity s = Robolectric.buildActivity(SettingsActivity.class, new android.content.Intent().putExtra("part", p)).setup().get();
            settle(1200);
            shot(s.getWindow().getDecorView(), "reglages-" + p + (dark.equals("2") ? "-nuit" : ""));
            press(s.getWindow().getDecorView());
        }
    }

    /** Touche chaque choix de la page : aucun ne doit planter. */
    private static void press(View v) {
        if (v instanceof TextView && v.isClickable() && v.isAttachedToWindow() && !((TextView) v).getText().toString().matches("Faire.*|Marée|Néon|Bonbon|Verre|Aurore|Encre|Braise|Minuit|Argent|Auto|Clair|Sombre")) v.performClick();
        if (v instanceof ViewGroup && !(v instanceof Preview)) {
            List<View> l = new ArrayList<>();
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) l.add(((ViewGroup) v).getChildAt(i));
            if (((ViewGroup) v).getChildCount() > 4 && l.get(0) instanceof TextView && ((TextView) l.get(0)).getText().toString().equals("Ambiances")) return;
            for (View x : l) press(x);
        }
    }

    @Test public void backupsComeBackAndBadOnesAreTamed() throws Exception {
        Context x = RuntimeEnvironment.getApplication();
        Prefs.set("cols", 6);
        org.json.JSONObject o = Prefs.save();
        Prefs.set("cols", 3);
        Prefs.restore(x, o);
        assertEquals(6, Prefs.i("cols"));
        Prefs.restore(x, new org.json.JSONObject("{\"cols\":0,\"gUp\":99,\"other\":3}"));
        assertEquals(3, Prefs.i("cols"));
        assertEquals(6, Prefs.i("gUp"));
        assertEquals(6, Prefs.i("rows"));
    }

    @Test public void springsAlwaysSettle() {
        for (int b = 0; b <= 100; b += 50) for (int speed = 50; speed <= 200; speed += 150) {
            Prefs.set("bounce", b);
            Prefs.set("speed", speed);
            Spring s = new Spring(900, true, .001f, v -> { });
            s.target = 1;
            int n = 0;
            while (!s.step(1 / 30f) && n < 200) n++;
            assertTrue(n < 60);
            assertEquals(1, s.value, 0);
        }
    }

    /** Les icônes tombent, restent à l'écran sans se chevaucher, puis reviennent exactement à leur place. */
    @Test public void gravityKeepsIconsOnScreenAndPutsThemBack() throws Exception {
        open();
        a.gravity();
        Falling f = (Falling) a.root.getChildAt(a.root.getChildCount() - 1);
        settle(500);
        shot(a.root, "gravite-1");
        settle(3500);
        shot(a.root, "gravite-2");
        assertTrue(f.balls.size() > 8);
        float low = 0;
        for (Falling.Ball b : f.balls) {
            assertTrue(b.x >= 0 && b.x <= 800 && b.y >= 0 && b.y <= 1720);
            low += b.y - b.y0;
            for (Falling.Ball o : f.balls) if (o != b) assertTrue(Math.hypot(o.x - b.x, o.y - b.y) > (o.r + b.r) * .8);
        }
        assertTrue("elles sont tombées", low > 0);
        a.onBackPressed();
        settle(1800);
        for (Falling.Ball b : f.balls) {
            assertEquals(0, b.v.getTranslationX(), .01f);
            assertEquals(0, b.v.getTranslationY(), .01f);
            assertEquals(0, b.v.getRotation(), .01f);
        }
        assertNull(f.getParent());
    }

    @Test public void removedIconsTurnToDust() throws Exception {
        open();
        View v = a.home.view(app(0, 0));
        int n = a.root.getChildCount();
        Dust.blow(a.root, Root.picture(v), Ui.inside(v, a.root));
        settle(380);
        shot(a.root, "poussiere");
        assertEquals(n + 1, a.root.getChildCount());
        settle(1200);
        assertEquals(n, a.root.getChildCount());
    }

    /** L'ambiance de la vidéo : ses cartes se posent, aucune appli ne se perd, et on revient en arrière. */
    @Test public void duskLaysOutItsCards() throws Exception {
        Moods.dress(0);
        open();
        java.util.Set<String> before = new java.util.TreeSet<>();
        for (Item i : a.board.items) if (i.type != Item.CLOCK) { before.add(i.key); before.addAll(i.in); }
        a.arrange(Moods.cards(0));
        settle(900);
        java.util.Set<String> after = new java.util.TreeSet<>();
        int cards = 0;
        for (Item i : a.board.items) {
            if (i.type == Item.CLOCK) cards++;
            else { after.add(i.key); after.addAll(i.in); }
            for (Item o : a.board.items) assertTrue(o == i || !o.hits(i.page, i.x, i.y, i.w, i.h));
        }
        assertEquals(before, after);
        assertEquals(3, cards);
        Board copy = Board.load(a.board.save());
        cards = 0;
        for (Item i : copy.items) if (i.type == Item.CLOCK && !i.key.isEmpty()) cards++;
        assertEquals(3, cards);
        int w = a.root.getWidth(), h = a.root.getHeight();
        for (int m : new int[]{0, 1, 2, 11}) {
            Moods.dress(m);
            a.arrange(Moods.cards(m));
            settle(900);
            Bitmap b = Walls.bitmap(w, h, Moods.wall(m));
            assertEquals(255, Color.alpha(b.getPixel(w / 2, h - 1)));
            a.root.draw(new Canvas(b));
            if (!System.getProperty("shots", "").isEmpty()) try (FileOutputStream o = new FileOutputStream(new File(System.getProperty("shots"), "video-" + m + ".png"))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
        }
        // Une ambiance sans cartes rend l'horloge ordinaire.
        a.arrange();
        cards = 0;
        for (Item i : a.board.items) if (i.type == Item.CLOCK) { cards++; assertEquals("", i.key); }
        assertEquals(1, cards);
    }

    /** Le verre sombre : bord arrondi transparent, dessin clair même quand l'icône est noire. */
    @Test public void darkGlassIconsStayReadable() {
        Icons.Style s = new Icons.Style();
        s.radius = 58;
        s.look = 4;
        for (int ink : new int[]{Color.BLACK, Color.WHITE, 0xFF8A2BE2}) {
            Bitmap dot = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888);
            Paint p = new Paint();
            p.setColor(ink);
            new Canvas(dot).drawRect(36, 36, 72, 72, p);
            Bitmap b = Icons.render(new android.graphics.drawable.BitmapDrawable(a == null ? RuntimeEnvironment.getApplication().getResources() : a.getResources(), dot), s, 108);
            assertEquals(0, Color.alpha(b.getPixel(0, 0)));
            assertTrue(Color.alpha(b.getPixel(54, 12)) < 200);
            assertTrue(Color.green(b.getPixel(54, 54)) > 90);
        }
    }

    /** Dès que l'appli peut apparaître, il ne reste plus rien du logo : l'écran est d'une seule couleur. */
    @Test public void noLogoIsLeftWhenTheAppStarts() throws Exception {
        open();
        for (int s = 0; s < Opening.names().length; s++) if (s != Opening.NONE) for (int keep = 0; keep < 2; keep++) {
            Prefs.set("logo", keep);
            Bitmap b = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888);
            new Opening().draw(new Canvas(b), s, 1, new RectF(40, 40, 96, 96), 400, 800, icon(a, 1), 0xFF112233, 12, CoverView.big(), 1);
            boolean plain = true;
            for (int y = 0; y < 800; y += 20) for (int x = 0; x < 400; x += 20) plain &= b.getPixel(x, y) == 0xFF112233;
            assertEquals("style " + s, keep == 0, plain);
        }
    }

    /** Un tiroir ramené tout en bas avec le doigt ne doit pas rester, invisible, à avaler les touches. */
    @Test public void drawerNeverStaysInvisibleOnTop() throws Exception {
        for (int view = 0; view < 3; view++) {
            Prefs.set("drawerView", view);
            open();
            int h = a.root.getHeight(), x = a.root.getWidth() / 2;
            // À peine ouvert, puis ramené sous le point de départ.
            touch(MotionEvent.ACTION_DOWN, x, h * .5f);
            for (float y : new float[]{.45f, .4f, .45f, .5f, .55f, .6f}) {
                settle(16);
                touch(MotionEvent.ACTION_MOVE, x, h * y);
            }
            settle(200);
            touch(MotionEvent.ACTION_MOVE, x, h * .6f);
            touch(MotionEvent.ACTION_UP, x, h * .6f);
            settle(1500);
            assertEquals("commencé, vue " + view, View.GONE, a.drawer.getVisibility());
            // Grand ouvert, puis tiré jusqu'en bas et relâché sans élan.
            a.drawer.show(false);
            settle(1500);
            touch(MotionEvent.ACTION_DOWN, x, 60);
            for (int i = 1; i <= 10; i++) {
                settle(16);
                touch(MotionEvent.ACTION_MOVE, x, 60 + h * .08f * i);
            }
            settle(200);
            touch(MotionEvent.ACTION_MOVE, x, 60 + h * .8f);
            touch(MotionEvent.ACTION_UP, x, 60 + h * .8f);
            settle(1500);
            assertEquals("tiré, vue " + view, View.GONE, a.drawer.getVisibility());
            // Et l'accueil répond : une appli s'ouvre.
            RectF r = tile(app(0, 0));
            touch(MotionEvent.ACTION_DOWN, r.centerX(), r.centerY());
            touch(MotionEvent.ACTION_UP, r.centerX(), r.centerY());
            settle(100);
            assertFalse(a.drawer.shown());
            c.pause().stop().destroy();
        }
    }

    /** Toucher la pastille ouvre la recherche. */
    @Test public void searchPillOpensTheDrawer() throws Exception {
        Prefs.set("indicator", 3);
        open();
        a.root.draw(new Canvas(Bitmap.createBitmap(a.root.getWidth(), a.root.getHeight(), Bitmap.Config.ARGB_8888)));
        float x = a.root.getWidth() / 2f, y = a.home.top + a.home.current().getHeight() + Ui.dp(12);
        touch(MotionEvent.ACTION_DOWN, x, y);
        touch(MotionEvent.ACTION_UP, x, y);
        settle(900);
        assertTrue(a.drawer.shown());
    }

    @Test public void moodsAndSea() throws Exception {
        for (int m = 0; m < Moods.count(); m++) {
            Moods.dress(m);
            open();
            Bitmap b = Bitmap.createBitmap(800, 1720, Bitmap.Config.ARGB_8888);
            Canvas k = new Canvas(b);
            Prefs.set("sea", Moods.wall(m));
            Sea s = new Sea();
            s.size(800, 1720, Prefs.i("sea"));
            s.tilt = m == 0 ? .15f : 0;
            if (m == 0) s.touch(300, 900);
            for (int i = 0; i < 25; i++) s.step(1 / 60f, 1);
            s.draw(k);
            a.root.draw(k);
            assertEquals(255, Color.alpha(b.getPixel(5, 1715)));
            if (!System.getProperty("shots", "").isEmpty()) try (FileOutputStream o = new FileOutputStream(new File(System.getProperty("shots"), "ambiance-" + m + ".png"))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
            c.pause().stop().destroy();
        }
    }

    /** Le panneau sort du bord, grossit sous le doigt et lance l'appli visée ; ailleurs, le geste reste à l'accueil. */
    @Test public void edgePanelPicksTheAppUnderTheFinger() throws Exception {
        for (int side = 1; side <= 2; side++) {
            Prefs.set("side", side);
            open();
            int w = a.root.getWidth(), h = a.root.getHeight(), y = Math.round(h * .46f);
            float edge = side == 1 ? 6 : w - 6, in = side == 1 ? 90 : w - 90;
            assertFalse(a.side.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, w / 2f, y, 0)));
            a.side.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, edge, y, 0));
            a.side.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_MOVE, in, y, 0));
            settle(150);
            shot(a.root, "bord-" + side + "-a");
            settle(900);
            assertTrue(a.side.shown());
            assertEquals(SidePanel.COUNT, a.side.apps.size());
            a.side.dispatchTouchEvent(MotionEvent.obtain(0, 20, MotionEvent.ACTION_MOVE, in, a.side.slot(4).centerY(), 0));
            settle(700);
            shot(a.root, "bord-" + side + "-b");
            for (int i = 0; i < SidePanel.COUNT; i++) assertTrue(a.side.slot(i).left >= 0 && a.side.slot(i).right <= w);
            a.onBackPressed();
            settle(900);
            assertFalse(a.side.shown());
            c.pause().stop().destroy();
        }
    }

    /** La spirale ne laisse aucun trou à la fin, ne bouche rien au début, et pose vraiment le fond. */
    @Test public void wallpaperArrivesInASpiral() throws Exception {
        open();
        int n = a.root.getChildCount();
        a.wall(8);
        for (int i = 0; i < 200 && a.root.getChildCount() == n; i++) {
            Thread.sleep(5);
            settle(16);
        }
        assertTrue(a.root.getChildAt(0) instanceof Swirl);
        for (int i = 1; i <= 4; i++) {
            settle(230);
            shot(a.root, "spirale-" + i);
        }
        for (int i = 0; i < 200 && a.root.getChildAt(0) instanceof Swirl; i++) {
            Thread.sleep(5);
            settle(50);
        }
        assertFalse(a.root.getChildAt(0) instanceof Swirl);
        assertEquals(8, Prefs.i("sea"));
    }

    /** Les trois vues du tiroir : toutes les applis y sont, à l'écran, et s'ouvrent d'un appui. */
    @Test public void everyDrawerViewShowsAndLaunches() throws Exception {
        String[] name = {"galaxie", "themes", "grille"};
        for (int view = 0; view < 3; view++) {
            Prefs.set("drawerView", view);
            open();
            a.drawer.show(false);
            for (int i = 1; i <= 3; i++) {
                settle(90);
                shot(a.root, "tiroir-" + name[view] + "-" + i);
            }
            settle(1200);
            shot(a.root, "tiroir-" + name[view]);
            List<TileView> l = new ArrayList<>();
            tiles(a.drawer, l);
            java.util.Set<String> keys = new java.util.HashSet<>();
            for (TileView v : l) keys.add(v.item.key);
            assertEquals(name[view], NAMES.length, keys.size());
            // Une recherche passe en grille, puis la vue choisie revient.
            android.widget.EditText e = edit(a.drawer);
            e.setText("mus");
            settle(700);
            if (view == 0) shot(a.root, "tiroir-recherche");
            e.setText("");
            settle(700);
            assertTrue(a.drawer.open());
            a.onBackPressed();
            settle(1200);
            assertFalse(a.drawer.shown());
            c.pause().stop().destroy();
        }
    }

    /** Poussée fort, la galaxie revient toujours dans ses limites et s'arrête. */
    @Test public void galaxyComesBackAfterAFling() throws Exception {
        List<App> many = new ArrayList<>(Apps.all);
        for (int i = 0; i < 90; i++) {
            App p = new App();
            p.key = "app.m" + i + "/.Main";
            p.label = "Appli " + i;
            p.sort = Apps.plain(p.label);
            p.icon = many.get(i % 24).icon;
            many.add(p);
        }
        Apps.put(many);
        open();
        a.drawer.show(false);
        settle(1200);
        shot(a.root, "galaxie-114");
        swipe(700, 900, 150, 500);
        settle(150);
        shot(a.root, "galaxie-glisse");
        settle(4000);
        Galaxy g = galaxy(a.drawer);
        float x = g.panX, y = g.panY;
        assertTrue("elle a bougé", Math.hypot(x, y) > 50);
        assertTrue(a.drawer.open());
        settle(300);
        assertEquals(x, g.panX, 0);
        int seen = 0;
        for (int i = 0; i < g.getChildCount(); i++) if (g.getChildAt(i).getVisibility() == View.VISIBLE) seen++;
        assertTrue("des applis restent à l'écran", seen > 8);
    }

    @Test public void themeCardsUnfold() throws Exception {
        Prefs.set("drawerView", 1);
        open();
        a.drawer.show(false);
        settle(1200);
        Themes h = null;
        List<View> all = new ArrayList<>();
        views(a.drawer, all);
        for (View v : all) if (v instanceof Themes) h = (Themes) v;
        assertTrue(h.cards() > 4);
        for (int i = 0; i < h.cards(); i++) {
            h.toggle(i);
            settle(160);
            if (i == h.cards() - 2) shot(a.root, "theme-deplie-1");
            settle(700);
            if (i == h.cards() - 2) shot(a.root, "theme-deplie-2");
        }
        assertEquals(3, Themes.of(named("Clash")));
        assertEquals(6, Themes.of(named("Banque")));
        assertEquals(9, Themes.of(named("Réactivité")));
    }

    private static App named(String s) {
        App p = new App();
        p.key = "x.y/.Main";
        p.label = s;
        p.sort = Apps.plain(s);
        return p;
    }

    private static void views(View v, List<View> out) {
        out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) views(((ViewGroup) v).getChildAt(i), out);
    }

    private static void tiles(View v, List<TileView> out) {
        List<View> l = new ArrayList<>();
        views(v, l);
        for (View x : l) if (x instanceof TileView) out.add((TileView) x);
    }

    private static android.widget.EditText edit(View v) {
        List<View> l = new ArrayList<>();
        views(v, l);
        for (View x : l) if (x instanceof android.widget.EditText) return (android.widget.EditText) x;
        throw new AssertionError();
    }

    private static Galaxy galaxy(View v) {
        List<View> l = new ArrayList<>();
        views(v, l);
        for (View x : l) if (x instanceof Galaxy) return (Galaxy) x;
        throw new AssertionError();
    }
}

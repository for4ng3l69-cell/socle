package app.socle;

import static org.junit.Assert.*;

import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.time.Duration;

/** Animations : elles jouent, s'arrêtent, et laissent toujours l'écran utilisable. */
public class MotionTest extends Screens {
    /** Vraies images de 16 ms, au lieu d'un temps qui file tout seul. */
    @org.junit.Before public void clock() {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
    }

    private void step(int ms) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }

    /** Laisse toutes les animations finir. */
    private void calm() { for (int i = 0; i < 25; i++) step(160); }

    private static void visible(View v) {
        if (v.getVisibility() != View.VISIBLE) return;
        assertTrue(v + " reste transparent", v.getAlpha() >= .59f);
        assertEquals(v + " reste décalé", 0, v.getTranslationY(), 0);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) visible(((ViewGroup) v).getChildAt(i));
    }

    private void opening() throws Exception {
        MainActivity.welcome = true;
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertNotNull(a.intro);
        // Android 12 et plus : l'ouverture attend la fin de l'écran de démarrage.
        if (android.os.Build.VERSION.SDK_INT >= 31) step(600);
        for (int i = 0; i <= 16; i++) {
            step(160);
            frame("z-ouverture-" + i);
        }
        settle();
        settle();
        assertNull(a.intro);
        assertNull(byType(root(), IntroView.class));
        assertEquals(View.VISIBLE, byType(root(), PhoneView.class).getVisibility());
        visible(root());
        tap(root(), "Find the ROM");
        assertEquals(MainActivity.RESULTS, a.screen);
        settle();
        visible(root());
    }

    private void frame(String name) throws Exception {
        String dir = System.getProperty("shots", "");
        if (dir.isEmpty()) return;
        View v = root();
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(v.getWidth(), v.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
        v.draw(new android.graphics.Canvas(b));
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(dir, name + suffix + ".png"))) {
            b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    @Test public void openingLandsOnHome() throws Exception { opening(); }

    @Test @Config(sdk = 26) public void openingOnOldAndroid() throws Exception { suffix = "-26"; opening(); }

    @Test public void newYearDates() {
        assertEquals(0, Fireworks.year(java.time.LocalDate.of(2026, 12, 30)));
        assertEquals(2027, Fireworks.year(java.time.LocalDate.of(2026, 12, 31)));
        assertEquals(2027, Fireworks.year(java.time.LocalDate.of(2027, 1, 1)));
        assertEquals(2027, Fireworks.year(java.time.LocalDate.of(2027, 1, 7)));
        assertEquals(0, Fireworks.year(java.time.LocalDate.of(2027, 1, 8)));
    }

    private void newYear() throws Exception {
        Fireworks.today = () -> java.time.LocalDate.of(2026, 12, 31);
        MainActivity.welcome = true;
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertEquals(2027, a.intro.year);
        if (android.os.Build.VERSION.SDK_INT >= 31) step(600);
        for (int i = 0; i <= 30; i++) {
            step(160);
            frame("z-nouvel-an-" + (10 + i));
        }
        calm();
        assertNull(a.intro);
        visible(root());
        // Le même jour, l'ouverture habituelle ; le lendemain, la fête reprend.
        MainActivity.welcome = true;
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertEquals(0, a.intro.year);
        calm();
        Fireworks.today = () -> java.time.LocalDate.of(2027, 1, 1);
        MainActivity.welcome = true;
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertEquals(2027, a.intro.year);
        for (int i = 0; i < 15; i++) step(100);
        a.intro.performClick();
        int wait = 0;
        for (; a.intro != null && wait < 5000; wait += 80) step(80);
        assertTrue("fin après " + wait + " ms", wait <= 900);
        assertNull(a.intro);
        calm();
        visible(root());
    }

    @Test public void newYearOpening() throws Exception { newYear(); }

    @Test @Config(sdk = 26) public void newYearOnOldAndroidInFrench() throws Exception {
        Settings.french(org.robolectric.RuntimeEnvironment.getApplication(), true);
        suffix = "-26-fr";
        newYear();
    }

    @Test public void openingPlaysOnce() throws Exception {
        MainActivity.welcome = true;
        open();
        assertNotNull(a.intro);
        settle();
        open();
        assertNull(a.intro);
    }

    @Test public void tapSkipsTheOpening() throws Exception {
        MainActivity.welcome = true;
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
        step(700);
        a.intro.performClick();
        calm();
        assertNull(a.intro);
    }

    @Test public void screenChangingDuringTheOpening() throws Exception {
        MainActivity.welcome = true;
        a = Robolectric.buildActivity(MainActivity.class).setup().get();
        step(800);
        a.show(MainActivity.SETTINGS);
        calm();
        assertNull(a.intro);
        visible(root());
        a.show(MainActivity.HOME);
        calm();
        visible(root());
    }

    @Test public void quickTapsNeverLeaveAnEmptyScreen() throws Exception {
        open();
        for (int s : new int[]{MainActivity.SETTINGS, MainActivity.LIBRARY, MainActivity.SETTINGS, MainActivity.HOME, MainActivity.RESULTS, MainActivity.HOME}) {
            a.show(s);
            step(40);
        }
        settle();
        visible(root());
        assertNotNull(find(root(), "Find the ROM"));
    }

    @Test public void colorChangeKeepsThePlaceInThePage() throws Exception {
        ActivityHolder h = new ActivityHolder();
        a.show(MainActivity.SETTINGS);
        settle();
        byType(root(), android.widget.ScrollView.class).scrollTo(0, 700);
        h.again();
        settle();
        root().getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(700, byType(root(), android.widget.ScrollView.class).getScrollY());
        assertNull(byType(root(), WipeView.class));
    }

    private final class ActivityHolder {
        final org.robolectric.android.controller.ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        ActivityHolder() { a = c.get(); }

        /** Comme Android : enregistre, détruit, puis reconstruit l'écran. */
        void again() {
            android.os.Bundle b = new android.os.Bundle();
            c.pause().stop().saveInstanceState(b).destroy();
            a = Robolectric.buildActivity(MainActivity.class).setup(b).get();
        }
    }

    @Test public void segmentMarkerFollowsTheChoice() throws Exception {
        open();
        settle();
        tap(root(), "TWRP");
        View on = find(root(), "TWRP");
        ViewGroup box = (ViewGroup) on.getParent().getParent();
        assertTrue(on.isSelected());
        assertEquals(on.getLeft(), box.getChildAt(0).getTranslationX(), 1);
        assertEquals(on.getWidth(), box.getChildAt(0).getWidth());
    }

    private static void scale(float x) {
        org.robolectric.util.ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class, "setDurationScale",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class, x));
    }

    /** Images intermédiaires, pour les regarder : fin de téléchargement, recherche, changement de couleur. */
    @Test public void frames() throws Exception {
        open();
        settle();
        a.show(MainActivity.SETTINGS);
        for (int i = 0; i < 4; i++) { step(64); frame("z-page-" + i); }
        settle();
        Palette p = new Palette(a);
        android.widget.FrameLayout f = new android.widget.FrameLayout(a);
        PhoneView v = new PhoneView(a, p);
        f.addView(v, new android.widget.FrameLayout.LayoutParams(-1, 540));
        a.setContentView(f);
        v.set(.6f, true);
        step(800);
        frame("z-liquide");
        v.set(1, false);
        step(1500);
        v.finish(true);
        for (int i = 0; i < 4; i++) { step(240); frame("z-fin-" + i); }
        step(1500);
        PhoneView w = new PhoneView(a, p);
        f.removeAllViews();
        f.addView(w, new android.widget.FrameLayout.LayoutParams(-1, 176));
        w.scan();
        step(500);
        frame("z-recherche");
    }

    @Test public void colorWipe() throws Exception {
        ActivityHolder h = new ActivityHolder();
        settle();
        WipeView.keep(root(), 300, 900);
        Settings.color(a, Settings.VIOLET);
        h.again();
        for (int i = 0; i < 6; i++) { step(100); frame("z-couleur-" + i); }
        calm();
        assertNull(byType(root(), WipeView.class));
    }

    /** Réglage d'Android « Supprimer les animations ». */
    @Test public void nothingMovesWhenAnimationsAreOff() throws Exception {
        scale(0);
        try {
            MainActivity.welcome = true;
            a = Robolectric.buildActivity(MainActivity.class).setup().get();
            assertNull(a.intro);
            visible(root());
            a.show(MainActivity.SETTINGS);
            visible(root());
        } finally {
            scale(1);
        }
    }
}

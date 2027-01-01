package app.multiboot;

import static org.junit.Assert.*;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Looper;
import android.os.Process;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Ce que les tests partagent : des applis factices et un écran ; écrit des captures si -Dshots=dossier. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rFR-w400dp-h860dp-xhdpi")
public abstract class Screens {
    static final String[][] APPS = {{"Phone", "4CAF50", "s"}, {"Messages", "2196F3", "s"}, {"Firefox", "FF7139", "5"}, {"Camera", "607D8B", "s"},
            {"Calendar", "3F51B5", "7"}, {"Clock", "263238", "s"}, {"Files", "FFB300", "s"}, {"Gallery", "E91E63", "3"}, {"Maps", "34A853", "6"},
            {"Music", "9C27B0", "1"}, {"Météo France", "03A9F4", "5"}, {"Notes", "FDD835", "7"}, {"Settings", "78909C", "s"}, {"Signal", "3A76F0", "4"},
            {"SuperTuxKart", "D32F2F", "0"}, {"Termux", "111111", "-"}, {"VLC", "FF8800", "2"}, {"YouTube", "FF0000", "2"}};
    Home a;
    ActivityController<Home> c;

    static void set(String field, Object value) throws Exception {
        java.lang.reflect.Field f = Apps.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(null, value);
    }

    @Before public void apps() throws Exception {
        Context x = RuntimeEnvironment.getApplication();
        a = null;
        // État statique remis à neuf, et vraie liste (vide) attendue avant de poser la fausse
        set("app", null);
        Apps.loaded = false;
        Apps.start(x);
        for (int i = 0; i < 500 && !Apps.loaded; i++) { Thread.sleep(5); idle(); }
        assertTrue(Apps.loaded);
        List<Apps.App> l = new ArrayList<>();
        for (String[] s : APPS) {
            Apps.App p = new Apps.App();
            p.label = s[0];
            p.find = Apps.plain(s[0]);
            p.name = new ComponentName("test." + p.find.replace(' ', '.'), "Main");
            p.user = Process.myUserHandle();
            p.key = p.name.flattenToString() + "#0";
            p.system = s[2].equals("s");
            p.category = Apps.category(s[2].matches("\\d") ? Integer.parseInt(s[2]) : -1, p.system);
            GradientDrawable g = Ui.box(Color.parseColor("#" + s[1]), 1000);
            icons().put(p.key, new InsetDrawable(g, 4));
            l.add(p);
        }
        Apps.all = l;
        Apps.loaded = true;
    }

    @SuppressWarnings("unchecked") static java.util.Map<String, android.graphics.drawable.Drawable> icons() {
        try {
            java.lang.reflect.Field f = Apps.class.getDeclaredField("icons");
            f.setAccessible(true);
            return (java.util.Map<String, android.graphics.drawable.Drawable>) f.get(null);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    @After public void end() { if (c != null) c.pause().stop().destroy(); Apps.listeners.clear(); }

    void idle() { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3)); }

    void open(String distro) {
        if (distro != null) prefs().edit().putString("distro", distro).commit();
        c = Robolectric.buildActivity(Home.class).setup();
        a = c.get();
        idle();
    }

    android.content.SharedPreferences prefs() { return RuntimeEnvironment.getApplication().getSharedPreferences("home", 0); }

    View root() { return a.getWindow().getDecorView(); }

    static View find(View v, String text) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(text)) return v;
        if (v.getContentDescription() != null && v.getContentDescription().toString().equals(text)) return v;
        if (v instanceof ViewGroup) for (int i = ((ViewGroup) v).getChildCount() - 1; i >= 0; i--) {
            View f = find(((ViewGroup) v).getChildAt(i), text);
            if (f != null) return f;
        }
        return null;
    }

    void tap(String text) {
        View v = find(root(), text);
        assertNotNull("introuvable : " + text, v);
        while (!v.hasOnClickListeners()) v = (View) v.getParent();
        v.performClick();
        idle();
    }

    void shot(String name) throws Exception {
        String dir = System.getProperty("shots", "");
        if (dir.isEmpty()) return;
        View v = root();
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        new File(dir).mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    EditText input() { return edit(root()); }
    static EditText edit(View v) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            EditText e = edit(((ViewGroup) v).getChildAt(i));
            if (e != null) return e;
        }
        return null;
    }

    /** Tape une commande et attend la fin du vrai processus. */
    String run(String line) throws Exception {
        Term t = a.term();
        int from = t.out.length();
        t.run(line);
        for (int i = 0; i < 200 && t.running != null; i++) { Thread.sleep(20); Shadows.shadowOf(Looper.getMainLooper()).idle(); }
        assertNull("commande jamais finie : " + line, t.running);
        return from <= t.out.length() ? t.out.subSequence(from, t.out.length()).toString() : t.out.toString();
    }
}

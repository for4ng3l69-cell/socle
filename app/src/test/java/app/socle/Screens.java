package app.socle;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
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
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Appli factice commune aux tests d'écran ; écrit des captures si -Dshots=dossier. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rFR-w400dp-h860dp-xhdpi")
public abstract class Screens {
    MainActivity a;
    String suffix = "";
    volatile int calls;

    @Before public void device() {
        ShadowBuild.setManufacturer("samsung");
        ShadowBuild.setModel("SM-S918B");
        DownloadService.job = null;
        MainActivity.latest.clear();
        MainActivity.welcome = false;
        Fireworks.today = () -> java.time.LocalDate.of(2026, 6, 15);
        org.robolectric.shadows.ShadowStatFs.registerStats(android.os.Environment.getExternalStorageDirectory(), 60_000_000, 21_000_000, 21_000_000);
        // Pas de réseau pendant les tests : la vérification vient d'avoir lieu.
        Updater.checkedAt = System.nanoTime();
        Updater.state = Updater.CURRENT;
        Updater.found = null;
        Updater.error = "";
        Settings.loadLanguage(RuntimeEnvironment.getApplication());
        calls = 0;
        Search.finder = new Search.Finder() {
            @Override public List<Release> samsung(String m, String r) throws IOException {
                if (!r.equals("EUX")) throw new Fus.NotFound();
                List<Release> l = new ArrayList<>();
                for (String[] v : new String[][]{{"S918BXXSAGZL3", "Android 17"}, {"S918BXXSAGZK1", "Android 17"},
                        {"S918BXXU9FZF2", "Android 16"}, {"S918BXXU8EYJ4", "Android 16"}, {"S918BXXU3BWK5", "Android 14"}}) {
                    Release x = new Release();
                    x.version = v[0] + "/" + v[0] + "/" + v[0] + "/" + v[0];
                    x.os = v[1];
                    l.add(x);
                }
                return l;
            }
            @Override public List<Release> nothing(String c) throws IOException {
                return Nothing.parse("<details id=\"spacewar\">\n| 2.6 | [Spacewar-U2.6-241031-1818](/x) | N/A | [Google](https://android.googleapis.com/packages/ota-api/package/ea1bbddf05a019dfe73499cbbac43a0c12b585bc.zip) | x |\n</details>", c);
            }
            @Override public List<Release> custom(String s, String c) throws IOException {
                calls++;
                if (s.equals(Custom.TWRP)) return Custom.twrp("<a href=\"/" + c + "/twrp-3.7.0_9-0-" + c + ".img.tar.html\">x</a> 2022-10-10 <a href=\"/" + c + "/twrp-3.7.0_9-0-" + c + ".img.html\">x</a> 2022-10-10 <a href=\"/" + c + "/twrp-3.6.2_9-0-" + c + ".img.tar.html\">x</a> 2022-05-22", c);
                if (s.equals(Custom.E)) throw new IOException("down");
                if (s.equals(Custom.CRDROID)) return Custom.crdroidParse("{\"response\":[{\"filename\":\"crDroidAndroid-16.0-20260928-dm3q-v12.12.zip\",\"download\":\"https://sourceforge.net/x\",\"timestamp\":1790603006,\"md5\":\"6cb34a0658563d462462461cfe8a1cc7\",\"sha256\":\"28c4cb749fce91c7aa135e236119364300dc9af097e50c05bafad191581555c5\",\"size\":2325546321,\"version\":\"12.12\",\"os_patch_level\":\"2026-09-01\",\"forum\":\"https://xdaforums.com/t/1\"}]}");
                if (s.equals(Custom.GRAPHENE)) return Custom.graphene("2026120400 1796400000 komodo stable", c);
                return Lineage.parse("[{\"date\":\"2026-12-27\",\"version\":\"24.0\",\"os_patch_level\":\"\",\"files\":["
                        + "{\"filename\":\"lineage-24.0-20261227-nightly-dm3q-signed.zip\",\"url\":\"https://x/z\",\"sha256\":\"a\",\"size\":1800000000}]}]");
            }
            @Override public java.util.Map<String, List<Release>> xiaomi(String c) throws IOException {
                assertEquals("garnet", c);
                String y = "- android: '16.0'\n  branch: Stable\n  codename: garnet_eea_global\n  date: 2026-%s\n  link: https://cdnorg.d.miui.com/a/garnet_%s\n  md5:\n  method: %s\n  name: Redmi Note 13 Pro 5G EEA\n  version: OS3.0.303.0.WNREUXM\n";
                return Xiaomi.parse(String.format(y, "11-11", "653f79ac50.zip", "Recovery") + String.format(y, "10-23", "1f88ad80b0.tgz", "Fastboot"), c);
            }
            @Override public void complete(Job.Item i) { i.size = i.url.startsWith(Custom.twrp) ? 48_000_000L : 6_009_128_632L; }
            @Override public Fus.Info inform(String m, String r, String v) {
                assertEquals("EUX", r);
                Fus.Info i = new Fus.Info();
                i.file = "SM-S918B_6_20261207150050_lbl88mnerw_fac.zip.enc4";
                i.size = 48_000_000L;
                return i;
            }
        };
    }

    void open() {
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        a = c.get();
    }

    void settle() throws Exception {
        for (int i = 0; i < 12; i++) {
            Thread.sleep(25);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60));
        }
    }

    /** L'appli est entièrement en anglais. */
    static void english(View v) {
        String s = v.getContentDescription() + (v instanceof TextView ? " " + ((TextView) v).getText() + " " + ((TextView) v).getHint() : "");
        if (s.contains("Français")) return;
        assertFalse(s, s.matches("(?is).*([àâçèéêëîïôùûœ«»]|\\b(le|la|les|des|une|pour|ton|est|et|avec|téléchargement)\\b).*"));
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) english(((ViewGroup) v).getChildAt(i));
    }

    /** Et entièrement en français quand on le choisit. */
    static void french(View v) {
        String s = v.getContentDescription() + (v instanceof TextView ? " " + ((TextView) v).getText() + " " + ((TextView) v).getHint() : "");
        assertFalse(s, s.matches("(?s).*\\b(the|your|is|are|for|of|with|from|and|to|this|View|Search|Download [a-z]+|None|[A-Z][a-z]+ing)\\b.*"));
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) french(((ViewGroup) v).getChildAt(i));
    }

    void shot(String name, View v) throws Exception {
        settle();
        if (T.table == null) english(v); else french(v);
        String dir = System.getProperty("shots", "");
        if (dir.isEmpty()) return;
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + suffix + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    View root() { return a.getWindow().getDecorView(); }

    static TextView find(View v, String s) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(s)) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            TextView t = find(((ViewGroup) v).getChildAt(i), s);
            if (t != null) return t;
        }
        return null;
    }

    void tap(View in, String s) throws Exception {
        View t = find(in, s);
        assertNotNull("« " + s + " » introuvable", t);
        while (!t.isClickable()) t = (View) t.getParent();
        t.performClick();
        settle();
    }

    /** Capture la page entière, même ce qui dépasse de l'écran. */
    void full(String name, View v) throws Exception {
        shot(name, v);
        View s = byType(v, android.widget.ScrollView.class);
        s.scrollTo(0, 5000);
        shot(name + "-bas", v);
        s.scrollTo(0, 0);
    }

    static View described(View v, String s) {
        if (s.contentEquals(String.valueOf(v.getContentDescription()))) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = described(((ViewGroup) v).getChildAt(i), s);
            if (f != null) return f;
        }
        return null;
    }

    static android.widget.EditText field(View v) { return (android.widget.EditText) byType(v, android.widget.EditText.class); }
    static android.widget.ListView list(View v) { return (android.widget.ListView) byType(v, android.widget.ListView.class); }

    static View byType(View v, Class<?> c) {
        if (c.isInstance(v)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = byType(((ViewGroup) v).getChildAt(i), c);
            if (f != null) return f;
        }
        return null;
    }
}

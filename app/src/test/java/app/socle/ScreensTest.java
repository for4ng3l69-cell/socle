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

/** Parcourt tous les écrans ; écrit des captures si -Dshots=dossier. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "fr-rFR-w400dp-h860dp-xhdpi")
public class ScreensTest {
    MainActivity a;
    String suffix = "";

    @Before public void device() {
        ShadowBuild.setManufacturer("samsung");
        ShadowBuild.setModel("SM-S918B");
        DownloadService.job = null;
        MainActivity.finder = new MainActivity.Finder() {
            @Override public List<Release> official(String m, String r) throws IOException {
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
            @Override public List<Release> lineage(String c) throws IOException {
                return Lineage.parse("[{\"date\":\"2026-12-27\",\"version\":\"24.0\",\"os_patch_level\":\"\",\"files\":["
                        + "{\"filename\":\"lineage-24.0-20261227-nightly-dm3q-signed.zip\",\"url\":\"https://x/z\",\"sha256\":\"a\",\"size\":1800000000}]}]");
            }
            @Override public java.util.Map<String, List<Release>> xiaomi(String c) throws IOException {
                assertEquals("garnet", c);
                String y = "- android: '16.0'\n  branch: Stable\n  codename: garnet_eea_global\n  date: 2026-%s\n  link: https://cdnorg.d.miui.com/a/garnet_%s\n  md5:\n  method: %s\n  name: Redmi Note 13 Pro 5G EEA\n  version: OS3.0.303.0.WNREUXM\n";
                return Xiaomi.parse(String.format(y, "11-11", "653f79ac50.zip", "Recovery") + String.format(y, "10-23", "1f88ad80b0.tgz", "Fastboot"), c);
            }
            @Override public long size(String u) { return 6_009_128_632L; }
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

    void shot(String name, View v) throws Exception {
        settle();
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

    void walk() throws Exception {
        open();
        assertNotNull(find(root(), "Galaxy S23 Ultra"));
        assertNotNull(find(root(), "Détecté"));
        shot("1-accueil", root());
        tap(root(), "Chercher la ROM");
        assertNotNull(find(root(), "couvre aussi France"));
        shot("2-versions", root());
        tap(root(), "Voir et télécharger");
        View sheet = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        shot("3-detail", sheet);
        assertNotNull(find(sheet, "Espace libre"));
        ShadowDialog.getLatestDialog().dismiss();

        a.official = false;
        a.show(MainActivity.RESULTS);
        settle();
        assertNotNull(find(root(), "LineageOS 24.0"));
        shot("4-alternative", root());
        a.model = "SM-A546B";
        a.show(MainActivity.RESULTS);
        settle();
        assertNotNull(find(root(), "Pas de ROM alternative"));
        a.show(MainActivity.PICK_MODEL);
        shot("5-modeles", root());

        Job j = new Job();
        j.device = "Galaxy S23 Ultra";
        j.model = "SM-S918B";
        j.label = "Android 17 · décembre 2026";
        j.official = true;
        j.help = "Pour l'installer, il faut un ordinateur et le logiciel Odin. L'installation peut effacer le téléphone : sauvegarde tes données avant.";
        Job.Item i = new Job.Item();
        i.name = "SM-S918B_6_20261207150050_lbl88mnerw_fac.zip";
        i.size = 17_000_000_000L;
        j.items.add(i);
        j.done = 9_700_000_000L;
        j.speed = 31_000_000;
        DownloadService.job = j;
        a.show(MainActivity.JOB);
        shot("6-telechargement", root());
        j.state = Job.FAILED;
        j.error = "Connexion perdue. Reprends quand le réseau est revenu.";
        shot("7-interrompu", root());
        j.state = Job.CHECKING;
        shot("8-verification", root());
        j.state = Job.DONE;
        shot("9-pret", root());
        assertNotNull(find(root(), "Odin"));
        a.onBackPressed();
        settle();
        assertNotNull(find(root(), "ROM prête"));
    }

    @Test public void light() throws Exception { walk(); }

    @Test public void dark() throws Exception {
        suffix = "-nuit";
        RuntimeEnvironment.setQualifiers("+night");
        walk();
    }

    @Test @Config(sdk = 26) public void oldAndroid() throws Exception { suffix = "-26"; walk(); }

    @Test public void jobSurvivesRestart() {
        Job j = new Job();
        j.device = "x";
        j.done = 42;
        j.items.add(new Job.Item());
        Store.save(RuntimeEnvironment.getApplication(), j);
        Job k = DownloadService.current(RuntimeEnvironment.getApplication());
        assertEquals(42, k.done);
        assertEquals(Job.PAUSED, k.state);
    }

    @Test public void searchesModels() {
        Phones p = new Phones(RuntimeEnvironment.getApplication());
        assertTrue(MainActivity.match(p.models, "a54 5g", true, false).contains("SM-A546B"));
        assertEquals("SM-Z999B", MainActivity.match(p.models, "z999b", true, false).get(0));
        assertTrue(MainActivity.match(p.regions, "algerie", false, false).contains("TMC"));
        assertNull(p.lineage("SM-A546B"));
    }

    @Test public void xiaomiPhone() throws Exception {
        ShadowBuild.setManufacturer("Xiaomi");
        ShadowBuild.setModel("2312DRA50G");
        ShadowBuild.setDevice("garnet");
        open();
        assertNotNull(find(root(), "Redmi Note 13 Pro 5G"));
        assertNotNull(find(root(), "Europe"));
        shot("a-xiaomi", root());
        tap(root(), "Chercher la ROM");
        assertNotNull(find(root(), "Redmi Note 13 Pro 5G EEA"));
        shot("b-xiaomi-versions", root());
        tap(root(), "Voir et télécharger");
        View sheet = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertNotNull(find(sheet, "6,0 Go"));
        ShadowDialog.getLatestDialog().dismiss();
        a.region = "_in_global";
        a.show(MainActivity.RESULTS);
        settle();
        assertNotNull(find(root(), "Rien pour la région Inde"));
        shot("c-xiaomi-regions", root());
        tap(root(), "Europe");
        assertNotNull(find(root(), "depuis le téléphone"));
    }

    @Test public void pixelPhone() throws Exception {
        ShadowBuild.setManufacturer("Google");
        ShadowBuild.setModel("Pixel 9 Pro XL");
        ShadowBuild.setDevice("komodo");
        open();
        assertNotNull(find(root(), "Pixel 9 Pro XL"));
        assertNull("pas de région pour un Pixel", find(root(), "Région"));
        tap(root(), "Chercher la ROM");
        assertNotNull(find(root(), "Recherche chez Google"));
        String json = "[{\"u\":\"https://dl.google.com/dl/android/aosp/komodo-bp1a.250305.019-factory-1d3e5a8c.zip\",\"v\":\"15.0.0 (BP1A.250305.019, Mar 2025)\",\"t\":\"\"}]";
        assertEquals(1, MainActivity.decode(org.json.JSONObject.quote(json)).size());
        assertTrue(MainActivity.decode("null").isEmpty());
        a.onBackPressed();
        settle();
        a.official = false;
        a.show(MainActivity.RESULTS);
        settle();
        assertNotNull(find(root(), "LineageOS 24.0"));
    }

    @Test public void changingBrandChangesRegion() throws Exception {
        open();
        a.show(MainActivity.PICK_MODEL);
        settle();
        android.widget.EditText q = field(root());
        q.setText("2312DRA50G");
        settle();
        shot("d-recherche", root());
        android.widget.ListView l = list(root());
        l.performItemClick(l.getChildAt(0), 0, 0);
        settle();
        assertEquals("2312DRA50G", a.model);
        assertEquals("_eea_global", a.region);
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

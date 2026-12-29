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
@Config(sdk = 35, qualifiers = "en-rFR-w400dp-h860dp-xhdpi")
public class ScreensTest {
    MainActivity a;
    String suffix = "";

    @Before public void device() {
        ShadowBuild.setManufacturer("samsung");
        ShadowBuild.setModel("SM-S918B");
        DownloadService.job = null;
        MainActivity.latest.clear();
        org.robolectric.shadows.ShadowStatFs.registerStats(android.os.Environment.getExternalStorageDirectory(), 60_000_000, 21_000_000, 21_000_000);
        // Pas de réseau pendant les tests : la vérification vient d'avoir lieu.
        Updater.checkedAt = System.nanoTime();
        Updater.state = Updater.CURRENT;
        Updater.found = null;
        Updater.error = "";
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

    /** L'appli est entièrement en anglais. */
    static void english(View v) {
        String s = v.getContentDescription() + (v instanceof TextView ? " " + ((TextView) v).getText() + " " + ((TextView) v).getHint() : "");
        assertFalse(s, s.matches("(?is).*([àâçèéêëîïôùûœ«»]|\\b(le|la|les|des|une|pour|ton|est|et|avec|téléchargement)\\b).*"));
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) english(((ViewGroup) v).getChildAt(i));
    }

    void shot(String name, View v) throws Exception {
        settle();
        english(v);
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
        assertNotNull(find(root(), "Detected"));
        settle();
        assertNotNull(find(root(), "Latest ROM: Android 17"));
        shot("1-accueil", root());
        tap(root(), "Find the ROM");
        assertNotNull(find(root(), "also covers France"));
        shot("2-versions", root());
        tap(root(), "View and download");
        View sheet = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        shot("3-detail", sheet);
        assertNotNull(find(sheet, "Free space"));
        // Le téléphone simulé est en données mobiles.
        assertNotNull(find(sheet, "Use mobile data"));
        ShadowDialog.getLatestDialog().dismiss();

        a.official = false;
        a.show(MainActivity.RESULTS);
        settle();
        assertNotNull(find(root(), "LineageOS 24.0"));
        shot("4-alternative", root());
        a.model = "SM-A546B";
        a.show(MainActivity.RESULTS);
        settle();
        assertNotNull(find(root(), "No alternative ROM"));
        a.show(MainActivity.PICK_MODEL);
        shot("5-modeles", root());

        Job j = new Job();
        j.device = "Galaxy S23 Ultra";
        j.model = "SM-S918B";
        j.label = "Android 17 · December 2026";
        j.official = true;
        j.help = "To install it, you need a computer and the Odin software. Installing can erase the phone, so back up your data first.";
        Job.Item i = new Job.Item();
        i.name = "SM-S918B_6_20261207150050_lbl88mnerw_fac.zip";
        i.size = 17_000_000_000L;
        j.items.add(i);
        j.done = 9_700_000_000L;
        j.speed = 31_000_000;
        DownloadService.job = j;
        a.show(MainActivity.JOB);
        shot("6-telechargement", root());
        j.waiting = true;
        shot("j-attente-wifi", root());
        assertNotNull(find(root(), "Waiting for Wi-Fi"));
        tap(root(), "Use mobile data");
        assertTrue(j.anyNetwork);
        j.waiting = false;
        settle();
        assertNull(find(root(), "Use mobile data"));
        j.state = Job.FAILED;
        j.error = "Connection lost. Resume when you're back online.";
        shot("7-interrompu", root());
        j.state = Job.CHECKING;
        shot("8-verification", root());
        j.state = Job.DONE;
        shot("9-pret", root());
        assertNotNull(find(root(), "Odin"));
        a.onBackPressed();
        settle();
        assertNotNull(find(root(), "ROM ready"));
    }

    @Test public void light() throws Exception { walk(); }

    @Test public void dark() throws Exception {
        suffix = "-nuit";
        RuntimeEnvironment.setQualifiers("+night");
        walk();
    }

    @Test @Config(sdk = 26) public void oldAndroid() throws Exception { suffix = "-26"; walk(); }

    void menu() throws Exception {
        open();
        described(root(), "Settings").performClick();
        settle();
        assertNotNull(find(root(), "Up to date"));
        assertNotNull(find(root(), "@for4ng3l69-cell"));
        full("e-parametres", root());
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

    @Test public void settingsLight() throws Exception {
        menu();
        Updater.Update u = new Updater.Update();
        u.version = "1.4";
        Updater.found = u;
        Updater.state = Updater.AVAILABLE;
        shot("f-mise-a-jour", root());
        assertNotNull(find(root(), "Update"));
        Updater.state = Updater.LOADING;
        Updater.percent = 42;
        settle();
        assertNotNull(find(root(), "42%"));
        assertNull(find(root(), "Update"));
        Updater.state = Updater.AVAILABLE;
        a.onBackPressed();
        shot("g-accueil-mise-a-jour", root());
        tap(root(), "Update to 1.4");
        assertEquals(MainActivity.SETTINGS, a.screen);
        tap(root(), "Phone info");
        shot("h-infos", root());
        assertNotNull(find(root(), "SM-S918B"));
        tap(root(), "Copy");
        a.onBackPressed();
        assertEquals(MainActivity.SETTINGS, a.screen);
    }

    @Test public void settingsDark() throws Exception {
        suffix = "-nuit";
        Settings.theme(RuntimeEnvironment.getApplication(), Settings.DARK);
        menu();
        assertEquals("le thème choisi l'emporte sur celui du système", 0xFF0E1312, a.getColor(R.color.bg));
    }

    @Test public void lightThemeWinsOverDarkSystem() throws Exception {
        RuntimeEnvironment.setQualifiers("+night");
        Settings.theme(RuntimeEnvironment.getApplication(), Settings.LIGHT);
        open();
        assertEquals(0xFFF3F6F5, a.getColor(R.color.bg));
    }

    @Test public void manualModeRemembersTheChoice() throws Exception {
        open();
        a.show(MainActivity.SETTINGS);
        tap(root(), "Manual");
        a.onBackPressed();
        settle();
        assertNull("rien n'est cherché sans l'utilisateur", find(root(), "Latest ROM"));
        a.show(MainActivity.PICK_MODEL);
        settle();
        field(root()).setText("SM-A546B");
        settle();
        android.widget.ListView l = list(root());
        l.performItemClick(l.getChildAt(0), 0, 0);
        open();
        assertEquals("SM-A546B", a.model);
        a.show(MainActivity.SETTINGS);
        tap(root(), "Automatic");
        assertEquals("SM-S918B", a.model);
    }

    @Test public void autoModeComesBackToThisPhone() throws Exception {
        android.app.Application c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences("phone", 0).edit().putString("model", "2312DRA50G").putString("region", "_in_global").apply();
        open();
        assertEquals("SM-S918B", a.model);
        assertFalse(a.region.startsWith("_"));
    }

    @Test @Config(sdk = 28) public void libraryListsAndDeletes() throws Exception {
        android.app.Application c = RuntimeEnvironment.getApplication();
        List<File> files = new ArrayList<>();
        for (String[] v : new String[][]{{"Redmi Note 13 Pro 5G", "Android 16 · November 2026", "6009128632"}, {"Galaxy S23 Ultra", "Android 17 · December 2026", "17000000000"}}) {
            Job j = new Job();
            j.device = v[0];
            j.label = v[1];
            j.help = "Help";
            j.state = Job.DONE;
            Job.Item i = new Job.Item();
            File f = File.createTempFile("rom", ".zip");
            files.add(f);
            i.uri = android.net.Uri.fromFile(f).toString();
            i.size = Long.parseLong(v[2]);
            j.items.add(i);
            Library.add(c, j);
            Library.add(c, j);
        }
        open();
        a.show(MainActivity.LIBRARY);
        shot("i-mes-rom", root());
        assertEquals(2, Library.all(c).size());
        assertNotNull(find(root(), "23.0 GB"));
        tap(root(), "Delete");
        ((android.app.AlertDialog) ShadowDialog.getLatestDialog()).getButton(-1).performClick();
        settle();
        assertFalse("le plus récent est supprimé", files.get(1).exists());
        assertNull(find(root(), "Galaxy S23 Ultra"));
        assertTrue(files.get(0).delete());
        assertTrue("un fichier disparu quitte la liste", Library.all(c).isEmpty());
    }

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
        assertTrue(MainActivity.match(p.regions, "algeria", false, false).contains("TMC"));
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
        tap(root(), "Find the ROM");
        assertNotNull(find(root(), "Redmi Note 13 Pro 5G EEA"));
        shot("b-xiaomi-versions", root());
        tap(root(), "View and download");
        View sheet = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertNotNull(find(sheet, "6.0 GB"));
        ShadowDialog.getLatestDialog().dismiss();
        a.region = "_in_global";
        a.show(MainActivity.RESULTS);
        settle();
        assertNotNull(find(root(), "Nothing for region India"));
        shot("c-xiaomi-regions", root());
        tap(root(), "Europe");
        assertNotNull(find(root(), "from the phone"));
    }

    @Test public void pixelPhone() throws Exception {
        ShadowBuild.setManufacturer("Google");
        ShadowBuild.setModel("Pixel 9 Pro XL");
        ShadowBuild.setDevice("komodo");
        open();
        assertNotNull(find(root(), "Pixel 9 Pro XL"));
        assertNull("pas de région pour un Pixel", find(root(), "Region"));
        tap(root(), "Find the ROM");
        assertNotNull(find(root(), "Searching Google"));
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

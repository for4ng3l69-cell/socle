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

/** Réglages, choix du téléphone et marques. */
public class SettingsTest extends Screens {
    void menu() throws Exception {
        open();
        described(root(), "Settings").performClick();
        settle();
        assertNotNull(find(root(), "Up to date"));
        assertNotNull(find(root(), "@for4ng3l69-cell"));
        full("e-parametres", root());
    }

    @Test public void settingsLight() throws Exception {
        menu();
        Updater.Update u = new Updater.Update();
        u.version = "9.4";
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
        tap(root(), "Update to 9.4");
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
        assertTrue(MainActivity.match(p.models, "a54 5g", true, false, m -> Phones.maker(p.brand(m))).contains("SM-A546B"));
        java.util.function.Function<String, List<String>> find = q -> MainActivity.match(p.models, q, true, false, m -> Phones.maker(p.brand(m)));
        assertTrue(find.apply("samsung").size() > 3000);
        assertTrue(find.apply("Samsung S23 ultra").contains("SM-S918B"));
        assertTrue(find.apply("google pixel 9").contains("Pixel 9"));
        assertTrue(p.name(find.apply("xiaomi 14").get(0)).contains("Xiaomi 14"));
        assertTrue(find.apply("xiaomi redmi note 13").contains("2312DRA50G"));
        assertTrue(find.apply("motorola").size() > 50 && find.apply("oneplus").size() > 50);
        assertFalse(find.apply("nothing").contains("SM-S918B"));
        assertEquals("SM-Z999B", MainActivity.match(p.models, "z999b", true, false, m -> Phones.maker(p.brand(m))).get(0));
        assertTrue(MainActivity.match(p.regions, "algeria", false, false, m -> Phones.maker(p.brand(m))).contains("TMC"));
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
        a.kind = MainActivity.ALTERNATIVE;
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
}

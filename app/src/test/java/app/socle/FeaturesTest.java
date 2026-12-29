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

/** File d'attente, programmation, alertes, guides, TWRP, langues. */
public class FeaturesTest extends Screens {
    /** Parcourt les écrans principaux dans l'autre langue. */
    @Test public void french() throws Exception {
        suffix = "-fr";
        android.app.Application c = RuntimeEnvironment.getApplication();
        open();
        a.show(MainActivity.SETTINGS);
        settle();
        tap(root(), "Français");
        open();
        settle();
        assertNotNull(find(root(), "Dernière ROM : Android 17 · décembre 2026"));
        shot("1-accueil", root());
        tap(root(), "Trouver la ROM");
        shot("2-versions", root());
        tap(root(), "Voir et télécharger");
        shot("3-detail", ShadowDialog.getLatestDialog().getWindow().getDecorView());
        assertNotNull(find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "Mo"));
        ShadowDialog.getLatestDialog().dismiss();
        for (int k : new int[]{MainActivity.ALTERNATIVE, MainActivity.RECOVERY}) {
            a.model = "SM-G973F";
            a.kind = k;
            a.show(MainActivity.HOME);
            shot("m-accueil-" + k, root());
            a.show(MainActivity.RESULTS);
            shot("m-resultats-" + k, root());
        }
        for (int s : new int[]{MainActivity.PICK_MODEL, MainActivity.PICK_REGION, MainActivity.LIBRARY, MainActivity.INFO, MainActivity.CHECK}) {
            a.show(s);
            shot("m-ecran-" + s, root());
        }
        a.show(MainActivity.SETTINGS);
        // Le choix de langue garde « English » : on contrôle le reste.
        settle();
        View en = find(root(), "English");
        ((ViewGroup) en.getParent()).removeAllViews();
        full("e-parametres", root());
        for (String b : new String[]{"S", "X", "G", "N", "O", "M"}) for (String g : GUIDES) for (Guide.Step x : Guide.steps(g, b, "", "Volume Down + Power|m", "f.zip")) {
            TextView t = new TextView(c);
            t.setText((x.title + " " + x.text + " " + x.warn).replaceAll("adb sideload|fastboot \\S+ ?\\S+ ?\\S*|Apply from ADB|platform-tools|clean all and lock", ""));
            french(t);
        }
    }

    static final String[] GUIDES = {Guide.ODIN, Guide.MIUI, Guide.MIFLASH, Guide.PIXEL, Guide.NOTHING, Guide.CUSTOM, Guide.GRAPHENE,
            "twrp-o", "twrp-or", "twrp-b", "twrp-f", "twrp-x"};

    @Test public void twrp() throws Exception {
        open();
        a.model = "SM-G973F";
        a.kind = MainActivity.RECOVERY;
        a.show(MainActivity.HOME);
        shot("l-twrp-accueil", root());
        tap(root(), "Find TWRP");
        assertNotNull(find(root(), "TWRP 3.7.0"));
        assertNotNull(find(root(), "made for Android 9"));
        assertNotNull("un .tar pour Odin", find(root(), "File for Odin"));
        assertNull(find(root(), "Image file"));
        shot("l-twrp", root());
        tap(root(), "View and download");
        View sheet = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertNotNull(find(sheet, "48 MB"));
        tap(sheet, "How to install");
        assertEquals(MainActivity.GUIDE, a.screen);
        assertNotNull(find(root(), "advises rooting with Magisk"));
        full("l-twrp-guide", root());
        a.onBackPressed();
        settle();
        assertEquals(MainActivity.RESULTS, a.screen);
        a.model = "SM-S918B";
        a.show(MainActivity.RESULTS);
        settle();
        assertNotNull(find(root(), "No official TWRP"));
    }

    static Job rom(String name) {
        Job j = new Job();
        j.device = name;
        j.model = "SM-S918B";
        j.label = "Android 17";
        Job.Item i = new Job.Item();
        i.name = name + ".zip";
        i.size = 5_000_000_000L;
        j.items.add(i);
        return j;
    }

    @Test public void queueRunsInOrder() throws Exception {
        android.app.Application c = RuntimeEnvironment.getApplication();
        Job one = rom("One"), two = rom("Two"), three = rom("Three");
        assertFalse(DownloadService.submit(c, one));
        assertTrue(DownloadService.submit(c, two));
        assertTrue(DownloadService.submit(c, three));
        assertEquals(one, DownloadService.job);
        open();
        a.show(MainActivity.JOB);
        shot("n-file", root());
        assertNotNull(find(root(), "Up next"));
        a.show(MainActivity.HOME);
        settle();
        assertNotNull(find(root(), "2 more after it"));
        a.show(MainActivity.JOB);
        settle();
        DownloadService.cancel(c);
        assertEquals("Two", DownloadService.job.device);
        settle();
        assertEquals("l'écran suit le téléchargement suivant", MainActivity.JOB, a.screen);
        assertNotNull(find(root(), "Three"));
        tap(root(), "Start now");
        assertEquals("Three", DownloadService.job.device);
        assertEquals(1, Queue.all(c).size());
        assertEquals(Job.PAUSED, Queue.all(c).get(0).state);
        tap(root(), "Remove");
        assertTrue(Queue.all(c).isEmpty());
        assertNull(find(root(), "Up next"));
    }

    @Test public void downloadLater() throws Exception {
        android.app.Application c = RuntimeEnvironment.getApplication();
        org.robolectric.shadows.ShadowAlarmManager alarms = Shadows.shadowOf(c.getSystemService(android.app.AlarmManager.class));
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true);
        Job j = rom("Night");
        j.at = Night.next(1, 0);
        j.night = true;
        assertTrue(j.at > System.currentTimeMillis() && j.at <= System.currentTimeMillis() + 25 * 3600_000L);
        DownloadService.submit(c, j);
        assertEquals(Job.SCHEDULED, j.state);
        assertEquals(1, alarms.getScheduledAlarms().size());
        assertNull("rien ne démarre avant l'heure", Shadows.shadowOf(c).getNextStartedService());
        open();
        a.show(MainActivity.JOB);
        shot("o-programme", root());
        assertNotNull(find(root(), "01:00"));
        // Un autre téléchargement passe devant, celui de la nuit attend dans la file.
        Job now = rom("Now");
        assertFalse(DownloadService.submit(c, now));
        assertEquals(now, DownloadService.job);
        assertEquals(1, Queue.all(c).size());
        DownloadService.cancel(c);
        assertEquals("Night", DownloadService.job.device);
        assertEquals(Job.SCHEDULED, DownloadService.job.state);
        // Redémarrage du téléphone : le réveil est reposé.
        DownloadService.job = null;
        while (alarms.getNextScheduledAlarm() != null) { }
        new Night().onReceive(c, new android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED));
        assertEquals(1, alarms.getScheduledAlarms().size());
        while (Shadows.shadowOf(c).getNextStartedService() != null) { }
        new Night().onReceive(c, new android.content.Intent(Night.GO));
        assertEquals(Job.RUNNING, DownloadService.job.state);
        assertNotNull(Shadows.shadowOf(c).getNextStartedService());
    }

    @Test public void alertsOnlyForSomethingNew() throws Exception {
        android.app.Application c = RuntimeEnvironment.getApplication();
        org.robolectric.shadows.ShadowNotificationManager notes = Shadows.shadowOf(c.getSystemService(android.app.NotificationManager.class));
        open();
        settle();
        tap(root(), "Find the ROM");
        assertFalse(Settings.alerts(c));
        tap(root(), "Alert me when");
        assertTrue(Settings.alerts(c));
        android.app.job.JobScheduler jobs = c.getSystemService(android.app.job.JobScheduler.class);
        assertEquals(1, jobs.getAllPendingJobs().size());
        assertTrue(Alerts.check(c, () -> false));
        assertEquals("première fois : rien à annoncer", 0, notes.size());
        android.content.SharedPreferences seen = c.getSharedPreferences("alerts", 0);
        String key = "seen SM-S918B|" + a.region;
        assertTrue(seen.getString(key, "").startsWith("S918BXXSAGZL3"));
        seen.edit().putString(key, "S918BXXSAGZK1/x").apply();
        assertTrue(Alerts.check(c, () -> false));
        assertEquals(1, notes.size());
        android.app.Notification n = notes.getAllNotifications().get(0);
        assertEquals("New ROM for Galaxy S23 Ultra", n.extras.getString("android.title"));
        assertEquals("Android 17 · December 2026", n.extras.getString("android.text"));
        assertTrue(Alerts.check(c, () -> false));
        assertEquals("une seule annonce par version", 1, notes.size());
        android.content.Intent i = Shadows.shadowOf(n.contentIntent).getSavedIntent();
        a = Robolectric.buildActivity(MainActivity.class, i).setup().get();
        settle();
        assertEquals(MainActivity.RESULTS, a.screen);
        a.show(MainActivity.SETTINGS);
        Alerts.set(c, false);
        assertEquals(0, jobs.getAllPendingJobs().size());
    }

    @Test public void savedPhones() throws Exception {
        android.app.Application c = RuntimeEnvironment.getApplication();
        open();
        a.model = "2312DRA50G";
        a.region = "_in_global";
        a.show(MainActivity.HOME);
        settle();
        tap(root(), "Save this phone");
        assertNotNull(find(root(), "Saved phone"));
        a.show(MainActivity.PICK_MODEL);
        shot("p-telephones", root());
        android.widget.ListView l = list(root());
        assertEquals("2312DRA50G", l.getAdapter().getItem(0));
        a.region = "XEF";
        a.model = "SM-S918B";
        a.show(MainActivity.PICK_MODEL);
        settle();
        l = list(root());
        l.performItemClick(l.getChildAt(0), 0, 0);
        settle();
        assertEquals("la région revient avec le téléphone", "_in_global", a.region);
        tap(root(), "Saved phone");
        assertTrue(Saved.all(c).isEmpty());
    }

    @Test public void colors() throws Exception {
        android.app.Application c = RuntimeEnvironment.getApplication();
        for (int k = 0; k < 4; k++) {
            Settings.color(c, k);
            open();
            suffix = "-" + k;
            shot("q-couleur", root());
            a.show(MainActivity.SETTINGS);
            settle();
            assertNotNull(find(root(), "Violet"));
        }
        Settings.color(c, 0);
        a.show(MainActivity.SETTINGS);
        settle();
        tap(root(), "Blue");
        assertEquals(Settings.BLUE, Settings.color(c));
    }

    @Test public void widget() throws Exception {
        android.app.Application c = RuntimeEnvironment.getApplication();
        android.widget.FrameLayout f = new android.widget.FrameLayout(c);
        View v = Widget.view(c).apply(c, f);
        assertNotNull(find(v, "No download in progress"));
        Job j = rom("Galaxy S23 Ultra");
        j.done = 2_850_000_000L;
        j.speed = 30_000_000;
        DownloadService.job = j;
        v = Widget.view(c).apply(c, f);
        assertNotNull(find(v, "57%"));
        assertNotNull(find(v, "1 min left"));
        v.measure(View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(170, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, 640, 170);
        shot("r-widget", v);
    }

    @Test @Config(sdk = 28) public void checksAFile() throws Exception {
        File f = File.createTempFile("rom", ".zip");
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(new FileOutputStream(f))) {
            z.putNextEntry(new java.util.zip.ZipEntry("a"));
            z.write(new byte[100_000]);
        }
        open();
        a.show(MainActivity.CHECK);
        settle();
        tap(root(), "File");
        a.onActivityResult(4, android.app.Activity.RESULT_OK, new android.content.Intent().setData(android.net.Uri.fromFile(f)));
        settle();
        TextView check = null;
        ViewGroup body = (ViewGroup) find(root(), "See whether").getParent();
        for (int i = 0; i < body.getChildCount(); i++) if (body.getChildAt(i) instanceof TextView && ((TextView) body.getChildAt(i)).getText().toString().equals("Check")) check = (TextView) body.getChildAt(i);
        check.performClick();
        settle();
        shot("s-controle", root());
        assertNotNull(find(root(), "File intact"));
        field(root()).setText("deadbeef");
        check.performClick();
        settle();
        assertNotNull(find(root(), "Damaged file"));
        assertTrue(f.delete());
    }

    @Test public void otherBrands() throws Exception {
        ShadowBuild.setManufacturer("Nothing");
        ShadowBuild.setModel("A063");
        ShadowBuild.setDevice("Spacewar");
        open();
        settle();
        assertNotNull(find(root(), "Nothing Phone (1)"));
        assertNotNull(find(root(), "Latest ROM: Nothing OS 2.6 · October 2024"));
        assertNull(find(root(), "Region"));
        tap(root(), "Find the ROM");
        shot("t-nothing", root());
        a.model = "A142";
        a.show(MainActivity.RESULTS);
        settle();
        assertNotNull(find(root(), "No full ROM yet"));
        ShadowBuild.setManufacturer("OnePlus");
        ShadowBuild.setModel("GM1910");
        open();
        settle();
        assertNotNull(find(root(), "OnePlus 7 Pro"));
        a.kind = MainActivity.OFFICIAL;
        a.show(MainActivity.RESULTS);
        settle();
        assertNotNull(find(root(), "No official source"));
        tap(root(), "See alternative ROMs");
        assertNotNull(find(root(), "crDroid"));
        ShadowBuild.setManufacturer("motorola");
        ShadowBuild.setModel("moto g(7)");
        ShadowBuild.setDevice("river");
        open();
        settle();
        assertNotNull(find(root(), "Motorola Moto g7"));
    }

    @Test public void everyPhoneHasACompleteGuide() {
        Phones p = new Phones(RuntimeEnvironment.getApplication());
        for (String m : p.models.keySet()) {
            for (String k : new String[]{p.bootKeys(m), p.recoveryKeys(m)}) {
                if (!k.isEmpty()) assertTrue(m + " " + k, Guide.press(k).matches(".*(Volume|Home|Power).*"));
            }
            if (!p.twrp(m).isEmpty()) {
                assertTrue(m, p.twrpHow(m).matches("[obfx]r?"));
                assertTrue(m, p.twrpPage(m).startsWith("https://twrp.me/"));
                assertTrue(m, Guide.steps("twrp-" + p.twrpHow(m), p.brand(m), p.bootKeys(m), p.recoveryKeys(m), "f").size() >= 3);
            }
        }
        for (String b : new String[]{"S", "X", "G", "N", "O", "M"}) for (String g : GUIDES) assertTrue(Guide.steps(g, b, "", "", "f").size() <= 30);
    }
}

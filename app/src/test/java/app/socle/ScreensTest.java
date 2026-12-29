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

/** Parcourt tous les écrans, en clair, en sombre et sur un vieil Android. */
public class ScreensTest extends Screens {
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

        a.kind = MainActivity.ALTERNATIVE;
        a.show(MainActivity.RESULTS);
        settle();
        assertNotNull(find(root(), "LineageOS 24.0"));
        assertNotNull(find(root(), "crDroid 12.12 · Android 16"));
        assertNotNull("un projet en panne n'empêche pas de voir les autres", find(root(), "Couldn't reach /e/OS"));
        shot("4-alternative", root());
        a.model = "SM-Z999B";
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
        j.guide = Guide.ODIN;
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
        tap(root(), "How to install");
        assertNotNull(find(root(), "0 of 6 steps done"));
        assertNotNull("touches de ce modèle", find(root(), "hold Volume Up + Volume Down and plug"));
        tap(root(), "Mark as done");
        assertNotNull(find(root(), "1 of 6 steps done"));
        shot("k-guide", root());
        a.onBackPressed();
        settle();
        assertEquals(MainActivity.JOB, a.screen);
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
}

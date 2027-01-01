package app.multiboot;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowPackageManager;

/** Le bouton qui lance la vraie distribution dans Termux. */
public class LinuxTest extends Screens {
    final Application app = RuntimeEnvironment.getApplication();

    void termux() {
        PackageInfo p = new PackageInfo();
        p.packageName = Linux.TERMUX;
        p.applicationInfo = new ApplicationInfo();
        p.applicationInfo.packageName = Linux.TERMUX;
        p.applicationInfo.enabled = true;
        ShadowPackageManager m = Shadows.shadowOf(app.getPackageManager());
        m.installPackage(p);
        ComponentName c = new ComponentName(Linux.TERMUX, "com.termux.app.TermuxActivity");
        m.addActivityIfNotPresent(c);
        IntentFilter f = new IntentFilter(Intent.ACTION_MAIN);
        f.addCategory(Intent.CATEGORY_LAUNCHER);
        try { m.addIntentFilterForActivity(c, f); } catch (Exception e) { throw new AssertionError(e); }
    }

    void grant() { Shadows.shadowOf(app).grantPermissions(Linux.PERMISSION); }

    void answer(int err, String message) {
        Bundle b = new Bundle();
        b.putInt("err", err);
        b.putString("errmsg", message);
        app.sendBroadcast(new Intent(Linux.DONE).setPackage(app.getPackageName()).putExtra("result", b), app.getPackageName() + ".PRIVATE");
        idle();
    }

    @Test public void stepByStep() throws Exception {
        ShadowBuild.setSupportedAbis(new String[]{"arm64-v8a"});
        open("kali");
        tap("Real Kali Linux (Termux)");
        shot("linux-1");
        tap("Open F-Droid");
        assertEquals("https://f-droid.org/packages/com.termux/", Shadows.shadowOf(a).getNextStartedActivity().getDataString());
        assertNull(find(root(), "Start Kali Linux"));
        termux();
        c.pause().resume();
        idle();
        // Termux du Play Store : pas de permission à demander, une commande à coller
        assertNotNull(find(root(), "This Termux doesn't offer"));
        assertNull(find(root(), "Allow"));
        shot("linux-play");
        tap("Copy and open Termux");
        assertEquals(Linux.manual(Distro.KALI, true), app.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText().toString());
        Shadows.shadowOf(a).getNextStartedActivity();
        // Celui de F-Droid la déclare
        android.content.pm.PermissionInfo q = new android.content.pm.PermissionInfo();
        q.name = Linux.PERMISSION;
        q.packageName = Linux.TERMUX;
        Shadows.shadowOf(app.getPackageManager()).addPermissionInfo(q);
        c.pause().resume();
        idle();
        assertNotNull("l'étape suivante apparaît au retour", find(root(), "Allow"));
        find(root(), "Allow").performClick();
        a.onRequestPermissionsResult(Linux.REQUEST, new String[]{Linux.PERMISSION}, new int[]{-1});
        idle();
        assertNotNull(find(root(), "Android didn't show the question"));
        shot("linux-silence");
        assertNull(find(root(), "Open F-Droid"));
        grant();
        c.pause().resume();
        idle();
        shot("linux-3");
        tap("Copy and open Termux");
        assertEquals(Linux.ALLOW, app.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText().toString());
        assertEquals(Linux.TERMUX, Shadows.shadowOf(a).getNextStartedActivity().getComponent().getPackageName());

        tap("Start Kali Linux");
        Intent i = Shadows.shadowOf(app).getNextStartedService();
        assertEquals("com.termux.app.RunCommandService", i.getComponent().getClassName());
        String[] args = i.getStringArrayExtra("com.termux.RUN_COMMAND_ARGUMENTS");
        assertEquals("-c", args[0]);
        assertTrue(args[1].contains("proot-distro install"));
        assertEquals("kali", args[3]);
        assertEquals("kalilinux/kali-rolling:latest", args[4]);
        assertEquals(12, args.length);
        assertEquals("kali-linux-headless", args[9]);
        assertTrue(args[10].contains("{free}"));
        assertNotNull(i.getParcelableExtra("com.termux.RUN_COMMAND_PENDING_INTENT"));
        assertEquals("Termux passe devant", Linux.TERMUX, Shadows.shadowOf(a).getNextStartedActivity().getComponent().getPackageName());

        // Ensuite, un seul toucher suffit
        tap("Real Kali Linux (Termux)");
        assertNotNull(Shadows.shadowOf(app).getNextStartedService());
        answer(-1, null);
        assertNull("une fin normale ne dit rien", find(root(), "Termux refused"));
        answer(2, "RUN_COMMAND requires `allow-external-apps` property to be set to `true`");
        assertNotNull(find(root(), "Termux refused the command"));
        a.onBackPressed();
        assertNull(find(root(), "Termux refused"));
    }

    @Test public void everySystem() throws Exception {
        assertEquals("menci/archlinuxarm:latest", Linux.image(Distro.ARCH, true));
        assertEquals("archlinux:latest", Linux.image(Distro.ARCH, false));
        assertEquals("archlinux", Linux.container(Distro.ARCH));
        assertEquals("ubuntu:latest", Linux.image(Distro.MINT, true));
        termux();
        grant();
        for (Distro d : Distro.values()) {
            open(d.id);
            android.view.View b = find(root(), "Real " + Linux.real(d).label + " (Termux)");
            android.graphics.Rect seen = new android.graphics.Rect();
            assertTrue(d.id + " : bouton hors de l'écran", b.getGlobalVisibleRect(seen) && seen.width() == b.getWidth());
            shot("bouton-" + d.id);
            c.pause().stop().destroy();
        }
        c = null;
        open("arch");
        run("linux");
        idle();
        assertNotNull(find(root(), "Start Arch Linux"));
    }
}

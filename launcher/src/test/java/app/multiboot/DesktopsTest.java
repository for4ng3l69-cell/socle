package app.multiboot;

import static org.junit.Assert.*;

import android.content.Intent;
import org.junit.Test;
import org.robolectric.annotation.Config;

/** Chaque bureau : favoris, liste des applis, recherche, terminal, Retour et Accueil. */
public class DesktopsTest extends Screens {
    void sameOnEveryDesktop(String only) throws Exception {
        open(only);
        shot(only + "-1-bureau");
        assertNotNull(find(root(), "Phone"));
        tap(only.equals("arch") ? "Workspace 2" : only.equals("ubuntu") || only.equals("fedora") ? "Activities" : "Menu");
        shot(only + "-2-applis");
        assertNotNull(find(root(), "Calendar"));
        input().setText("meteo");
        idle();
        assertNotNull("recherche sans accent", find(root(), "Météo France"));
        assertNull(find(root(), "Calendar"));
        a.onBackPressed();
        idle();
        assertFalse(a.isFinishing());
        assertNull("Retour ferme la liste", find(root(), "Météo France"));
        if (!only.equals("arch")) tap("Terminal");
        assertNotNull(find(root(), "Android 15"));
        run("open");
        shot(only + "-3-terminal");
        c.newIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
        idle();
        if (!only.equals("arch")) assertNull("Accueil ferme le terminal", find(root(), "Android 15"));
    }

    @Test public void ubuntu() throws Exception { sameOnEveryDesktop("ubuntu"); }
    @Test public void arch() throws Exception { sameOnEveryDesktop("arch"); }
    @Test public void kali() throws Exception { sameOnEveryDesktop("kali"); }
    @Test public void debian() throws Exception { sameOnEveryDesktop("debian"); }
    @Test public void fedora() throws Exception { sameOnEveryDesktop("fedora"); }
    @Test public void mint() throws Exception { sameOnEveryDesktop("mint"); }
    @Test @Config(sdk = 26) public void oldAndroid() {
        open("kali");
        tap("Menu");
        assertNotNull(find(root(), "Calendar"));
        tap("Terminal");
        assertNotNull(find(root(), "Type help"));
    }
    @Test @Config(qualifiers = "fr-rFR-w860dp-h400dp-land-xhdpi") public void landscape() throws Exception {
        open("mint");
        tap("Menu");
        shot("paysage-mint");
        assertNotNull(find(root(), "Réglages Android"));
        a.boot(Distro.UBUNTU);
        idle();
        shot("paysage-ubuntu");
    }
}

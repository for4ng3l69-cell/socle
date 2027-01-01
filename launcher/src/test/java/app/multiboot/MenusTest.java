package app.multiboot;

import static org.junit.Assert.*;

import org.junit.Test;

/** Le menu de démarrage, les favoris et les catégories. */
public class MenusTest extends Screens {
    @Test public void firstStartThenSwitch() throws Exception {
        // Un autre écran d'accueil est en place
        android.content.pm.ResolveInfo other = new android.content.pm.ResolveInfo();
        other.activityInfo = new android.content.pm.ActivityInfo();
        other.activityInfo.packageName = "autre.accueil";
        other.activityInfo.name = "Main";
        org.robolectric.Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication().getPackageManager()).setResolveInfosForIntent(
                new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME), java.util.Collections.singletonList(other));
        open(null);
        shot("grub");
        assertNotNull(find(root(), "Set as home screen"));
        tap("Kali Linux");
        assertEquals(Distro.KALI, a.distro);
        assertEquals("kali", prefs().getString("distro", null));
        assertNull("l'écran de démarrage s'efface", find(root(), "[  OK  ]"));
        tap("Menu");
        tap("Change system");
        tap("Arch Linux");
        assertNotNull(find(root(), "[user@arch ~]"));
        a.grub();
        a.onBackPressed();
        assertNull(find(root(), "Tap a system"));
    }

    @Test public void favorites() throws Exception {
        open("kali");
        Apps.App vlc = Apps.search(Apps.all, "vlc").get(0);
        assertFalse(Apps.pinned(vlc));
        tap("Menu");
        a.appMenu(vlc, find(root(), "Calendar"));
        idle();
        shot("menu-appli");
        tap("Pin to favorites");
        assertTrue(Apps.pinned(vlc));
        assertEquals("les favoris d'origine restent", 5, Apps.favorites().size());
        for (Apps.App x : Apps.favorites()) Apps.pin(x, false);
        assertTrue("on peut tout retirer", Apps.favorites().isEmpty());
        a.desktopMenu(root());
        idle();
        shot("menu-bureau");
        assertNotNull(find(root(), "Change system"));
    }

    @Test public void categories() {
        open("mint");
        tap("Menu");
        tap("Games");
        assertNotNull(find(root(), "SuperTuxKart"));
        assertNull(find(root(), "Calendar"));
    }
}

package app.multiboot;

import static org.junit.Assert.*;

import android.content.Intent;
import android.os.Looper;
import java.util.List;
import org.junit.Test;
import org.robolectric.Shadows;

/** Le terminal, avec un vrai shell. */
public class TerminalTest extends Screens {
    @Test public void terminalShell() throws Exception {
        open("arch");
        assertTrue(run("echo bonjour && echo 2").contains("bonjour\n2"));
        assertTrue(run("introuvable-xyz").contains("introuvable-xyz: command not found"));
        run("mkdir -p dossier/fils");
        run("cd dossier");
        assertEquals("~/dossier", a.term().path());
        assertEquals("[user@arch dossier]$ ", a.term().prompt().toString());
        assertTrue(run("pwd").contains("/dossier"));
        assertEquals("ls fils/", a.term().complete("ls f"));
        assertTrue(run("cd /nulle/part").contains("no such directory"));
        assertTrue(run("sudo echo oui").contains("oui"));
        assertTrue(run("apps met").contains("Météo France"));
        assertTrue(run("help").contains("pacman -S APP"));
        assertEquals("open Firefox", a.term().complete("open fir"));
        Term t = a.term();
        t.run("yes");
        // idle() ne rendrait jamais la main : yes écrit sans fin
        for (int i = 0; i < 300; i++) { Thread.sleep(1); Shadows.shadowOf(Looper.getMainLooper()).runOneTask(); }
        assertNotNull(t.running);
        assertTrue("la sortie est plafonnée", t.out.length() <= Term.LIMIT + 5000);
        Thread reader = t.reader;
        t.stop();
        for (int i = 0; i < 200 && reader.isAlive(); i++) { Thread.sleep(5); Shadows.shadowOf(Looper.getMainLooper()).idle(); }
        assertFalse("^C arrête aussi la lecture", reader.isAlive());
        assertTrue(run("echo encore").contains("encore"));
        run("clear");
        assertEquals(0, t.out.length());
        c.recreate();
        a = c.get();
        assertSame("le terminal survit à une rotation", t, a.term());
    }

    @Test public void terminalPackages() throws Exception {
        open("arch");
        run("sudo pacman -S VLC media");
        Intent i = Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals("market://search?q=VLC%20media&c=apps", i.getDataString());
        run("pacman -R termux");
        i = Shadows.shadowOf(a).getNextStartedActivity();
        assertEquals(Intent.ACTION_DELETE, i.getAction());
        assertEquals("package:test.termux", i.getDataString());
        assertTrue(run("pacman -R rien-du-tout").contains("no app with that name"));
        run("reboot");
        assertNotNull(find(root(), "Tap a system"));
    }

    @Test public void searchOrder() {
        List<Apps.App> l = Apps.search(Apps.all, "ma");
        assertEquals("Maps", l.get(0).label);
        assertEquals("5m", Term.uptime(300_000));
        assertEquals("1d 1h 1m", Term.uptime(90_060_000));
    }
}

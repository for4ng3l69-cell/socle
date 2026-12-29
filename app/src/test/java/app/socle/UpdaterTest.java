package app.socle;

import static org.junit.Assert.*;

import android.content.pm.PackageInstaller;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.security.MessageDigest;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class UpdaterTest {
    static String release(String tag, String name, String url) {
        return "{\"tag_name\":\"" + tag + "\",\"assets\":[{\"name\":\"code.zip\",\"size\":1,\"browser_download_url\":\"" + Updater.REPO
                + "/releases/download/x/code.zip\"},{\"name\":\"" + name + "\",\"size\":5,\"digest\":\"sha256:ab\",\"browser_download_url\":\"" + url + "\"}]}";
    }

    static final String GOOD = Updater.REPO + "/releases/download/v1.3/Socle-1.3.apk";

    @Before public void reset() {
        Updater.state = Updater.IDLE;
        Updater.found = null;
        Updater.error = "";
        Engine.retryDelay = 5;
    }

    @Test public void comparesVersions() {
        assertTrue(Updater.newer("1.10", "1.9"));
        assertTrue(Updater.newer("2", "1.9.9"));
        assertTrue(Updater.newer("1.2.1", "1.2"));
        assertFalse(Updater.newer("1.2", "1.2.0"));
        assertFalse(Updater.newer("1.1", "1.2"));
    }

    @Test public void readsRelease() throws Exception {
        Updater.Update u = Updater.parse(release("v1.3", "Socle-1.3.apk", GOOD), "1.2");
        assertEquals("1.3", u.version);
        assertEquals(GOOD, u.url);
        assertEquals("sha256:ab", u.sum);
        assertNull(Updater.parse(release("v1.2", "Socle-1.2.apk", GOOD), "1.2"));
        assertNull("sans APK, rien à installer", Updater.parse(release("v1.3", "autre.txt", GOOD), "1.2"));
        assertNull("un lien hors du dépôt est ignoré", Updater.parse(release("v1.3", "Socle.apk", "https://exemple.org/Socle.apk"), "1.2"));
        try {
            Updater.parse("<html>", "1.2");
            fail();
        } catch (IOException expected) { }
    }

    static String serve(byte[] body) throws Exception {
        ServerSocket s = new ServerSocket(0);
        Thread t = new Thread(() -> { while (true) try (Socket c = s.accept()) {
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()));
            for (String l; (l = r.readLine()) != null && !l.isEmpty(); ) { }
            c.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n").getBytes());
            c.getOutputStream().write(body);
        } catch (Exception ignored) { } });
        t.setDaemon(true);
        t.start();
        return "http://127.0.0.1:" + s.getLocalPort() + "/x";
    }

    static void finish(int busy) throws Exception {
        for (int i = 0; i < 1000 && Updater.state == busy; i++) Thread.sleep(10);
        assertNotEquals(busy, Updater.state);
    }

    @Test public void findsUpdateOnline() throws Exception {
        String real = Updater.api;
        try {
            Updater.api = serve(release("v9.0", "Socle-9.0.apk", GOOD).getBytes());
            Updater.refresh(RuntimeEnvironment.getApplication(), true);
            finish(Updater.CHECKING);
            assertEquals(Updater.AVAILABLE, Updater.state);
            assertEquals("9.0", Updater.found.version);
            Updater.api = "http://127.0.0.1:1/";
            Updater.refresh(RuntimeEnvironment.getApplication(), true);
            finish(Updater.CHECKING);
            assertEquals(Updater.FAILED, Updater.state);
        } finally {
            Updater.api = real;
        }
    }

    void install(byte[] b, String sum) throws Exception {
        Updater.Update u = new Updater.Update();
        u.version = "9.0";
        u.url = serve(b);
        u.size = b.length;
        u.sum = "sha256:" + sum;
        Updater.found = u;
        Updater.begin(RuntimeEnvironment.getApplication());
        finish(Updater.LOADING);
    }

    @Test public void refusesDamagedFile() throws Exception {
        install(new byte[5000], "00");
        assertTrue(Updater.error, Updater.error.contains("abîmé"));
    }

    @Test public void refusesAnotherFile() throws Exception {
        byte[] b = new byte[5000];
        install(b, Fus.hex(MessageDigest.getInstance("SHA-256").digest(b)));
        assertTrue(Updater.error, Updater.error.contains("n'est pas une mise à jour"));
    }

    /** Avec un vrai APK de Socle : -Dapk=chemin. */
    @Test public void handsRealApkToAndroid() throws Exception {
        String path = System.getProperty("apk", "");
        Assume.assumeFalse(path.isEmpty());
        byte[] b = Files.readAllBytes(new File(path).toPath());
        install(b, Fus.hex(MessageDigest.getInstance("SHA-256").digest(b)));
        assertEquals("", Updater.error);
        PackageInstaller pi = RuntimeEnvironment.getApplication().getPackageManager().getPackageInstaller();
        assertEquals(1, pi.getMySessions().size());
    }
}

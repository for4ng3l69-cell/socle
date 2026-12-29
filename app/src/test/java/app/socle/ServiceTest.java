package app.socle;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Random;

/** Le service entier : transfert, coupures, pause, reprise, contrôle, abandon. */
@RunWith(RobolectricTestRunner.class)
public class ServiceTest {
    /** Imite le stockage partagé d'Android 10 et plus. */
    public static class Media extends ContentProvider {
        static File file;
        static ContentValues row;
        @Override public boolean onCreate() { return true; }
        @Override public Uri insert(Uri u, ContentValues v) {
            try { file = File.createTempFile("media", ".bin"); } catch (Exception e) { throw new RuntimeException(e); }
            row = new ContentValues(v);
            return ContentUris.withAppendedId(u, 7);
        }
        @Override public int update(Uri u, ContentValues v, String s, String[] a) { row.putAll(v); return 1; }
        @Override public int delete(Uri u, String s, String[] a) { return file.delete() ? 1 : 0; }
        @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
            if (!file.exists()) throw new FileNotFoundException();
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode));
        }
        @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
        @Override public String getType(Uri u) { return null; }
    }

    final byte[] data = new byte[3_000_000];
    int port;
    Application app;

    @Before public void up() throws Exception {
        new Random(3).nextBytes(data);
        Engine.retryDelay = 5;
        app = RuntimeEnvironment.getApplication();
        DownloadService.job = null;
        final ServerSocket s = new ServerSocket(0);
        port = s.getLocalPort();
        Thread t = new Thread(() -> { while (true) try { serve(s.accept()); } catch (Exception ignored) { } });
        t.setDaemon(true);
        t.start();
    }

    /** Coupe la connexion tous les 500 Ko, en débit limité. */
    void serve(Socket k) throws Exception {
        try (Socket c = k) {
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()));
            int from = 0;
            for (String l; (l = r.readLine()) != null && !l.isEmpty(); ) {
                if (l.toLowerCase().startsWith("range:")) from = Integer.parseInt(l.replaceAll("\\D", ""));
            }
            OutputStream o = c.getOutputStream();
            o.write(("HTTP/1.1 " + (from > 0 ? "206 Partial" : "200 OK") + "\r\nContent-Length: " + (data.length - from)
                    + "\r\nConnection: close\r\n\r\n").getBytes());
            for (int at = from; at < Math.min(data.length, from + 500_000); at += 50_000) {
                o.write(data, at, Math.min(50_000, data.length - at));
                o.flush();
                Thread.sleep(8);
            }
        }
    }

    Job job(String sha) throws Exception {
        Job j = new Job();
        j.device = "Galaxy Test";
        Job.Item i = new Job.Item();
        i.name = "lineage-test.zip";
        i.url = "http://127.0.0.1:" + port + "/x";
        i.size = data.length;
        i.sum = "sha256:" + (sha == null ? Fus.hex(MessageDigest.getInstance("SHA-256").digest(data)) : sha);
        j.items.add(i);
        return j;
    }

    DownloadService begin(Job j) {
        DownloadService.start(app, j);
        Intent in = Shadows.shadowOf(app).getNextStartedService();
        org.robolectric.android.controller.ServiceController<DownloadService> c = Robolectric.buildService(DownloadService.class, in).create();
        // Le téléphone simulé est en données mobiles ; ces essais se font en Wi-Fi.
        DownloadService.metered = false;
        return c.startCommand(0, 1).get();
    }

    interface Check { boolean ok(); }

    void until(Check c) throws Exception {
        for (int i = 0; i < 1000 && !c.ok(); i++) {
            Thread.sleep(10);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
        assertTrue("délai dépassé", c.ok());
    }

    void lifecycle() throws Exception {
        Job j = job(null);
        begin(j);
        until(() -> j.done > 700_000);
        DownloadService.pause(app);
        assertEquals(Job.PAUSED, j.state);
        Thread.sleep(150);
        long at = j.done;
        assertTrue(at < data.length);
        Thread.sleep(100);
        assertEquals("la pause doit tout arrêter", at, j.done);
        // Comme après la fermeture de l'appli : on repart de ce qui est enregistré.
        DownloadService.job = null;
        Job k = DownloadService.current(app);
        assertEquals(Job.PAUSED, k.state);
        assertTrue(k.done > 0);
        begin(k);
        until(() -> k.state == Job.DONE || k.state == Job.FAILED);
        assertEquals(k.error, Job.DONE, k.state);
        assertTrue(k.items.get(0).verified);
    }

    @Test @Config(sdk = 35) public void modernAndroid() throws Exception {
        Robolectric.setupContentProvider(Media.class, MediaStore.AUTHORITY);
        lifecycle();
        assertArrayEquals(data, Files.readAllBytes(Media.file.toPath()));
        assertEquals(0, (int) Media.row.getAsInteger("is_pending"));
        assertEquals("Download/Socle", Media.row.getAsString("relative_path"));
    }

    @Test @Config(sdk = 28) public void olderAndroid() throws Exception {
        lifecycle();
        File f = new File(Uri.parse(DownloadService.job.items.get(0).uri).getPath());
        assertArrayEquals(data, Files.readAllBytes(f.toPath()));
        DownloadService.cancel(app);
        assertTrue("un fichier terminé reste sur le téléphone", f.exists());
        assertTrue(f.delete());
    }

    @Test @Config(sdk = 28) public void waitsForWifi() throws Exception {
        Job j = job(null);
        begin(j);
        DownloadService.metered = true;
        until(() -> j.waiting);
        long at = j.done;
        Thread.sleep(150);
        assertEquals("rien ne doit passer par le forfait", at, j.done);
        assertEquals(Job.RUNNING, j.state);
        j.anyNetwork = true;
        until(() -> j.state == Job.DONE || j.state == Job.FAILED);
        assertEquals(j.error, Job.DONE, j.state);
        assertEquals(1, Library.all(app).size());
        Library.delete(app, j);
        DownloadService.metered = false;
    }

    @Test @Config(sdk = 28) public void pauseWhileWaitingForWifi() throws Exception {
        Job j = job(null);
        begin(j);
        DownloadService.metered = true;
        until(() -> j.waiting);
        DownloadService.pause(app);
        until(() -> !j.waiting);
        assertEquals(Job.PAUSED, j.state);
        DownloadService.metered = false;
    }

    @Test @Config(sdk = 28) public void corruptedFileIsRemoved() throws Exception {
        Job j = job("00");
        begin(j);
        until(() -> j.state == Job.FAILED);
        assertTrue(j.error, j.error.contains("damaged"));
        assertEquals("", j.items.get(0).uri);
        assertEquals(0, j.done);
    }

    @Test @Config(sdk = 28) public void cancelDeletesPartialFile() throws Exception {
        Job j = job(null);
        begin(j);
        until(() -> j.done > 300_000);
        File f = new File(Uri.parse(j.items.get(0).uri).getPath());
        assertTrue(f.exists());
        DownloadService.cancel(app);
        assertFalse(f.exists());
        assertNull(DownloadService.current(app));
    }

    @Test @Config(sdk = 28) public void queueContinuesByItself() throws Exception {
        Job one = job(null), two = job(null), three = job("00");
        two.device = "Second";
        Queue.add(app, two, false);
        Queue.add(app, three, false);
        begin(one);
        until(() -> one.state == Job.DONE);
        until(() -> DownloadService.job != one && "Second".equals(DownloadService.job.device));
        Job second = DownloadService.job;
        until(() -> second.state == Job.DONE || second.state == Job.FAILED);
        assertEquals(second.error, Job.DONE, second.state);
        until(() -> DownloadService.job != second && DownloadService.job.state == Job.FAILED);
        assertTrue(Queue.all(app).isEmpty());
        assertEquals(2, Library.all(app).size());
        for (Job j : Library.all(app)) Library.delete(app, j);
    }

    @Test @Config(sdk = 28) public void nightDownloadWaitsForTheCharger() throws Exception {
        Job j = job(null);
        j.night = true;
        begin(j);
        DownloadService.plugged = false;
        until(() -> j.waiting);
        long at = j.done;
        Thread.sleep(150);
        assertEquals(at, j.done);
        assertEquals("Waiting for the charger", DownloadService.status(j));
        app.sendBroadcast(new Intent(Intent.ACTION_POWER_CONNECTED));
        until(() -> j.state == Job.DONE || j.state == Job.FAILED);
        assertEquals(j.error, Job.DONE, j.state);
        Library.delete(app, j);
    }
}

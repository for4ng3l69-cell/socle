package app.socle;

import static org.junit.Assert.*;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PcTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private HttpServer web;
    private final byte[] data = new byte[3_000_000];
    private final AtomicInteger slow = new AtomicInteger();
    private volatile String lastRange;
    private final Catalog phones = new Catalog(n -> PcTest.class.getResourceAsStream("/" + n));

    @Before public void start() throws IOException {
        new Random(4).nextBytes(data);
        Disk.home = tmp.newFolder("home é").toPath();
        Disk.forget();
        Disk.put("folder", tmp.getRoot().toPath().resolve("ROM été").toString());
        Engine.retryDelay = 10;
        web = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        web.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        web.createContext("/rom.img", x -> {
            String r = lastRange = x.getRequestHeaders().getFirst("Range");
            int from = r == null ? 0 : Integer.parseInt(r.replaceAll("\\D", ""));
            x.sendResponseHeaders(from > 0 ? 206 : 200, data.length - from);
            try (OutputStream o = x.getResponseBody()) {
                for (int i = from; i < data.length; i += 50_000) {
                    o.write(data, i, Math.min(50_000, data.length - i));
                    o.flush();
                    Thread.sleep(slow.get());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        web.start();
        Downloads.load();
    }

    @After public void stop() throws Exception {
        java.awt.EventQueue.invokeAndWait(Downloads::stop);
        web.stop(0);
        T.table = null;
        Guide.onComputer = false;
    }

    private Job job(String sum) {
        Job j = new Job();
        j.device = "Test";
        j.label = "1";
        Job.Item i = new Job.Item();
        i.name = "rom:1.img";
        i.url = "http://127.0.0.1:" + web.getAddress().getPort() + "/rom.img";
        i.size = data.length;
        i.sum = sum;
        j.items.add(i);
        return j;
    }

    private static void ui(Runnable r) throws Exception { java.awt.EventQueue.invokeAndWait(r); }

    private static void await(java.util.function.BooleanSupplier b) throws Exception {
        for (int i = 0; i < 1000 && !b.getAsBoolean(); i++) Thread.sleep(10);
        assertTrue(b.getAsBoolean());
    }

    private String sha() throws Exception { return "sha256:" + Fus.hex(java.security.MessageDigest.getInstance("SHA-256").digest(data)); }

    @Test public void downloadsPausesAndResumes() throws Exception {
        slow.set(20);
        Job j = job(sha()), k = job(sha());
        ui(() -> assertTrue(Downloads.add(j)));
        ui(() -> assertFalse(Downloads.add(k))); // Attend son tour.
        await(() -> j.done > 500_000);
        ui(() -> Downloads.pause(j));
        assertEquals(Job.PAUSED, j.state);
        assertTrue(j.items.get(0).uri.endsWith(".part"));
        // L'appli est fermée puis rouverte.
        ui(Downloads::load);
        assertEquals(2, Downloads.jobs.size());
        Job again = Downloads.jobs.get(1);
        assertTrue(again.done > 500_000);
        slow.set(0);
        ui(() -> Downloads.resume(again));
        await(() -> again.state == Job.DONE);
        assertNotNull(lastRange);
        File f = Disk.file(again.items.get(0));
        assertEquals("rom_1.img", f.getName());
        assertArrayEquals(data, Files.readAllBytes(f.toPath()));
        // Le suivant part tout seul, et n'écrase pas le premier.
        Job second = Downloads.jobs.get(0);
        await(() -> second.state == Job.DONE);
        assertEquals("rom_1 (2).img", Disk.file(second.items.get(0)).getName());
        ui(() -> Downloads.remove(second, true));
        await(() -> Disk.file(second.items.get(0)) == null);
        assertTrue(f.exists());
    }

    @Test public void deletesDamagedFile() throws Exception {
        Job j = job("sha256:" + "0".repeat(64));
        ui(() -> Downloads.add(j));
        await(() -> j.state == Job.FAILED);
        assertTrue(j.error.contains("damaged"));
        assertEquals(0, Disk.folder().toFile().list().length);
    }

    @Test public void cleansNames() {
        assertEquals("a_b_c.zip", Disk.clean("a/b\\c.zip"));
        assertEquals(".._.._x", Disk.clean("../../x"));
        assertEquals("_CON.zip", Disk.clean("CON.zip"));
        assertEquals("rom.bin", Disk.clean(".."));
        assertEquals("x", Disk.clean("x. "));
    }

    private File zip(String... names) throws IOException {
        File f = new File(tmp.getRoot(), "ROM_1.zip");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(f.toPath()))) {
            for (String n : names) {
                z.putNextEntry(new ZipEntry(n));
                z.write(n.getBytes("UTF-8"));
            }
        }
        return f;
    }

    private static final Unpack.Progress GO = new Unpack.Progress() {
        @Override public void at(float p) { }
        @Override public boolean stopped() { return false; }
    };

    @Test public void unzips() throws Exception {
        Path d = Unpack.run(zip("AP_x.tar.md5", "sub/BL.tar.md5"), GO);
        assertEquals("ROM_1", d.getFileName().toString());
        assertEquals("sub/BL.tar.md5", Files.readString(d.resolve("sub/BL.tar.md5")));
        try {
            Unpack.run(zip("../evil.txt"), GO);
            fail();
        } catch (IOException expected) { }
        assertFalse(new File(tmp.getRoot(), "evil.txt").exists());
    }

    @Test public void recognizesPluggedPhone() {
        assertEquals("SM-S918B", Plugged.find(phones, new String[]{"046D\tUSB Mouse", "04e8\tSAMSUNG Android\tSM-S918B"}).models.get(0));
        Plugged p = Plugged.find(phones, new String[]{"18D1\tPixel 9"});
        assertEquals("Pixel 9", p.models.get(0));
        Plugged s = Plugged.find(phones, new String[]{"04E8\tGalaxy S23 Ultra"});
        assertTrue(s.models.size() > 1 && s.models.contains("SM-S918B"));
        assertEquals("Galaxy S23 Ultra", s.query());
        assertTrue(Plugged.find(phones, new String[]{"04E8\tSAMSUNG_Android"}).models.isEmpty());
        assertNull(Plugged.find(phones, new String[]{"04E8\tPortable SSD T7", "1234\tPixel 9", "04E8"}));
    }

    @Test public void readsPastedPixelLink() {
        String url = "https://dl.google.com/dl/android/aosp/tokay-ap3a.241005.015-factory-1a2b3c4d.zip";
        Release r = Results.pasted(" " + url + " ", "tokay");
        assertEquals("AP3A.241005.015", r.version);
        assertEquals("sha256:1a2b3c4d", r.items.get(0).sum);
        assertNull(Results.pasted(url, "caiman"));
        assertNull(Results.pasted("https://evil.example/tokay-ap3a-factory-1a2b3c4d.zip", "tokay"));
        assertNull(Results.pasted("", "tokay"));
    }

    @Test public void offersOnlyVersionsWithAnExe() throws Exception {
        String[] file = {"Socle-1.6.apk"};
        web.createContext("/latest", x -> {
            byte[] b = ("{\"tag_name\":\"v1.6\",\"assets\":[{\"name\":\"" + file[0] + "\"}]}").getBytes();
            x.sendResponseHeaders(200, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        News.api = "http://127.0.0.1:" + web.getAddress().getPort() + "/latest";
        assertNull(News.check("1.5"));
        file[0] = "Socle-Setup-1.6.exe";
        assertEquals("1.6", News.check("1.5"));
        assertNull(News.check("1.6"));
        assertTrue(Pc.version().matches("\\d+\\.\\d+.*"));
    }

    @Test public void guideFitsTheComputer() {
        String phone = text(Guide.steps(Guide.ODIN, "S", "", "", "rom.zip"));
        assertTrue(phone.contains("Copy the ROM to the computer"));
        Guide.onComputer = true;
        String pc = text(Guide.steps(Guide.ODIN, "S", "", "", "rom.zip"));
        assertFalse(pc.contains("Copy the ROM to"));
        assertTrue(pc.contains("button at the top"));
        assertTrue(text(Guide.steps(Guide.MIUI, "X", "", "", "rom.zip")).contains("Copy the ROM to the phone"));
    }

    private static String text(java.util.List<Guide.Step> l) {
        StringBuilder b = new StringBuilder();
        for (Guide.Step s : l) b.append(s.title).append('\n').append(s.text).append('\n');
        return b.toString();
    }
}

package app.socle;

import static org.junit.Assert.*;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.InetSocketAddress;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/** Faux serveur Samsung : jetons, coupures réseau et fichier chiffré. */
public class CoreTest {
    static final String NAME = "SM-S918B_1_20240101000000_abcdefghij_fac.zip.enc4";
    static final String VER = "S918BXXU3BWK5/S918BOXM3BWK5/S918BXXU3BWK5/S918BXXU3BWK5";
    HttpServer server;
    byte[] zip, enc;
    String nonce = "abcdefgh12345678";
    int cutAfter, expire, gets;
    boolean historyDown;

    @Before public void up() throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) {
            Random r = new Random(1);
            for (int i = 0; i < 3; i++) {
                byte[] d = new byte[900_001 + i];
                r.nextBytes(d);
                z.putNextEntry(new ZipEntry("AP_" + i + ".tar.md5"));
                z.write(d);
            }
        }
        zip = b.toByteArray();
        Cipher c = Cipher.getInstance("AES/ECB/PKCS5Padding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(Fus.md5(Fus.logicCheck(VER, "1234567890abcdef")), "AES"));
        enc = c.doFinal(zip);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/", this::handle);
        server.start();
        Fus.api = Fus.cloud = Fus.fota = "http://127.0.0.1:" + server.getAddress().getPort();
        Engine.retryDelay = 5;
    }

    @After public void down() { server.stop(0); }

    void handle(HttpExchange x) throws IOException {
        String path = x.getRequestURI().getPath(), body = new String(x.getRequestBody().readAllBytes(), "UTF-8");
        String auth = String.valueOf(x.getRequestHeaders().getFirst("Authorization"));
        if (path.endsWith("version.xml")) {
            if (!path.contains("/XEF/")) { x.sendResponseHeaders(403, -1); x.close(); return; }
            text(x, "<versioninfo><firmware><version><latest o='14'>S918BXXU3BWK5/S918BOXM3BWK5/S918BXXU3BWK5</latest><upgrade>"
                    + "<value rcount='1'>S918BXXU1AWA6/S918BOXM1AWA6/S918BXXU1AWA6</value>"
                    + "<value rcount='1'>S918BXXU2AWF1/S918BOXM2AWF1//</value></upgrade></version></firmware></versioninfo>");
        } else if (path.endsWith("SmartHistory.do")) {
            if (historyDown) { x.sendResponseHeaders(500, -1); x.close(); return; }
            text(x, "<FUSMsg/>");
        } else if (path.endsWith("GenerateNonce.do")) {
            x.getResponseHeaders().set("NONCE", nonce);
            x.getResponseHeaders().add("Set-Cookie", "SESSION=abc; Path=/; HttpOnly");
            x.getResponseHeaders().add("Set-Cookie", "cdn=1; Domain=.example.com");
            text(x, "");
        } else if (path.endsWith("BinaryInform.do")) {
            assertTrue(auth, auth.contains("signature=\"" + Fus.sign(nonce) + "\""));
            assertEquals("SESSION=abc", x.getRequestHeaders().getFirst("Cookie"));
            assertTrue(body.contains("<LOGIC_CHECK><Data>" + Fus.logicCheck(VER, nonce)));
            text(x, "<?xml version=\"1.0\"?><FUSMsg><FUSBody><Results><Status>200</Status></Results><Put><BINARY_NAME><Data>" + NAME
                    + "</Data></BINARY_NAME><BINARY_BYTE_SIZE><Data>" + enc.length + "</Data></BINARY_BYTE_SIZE><BINARY_LOCAL_CODE><Data>XEF</Data></BINARY_LOCAL_CODE>"
                    + "<BINARY_SW_VERSION><Data>" + VER + "</Data></BINARY_SW_VERSION><DEVICE_MODEL_TYPE><Data>9</Data></DEVICE_MODEL_TYPE>"
                    + "<MODEL_PATH><Data>/neofus/9/</Data></MODEL_PATH><LOGIC_VALUE_FACTORY><Data>1234567890abcdef</Data></LOGIC_VALUE_FACTORY></Put></FUSBody></FUSMsg>");
        } else if (path.endsWith("InitForMass.do")) {
            text(x, "<FUSMsg><FUSBody><Results><Status>200</Status></Results></FUSBody></FUSMsg>");
        } else {
            gets++;
            assertEquals("file=/neofus/9/" + NAME, x.getRequestURI().getRawQuery());
            if (expire-- > 0) { nonce = "renewed-nonce-" + expire + "0"; x.sendResponseHeaders(401, -1); x.close(); return; }
            String range = x.getRequestHeaders().getFirst("Range");
            int from = range == null ? 0 : Integer.parseInt(range.replaceAll("\\D", ""));
            x.sendResponseHeaders(from > 0 ? 206 : 200, enc.length - from);
            int n = enc.length - from;
            if (cutAfter > 0) n = Math.min(n, cutAfter);
            x.getResponseBody().write(enc, from, n);
            x.close();
        }
    }

    static void text(HttpExchange x, String s) throws IOException {
        byte[] b = s.getBytes("UTF-8");
        x.sendResponseHeaders(200, b.length == 0 ? -1 : b.length);
        x.getResponseBody().write(b);
        x.close();
    }

    static class P implements Engine.Progress {
        long at, stopAt = Long.MAX_VALUE;
        @Override public void at(long o) { at = o; }
        @Override public boolean stopped() { return at >= stopAt; }
    }

    @Test public void downloadsThroughCutsExpiryAndPause() throws Exception {
        cutAfter = 400_013; // coupe au milieu d'un bloc AES
        expire = 1;
        Fus fus = new Fus();
        Fus.Info i = fus.inform("SM-S918B", "XEF", VER);
        assertEquals("SM-S918B_1_20240101000000_abcdefghij_fac.zip", i.plainName());
        fus.init(i);
        File f = File.createTempFile("rom", ".zip");
        try (RandomAccessFile raf = new RandomAccessFile(f, "rw"); FileChannel c = raf.getChannel()) {
            P p = new P();
            p.stopAt = 1_000_000;
            assertEquals(-1, Engine.run(a -> fus.open(i, a), c, 0, i.size, i.key, p));
            P q = new P();
            assertEquals(zip.length, Engine.run(a -> fus.open(i, a), c, p.at, i.size, i.key, q));
            assertArrayEquals(zip, Files.readAllBytes(f.toPath()));
            assertTrue(gets > 5);
            assertTrue(Verify.zip(c, new P()));
            raf.seek(1_200_000);
            raf.write(raf.read() ^ 1);
            assertFalse(Verify.zip(c, new P()));
            c.truncate(zip.length / 2);
            assertFalse(Verify.zip(c, new P()));
        }
    }

    @Test public void fallsBackToVersionXml() throws Exception {
        for (boolean down : new boolean[]{true, false}) {
            historyDown = down;
            List<Release> l = Fus.history("SM-S918B", "XEF");
            assertEquals(3, l.size());
            assertEquals(VER, l.get(0).version);
            assertEquals("Android 14", l.get(0).os);
            assertEquals("November 2023", l.get(0).when());
            assertEquals("June 2023", l.get(1).when());
            assertEquals("S918BXXU2AWF1/S918BOXM2AWF1/S918BXXU2AWF1/", l.get(1).version);
        }
        assertThrows(Fus.NotFound.class, () -> Fus.history("SM-S918B", "ZZZ"));
    }

    @Test public void parsesRealHistory() throws Exception {
        String f = System.getProperty("history");
        org.junit.Assume.assumeNotNull(f);
        List<Release> l = Fus.parseHistory(new String(Files.readAllBytes(new File(f).toPath()), "UTF-8"));
        System.out.println(l.size() + " " + l.get(0).version + " " + l.get(0).os + " " + l.get(0).date);
        assertTrue(l.size() > 5);
        assertTrue(l.get(0).os.startsWith("Android "));
    }

    @Test public void checksSha256() throws Exception {
        File f = File.createTempFile("sha", ".img");
        Files.write(f.toPath(), "abc".getBytes("UTF-8"));
        try (RandomAccessFile r = new RandomAccessFile(f, "rw")) {
            assertTrue(Verify.hash(r.getChannel(), "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", new P()));
            assertTrue(Verify.hash(r.getChannel(), "md5:900150983c", new P()));
            assertFalse(Verify.hash(r.getChannel(), "md5:", new P()));
            r.write(1);
            assertFalse(Verify.hash(r.getChannel(), "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", new P()));
        }
    }

    @Test public void readsVersionNumbers() {
        assertEquals(3, Release.binary("S918BXXU3BWK5"));
        assertEquals(10, Release.binary("A546BXXUAEYA1"));
    }

    @Test public void lineage() throws Exception {
        String j = "[{\"date\":\"2026-12-01\",\"version\":\"24.0\",\"os_patch_level\":\"2026-11-05\",\"files\":["
                + "{\"filename\":\"recovery.img\",\"url\":\"https://x/r\",\"sha256\":\"a\",\"size\":5},"
                + "{\"filename\":\"boot.img\",\"url\":\"https://x/b\",\"sha256\":\"a\",\"size\":5},"
                + "{\"filename\":\"lineage-24.0-x-signed.zip\",\"url\":\"https://x/z\",\"sha256\":\"a\",\"size\":9}]}]";
        Release r = Lineage.parse(j).get(0);
        assertEquals(3, r.items.size());
        assertTrue(r.items.get(0).name.endsWith(".zip"));
        assertEquals(19, r.size());
    }

    @Test public void xiaomi() throws Exception {
        String e = "- android: '16.0'\n  branch: %s\n  codename: %s\n  date: %s\n  link: https://cdnorg.d.miui.com/a/%s\n  md5: %s\n  method: %s\n  name: Redmi Note 13 Pro 5G\n  size: 6.0 GB\n  version: OS3.0.303.0.WNREUXM\n";
        String full = "653f79ac50e2b14aafe98cae84be678c";
        String y = String.format(e, "Stable", "garnet_eea_global", "2026-10-23", "g_eea_1f88ad80b0.tgz", "", "Fastboot")
                + String.format(e, "Stable", "garnet_eea_global", "2026-11-11", "g-16.0-653f79ac50.zip", full, "Recovery")
                + String.format(e, "Weekly", "garnet", "2026-12-11", "x_653f79ac50_14.zip", full, "Recovery")
                + String.format(e, "Stable", "garnet_x_eea_global", "2026-12-11", "z.zip", full, "Recovery");
        java.util.Map<String, List<Release>> m = Xiaomi.parse(y, "garnet");
        assertEquals(2, m.size());
        List<Release> l = m.get("_eea_global");
        assertEquals(2, l.size());
        assertFalse(l.get(0).computer);
        assertEquals("Android 16", l.get(0).os);
        assertEquals("November 2026", l.get(0).when());
        assertEquals("md5:" + full, l.get(0).items.get(0).sum);
        assertEquals("md5:1f88ad80b0", l.get(1).items.get(0).sum);
        assertTrue(m.get("_cn").get(0).beta);
        assertThrows(Fus.NotFound.class, () -> Xiaomi.parse(y, "sweet"));
        assertThrows(IOException.class, () -> Xiaomi.parse("<html>", "sweet"));
        assertEquals("rosemary_p", Xiaomi.baseOf("rosemary_p_eea_global"));
        assertEquals("_cn", Xiaomi.regionOf("garnet"));
    }

    @Test public void pixel() throws Exception {
        String sum = "1d3e5a8c".repeat(8);
        String j = "[{\"u\":\"https://dl.google.com/dl/android/aosp/komodo-ad1a.240905.004-factory-1d3e5a8c.zip\",\"v\":\"15.0.0 (AD1A.240905.004, Sep 2024)\",\"t\":\"x\"},"
                + "{\"u\":\"https://dl.google.com/dl/android/aosp/komodo-bp1a.250305.019-factory-1d3e5a8c.zip\",\"v\":\"15.0.0 (BP1A.250305.019, Mar 2025, Verizon)\",\"t\":\"15.0.0 Flash Link " + sum + "\"},"
                + "{\"u\":\"https://ailleurs.example/dl/android/aosp/komodo-x-factory-1d3e5a8c.zip\",\"v\":\"\",\"t\":\"\"}]";
        List<Release> l = Pixel.parse(j);
        assertEquals(2, l.size());
        assertEquals("BP1A.250305.019", l.get(0).version);
        assertEquals("March 2025", l.get(0).when());
        assertEquals("Verizon", l.get(0).patch);
        assertEquals("sha256:" + sum, l.get(0).items.get(0).sum);
        assertEquals("sha256:1d3e5a8c", l.get(1).items.get(0).sum);
        assertTrue(Pixel.parse("[]").isEmpty());
    }

    @Test public void formatsText() {
        assertEquals("27 Dec 2026", Text.day("2026-12-27"));
        assertEquals("5 Jan 2026", Text.day("2026-01-05"));
        assertEquals("", Text.day(""));
        assertEquals("17.0 GB", Text.size(17_000_000_000L));
        assertEquals("48 MB", Text.size(48_000_000L));
    }

    @Test public void readsTheOtherProjects() throws Exception {
        Release g = Custom.graphene("2026120400 1796400000 komodo stable\n", "komodo").get(0);
        assertEquals("GrapheneOS 2026120400", g.version);
        assertEquals("komodo-install-2026120400.zip", g.items.get(0).name);
        String h = "<a href=\"/beyond1lte/twrp-3.7.0_9-0-beyond1lte.img.tar.html\">twrp-3.7.0_9-0-beyond1lte.img.tar</a><em>2022-10-10</em>"
                + "<a href=\"/beyond1lte/twrp-3.7.0_9-0-beyond1lte.img.html\">twrp-3.7.0_9-0-beyond1lte.img</a><em>2022-10-10</em>"
                + "<a href=\"/beyond1lte/twrp-3.5.2_9-1-beyond1lte.img.html\">twrp</a>";
        List<Release> t = Custom.twrp(h, "beyond1lte");
        assertEquals(3, t.size());
        assertEquals(1, Custom.twrpFor(t, true).size());
        assertEquals("TWRP 3.7.0", Custom.twrpFor(t, true).get(0).version);
        assertEquals("9", t.get(0).patch);
        assertEquals("2022-10-10", t.get(0).date);
        assertEquals("TWRP 3.5.2-1", t.get(2).version);
        assertEquals("https://dl.twrp.me/beyond1lte/twrp-3.7.0_9-0-beyond1lte.img.tar", t.get(0).items.get(0).url);
        Release e = Custom.ota("{\"id\":null,\"response\":[{\"url\":\"https://ota.ecloud.global/community/guacamole/e-4.5.1-a16-20261118715836-community-guacamole.zip\",\"md5sum\":\"7c5930327ac59d6ddcc59b659ed7f8a4\",\"filename\":\"e-4.5.1-a16-20261118715836-community-guacamole.zip\",\"datetime\":1795002263,\"version\":\"4.5.1\",\"id\":\"13e6774f540b0b82a590b51c950aad6397a47f4e0ab5659dd866169fd8763799\",\"size\":1538748620}]}").get(0);
        assertEquals("/e/OS 4.5.1 · Android 16", e.version);
        assertEquals("md5:7c5930327ac59d6ddcc59b659ed7f8a4", e.items.get(0).sum);
        for (String bad : new String[]{"", "<html>Not found</html>"}) {
            try { Custom.twrp(bad, "x"); fail(); } catch (Fus.NotFound expected) { }
        }
        try { Custom.find(Custom.CRDROID, "../x"); fail(); } catch (Fus.NotFound expected) { }
    }

    static Verify.Report inspect(File f, String name, String want) throws IOException {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            return Verify.inspect(r.getChannel(), name, want, new Engine.Progress() {
                @Override public void at(long o) { }
                @Override public boolean stopped() { return false; }
            });
        }
    }

    @Test public void inspectsFiles() throws Exception {
        File f = File.createTempFile("rom", ".bin");
        byte[] d = new byte[700_000];
        new Random(5).nextBytes(d);
        String md5 = Fus.hex(java.security.MessageDigest.getInstance("MD5").digest(d));
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(d);
        b.write((md5 + "  AP_X.tar\n").getBytes());
        Files.write(f.toPath(), b.toByteArray());
        assertEquals(Verify.OK, inspect(f, "AP_X.tar.md5", "").verdict);
        byte[] broken = b.toByteArray();
        broken[1000] ^= 1;
        Files.write(f.toPath(), broken);
        assertEquals(Verify.BAD, inspect(f, "AP_X.tar.md5", "").verdict);
        Files.write(f.toPath(), d);
        assertEquals(Verify.UNKNOWN, inspect(f, "a.img", "").verdict);
        assertEquals(Verify.OK, inspect(f, "a.img", "MD5: " + md5.toUpperCase()).verdict);
        assertEquals(Verify.OK, inspect(f, "miui_" + md5.substring(0, 10) + "_16.zip", "").verdict);
        assertEquals("mauvais nom, archive illisible", Verify.BAD, inspect(f, "miui_0123456789_16.zip", "").verdict);
        Files.write(f.toPath(), zip);
        assertEquals(Verify.OK, inspect(f, "rom.zip", "").verdict);
        assertTrue(f.delete());
    }
}

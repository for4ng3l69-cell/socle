package app.socle;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** Contrôle d'intégrité une fois le fichier complet. */
final class Verify {
    /** @param expected « md5:… » ou « sha256:… », éventuellement tronqué à ses premiers caractères */
    static boolean hash(FileChannel f, String expected, Engine.Progress p) throws IOException {
        try {
            MessageDigest d = MessageDigest.getInstance(expected.startsWith("md5:") ? "MD5" : "SHA-256");
            ByteBuffer b = ByteBuffer.allocate(1 << 18);
            long at = 0;
            for (int n; (n = f.read(b, at)) > 0; ) {
                if (p.stopped()) return false;
                b.flip();
                d.update(b);
                b.clear();
                p.at(at += n);
            }
            String want = expected.substring(expected.indexOf(':') + 1).toLowerCase(java.util.Locale.ROOT);
            return want.length() >= 8 && Fus.hex(d.digest()).startsWith(want);
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    /** Empreintes MD5 et SHA-256 des {@code limit} premiers octets, en une seule lecture. */
    static String[] digests(FileChannel f, long limit, Engine.Progress p) throws IOException {
        try {
            MessageDigest a = MessageDigest.getInstance("MD5"), z = MessageDigest.getInstance("SHA-256");
            ByteBuffer b = ByteBuffer.allocate(1 << 18);
            for (long at = 0; at < limit; ) {
                if (p.stopped()) return null;
                b.clear().limit((int) Math.min(b.capacity(), limit - at));
                int n = f.read(b, at);
                if (n <= 0) throw new IOException(T.t("Truncated file"));
                b.flip();
                a.update(b.duplicate());
                z.update(b);
                p.at(at += n);
            }
            return new String[]{Fus.hex(a.digest()), Fus.hex(z.digest())};
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    /** Fin d'un fichier Samsung .tar.md5 : « empreinte  nom ». Rend l'empreinte et la taille de ce qu'elle couvre. */
    static Object[] trailer(FileChannel f) throws IOException {
        int n = (int) Math.min(f.size(), 512);
        ByteBuffer t = read(f, f.size() - n, n);
        String s = new String(t.array(), 0, n, java.nio.charset.StandardCharsets.ISO_8859_1);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([0-9a-f]{32}) [ *][^\\x00\n]+\n?$").matcher(s);
        return m.find() ? new Object[]{m.group(1), f.size() - n + m.start()} : null;
    }

    static final int OK = 0, BAD = 1, UNKNOWN = 2;

    static final class Report {
        int verdict = UNKNOWN;
        String md5 = "", sha256 = "", why = "";
    }

    /**
     * Contrôle un fichier choisi par l'utilisateur.
     * @param expected empreinte attendue, avec ou sans préfixe, ou vide
     */
    static Report inspect(FileChannel f, String name, String expected, Engine.Progress p) throws IOException {
        Report r = new Report();
        String[] d = digests(f, f.size(), p);
        if (d == null) return null;
        r.md5 = d[0];
        r.sha256 = d[1];
        String want = expected.replaceFirst("(?i)^\\s*(md5|sha-?256):", "").trim().toLowerCase(java.util.Locale.ROOT);
        java.util.regex.Matcher x = java.util.regex.Pattern.compile("[_-]([0-9a-f]{10})(?=[_.]).*\\.(zip|tgz)$").matcher(name);
        Object[] end;
        if (!want.isEmpty()) {
            boolean ok = want.matches("[0-9a-f]{8,64}") && (r.md5.startsWith(want) || r.sha256.startsWith(want));
            r.verdict = ok ? OK : BAD;
            r.why = ok ? T.t("It matches the expected checksum.") : T.t("It doesn't match the expected checksum.");
        } else if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".md5") && (end = trailer(f)) != null) {
            String[] part = digests(f, (Long) end[1], p);
            if (part == null) return null;
            r.verdict = part[0].equals(end[0]) ? OK : BAD;
            r.why = r.verdict == OK ? T.t("It matches the checksum Samsung wrote inside it.") : T.t("It doesn't match the checksum Samsung wrote inside it.");
        } else if (x.find() && r.md5.startsWith(x.group(1))) {
            r.verdict = OK;
            r.why = T.t("It matches the checksum in its name.");
        } else if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) {
            r.verdict = zip(f, p) ? OK : p.stopped() ? UNKNOWN : BAD;
            r.why = r.verdict == OK ? T.t("Every file in the archive is readable and complete.") : T.t("The archive is incomplete or damaged.");
        } else {
            r.why = T.t("Nothing to compare it with. Paste the checksum from the download page above.");
        }
        return r;
    }

    /** Relit chaque fichier de l'archive et compare son CRC à celui du répertoire central. */
    static boolean zip(FileChannel f, Engine.Progress p) throws IOException {
        long size = f.size();
        int tail = (int) Math.min(size, 65557);
        if (tail < 22) return false;
        ByteBuffer t = read(f, size - tail, tail);
        int e = tail - 22;
        while (e >= 0 && t.getInt(e) != 0x06054b50) e--;
        if (e < 0) return false;
        long count = t.getShort(e + 10) & 0xffff, dir = t.getInt(e + 16) & 0xffffffffL;
        long dirSize = t.getInt(e + 12) & 0xffffffffL;
        if (e >= 20 && t.getInt(e - 20) == 0x07064b50) { // ZIP64
            long z = t.getLong(e - 12);
            if (z < 0 || z > size - 56) return false;
            ByteBuffer h = read(f, z, 56);
            if (h.getInt(0) != 0x06064b50) return false;
            count = h.getLong(32);
            dirSize = h.getLong(40);
            dir = h.getLong(48);
        }
        if (count < 1 || dir < 0 || dirSize < 0 || dirSize > 16 << 20 || dir + dirSize > size) return false;
        ByteBuffer d = read(f, dir, (int) dirSize);
        int pos = 0;
        for (long i = 0; i < count; i++) {
            if (pos + 46 > dirSize || d.getInt(pos) != 0x02014b50) return false;
            int method = d.getShort(pos + 10), crc = d.getInt(pos + 16);
            long packed = d.getInt(pos + 20) & 0xffffffffL, full = d.getInt(pos + 24) & 0xffffffffL;
            int name = d.getShort(pos + 28) & 0xffff, extra = d.getShort(pos + 30) & 0xffff;
            int comment = d.getShort(pos + 32) & 0xffff;
            long local = d.getInt(pos + 42) & 0xffffffffL;
            int x = pos + 46 + name, xEnd = x + extra;
            if (xEnd + comment > dirSize) return false;
            while (x + 4 <= xEnd) {
                int id = d.getShort(x) & 0xffff, len = d.getShort(x + 2) & 0xffff, v = x + 4;
                if (v + len > xEnd) break;
                int vEnd = v + len;
                if (id == 1) {
                    if (full == 0xffffffffL && v + 8 <= vEnd) { full = d.getLong(v); v += 8; }
                    if (packed == 0xffffffffL && v + 8 <= vEnd) { packed = d.getLong(v); v += 8; }
                    if (local == 0xffffffffL && v + 8 <= vEnd) local = d.getLong(v);
                }
                x = vEnd;
            }
            if (local < 0 || local > size - 30) return false;
            ByteBuffer h = read(f, local, 30);
            if (h.getInt(0) != 0x04034b50) return false;
            long start = local + 30 + (h.getShort(26) & 0xffff) + (h.getShort(28) & 0xffff);
            if (packed < 0 || start + packed > size) return false;
            if (!entry(f, start, packed, full, method, crc, p)) return false;
            pos = xEnd + comment;
        }
        return true;
    }

    private static boolean entry(FileChannel f, long at, long packed, long full, int method, int crc,
                                 Engine.Progress p) throws IOException {
        if (method != 0 && method != 8) return false;
        CRC32 sum = new CRC32();
        Inflater inf = method == 8 ? new Inflater(true) : null;
        byte[] in = new byte[1 << 17], out = new byte[1 << 18];
        long left = packed, got = 0;
        try {
            while (left > 0) {
                if (p.stopped()) return false;
                int n = f.read(ByteBuffer.wrap(in, 0, (int) Math.min(in.length, left)), at);
                if (n <= 0) return false;
                at += n;
                left -= n;
                if (inf == null) {
                    sum.update(in, 0, n);
                    got += n;
                } else {
                    inf.setInput(in, 0, n);
                    for (int o; (o = inf.inflate(out)) > 0; got += o) sum.update(out, 0, o);
                }
                p.at(at);
            }
            return got == full && (int) sum.getValue() == crc;
        } catch (DataFormatException e) {
            return false;
        } finally {
            if (inf != null) inf.end();
        }
    }

    private static ByteBuffer read(FileChannel f, long at, int len) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(len).order(ByteOrder.LITTLE_ENDIAN);
        while (b.hasRemaining()) {
            int n = f.read(b, at + b.position());
            if (n < 0) throw new IOException(T.t("Truncated file"));
        }
        b.flip();
        return b;
    }
}

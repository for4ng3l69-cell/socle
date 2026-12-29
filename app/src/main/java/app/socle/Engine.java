package app.socle;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.security.GeneralSecurityException;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/** Transfert avec reprise, reconnexion et déchiffrement au vol. */
final class Engine {
    interface Source { HttpURLConnection open(long offset) throws IOException; }

    interface Progress {
        /** Appelé après écriture de tout ce qui précède {@code offset}. */
        void at(long offset) throws IOException;
        boolean stopped();
    }

    /** Erreur que réessayer ne résoudra pas. */
    static final class Fatal extends IOException {
        Fatal(String m) { super(m); }
    }

    static long retryDelay = 2000;
    private static final int MAX_TRIES = 8;

    /**
     * @param key clé AES du firmware, ou null si le flux est en clair
     * @return taille finale du fichier, ou -1 si l'arrêt a été demandé
     */
    static long run(Source src, FileChannel out, long offset, long size, byte[] key, Progress p) throws IOException {
        if (key != null) offset -= offset % 16;
        long end = -1;
        int tries = 0;
        while (offset < size) {
            if (p.stopped()) return -1;
            long before = offset;
            HttpURLConnection c = null;
            try {
                c = src.open(offset);
                Cipher aes = null;
                if (key != null) {
                    aes = Cipher.getInstance("AES/ECB/NoPadding");
                    aes.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"));
                }
                byte[] buf = new byte[1 << 18];
                byte[] plain = new byte[buf.length];
                int have = 0;
                try (InputStream in = c.getInputStream()) {
                    while (offset < size) {
                        if (p.stopped()) return -1;
                        int want = (int) Math.min(buf.length, size - offset);
                        int n = in.read(buf, have, want - have);
                        if (n < 0) throw new IOException(T.t("Connection interrupted"));
                        have += n;
                        int use = aes == null ? have : have - have % 16;
                        if (use == 0) continue;
                        byte[] data = buf;
                        int len = use;
                        if (aes != null) {
                            aes.update(buf, 0, use, plain, 0);
                            data = plain;
                            if (offset + use == size) len -= padding(plain, use);
                        }
                        ByteBuffer b = ByteBuffer.wrap(data, 0, len);
                        long at = offset;
                        while (b.hasRemaining()) at += write(out, b, at);
                        if (offset + use == size) end = offset + len;
                        System.arraycopy(buf, use, buf, 0, have - use);
                        have -= use;
                        offset += use;
                        p.at(offset);
                    }
                }
            } catch (Fatal e) {
                throw e;
            } catch (GeneralSecurityException e) {
                throw new Fatal(T.t("Decryption isn't possible on this phone"));
            } catch (IOException e) {
                if (p.stopped()) return -1;
                if (e instanceof Http.Status) {
                    int s = ((Http.Status) e).code;
                    if (s == 403 || s == 404 || s == 410 || s == 416) {
                        throw new Fatal(T.t("This file is no longer available on the server"));
                    }
                }
                tries = offset > before ? 1 : tries + 1;
                if (tries >= MAX_TRIES) throw e;
                pause(retryDelay * tries, p);
            } finally {
                if (c != null) c.disconnect();
            }
        }
        if (end < 0) end = out.size();
        out.truncate(end);
        out.force(true);
        return end;
    }

    /** Une erreur d'écriture (stockage plein) ne doit pas passer pour une coupure réseau. */
    private static int write(FileChannel out, ByteBuffer b, long at) throws Fatal {
        try {
            return out.write(b, at);
        } catch (IOException e) {
            throw new Fatal(T.t("Couldn't save the file. Check your free space. Some memory cards and USB drives also refuse files over 4 GB."));
        }
    }

    private static int padding(byte[] b, int len) {
        int n = b[len - 1];
        if (n < 1 || n > 16) return 0;
        for (int i = 1; i <= n; i++) if (b[len - i] != n) return 0;
        return n;
    }

    private static void pause(long ms, Progress p) {
        long until = System.nanoTime() + ms * 1_000_000;
        while (System.nanoTime() < until && !p.stopped()) {
            try { Thread.sleep(Math.min(200, ms)); } catch (InterruptedException e) { return; }
        }
    }
}

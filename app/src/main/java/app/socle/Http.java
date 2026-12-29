package app.socle;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

final class Http {
    static final class Status extends IOException {
        final int code;
        Status(int code) { super("Le serveur a répondu " + code); this.code = code; }
    }

    static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        return c;
    }

    static String get(String url) throws IOException {
        HttpURLConnection c = open(url);
        c.setRequestProperty("User-Agent", "Socle");
        return text(c);
    }

    /** Ouvre un fichier public à partir d'un octet donné. */
    static HttpURLConnection range(String url, long at) throws IOException {
        HttpURLConnection c = open(url);
        c.setRequestProperty("User-Agent", "Socle");
        c.setRequestProperty("Accept-Encoding", "identity");
        if (at > 0) c.setRequestProperty("Range", "bytes=" + at + "-");
        int code = c.getResponseCode();
        if (code == 206 || (code == 200 && at == 0)) return c;
        c.disconnect();
        throw new Status(code);
    }

    /** Taille exacte d'un fichier, sans le télécharger. */
    static long size(String url) throws IOException {
        HttpURLConnection c = open(url);
        try {
            c.setRequestMethod("HEAD");
            c.setRequestProperty("User-Agent", "Socle");
            c.setRequestProperty("Accept-Encoding", "identity");
            int code = c.getResponseCode();
            if (code != 200) throw new Status(code);
            long n = c.getContentLengthLong();
            if (n <= 0) throw new IOException("Taille inconnue");
            return n;
        } finally {
            c.disconnect();
        }
    }

    static String post(HttpURLConnection c, String body) throws IOException {
        byte[] b = body.getBytes("UTF-8");
        c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type", "application/xml");
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(b.length);
        try (OutputStream o = c.getOutputStream()) { o.write(b); }
        return text(c);
    }

    static String text(HttpURLConnection c) throws IOException {
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new Status(code);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                    if (out.size() > 8 << 20) throw new IOException("Réponse trop longue");
                }
            }
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }
}

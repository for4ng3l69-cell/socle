package app.socle;

import static app.socle.T.t;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Décompresse une ROM à côté de son archive. */
final class Unpack {
    interface Progress {
        /** @param part de 0 à 1, ou -1 si l'avancement est inconnu */
        void at(float part);
        boolean stopped();
    }

    static boolean can(String name) { return name.matches("(?i).*\\.(zip|tgz|tar\\.gz)"); }

    static Path target(File archive) {
        String n = archive.getName().replaceFirst("(?i)\\.(zip|tgz|tar\\.gz)$", "");
        return archive.toPath().resolveSibling(n);
    }

    /** @return le dossier obtenu, ou null si l'arrêt a été demandé */
    static Path run(File archive, Progress p) throws IOException {
        Path dir = target(archive).toAbsolutePath().normalize();
        Files.createDirectories(dir);
        return archive.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".zip") ? zip(archive, dir, p) : tar(archive, dir, p);
    }

    private static Path zip(File archive, Path dir, Progress p) throws IOException {
        try (ZipFile z = new ZipFile(archive)) {
            List<? extends ZipEntry> all = Collections.list(z.entries());
            long total = 0, done = 0;
            for (ZipEntry e : all) total += Math.max(0, e.getSize());
            if (Files.getFileStore(dir).getUsableSpace() < total + 100_000_000L) {
                throw new IOException(t("You need %s more free space.", Text.size(total + 100_000_000L - Files.getFileStore(dir).getUsableSpace())));
            }
            byte[] b = new byte[1 << 18];
            for (ZipEntry e : all) {
                Path to = dir.resolve(e.getName().replace('\\', '/')).normalize();
                if (!to.startsWith(dir)) throw new IOException(t("Unexpected file name"));
                if (e.isDirectory()) {
                    Files.createDirectories(to);
                    continue;
                }
                Files.createDirectories(to.getParent());
                try (InputStream in = z.getInputStream(e); OutputStream out = Files.newOutputStream(to)) {
                    for (int n; (n = in.read(b)) > 0; ) {
                        if (p.stopped()) return null;
                        out.write(b, 0, n);
                        done += n;
                        p.at(total == 0 ? -1 : (float) ((double) done / total));
                    }
                }
            }
            return dir;
        }
    }

    /** Windows fournit tar depuis 2018. */
    private static Path tar(File archive, Path dir, Progress p) throws IOException {
        String root = System.getenv("SystemRoot");
        List<String> cmd = new ArrayList<>(List.of(root == null ? "tar" : root + "\\System32\\tar.exe", "-xf", archive.getPath(), "-C", dir.toString()));
        Process x = new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        p.at(-1);
        try {
            while (!x.waitFor(200, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                if (p.stopped()) {
                    x.destroy();
                    return null;
                }
            }
        } catch (InterruptedException e) {
            x.destroy();
            return null;
        }
        if (x.exitValue() != 0) throw new IOException(t("The archive is incomplete or damaged."));
        return dir;
    }
}

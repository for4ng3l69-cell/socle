package app.socle;

import static app.socle.T.t;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Téléchargements, un à la fois. Les méthodes publiques s'appellent depuis le fil de l'interface.
 * Un job SCHEDULED attend son tour.
 */
final class Downloads {
    static final List<Job> jobs = new CopyOnWriteArrayList<>();
    /** Prévenu sur le fil de l'interface quand un téléchargement se termine, réussi ou non. */
    static Consumer<Job> ended = j -> { };
    /** Change à chaque arrêt : un fil dont le numéro n'est plus le bon s'arrête de lui-même. */
    private static volatile int run;
    private static final Object FILE = new Object();

    private Downloads() { }

    static void load() {
        run++;
        jobs.clear();
        jobs.addAll(Disk.jobs());
        for (Job j : jobs) if (j.state == Job.RUNNING || j.state == Job.CHECKING) j.state = Job.PAUSED;
    }

    static Job active() {
        for (Job j : jobs) if (j.state == Job.RUNNING || j.state == Job.CHECKING) return j;
        return null;
    }

    /** @return vrai s'il démarre tout de suite, faux s'il attend son tour */
    static boolean add(Job j) {
        j.state = Job.SCHEDULED; // Un job neuf se dit en cours : il passerait pour le téléchargement actif.
        jobs.add(0, j);
        return resume(j);
    }

    static boolean resume(Job j) {
        boolean now = active() == null;
        j.error = "";
        j.state = now ? Job.RUNNING : Job.SCHEDULED;
        Disk.save(jobs);
        if (now) start(j);
        return now;
    }

    static void pause(Job j) {
        if (j == active()) {
            run++;
            Win.awake(false);
        }
        j.speed = 0;
        j.state = Job.PAUSED;
        Disk.save(jobs);
    }

    static void remove(Job j, boolean files) {
        boolean was = j == active();
        if (was) pause(j);
        jobs.remove(j);
        Disk.save(jobs);
        if (files) new Thread(() -> {
            synchronized (FILE) { // Attend que le fil arrêté ait lâché le fichier.
                for (Job.Item i : j.items) delete(i.uri);
            }
        }, "delete").start();
        if (was) next();
    }

    /** À la fermeture de l'appli : tout est noté pour reprendre plus tard. */
    static void stop() {
        Job j = active();
        if (j != null) pause(j);
        else Disk.save(jobs);
    }

    private static void next() {
        if (active() != null) return;
        for (int i = jobs.size() - 1; i >= 0; i--) {
            if (jobs.get(i).state == Job.SCHEDULED) {
                resume(jobs.get(i));
                return;
            }
        }
    }

    private static void start(Job j) {
        int token = ++run;
        Win.awake(true);
        Thread w = new Thread(() -> work(j, token), "rom");
        w.setDaemon(true);
        w.start();
    }

    private static void work(Job j, int token) {
        synchronized (FILE) {
            String error = null;
            try {
                for (; j.index < j.items.size(); j.index++, j.done = 0) {
                    if (token != run || !one(j, j.items.get(j.index), token)) return;
                }
            } catch (Engine.Fatal e) {
                error = e.getMessage();
            } catch (Fus.NotFound e) {
                error = t("Samsung no longer offers this version");
            } catch (java.net.SocketException | java.net.UnknownHostException | java.net.SocketTimeoutException | javax.net.ssl.SSLException e) {
                error = t("Connection lost. Resume when you're back online.");
            } catch (IOException | RuntimeException e) {
                error = e.getMessage() == null ? t("Unexpected error") : e.getMessage();
            }
            final String err = error;
            java.awt.EventQueue.invokeLater(() -> {
                if (token != run) return;
                run++;
                Win.awake(false);
                j.speed = 0;
                j.state = err == null ? Job.DONE : Job.FAILED;
                j.error = err == null ? "" : err;
                j.at = System.currentTimeMillis();
                Disk.save(jobs);
                ended.accept(j);
                if (err == null) next();
            });
        }
    }

    /** @return faux si l'arrêt a été demandé */
    private static boolean one(Job j, Job.Item it, int token) throws IOException {
        if (it.verified) return true;
        final Engine.Source src;
        byte[] key = null;
        final boolean samsung = it.url.isEmpty();
        if (samsung) {
            Fus fus = new Fus();
            Fus.Info info = fus.inform(j.model, j.region, j.version);
            if (!info.plainName().equals(it.name) || info.size != it.size) {
                // Samsung a remplacé le fichier : l'ancien début ne correspond plus.
                delete(it.uri);
                it.uri = "";
                it.name = info.plainName();
                it.size = info.size;
            }
            fus.init(info);
            key = info.key;
            src = at -> fus.open(info, at);
        } else {
            src = at -> Http.range(it.url, at);
        }

        Path part = it.uri.isEmpty() ? null : Path.of(it.uri);
        if (part == null || !Files.exists(part)) {
            Path dir = Disk.folder();
            try {
                Files.createDirectories(dir);
                part = Path.of(Disk.vacant(dir, Disk.clean(it.name)) + ".part");
                Files.createFile(part);
            } catch (IOException e) {
                throw new Engine.Fatal(t("Can't write to this folder. Choose another one in Settings:") + " " + dir);
            }
            it.uri = part.toString();
            j.done = 0;
            Disk.save(jobs);
        }

        try (FileChannel f = FileChannel.open(part, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            long have = f.size();
            // La fin déchiffrée est plus courte que la source d'au plus 16 octets.
            if (have < j.done && !(j.done == it.size && it.size - have <= 16)) j.done = have;
            long end = Engine.run(src, f, j.done, it.size, key, new Engine.Progress() {
                long lastSave = System.nanoTime(), mark = lastSave, markAt = j.done;

                @Override public void at(long offset) throws IOException {
                    if (stopped()) return;
                    j.done = offset;
                    long now = System.nanoTime();
                    if (now - mark > 1_000_000_000L) {
                        long v = (long) ((offset - markAt) * 1e9 / (now - mark));
                        j.speed = j.speed == 0 ? v : (j.speed * 7 + v * 3) / 10;
                        mark = now;
                        markAt = offset;
                    }
                    if (now - lastSave > 4_000_000_000L) {
                        f.force(false);
                        Disk.save(jobs);
                        lastSave = System.nanoTime();
                    }
                }

                @Override public boolean stopped() { return token != run; }
            });
            if (end < 0 || token != run) return false;

            j.speed = 0;
            j.checked = 0;
            j.state = Job.CHECKING;
            Engine.Progress p = new Engine.Progress() {
                @Override public void at(long offset) { j.checked = offset; }
                @Override public boolean stopped() { return token != run; }
            };
            boolean ok = samsung ? Verify.zip(f, p) : it.sum.isEmpty() ? f.size() == it.size && (!it.name.endsWith(".zip") || Verify.zip(f, p)) : Verify.hash(f, it.sum, p);
            if (token != run) return false;
            if (!ok) {
                f.close();
                delete(it.uri);
                it.uri = "";
                j.done = 0;
                throw new Engine.Fatal(t("The downloaded file was damaged and has been deleted. Start the download again."));
            }
        }
        String name = part.getFileName().toString();
        Path whole = part.resolveSibling(name.endsWith(".part") ? name.substring(0, name.length() - 5) : name);
        if (!whole.equals(part)) {
            if (Files.exists(whole)) whole = Disk.vacant(whole.getParent(), whole.getFileName().toString());
            it.uri = Files.move(part, whole).toString();
        }
        it.verified = true;
        Disk.save(jobs);
        if (j.index + 1 < j.items.size()) j.state = Job.RUNNING;
        return true;
    }

    private static void delete(String path) {
        if (path.isEmpty()) return;
        try {
            Files.deleteIfExists(Path.of(path));
        } catch (IOException e) {
            System.err.println("Socle: " + e);
        }
    }
}

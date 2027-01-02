package app.socle;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Réglages et liste des téléchargements, gardés dans le dossier de l'utilisateur. */
final class Disk {
    static Path home = home();
    private static JSONObject prefs;

    private static Path home() {
        String a = System.getenv("APPDATA");
        return a == null || a.isEmpty() ? Path.of(System.getProperty("user.home"), ".socle") : Path.of(a, "Socle");
    }

    private static synchronized JSONObject prefs() {
        if (prefs == null) {
            try {
                prefs = new JSONObject(Files.readString(home.resolve("settings.json")));
            } catch (IOException | JSONException e) {
                prefs = new JSONObject();
            }
        }
        return prefs;
    }

    static void forget() { prefs = null; }

    static synchronized String get(String key, String other) { return prefs().optString(key, other); }
    static synchronized int get(String key, int other) { return prefs().optInt(key, other); }

    static synchronized void put(String key, Object value) {
        prefs().put(key, value);
        write("settings.json", prefs().toString(1));
    }

    static List<Job> jobs() {
        List<Job> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Files.readString(home.resolve("downloads.json")));
            for (int i = 0; i < a.length(); i++) {
                Job j = Job.fromJson(a.getString(i));
                if (j != null && !j.items.isEmpty()) out.add(j);
            }
        } catch (IOException | JSONException e) {
            // Pas encore de liste, ou liste abîmée : on repart de zéro.
        }
        return out;
    }

    static void save(List<Job> jobs) {
        JSONArray a = new JSONArray();
        for (Job j : jobs) a.put(j.toJson());
        write("downloads.json", a.toString());
    }

    /** Une coupure de courant ne doit pas laisser un fichier à moitié écrit. */
    private static synchronized void write(String name, String text) {
        try {
            Files.createDirectories(home);
            Path t = home.resolve(name + ".new");
            Files.writeString(t, text, StandardCharsets.UTF_8);
            Files.move(t, home.resolve(name), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("Socle: " + e);
        }
    }

    static Path folder() {
        String f = get("folder", "");
        return f.isEmpty() ? Path.of(System.getProperty("user.home"), "Downloads", "Socle") : Path.of(f);
    }

    /** Place libre là où iront les ROM, ou -1. */
    static long free() {
        for (Path p = folder(); p != null; p = p.getParent()) {
            try {
                if (Files.isDirectory(p)) return Files.getFileStore(p).getUsableSpace();
            } catch (IOException e) {
                return -1;
            }
        }
        return -1;
    }

    /** Nom venu d'un serveur, rendu sûr pour Windows. */
    static String clean(String name) {
        String s = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").replaceAll("[. ]+$", "");
        if (s.length() > 180) s = s.substring(s.length() - 180);
        if (s.replace(".", "").replace("_", "").isEmpty()) s = "rom.bin";
        return s.toUpperCase(Locale.ROOT).matches("(CON|PRN|AUX|NUL|COM\\d|LPT\\d)(\\..*)?") ? "_" + s : s;
    }

    /** Premier nom libre : « rom.zip », « rom (2).zip »… */
    static Path vacant(Path dir, String name) {
        Path p = dir.resolve(name);
        int dot = name.lastIndexOf('.');
        if (dot <= 0) dot = name.length();
        for (int i = 2; Files.exists(p) || Files.exists(dir.resolve(p.getFileName() + ".part")); i++) {
            p = dir.resolve(name.substring(0, dot) + " (" + i + ")" + name.substring(dot));
        }
        return p;
    }

    /** Fichier d'un élément téléchargé, ou null s'il n'existe plus. */
    static File file(Job.Item i) {
        if (i.uri.isEmpty()) return null;
        File f = new File(i.uri);
        return f.isFile() ? f : null;
    }
}

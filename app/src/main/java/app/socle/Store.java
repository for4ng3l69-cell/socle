package app.socle;

import static app.socle.T.t;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.system.ErrnoException;
import android.system.Os;
import android.system.StructStatVfs;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Fichiers dans Download/Socle ou dans le dossier choisi, et mémoire du téléchargement en cours. */
final class Store {
    static final String FOLDER = "Socle";

    static void save(Context c, Job j) {
        c.getSharedPreferences("job", 0).edit().putString("job", j == null ? null : j.toJson()).apply();
    }

    static Job load(Context c) {
        String s = c.getSharedPreferences("job", 0).getString("job", null);
        return s == null ? null : Job.fromJson(s);
    }

    static boolean mustAskStorage(Context c) {
        return Build.VERSION.SDK_INT < 29 && c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED;
    }

    /** Place libre là où ira le prochain fichier, ou -1 si elle n'est pas lisible. */
    static long free(Context c) {
        String tree = Settings.folder(c);
        if (!tree.isEmpty()) {
            try (ParcelFileDescriptor d = c.getContentResolver().openFileDescriptor(root(Uri.parse(tree)), "r")) {
                StructStatVfs v = Os.fstatvfs(d.getFileDescriptor());
                return v.f_bavail * v.f_bsize;
            } catch (IOException | ErrnoException | RuntimeException e) {
                return -1;
            }
        }
        try {
            return new StatFs(Environment.getExternalStorageDirectory().getPath()).getAvailableBytes();
        } catch (IllegalArgumentException e) {
            return -1;
        }
    }

    private static Uri root(Uri tree) {
        return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
    }

    /** Vrai si le dossier de ce fichier est accessible : une carte ou une clé peut avoir été retirée. */
    static boolean reachable(Context c, String uri) {
        if (!uri.contains("/tree/")) return true;
        try (android.database.Cursor q = c.getContentResolver().query(root(Uri.parse(uri)),
                new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID}, null, null, null)) {
            return q != null && q.moveToFirst();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Nom lisible du dossier : « Download › Socle » ou « Carte › ROM ». */
    static String place(Context c, String uri) {
        if (!uri.contains("/tree/")) return "Download › " + FOLDER;
        String[] id = DocumentsContract.getTreeDocumentId(Uri.parse(uri)).split(":", 2);
        String base = id[0].equals("primary") ? t("Phone") : t("Card or USB drive");
        return id.length < 2 || id[1].isEmpty() ? base : base + " › " + id[1].replace("/", " › ");
    }

    static Uri create(Context c, String name) throws IOException {
        String tree = Settings.folder(c);
        if (!tree.isEmpty()) {
            Uri u = null;
            try {
                u = DocumentsContract.createDocument(c.getContentResolver(), root(Uri.parse(tree)),
                        name.endsWith(".zip") ? "application/zip" : "application/octet-stream", name);
            } catch (FileNotFoundException | RuntimeException ignored) {
                // Carte retirée ou accès repris par l'utilisateur.
            }
            if (u == null) throw new Engine.Fatal(t("The chosen folder isn't available. Plug the card back in, or choose another folder in Settings."));
            return u;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, name.endsWith(".zip") ? "application/zip" : "application/octet-stream");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri u = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (u == null) throw new IOException(t("Couldn't create the file"));
            return u;
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException(t("Couldn't create the folder"));
        int dot = name.lastIndexOf('.');
        File f = new File(dir, name);
        for (int i = 1; f.exists(); i++) f = new File(dir, name.substring(0, dot) + " (" + i + ")" + name.substring(dot));
        if (!f.createNewFile()) throw new IOException(t("Couldn't create the file"));
        return Uri.fromFile(f);
    }

    static ParcelFileDescriptor open(Context c, Uri u) throws FileNotFoundException {
        if ("file".equals(u.getScheme())) {
            File f = new File(u.getPath());
            if (!f.exists()) throw new FileNotFoundException();
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_WRITE);
        }
        ParcelFileDescriptor d = c.getContentResolver().openFileDescriptor(u, "rw");
        if (d == null) throw new FileNotFoundException();
        return d;
    }

    /** Un fichier « en attente » est supprimé par Android après 7 jours ; chaque reprise relance ce délai. */
    static void pending(Context c, Uri u, boolean pending) {
        if (!"content".equals(u.getScheme()) || !MediaStore.AUTHORITY.equals(u.getAuthority())) return;
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.IS_PENDING, pending ? 1 : 0);
        c.getContentResolver().update(u, v, null, null);
    }

    static void delete(Context c, String uri) {
        if (uri.isEmpty()) return;
        Uri u = Uri.parse(uri);
        ContentResolver r = c.getContentResolver();
        try {
            if ("file".equals(u.getScheme())) new File(u.getPath()).delete();
            else if (uri.contains("/tree/")) DocumentsContract.deleteDocument(r, u);
            else r.delete(u, null, null);
        } catch (FileNotFoundException | RuntimeException ignored) {
            // Déjà supprimé par l'utilisateur.
        }
    }
}

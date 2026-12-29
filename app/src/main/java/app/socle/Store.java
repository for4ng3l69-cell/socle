package app.socle;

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
import android.provider.MediaStore;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Fichiers dans Téléchargements/Socle et mémoire du téléchargement en cours. */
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

    static long free() {
        try {
            return new StatFs(Environment.getExternalStorageDirectory().getPath()).getAvailableBytes();
        } catch (IllegalArgumentException e) {
            return -1;
        }
    }

    static Uri create(Context c, String name) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, name.endsWith(".zip") ? "application/zip" : "application/octet-stream");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri u = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (u == null) throw new IOException("Impossible de créer le fichier");
            return u;
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Impossible de créer le dossier");
        int dot = name.lastIndexOf('.');
        File f = new File(dir, name);
        for (int i = 1; f.exists(); i++) f = new File(dir, name.substring(0, dot) + " (" + i + ")" + name.substring(dot));
        if (!f.createNewFile()) throw new IOException("Impossible de créer le fichier");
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
        if (!"content".equals(u.getScheme())) return;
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
            else r.delete(u, null, null);
        } catch (RuntimeException ignored) {
            // Déjà supprimé par l'utilisateur.
        }
    }
}

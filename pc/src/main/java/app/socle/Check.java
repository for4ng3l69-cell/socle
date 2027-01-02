package app.socle;

import static app.socle.T.t;

import java.awt.FileDialog;
import java.awt.datatransfer.DataFlavor;
import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.StandardOpenOption;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.TransferHandler;

/** Contrôle d'un fichier déjà présent sur l'ordinateur. */
final class Check extends JComponent {
    private final Pc app;
    private final Kit.Stack page = Pc.column();
    private final Liquid phone = new Liquid(130, 240);
    private final Kit.Field sum;
    private final Kit.Words title, text;
    private final Kit.Btn choose;
    private volatile int run;

    Check(Pc app) {
        this.app = app;
        add(new Kit.Scroll(page));
        page.add(Pc.head(t("Check a file"), null), 0);
        page.add(new Kit.Words(t("See whether a ROM on this computer is complete and undamaged."), Look.font(15), Look.muted), 4);
        phone.rest(.3f);
        page.add(phone, 30);
        title = page.add(new Kit.Words(t("Drop a file here"), Look.bold(24), Look.ink).center(), 20);
        text = page.add(new Kit.Words(t("or choose it below"), Look.font(15), Look.muted).center(), 4);
        sum = page.add(new Kit.Field(t("Expected checksum (optional)"), null), 24);
        choose = page.add(new Kit.Btn(t("Choose a file"), Kit.MAIN, this::pick), 12);
        setTransferHandler(new TransferHandler() {
            @Override public boolean canImport(TransferSupport s) { return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor); }
            @Override public boolean importData(TransferSupport s) {
                try {
                    List<?> l = (List<?>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    if (l.isEmpty() || !((File) l.get(0)).isFile()) return false;
                    check((File) l.get(0));
                    return true;
                } catch (IOException | java.awt.datatransfer.UnsupportedFlavorException e) {
                    return false;
                }
            }
        });
    }

    @Override public void doLayout() { getComponent(0).setBounds(0, 0, getWidth(), getHeight()); }
    @Override public void removeNotify() { run++; super.removeNotify(); }

    private void pick() {
        FileDialog d = new FileDialog(app, t("Choose a file"), FileDialog.LOAD);
        if (java.nio.file.Files.isDirectory(Disk.folder())) d.setDirectory(Disk.folder().toString());
        d.setVisible(true);
        if (d.getFile() != null) check(new File(d.getDirectory(), d.getFile()));
    }

    void check(File f) {
        int token = ++run;
        long size = Math.max(1, f.length());
        phone.rest(0);
        phone.scan(true);
        choose.setEnabled(false);
        title.say(t("Verifying"), Look.ink);
        text.say(f.getName(), Look.muted);
        String want = sum.getText();
        app.ask(() -> {
            try (FileChannel c = FileChannel.open(f.toPath(), StandardOpenOption.READ)) {
                return Verify.inspect(c, f.getName(), want, new Engine.Progress() {
                    private long last;
                    @Override public void at(long o) {
                        if (System.nanoTime() - last < 100_000_000) return;
                        last = System.nanoTime();
                        java.awt.EventQueue.invokeLater(() -> { if (token == run) text.say(f.getName() + " · " + Text.percent(Math.min(1, o / (float) size)), Look.muted); });
                    }
                    @Override public boolean stopped() { return token != run; }
                });
            }
        }, (r, e) -> {
            if (token != run) return;
            run++;
            choose.setEnabled(true);
            phone.scan(false);
            if (r == null) {
                phone.rest(.3f);
                title.say(t("Couldn't read the file"), Look.warn);
                text.say(f.getName(), Look.muted);
                return;
            }
            if (r.verdict == Verify.OK) phone.finish(true); else phone.rest(.1f);
            title.say(r.verdict == Verify.OK ? t("The file is good") : r.verdict == Verify.BAD ? t("Don't use this file") : t("Nothing to compare with"), r.verdict == Verify.BAD ? Look.warn : Look.ink);
            text.say(f.getName() + "\n" + r.why + "\n\nMD5 " + r.md5 + "\nSHA-256 " + r.sha256, Look.muted);
            page.again();
        });
    }
}

package app.socle;

import static app.socle.T.t;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.swing.JComponent;
import javax.swing.Timer;

/** Téléchargements en cours, en attente et terminés. */
final class Downs extends JComponent {
    private final Pc app;
    private final Kit.Stack page = Pc.column();
    private final Timer clock = new Timer(250, e -> tick());
    /** Met à jour une carte ; faux si son état a changé et qu'il faut la refaire. */
    private final List<BooleanSupplier> live = new ArrayList<>();
    private Job party;

    Downs(Pc app) {
        this.app = app;
        add(new Kit.Scroll(page));
        fill();
    }

    @Override public void doLayout() { getComponent(0).setBounds(0, 0, getWidth(), getHeight()); }
    @Override public void addNotify() { super.addNotify(); clock.start(); }
    @Override public void removeNotify() { clock.stop(); super.removeNotify(); }

    void ended(Job j, boolean ok) {
        if (ok) party = j;
        fill();
        party = null;
    }

    private void tick() {
        for (BooleanSupplier b : live) if (!b.getAsBoolean()) { fill(); return; }
    }

    private void fill() {
        live.clear();
        page.clear();
        page.add(Pc.head(t("Downloads"), null), 0);
        if (Downloads.jobs.isEmpty()) {
            Liquid l = new Liquid(120, 220);
            l.rest(.12f);
            page.add(l, 60);
            page.add(new Kit.Words(t("No downloads yet"), Look.bold(22), Look.ink).center(), 20);
            page.add(new Kit.Words(t("ROMs you download appear here, with their progress and their installation guide."), Look.font(15), Look.muted).center(), 6);
            page.add(new Kit.Btn(t("Find a ROM"), Kit.SOFT, () -> app.show(Pc.HOME)), 20);
            page.again();
            return;
        }
        Job now = Downloads.active();
        if (now == null && party != null) now = party;
        if (now == null) for (Job j : Downloads.jobs) if (j.state == Job.PAUSED || j.state == Job.FAILED) { now = j; break; }
        if (now != null) big(now);
        List<Job> wait = new ArrayList<>(), done = new ArrayList<>();
        for (Job j : Downloads.jobs) if (j != now) (j.state == Job.DONE ? done : wait).add(j);
        if (!wait.isEmpty()) {
            page.add(new Kit.Words(t("Up next"), Look.font(14), Look.muted), 28);
            for (Job j : wait) small(j);
        }
        if (!done.isEmpty()) {
            page.add(new Kit.Words(t("My ROMs"), Look.font(14), Look.muted), 28);
            for (Job j : done) small(j);
        }
        page.again();
    }

    private void big(Job j) {
        int state = j.state;
        boolean done = state == Job.DONE, run = state == Job.RUNNING || state == Job.CHECKING;
        Liquid l = new Liquid(150, 290);
        if (done) l.finish(true); else l.set(j.progress(), run);
        l.scan(state == Job.CHECKING);
        Kit.Stack s = new Kit.Stack();
        Kit.Words percent = s.add(new Kit.Words(done ? t("ROM ready") : Text.percent(j.progress()), Look.bold(done ? 34 : 52), Look.ink), 0);
        s.add(new Kit.Words(j.device, Look.semi(18), Look.ink), 2);
        s.add(new Kit.Words(j.label, Look.font(15), Look.muted), 0);
        Kit.Words status = s.add(new Kit.Words(status(j), Look.font(15), state == Job.FAILED ? Look.warn : Look.muted), 12);
        if (done) {
            s.add(new Kit.Btn(t("How to install"), Kit.MAIN, () -> app.guide(j)), 18);
            s.add(new Kit.Btn(t("Open the folder"), Kit.LINK, () -> folder(j)), 6);
        } else {
            s.add(new Kit.Side(10, true, new Kit.Btn(run ? t("Pause") : state == Job.FAILED ? t("Try again") : t("Resume"), Kit.MAIN, () -> {
                if (run) Downloads.pause(j); else Downloads.resume(j);
                fill();
            }), new Kit.Btn(t("Cancel"), Kit.SOFT, () -> cancel(j))), 18);
            live.add(() -> {
                if (j.state != state) return false;
                percent.say(Text.percent(j.progress()), Look.ink);
                status.say(status(j), state == Job.FAILED ? Look.warn : Look.muted);
                l.set(j.progress(), run);
                return true;
            });
        }
        Kit.Stack card = new Kit.Stack().card().pad(28, 30, 28);
        card.add(new Kit.Side(36, false, s, l), 0);
        page.add(card, 22);
    }

    private static String status(Job j) {
        switch (j.state) {
            case Job.RUNNING: return Text.size(j.received()) + " / " + Text.size(j.total()) + "\n" + (j.speed > 0 ? Text.size(j.speed) + "/s · " : "") + Text.left(j);
            case Job.CHECKING: {
                long size = j.index < j.items.size() ? j.items.get(j.index).size : 0;
                return t("Verifying the file") + (size == 0 ? "" : " · " + Text.percent(Math.min(1, j.checked / (float) size)));
            }
            case Job.PAUSED: return t("Paused") + " · " + Text.size(j.received()) + " / " + Text.size(j.total());
            case Job.FAILED: return j.error;
            case Job.SCHEDULED: return t("Waiting for its turn");
            default: return t("File complete and verified");
        }
    }

    private void small(Job j) {
        int state = j.state;
        Kit.Stack words = new Kit.Stack();
        words.add(new Kit.Words(j.device + " · " + j.label, Look.semi(15), Look.ink), 0);
        boolean gone = state == Job.DONE && Disk.file(j.items.get(0)) == null;
        words.add(new Kit.Words(state == Job.DONE ? gone ? t("The file was moved or deleted") : Text.size(j.total()) + " · " + name(j) : status(j), Look.font(13), Look.muted), 2);
        List<JComponent> row = new ArrayList<>(List.of(words));
        if (state == Job.DONE) {
            if (!gone) row.add(new Kit.Btn(t("Open the folder"), Kit.LINK, () -> folder(j)));
            row.add(new Kit.Btn(t("How to install"), Kit.LINK, () -> app.guide(j)));
        } else if (state != Job.SCHEDULED || Downloads.active() == null) {
            row.add(new Kit.Btn(t("Resume"), Kit.LINK, () -> { Downloads.resume(j); fill(); }));
        }
        row.add(new Kit.Dot(Icon.CLOSE, t("Delete"), () -> cancel(j)));
        Kit.Stack card = new Kit.Stack().card().pad(12, 18, 12);
        card.add(new Kit.Side(2, false, row.toArray(new JComponent[0])), 0);
        page.add(card, 10);
        live.add(() -> j.state == state);
    }

    private static String name(Job j) {
        File f = Disk.file(j.items.get(0));
        return f == null ? j.items.get(0).name : f.getName();
    }

    private void folder(Job j) {
        File f = Disk.file(j.items.get(0));
        app.open(f == null ? Disk.folder().toFile() : f);
    }

    private void cancel(Job j) {
        boolean any = false;
        for (Job.Item i : j.items) any |= Disk.file(i) != null;
        if (!any) { Downloads.remove(j, false); fill(); return; }
        app.confirm(j.state == Job.DONE ? t("Delete this ROM?") : t("Cancel this download?"), t("The file will be deleted from this computer."), t("Keep"), t("Delete"), () -> { Downloads.remove(j, true); fill(); });
    }
}

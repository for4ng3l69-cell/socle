package app.volet;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Runs in the process Shizuku starts with the shell's rights. Only Volet holds its binder. */
public class ShellService extends IShell.Stub {

    @Override public void destroy() { System.exit(0); }

    @Override public String exec(String[] command) {
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            p.getOutputStream().close();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = p.getInputStream()) {
                byte[] buf = new byte[4096];
                // Reads to the end so the command never blocks, but keeps only what a binder call can carry.
                for (int n; (n = in.read(buf)) > 0; ) if (out.size() < 100_000) out.write(buf, 0, n);
            }
            return p.waitFor() + "\n" + out.toString("UTF-8");
        } catch (Exception e) {
            return "-1\n" + e.getMessage();
        }
    }
}

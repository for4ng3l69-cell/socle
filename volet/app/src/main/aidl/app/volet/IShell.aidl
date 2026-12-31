package app.volet;

interface IShell {
    // Shizuku calls this fixed transaction to stop the process.
    void destroy() = 16777114;
    /** Runs one command; returns its exit code, a line break, then its output. */
    String exec(in String[] command) = 1;
    /** Keeps the phone's own panel shut, until told otherwise or until this process ends. */
    boolean holdShade(boolean hold) = 2;
}

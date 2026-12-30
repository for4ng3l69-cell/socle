package app.volet;

interface IShell {
    // Shizuku calls this fixed transaction to stop the process.
    void destroy() = 16777114;
    /** Runs one command; returns its exit code, a line break, then its output. */
    String exec(in String[] command) = 1;
}

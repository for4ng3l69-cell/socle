package app.volet;

interface IShell {
    // Shizuku calls this fixed transaction to stop the process.
    void destroy() = 16777114;
    /** Runs one command; returns its exit code, a line break, then its output. */
    String exec(in String[] command) = 1;
    /** Keeps the phone's own panel shut, until told otherwise or until this process ends. */
    boolean holdShade(boolean hold) = 2;
    /** Types a code on the phone's own lock screen, and only there. False if it couldn't. */
    boolean unlock(String digits) = 3;
    /** After a refusal: the phone's own keys only listen again once closed and opened. */
    void reopen() = 4;
    /** Draws a pattern on the phone's own lock screen: x then y of each dot, on the screen. False if it couldn't. */
    boolean draw(in float[] dots) = 5;
}

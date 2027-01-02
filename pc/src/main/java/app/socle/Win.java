package app.socle;

/** Ce que Java ne sait pas demander à Windows. Le lanceur Socle.exe fournit ces fonctions. */
final class Win {
    private static final boolean ON = "1".equals(System.getProperty("socle.exe"));

    private Win() { }

    /** Un appareil par ligne : « VID \t nom \t autre nom… ». */
    private static native String[] usb0();
    private static native void awake0(boolean on);
    private static native void dark0(boolean on);
    private static native boolean motion0();

    static boolean here() { return ON; }
    static String[] usb() { return ON ? usb0() : new String[0]; }
    /** Empêche la mise en veille pendant un téléchargement. */
    static void awake(boolean on) { if (ON) awake0(on); }
    /** Barre de titre sombre ou claire. */
    static void dark(boolean on) { if (ON) dark0(on); }
    /** Faux si les animations sont coupées dans Windows. */
    static boolean motion() { return !ON || motion0(); }
}

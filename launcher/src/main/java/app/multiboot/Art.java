package app.multiboot;

/** Petits dessins en caractères pour fastfetch, assez étroits pour un téléphone. */
final class Art {
    static String[] of(Distro d) {
        switch (d) {
            case UBUNTU: return new String[]{"", "     _  ", " ---(_) ", "(_)   \\ ", " |     |", " ---(_)/", "", ""};
            case ARCH: return new String[]{"", "    /\\    ", "   /  \\   ", "  /\\   \\  ", " /  __  \\ ", "/  (  )  \\", "\\_/    \\_/", ""};
            case KALI: return new String[]{"", "____,     ", "  ``-.\\_  ", "  .--.. \\ ", "      `\\ |", "        \\|", "         `", ""};
            case DEBIAN: return new String[]{"", "  _____  ", " /  __ \\ ", "|  /    |", "|  \\___- ", " -_      ", "   --_   ", ""};
            case FEDORA: return new String[]{"", "    ___  ", "   / __| ", " __| |_  ", "|__   _| ", " __| |   ", "|___/    ", ""};
            default: return new String[]{"", " _        ", "| |  ___  ", "| | |_|_| ", "| | | | | ", "| \\_____/ ", "\\________/", ""};
        }
    }
}

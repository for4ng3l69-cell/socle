package app.multiboot;

/** Un système au choix : sa disposition, ses couleurs, son invite de terminal. */
enum Distro {
    UBUNTU("ubuntu", "Ubuntu", R.string.d_ubuntu, Layout.GNOME_SIDE, "GNOME", R.font.ubuntu,
            0xFFE95420, 0xFF1D1D1D, 0xF2241F23, 0xFF300A24, 0xFF8AE234, 0xFF729FCF, "apt install", "apt remove"),
    ARCH("arch", "Arch Linux", R.string.d_arch, Layout.TILING, "Hyprland", R.font.mono,
            0xFF1793D1, 0xE60F1218, 0xF2141820, 0xF2101319, 0xFF1793D1, 0xFFC5CBD6, "pacman -S", "pacman -R"),
    KALI("kali", "Kali Linux", R.string.d_kali, Layout.XFCE, "Xfce", R.font.cantarell,
            0xFF367BF0, 0xF2171A21, 0xFA1F232C, 0xFF1A1D24, 0xFF367BF0, 0xFF49AEE6, "apt install", "apt remove"),
    DEBIAN("debian", "Debian", R.string.d_debian, Layout.PLASMA, "Plasma", 0,
            0xFFD70A53, 0xF2272A2F, 0xFA2A2E32, 0xFF1F2226, 0xFF1CDC9A, 0xFF6CB2EB, "apt install", "apt remove"),
    FEDORA("fedora", "Fedora", R.string.d_fedora, Layout.GNOME_DASH, "GNOME", R.font.cantarell,
            0xFF51A2DA, 0xFF000000, 0xF21E1E24, 0xFF1E1E1E, 0xFFDDDDDD, 0xFFDDDDDD, "dnf install", "dnf remove"),
    MINT("mint", "Linux Mint", R.string.d_mint, Layout.CINNAMON, "Cinnamon", R.font.ubuntu,
            0xFF7FB347, 0xFA2B2B2B, 0xFA303030, 0xFF2B2B2B, 0xFF9ADB4F, 0xFF729FCF, "apt install", "apt remove");

    enum Layout { GNOME_SIDE, GNOME_DASH, TILING, XFCE, PLASMA, CINNAMON }

    final String id, label, desktop, install, remove;
    final int about, font, accent, panel, surface, termBg, promptUser, promptPath;
    final Layout layout;

    Distro(String id, String label, int about, Layout layout, String desktop, int font, int accent, int panel,
           int surface, int termBg, int promptUser, int promptPath, String install, String remove) {
        this.id = id; this.label = label; this.about = about; this.layout = layout; this.desktop = desktop;
        this.font = font; this.accent = accent; this.panel = panel; this.surface = surface; this.termBg = termBg;
        this.promptUser = promptUser; this.promptPath = promptPath; this.install = install; this.remove = remove;
    }

    static Distro of(String id) {
        for (Distro d : values()) if (d.id.equals(id)) return d;
        return null;
    }

    /** L'invite telle que la distribution l'écrit par défaut, en trois morceaux : utilisateur, dossier, fin. */
    String[] prompt(String path) {
        switch (this) {
            case KALI: return new String[]{"┌──(kali㉿phone)", "-[" + path + "]", "\n└─$ "};
            case ARCH: case FEDORA: {
                String last = path.equals("/") || path.equals("~") ? path : path.substring(path.lastIndexOf('/') + 1);
                return new String[]{"[user@" + id, " " + last + "]", "$ "};
            }
            default: return new String[]{"user@" + id + ":", path, "$ "};
        }
    }
}

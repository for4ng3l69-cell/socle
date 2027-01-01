package app.maree;

/** Ambiances : un geste change le fond, les icônes, les animations et l'horloge. Certaines posent aussi leurs cartes ; les applis gardent alors leur ordre. */
final class Moods {
    /** Fond d'écran, puis réglages. */
    private static final Object[][] ALL = {
            {"Crépuscule", "Dusk", 11, "open 11 effect 2 enter 1 shape 0 radius 58 iconStyle 4 clock 6 dockStyle 4 dockAlpha 10 folderAlpha 16 dark 2 bounce 50 speed 100 indicator 3 labelColor 1 labels 0 cols 4 rows 6 dock 3", 0xFFE8862E, "battery dial date"},
            {"Pétales", "Petals", 12, "open 11 effect 2 enter 3 shape 0 radius 58 iconStyle 4 clock 6 dockStyle 4 dockAlpha 12 folderAlpha 16 dark 2 bounce 60 speed 100 indicator 3 labelColor 1 labels 0 cols 4 rows 6 dock 4", 0xFFB46AD8, "dial square date"},
            {"Fusion", "Molten", 13, "open 11 effect 4 enter 1 shape 0 radius 58 iconStyle 2 clock 6 dockStyle 4 dockAlpha 16 folderAlpha 20 dark 2 bounce 50 speed 100 indicator 3 labelColor 1 labels 0 cols 4 rows 6 dock 4", 0xFFF4501C, "date battery dial"},
            {"Marée", "Tide", 0, "open 1 effect 1 enter 1 shape 0 radius 58 iconStyle 0 clock 4 dockStyle 1 dockAlpha 22 folderAlpha 28 dark 0 bounce 50 speed 100 indicator 0 labelColor 0", 0xFF0B8A83},
            {"Néon", "Neon", 6, "open 9 effect 2 enter 3 shape 5 radius 58 iconStyle 1 clock 1 dockStyle 1 dockAlpha 14 folderAlpha 16 dark 2 bounce 70 speed 115 indicator 1 labelColor 3", 0xFFFF3DA5},
            {"Bonbon", "Candy", 3, "open 8 effect 3 enter 3 shape 4 radius 80 iconStyle 0 clock 1 dockStyle 1 dockAlpha 45 folderAlpha 50 dark 1 bounce 100 speed 95 indicator 0 labelColor 2", 0xFF7A5AE0},
            {"Verre", "Glass", 1, "open 0 effect 4 enter 1 shape 2 radius 58 iconStyle 2 clock 0 dockStyle 1 dockAlpha 30 folderAlpha 30 dark 0 bounce 35 speed 100 indicator 0 labelColor 1", 0xFFD6457F},
            {"Aurore", "Aurora", 7, "open 10 effect 7 enter 2 shape 1 radius 58 iconStyle 1 clock 2 dockStyle 0 dockAlpha 22 folderAlpha 20 dark 2 bounce 45 speed 90 indicator 1 labelColor 0", 0xFF3D9A50},
            {"Encre", "Ink", 5, "open 8 effect 5 enter 1 shape 0 radius 40 iconStyle 3 clock 0 dockStyle 0 dockAlpha 10 folderAlpha 12 dark 2 bounce 20 speed 110 indicator 1 labelColor 1", 0xFF5B6770},
            {"Braise", "Ember", 17, "open 11 effect 4 enter 3 shape 0 radius 58 iconStyle 0 clock 5 dockStyle 1 dockAlpha 16 folderAlpha 16 dark 2 bounce 60 speed 100 indicator 0 labelColor 1", 0xFFE5603B},
            {"Minuit", "Midnight", 15, "open 11 effect 2 enter 1 shape 0 radius 58 iconStyle 2 clock 6 dockStyle 1 dockAlpha 12 folderAlpha 14 dark 2 bounce 45 speed 105 indicator 1 labelColor 1", 0xFF2F6FED},
            {"Argent", "Silver", 16, "open 11 effect 1 enter 2 shape 0 radius 62 iconStyle 0 clock 5 dockStyle 1 dockAlpha 26 folderAlpha 26 dark 2 bounce 50 speed 100 indicator 3 labelColor 1 labels 0 cols 4 rows 6 dock 4", 0xFF5B6770, "day square"}};

    private Moods() { }

    static int count() { return ALL.length; }

    static String name(int n) { return Ui.t((String) ALL[n][0], (String) ALL[n][1]); }

    static int wall(int n) { return (int) ALL[n][2]; }

    /** Les cartes à poser en haut de la première page, ou rien. */
    static String[] cards(int n) { return ALL[n].length > 5 ? ((String) ALL[n][5]).split(" ") : new String[0]; }

    static void dress(int n) {
        Prefs.set("labels", 1);
        for (String s : ((String) ALL[n][3]).replaceAll("([a-zA-Z]+) (\\d+) ?", "$1=$2;").split(";")) Prefs.set(s.split("=")[0], Integer.parseInt(s.split("=")[1]));
        Prefs.set("accent", (int) ALL[n][4]);
    }
}

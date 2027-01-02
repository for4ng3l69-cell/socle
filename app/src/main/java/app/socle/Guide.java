package app.socle;

import static app.socle.T.t;

import java.util.ArrayList;
import java.util.List;

/** Étapes d'installation, selon la marque et le type de fichier. */
final class Guide {
    static final String ODIN = "odin", MIUI = "miui", MIFLASH = "miflash", PIXEL = "pixel", NOTHING = "nothing",
            CUSTOM = "custom", GRAPHENE = "graphene", TWRP = "twrp-";

    static final int SAVE = 0, COMPUTER = 1, UNLOCK = 2, KEYS = 3, FLASH = 4, PHONE = 5, WAIT = 6, FILE = 7;

    /** Vrai si l'appli tourne sur l'ordinateur qui fera l'installation. */
    static boolean onComputer;

    static final class Step {
        final int icon;
        final String title, text;
        /** Mise en garde à lire avant de faire l'étape, ou vide. */
        final String warn;
        Step(int icon, String title, String text, String warn) {
            this.icon = icon;
            this.title = title;
            this.text = text;
            this.warn = warn;
        }
    }

    static String forOfficial(String brand, boolean computer) {
        switch (brand) {
            case "G": return PIXEL;
            case "N": return NOTHING;
            case "X": return computer ? MIFLASH : MIUI;
            default: return ODIN;
        }
    }

    /**
     * @param boot     touches du mode d'installation, codées comme dans extras.tsv, ou vide
     * @param recovery touches du recovery, ou vide
     * @param file     nom du fichier téléchargé
     */
    static List<Step> steps(String guide, String brand, String boot, String recovery, String file) {
        List<Step> s = new ArrayList<>();
        boolean samsung = brand.equals("S");
        String on = press(boot.isEmpty() ? samsung ? "Volume Up + Volume Down|u" : "Volume Down + Power" : boot);
        String rec = recovery.isEmpty() ? t("Look up the recovery keys for your exact model first.") : press(recovery);
        if (guide.equals(MIUI)) {
            backup(s, "");
            transfer(s, file);
            add(s, WAIT, t("Charge the phone"), t("Keep the battery above 60% so it doesn't turn off halfway through."), "");
            add(s, PHONE, t("Turn on the hidden option"), t("Open Settings › About phone, tap the system version, then tap the big logo 10 times until a message appears."), "");
            add(s, FILE, t("Choose the file"), t("Tap the ⋮ menu at the top, then “Choose update package”. Pick this file:") + "\n" + file, t("The model and region must be the same as your phone's. Otherwise, don't continue."));
            add(s, WAIT, t("Let it restart"), t("The first start can take 10 minutes. Don't press anything."), "");
            return s;
        }
        if (guide.equals(NOTHING)) {
            backup(s, "");
            transfer(s, file);
            add(s, PHONE, t("Open the offline updater"), t("Open the Phone app and dial *#*#682#*#*. The update tool opens by itself."), "");
            add(s, FILE, t("Choose the file"), t("Tap Browse and pick this file:") + "\n" + file, t("Only install a version newer than yours: going back is blocked, or erases the phone."));
            add(s, FLASH, t("Start the update"), t("Tap “Directly Apply OTA”. The phone checks the file itself before installing it."), "");
            add(s, WAIT, t("Restart"), t("Tap Reboot when asked. The first start can take 10 minutes."), "");
            return s;
        }
        if (guide.equals(ODIN)) {
            backup(s, t("Also note your Google and Samsung passwords: the phone may ask for them after the installation."));
            if (onComputer) add(s, COMPUTER, t("Prepare the computer"), t("Install the Samsung USB driver and Odin. Once the ROM is downloaded, unzip it with the button at the top of this page: you get files starting with BL, AP, CP, CSC and HOME_CSC."), t("Samsung doesn't publish Odin: be careful where you download it."));
            else add(s, COMPUTER, t("Prepare a Windows computer"), t("Install the Samsung USB driver and Odin. Copy the ROM to the computer and unzip it: you get files starting with BL, AP, CP, CSC and HOME_CSC."), "");
            add(s, KEYS, t("Put the phone in Download mode"), on + " " + t("On the blue screen, press Volume Up to continue."), "");
            add(s, FILE, t("Fill in Odin"), t("Put each file in the slot with the same name: BL, AP, CP. In the CSC slot, HOME_CSC keeps your data and CSC erases everything."), t("Leave “Re-Partition” unticked."));
            add(s, FLASH, t("Press Start"), t("Wait for the green PASS! message. It takes 5 to 15 minutes."), t("Don't unplug the cable while Odin is working."));
            add(s, WAIT, t("Let it start"), t("The first start can take 10 minutes. Don't press anything."), "");
            return s;
        }
        if (guide.equals(MIFLASH)) {
            backup(s, t("This method erases everything on the phone."));
            unlock(s, brand);
            if (onComputer) add(s, COMPUTER, t("Prepare the computer"), t("Install Mi Flash. Once the ROM is downloaded, unzip it with the button at the top of this page. The folder's path must not contain spaces: if it does, move the folder to C:\\rom."), "");
            else add(s, COMPUTER, t("Prepare a Windows computer"), t("Install Mi Flash. Copy the ROM to the computer and extract it into a folder with a short name, without spaces."), "");
            add(s, KEYS, t("Put the phone in Fastboot mode"), on, "");
            add(s, FILE, t("Fill in Mi Flash"), t("Tap Select, choose the extracted folder, then Refresh. Your phone appears in the list."), t("At the bottom, choose “clean all”, not “clean all and lock”: locking with a ROM from another region bricks the phone."));
            add(s, FLASH, t("Press Flash"), t("Wait for the green “success” line. It takes 5 to 10 minutes."), t("Don't unplug the cable while it's working."));
            add(s, WAIT, t("Let it start"), t("The first start can take 10 minutes. Don't press anything."), "");
            return s;
        }
        if (guide.equals(PIXEL)) {
            backup(s, t("Unlocking erases everything on the phone."));
            tools(s);
            unlock(s, brand);
            add(s, KEYS, t("Put the phone in Fastboot mode"), on, "");
            add(s, FLASH, t("Install the ROM"), t("Unzip the ROM on the computer, then run flash-all.bat on Windows, or flash-all.sh on Mac and Linux."), t("Don't unplug the cable while it's working."));
            add(s, WAIT, t("Let it start"), t("The first start can take 10 minutes. Don't press anything."), "");
            return s;
        }
        if (guide.equals(GRAPHENE)) {
            backup(s, t("Installing GrapheneOS erases everything on the phone."));
            add(s, COMPUTER, t("Use the web installer"), t("GrapheneOS recommends its web installer, on a computer with Chrome or Edge. The button below opens it. It can also use the file you downloaded."), t("A Pixel bought from a carrier may refuse to unlock."));
            add(s, UNLOCK, t("Allow unlocking"), t("Open Settings › About phone and tap the build number 7 times. Then turn on System › Developer options › OEM unlocking."), "");
            add(s, KEYS, t("Put the phone in Fastboot mode"), on, "");
            add(s, FLASH, t("Follow the installer"), t("It unlocks the phone, installs GrapheneOS, then locks it again. Don't skip the last step: it protects the phone."), t("Don't unplug the cable while it's working."));
            add(s, WAIT, t("Let it start"), t("The first start can take 10 minutes. Don't press anything."), "");
            return s;
        }
        if (guide.startsWith(TWRP)) {
            String how = guide.substring(TWRP.length());
            backup(s, samsung ? t("Unlocking erases everything and permanently disables Samsung Knox (Samsung Pay, Secure Folder).") : t("Unlocking erases everything on the phone."));
            unlock(s, brand);
            if (how.startsWith("o")) {
                if (how.endsWith("r")) add(s, FILE, t("Read the TWRP page first"), t("On this model, TWRP advises rooting with Magisk before installing it. The button below opens its page."), t("Installing TWRP alone can stop this phone from starting."));
                if (onComputer) add(s, COMPUTER, t("Prepare the computer"), t("Install the Samsung USB driver and Odin. You will use this file:") + "\n" + file, t("Samsung doesn't publish Odin: be careful where you download it."));
                else add(s, COMPUTER, t("Prepare a Windows computer"), t("Install the Samsung USB driver and Odin, then copy this file to the computer:") + "\n" + file, "");
                add(s, KEYS, t("Put the phone in Download mode"), on + " " + t("On the blue screen, press Volume Up to continue."), "");
                add(s, FLASH, t("Install with Odin"), t("Put the file in the AP slot. In Options, untick “Auto Reboot”, then press Start and wait for PASS!"), "");
                add(s, KEYS, t("Start TWRP right away"), rec, t("If Android starts first, it replaces TWRP and you have to install it again."));
                return s;
            }
            if (how.startsWith("x")) {
                add(s, FILE, t("Follow the TWRP page"), t("This model needs a special method. The button below opens its page."), t("Don't try the method of another phone."));
                return s;
            }
            tools(s);
            add(s, FILE, t("Copy the file"), t("Put this file in the tools folder and rename it twrp.img:") + "\n" + file, "");
            add(s, KEYS, t("Put the phone in Fastboot mode"), on, "");
            if (how.startsWith("b")) {
                add(s, FLASH, t("Start TWRP"), t("On the computer, type: %s", "fastboot boot twrp.img"), t("Don't use “fastboot flash” on this model."));
                add(s, PHONE, t("Install it for good"), t("In TWRP, open Advanced › Flash Current TWRP."), "");
            } else {
                add(s, FLASH, t("Install TWRP"), t("On the computer, type: %s", "fastboot flash recovery twrp.img"), "");
                add(s, KEYS, t("Start TWRP right away"), rec, t("If Android starts first, it replaces TWRP and you have to install it again."));
            }
            return s;
        }
        backup(s, samsung ? t("Unlocking erases everything and permanently disables Samsung Knox (Samsung Pay, Secure Folder).") : t("Unlocking erases everything on the phone."));
        add(s, FILE, t("Read the guide for your model"), t("The button below opens the project's page. It says which official version the phone must have first, and lists the exceptions."), "");
        unlock(s, brand);
        tools(s);
        add(s, KEYS, t("Install the recovery"), t("The guide for your model says which recovery to use and how.") + " " + on, "");
        add(s, KEYS, t("Start the recovery"), rec, "");
        add(s, FLASH, t("Erase, then install"), t("In the recovery, choose Factory reset › Format data. Then choose Apply update › Apply from ADB, and on the computer type: %s", "adb sideload " + file), "");
        add(s, WAIT, t("Restart"), t("The first start can take 10 minutes. Google apps, if you want them, must be installed before this restart."), "");
        return s;
    }

    /** « Volume Down + Power|m » → une phrase. */
    static String press(String code) {
        int bar = code.indexOf('|');
        String flags = bar < 0 ? "" : code.substring(bar + 1);
        StringBuilder k = new StringBuilder();
        for (String key : (bar < 0 ? code : code.substring(0, bar)).split(" \\+ ")) k.append(k.length() == 0 ? "" : " + ").append(t(key));
        String s = flags.contains("r") ? t("Restart the phone, with the USB cable plugged into the computer, and immediately hold %s.", k)
                : flags.contains("u") ? t("Turn the phone off, hold %s and plug the USB cable into the computer.", k)
                : t("Turn the phone off, then hold %s.", k);
        return flags.contains("m") ? s + " " + t("Then choose Recovery with the volume keys.") : s;
    }

    private static void backup(List<Step> s, String warn) {
        add(s, SAVE, t("Back up your data"), t("Photos, contacts, messages, two-factor codes: copy what matters to a computer or an online account."), warn);
    }

    private static void transfer(List<Step> s, String file) {
        if (onComputer) add(s, COMPUTER, t("Copy the ROM to the phone"), t("Plug the phone in with a USB cable and choose “File transfer” on it. Then copy this file to its Download folder:") + "\n" + file, "");
    }

    private static void tools(List<Step> s) {
        add(s, COMPUTER, t("Prepare a computer"), t("Download Google's “platform-tools”, which contain adb and fastboot, and unzip them."), "");
    }

    private static void unlock(List<Step> s, String brand) {
        String dev = t("Open Settings › About phone and tap the build number 7 times. Then turn on System › Developer options › OEM unlocking.");
        String how;
        switch (brand) {
            case "S":
                how = t("Open Settings › About phone › Software information and tap the build number 7 times. Turn on Developer options › OEM unlocking. Then, in Download mode, hold Volume Up to unlock.");
                break;
            case "X":
                how = t("In Developer options, open Mi Unlock status and link your Xiaomi account. Then use the Mi Unlock tool on a Windows computer. Xiaomi often makes you wait several days.");
                break;
            case "M":
                how = dev + " " + t("Then ask Motorola for an unlock code on its website.");
                break;
            default:
                how = dev + " " + t("Then, in Fastboot mode, type: %s", "fastboot flashing unlock");
        }
        add(s, UNLOCK, t("Unlock the bootloader"), how, brand.equals("S") ? t("If the “OEM unlocking” option is missing, this phone can't be unlocked. Stop here.") : "");
    }

    private static void add(List<Step> s, int icon, String title, String text, String warn) { s.add(new Step(icon, title, text, warn)); }
}

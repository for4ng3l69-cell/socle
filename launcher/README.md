# Multiboot

An Android home screen that looks and works like a Linux desktop, with several to choose from. You switch between them from a boot menu.

<p align="center"><img src="../docs/multiboot.png" alt="The boot menu, then the Ubuntu, Arch, Kali, Debian, Fedora and Mint desktops" width="100%"></p>
<p align="center"><sub>Screenshots use sample apps.</sub></p>

| System | Desktop |
| --- | --- |
| Ubuntu | GNOME, dock on the left |
| Arch Linux | Tiled windows: a terminal and an app finder |
| Kali Linux | Xfce: top panel, menu with categories, desktop icons |
| Debian | Plasma: floating panel, large clock |
| Fedora | GNOME, dock at the bottom |
| Linux Mint | Cinnamon: bottom panel, menu with categories |

- **Switch system**: long-press the desktop, or type `reboot` in the terminal.
- **Favorites**: long-press an app. They are shared by all the desktops.
- **Terminal**: opens apps by name, and runs everything else in Android's own shell. Each system has its prompt and its package commands: `pacman -S firefox` searches your app store.
- **The real system**: the penguin button starts the actual distribution in [Termux](https://f-droid.org/packages/com.termux/) with [proot-distro](https://github.com/termux/proot-distro), without root. See below.
- **No Internet permission**: the app sees what is installed, and can't send it anywhere.

Multiboot changes the home screen, not the phone: Android is still underneath. Android widgets are not supported.

## Starting the real system

Tap the penguin and follow the three steps, needed only once: install Termux from F-Droid, allow Multiboot to run commands in it, and paste one line in Termux to accept commands from other apps. If Android doesn't offer the permission (the Play Store version of Termux doesn't have it), the same screen gives a single command to paste instead. The first start downloads the system (40 to 200 MB, more for Kali) after asking; later ones open it directly.

| Button | What runs |
| --- | --- |
| Ubuntu, Debian, Fedora | The official Docker images |
| Kali Linux | `kalilinux/kali-rolling` with `kali-linux-headless`, its full set of command-line tools (2.1 GB to download, 9 GB installed), or without them if you choose the minimal version |
| Arch Linux | `menci/archlinuxarm`, a community image, because the official one is for PCs only |
| Linux Mint | Ubuntu, its base: Mint is not published for ARM |

It is a terminal, not a graphical desktop, and tools that need root access to the hardware (Wi-Fi monitoring, for example) don't work.

Android 8 or later. Build with `gradle :launcher:assembleRelease`; the signing files are the same as Socle's.

Fonts: [Ubuntu](https://design.ubuntu.com/font) (UFL), [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) and [Cantarell](https://gitlab.gnome.org/GNOME/cantarell-fonts) (OFL). Independent project, not affiliated with these distributions. Their names belong to their owners.

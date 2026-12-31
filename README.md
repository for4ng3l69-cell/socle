<p align="center"><img src="docs/socle-banner.png" alt="Socle: find and download your phone's ROM, right from the app" width="100%"></p>

Socle is an Android app that recognizes your phone, finds its ROM online and downloads it directly. No websites to dig through, no shady links: files come from the manufacturers' own servers or from the projects that make them.

**[Download the APK](../../releases/latest)** · Android 8 or later · 0.4 MB · no ads, no account

<table>
  <tr>
    <td align="center" width="25%"><img src="docs/socle-home.png" alt="Home screen with the detected phone"><br><b>Detects your phone</b></td>
    <td align="center" width="25%"><img src="docs/socle-versions.png" alt="List of available versions"><br><b>Lists available versions</b></td>
    <td align="center" width="25%"><img src="docs/socle-download.png" alt="Download in progress at 57%"><br><b>Shows clear progress</b></td>
    <td align="center" width="25%"><img src="docs/socle-settings.png" alt="Settings screen"><br><b>Adapts to you</b></td>
  </tr>
</table>

## Features

**Find**
- **Automatic or manual search**: Socle detects your phone and looks up its latest ROM, or you choose from about 4,200 model references.
- **Official ROMs**, **alternative ROMs** (LineageOS, crDroid, /e/OS, GrapheneOS) and **TWRP**, always for your exact model.
- **New ROM alerts**: once a day, Socle checks for your phone and the phones you saved.

**Download**
- **Queue** several downloads, or schedule one for the night: it runs while the phone charges.
- **Pause and resume**, even after a network drop or after closing the app.
- **Wi-Fi only** by default, and an **integrity check** at the end.
- **Your folder**: `Download/Socle`, a memory card or a USB drive.
- **Home screen widget** with the progress.

**Install**
- **Step-by-step guides** for each brand, with steps to tick off, clear warnings and, for many models, the exact buttons to press.
- **Check a file**: see whether a ROM already on your phone is complete.

**Make it yours**
- English or French, light or dark, green, blue, violet or your phone's own color.
- **Animated throughout**: an opening animation, moving liquid, smooth screens. Socle stays still if animations are off on your phone.
- **New Year fireworks**: from December 31 to January 7, the first opening of the day celebrates the new year.
- **In-app updates**: Socle checks this repository and offers new versions.

## Supported brands

| Brand | Official ROM | Alternatives and TWRP |
| --- | --- | --- |
| Samsung | Samsung's update servers. Some older versions are refused | On some models |
| Xiaomi, Redmi, POCO | Xiaomi's servers, listed by [XiaomiFirmwareUpdater](https://github.com/XiaomiFirmwareUpdater/miui-updates-tracker) | On some models |
| Google Pixel | Google's factory images. You accept Google's terms the first time. Not yet tested against Google's live list | On some models |
| Nothing, CMF | Google's servers, listed by [Nothing Archive](https://github.com/spike0en/nothing_archive). Some models only have partial updates, which Socle doesn't offer | On some models |
| OnePlus, Motorola | No reliable public source | On listed models |

<p align="center">
  <img src="docs/socle-alternative.png" alt="Alternative ROMs for a phone" width="30%">
  <img src="docs/socle-twrp.png" alt="TWRP versions for a phone" width="30%">
  <img src="docs/socle-guide.png" alt="Installation guide with steps to tick off" width="30%">
</p>
<p align="center"><sub>Screenshots use sample data.</sub></p>

## Install

1. Download the APK from the [latest release](../../releases/latest).
2. Open it and allow installation from this source.
3. On recent Samsung phones, you may need to turn off Auto Blocker in the security settings.

> [!WARNING]
> Socle downloads the ROM but does not install it. Installing a ROM can erase your phone, or brick it if the model or region doesn't match. Back up your data and check the exact model reference first.

The app is young: it has been tested on a simulated Android device, not yet on a wide range of phones. If something goes wrong, open an [issue](../../issues) and include your model.

## Build

You need JDK 17 or later, Android SDK 36 and Gradle 8.14.

```sh
gradle :core:test :app:testReleaseUnitTest
gradle assembleRelease
```

Signing reads `keystore.properties` and `socle.jks`, which are not in the repository.

## Credits

- [samloader-rs](https://github.com/topjohnwu/samloader-rs) (Apache-2.0), for the Samsung protocol
- [XiaomiFirmwareUpdater](https://github.com/XiaomiFirmwareUpdater), [Nothing Archive](https://github.com/spike0en/nothing_archive) and the [LineageOS wiki](https://wiki.lineageos.org), for the catalogs
- [TWRP](https://twrp.me), [crDroid](https://crdroid.net), [/e/OS](https://e.foundation) and [GrapheneOS](https://grapheneos.org), whose files Socle downloads from their own servers
- [Bricolage Grotesque](https://github.com/ateliertriay/bricolage) (OFL), for the typeface

Made by [@for4ng3l69-cell](https://github.com/for4ng3l69-cell).

Independent project, not affiliated with the manufacturers or projects listed here. Brand names belong to their owners.

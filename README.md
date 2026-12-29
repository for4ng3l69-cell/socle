<p align="center"><img src="docs/banniere.png" alt="Socle: find and download your phone's ROM, right from the app" width="100%"></p>

Socle is an Android app that recognizes your phone, finds its ROM online and downloads it directly. No websites to dig through, no shady links: files come from the manufacturers' own servers or from LineageOS.

**[Download the APK](../../releases/latest)** · Android 8 or later · 0.3 MB · no ads, no account · interface in French

<table>
  <tr>
    <td align="center" width="25%"><img src="docs/accueil.png" alt="Home screen with the detected phone"><br><b>Detects your phone</b></td>
    <td align="center" width="25%"><img src="docs/versions.png" alt="List of available versions"><br><b>Lists available versions</b></td>
    <td align="center" width="25%"><img src="docs/telechargement.png" alt="Download in progress at 57%"><br><b>Shows clear progress</b></td>
    <td align="center" width="25%"><img src="docs/pret.png" alt="ROM ready and verified"><br><b>Verifies the file</b></td>
  </tr>
</table>

## Features

- **Automatic detection** of model and region, or manual choice from about 3,900 model references.
- **Official ROM** from the manufacturer, or **LineageOS** on supported models.
- **Pause and resume**, even after a network drop or after closing the app.
- **Integrity check** at the end. Files are saved to `Download/Socle`.
- **Light and dark themes** that follow the phone's setting.

## Supported brands

| Brand | Where files come from | Good to know |
| --- | --- | --- |
| Samsung | Samsung's update servers | Samsung refuses some older versions |
| Xiaomi, Redmi, POCO | Xiaomi's servers, listed by [XiaomiFirmwareUpdater](https://github.com/XiaomiFirmwareUpdater/miui-updates-tracker) | About a hundred model references have no ROM |
| Google Pixel | Google's factory images | You accept Google's terms the first time. Not yet tested against Google's live list |
| Alternative | [LineageOS](https://lineageos.org) | Depends on the model |

<p align="center">
  <img src="docs/xiaomi.png" alt="Results for a Redmi phone" width="30%">
  <img src="docs/accueil-sombre.png" alt="Home screen in dark theme" width="30%">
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

The source code is in `socle-code-public.zip`, attached to the [latest release](../../releases/latest).

You need JDK 17 or later, Android SDK 36 and Gradle 8.14.

```sh
gradle :core:test :app:testReleaseUnitTest
gradle assembleRelease
```

Signing reads `keystore.properties` and `socle.jks`, which are not in the repository.

## Credits

- [samloader-rs](https://github.com/topjohnwu/samloader-rs) (Apache-2.0), for the Samsung protocol
- [XiaomiFirmwareUpdater](https://github.com/XiaomiFirmwareUpdater) and the [LineageOS wiki](https://wiki.lineageos.org), for the catalogs
- [Bricolage Grotesque](https://github.com/ateliertriay/bricolage) (OFL), for the typeface

Independent project, not affiliated with Samsung, Xiaomi, Google or LineageOS. Brand names belong to their owners.

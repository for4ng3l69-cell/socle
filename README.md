<p align="center"><img src="docs/banniere.png" alt="Socle : la ROM de ton téléphone, trouvée et téléchargée sans passer par le Web" width="100%"></p>

Socle est une appli Android qui reconnaît ton téléphone, cherche sa ROM en ligne et la télécharge directement. Pas de site à parcourir, pas de lien douteux : les fichiers viennent des serveurs des constructeurs ou de LineageOS.

**[Télécharger l'APK](../../releases/latest)** · Android 8 ou plus · 0,3 Mo · sans publicité ni compte

<table>
  <tr>
    <td align="center" width="25%"><img src="docs/accueil.png" alt="Accueil avec le téléphone détecté"><br><b>Ton téléphone, reconnu</b></td>
    <td align="center" width="25%"><img src="docs/versions.png" alt="Liste des versions disponibles"><br><b>Toutes les versions</b></td>
    <td align="center" width="25%"><img src="docs/telechargement.png" alt="Téléchargement en cours à 57 %"><br><b>Un suivi clair</b></td>
    <td align="center" width="25%"><img src="docs/pret.png" alt="ROM prête et vérifiée"><br><b>Un fichier vérifié</b></td>
  </tr>
</table>

## Ce qu'elle fait

- **Détection automatique** du modèle et de la région, ou choix manuel parmi environ 3 900 références.
- **ROM officielle** du constructeur, ou **LineageOS** pour les modèles compatibles.
- **Pause et reprise**, même après une coupure de réseau ou la fermeture de l'appli.
- **Contrôle d'intégrité** à la fin. Le fichier arrive dans `Téléchargements/Socle`.
- **Thème clair ou sombre**, selon le réglage du téléphone.

## Marques prises en charge

| Marque | Source des fichiers | À savoir |
| --- | --- | --- |
| Samsung | Serveurs de mise à jour de Samsung | Certaines anciennes versions sont refusées par Samsung |
| Xiaomi, Redmi, POCO | Serveurs de Xiaomi, listés par [XiaomiFirmwareUpdater](https://github.com/XiaomiFirmwareUpdater/miui-updates-tracker) | Une centaine de références n'ont pas de ROM |
| Google Pixel | Images d'usine de Google | Conditions de Google à accepter la première fois. Pas encore testé sur la vraie liste de Google |
| Alternative | [LineageOS](https://lineageos.org) | Selon le modèle |

<p align="center">
  <img src="docs/xiaomi.png" alt="Résultats pour un Redmi" width="30%">
  <img src="docs/accueil-sombre.png" alt="Accueil en thème sombre" width="30%">
</p>
<p align="center"><sub>Captures réalisées avec des données d'exemple.</sub></p>

## Installer

1. Télécharge l'APK depuis la [dernière version](../../releases/latest).
2. Ouvre-le et autorise l'installation depuis cette source.
3. Sur un Samsung récent, « Blocage automatique » peut devoir être désactivé dans les paramètres de sécurité.

> [!WARNING]
> Socle télécharge la ROM mais ne l'installe pas. Installer une ROM peut effacer le téléphone, ou le bloquer si le modèle ou la région ne correspond pas. Sauvegarde tes données et vérifie la référence exacte.

L'appli est jeune : elle a été testée sur un Android simulé, pas encore sur un large choix de téléphones. Si quelque chose coince, ouvre une [issue](../../issues) avec ton modèle.

## Compiler

Il faut le JDK 17 ou plus, le SDK Android 36 et Gradle 8.14.

```sh
gradle :core:test :app:testReleaseUnitTest
gradle assembleRelease
```

La signature lit `keystore.properties` et `socle.jks`, qui ne sont pas dans le dépôt.

## Remerciements

- [samloader-rs](https://github.com/topjohnwu/samloader-rs) (Apache-2.0), pour le protocole de Samsung
- [XiaomiFirmwareUpdater](https://github.com/XiaomiFirmwareUpdater) et le [wiki de LineageOS](https://wiki.lineageos.org), pour les catalogues
- [Bricolage Grotesque](https://github.com/ateliertriay/bricolage) (OFL), pour la police

Projet indépendant, sans lien avec Samsung, Xiaomi, Google ou LineageOS. Les noms de marques appartiennent à leurs propriétaires.

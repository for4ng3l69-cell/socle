# Volet

Un panneau de contrôle dans l'esprit de ColorOS, avec un fond flou, posé par-dessus celui du téléphone. Android 11 ou plus récent, avec [Shizuku](https://shizuku.rikka.app).

<img src="docs/panneau.png" alt="Le panneau de Volet, ouvert sur un fond flou" width="280">

## Installer

1. Installez Shizuku, démarrez-le (débogage sans fil, sans ordinateur) et installez l'APK de Volet.
2. Ouvrez Volet, touchez **Activer Volet** et acceptez la demande de Shizuku.
3. Glissez vers le bas depuis la moitié droite du haut de l'écran. La moitié gauche ouvre toujours les notifications.

Un appui long sur un bouton ouvre ses paramètres. Pour fermer : glissez vers le haut, touchez le fond ou utilisez Retour.

## Comment ça marche

- **Par-dessus le vrai panneau** : une bande invisible sur la barre d'état capte le glissement avant le système. Seule une fenêtre d'accessibilité peut se placer là ; Shizuku l'active, ainsi que les commandes de la musique et la luminosité. Volet ne modifie pas le système.
- **Les réglages** (Wi-Fi, données, Bluetooth, mode avion, position…) passent par les commandes que Shizuku a le droit de lancer.
- **Le flou** est celui du système s'il existe. Sinon, Volet prend une image de l'écran à l'ouverture, la floute en mémoire et l'oublie à la fermeture.
- Volet n'a pas l'accès à Internet, ne lit pas le contenu de l'écran et filtre toutes les notifications.

## Limites

- Shizuku s'arrête à chaque redémarrage du téléphone, sauf avec root. Le panneau s'ouvre toujours, mais les boutons qui en dépendent mènent aux Paramètres jusqu'à ce que Shizuku soit relancé.
- Sur l'écran verrouillé, le panneau du téléphone reste en place.
- Le partage de connexion ouvre les Paramètres : Android n'a pas de commande fiable pour l'activer.

## Compiler

JDK 17 ou plus, SDK Android 36 et Gradle 8.14, depuis ce dossier :

```sh
gradle testReleaseUnitTest assembleRelease
```

La signature lit `keystore.properties` et `volet.jks`, qui ne sont pas dans le dépôt.

Icônes : [Material Symbols](https://github.com/google/material-design-icons) (Apache-2.0). Shizuku API : [RikkaApps](https://github.com/RikkaApps/Shizuku-API) (MIT). Projet indépendant, sans lien avec OPPO.

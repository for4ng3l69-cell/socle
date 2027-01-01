# Volet

Un panneau de contrôle, un panneau de notifications et un écran de verrouillage dans l'esprit de ColorOS, posés par-dessus ceux du téléphone. Android 11 ou plus récent, avec [Shizuku](https://shizuku.rikka.app).

<img src="docs/panneau.png" alt="Le panneau de Volet, ouvert sur un fond flou" width="280"> <img src="docs/notifications.png" alt="Le panneau de notifications de Volet" width="280"> <img src="docs/verrou.png" alt="Le clavier de l'écran de verrouillage de Volet" width="280">

## Installer

1. Installez Shizuku, démarrez-le (débogage sans fil, sans ordinateur) et installez l'APK de Volet.
2. Ouvrez Volet, touchez **Activer Volet** et acceptez la demande de Shizuku.
3. Glissez vers le bas depuis le haut de l'écran : à droite pour le panneau de contrôle, à gauche pour les notifications.

Un appui long sur un bouton ouvre ses paramètres. Pour fermer : glissez vers le haut, touchez le fond ou utilisez Retour.

## Notifications

Elles sont empilées par application. Touchez pour ouvrir, glissez sur le côté pour effacer, touchez la flèche pour voir la suite et les boutons, appuyez longuement pour les réglages de l'application. Un bouton « Répondre » ouvre l'application, car le clavier ne peut pas s'afficher par-dessus le panneau.

Les bulles qui apparaissent en haut de l'écran restent celles du téléphone. Android 15 et les suivants masquent aux applications comme Volet les codes de connexion reçus.

## Écran de verrouillage

Glissez vers le haut, tapez votre code ou dessinez votre schéma. Dans Volet, **Personnaliser** change le fond, l'horloge, ce qui est affiché, les touches et les animations, sous un aperçu qui suit chaque réglage.

<img src="docs/schema.png" alt="Un schéma dessiné dans Volet" width="240"> <img src="docs/personnaliser.png" alt="Les réglages de l'écran de verrouillage" width="240">

- **Le vrai verrou reste dessous et protège toujours le téléphone.** Android ne permet pas de le remplacer. Volet lui transmet le code ou le schéma par Shizuku, ne l'enregistre pas, et c'est le vrai verrou qui accepte ou refuse.
- Avec un mot de passe ou sans Shizuku, glisser vers le haut mène au verrou du téléphone.
- Si le téléphone n'a aucun verrouillage (« Aucun »), l'écran de Volet s'affiche quand même, mais ne protège rien : un glissement vers le haut suffit.
- Un appel, une alarme ou l'appareil photo passent devant. « Verrou du téléphone · Urgences » écarte Volet à tout moment.
- Après un redémarrage, le verrou du téléphone apparaît seul jusqu'au premier déverrouillage.
- Un lecteur d'empreinte sous l'écran peut ne pas répondre sous Volet : passez alors par « Verrou du téléphone ».

## Comment ça marche

- **Par-dessus le vrai panneau** : une bande invisible sur la barre d'état capte le glissement avant le système. Seule une fenêtre d'accessibilité peut se placer là ; Shizuku l'active, ainsi que l'accès aux notifications, à la musique et à la luminosité. Volet ne modifie pas le système.
- **Le panneau d'origine reste fermé** : tant que Volet remplace les deux panneaux, Shizuku demande à Android de ne pas déplier le sien. La demande est levée quand l'écran s'éteint, quand Volet est désactivé, et d'elle-même si Volet ou Shizuku s'arrête.
- **Les réglages** (Wi-Fi, données, Bluetooth, mode avion, position…) passent par les commandes que Shizuku a le droit de lancer.
- **Le flou** est celui du système s'il existe. Sinon, Volet prend une image de l'écran à l'ouverture, la floute en mémoire et l'oublie à la fermeture.
- Pour s'effacer devant un appel ou une alarme, Volet est prévenu du nom de l'application qui s'ouvre, pas de ce qu'elle affiche.
- **Le schéma** est retracé sur celui du téléphone, juste dessous. Pour savoir où, Volet cherche cette vue dans le verrou du téléphone : c'est le seul écran dont il regarde le contenu, et seulement à ce moment.
- **À l'extinction**, un rideau noir se ferme aussitôt, pour que le verrou du téléphone ne se voie pas au rallumage. L'écran permanent (AOD) est donc caché, sauf si vous choisissez de le garder.
- Volet n'a pas l'accès à Internet, ne lit pas le contenu de vos applications et n'enregistre pas les notifications.

## Limites

- Shizuku s'arrête à chaque redémarrage du téléphone, sauf avec root. Le panneau s'ouvre toujours, mais les boutons qui en dépendent mènent aux Paramètres jusqu'à ce que Shizuku soit relancé.
- Sur l'écran verrouillé, les panneaux de Volet ne s'ouvrent pas.
- Le partage de connexion ouvre les Paramètres : Android n'a pas de commande fiable pour l'activer.

## Compiler

JDK 17 ou plus, SDK Android 36 et Gradle 8.14, depuis ce dossier :

```sh
gradle testReleaseUnitTest assembleRelease
```

La signature lit `keystore.properties` et `volet.jks`, qui ne sont pas dans le dépôt.

Icônes : [Material Symbols](https://github.com/google/material-design-icons) (Apache-2.0). Shizuku API : [RikkaApps](https://github.com/RikkaApps/Shizuku-API) (MIT). Projet indépendant, sans lien avec OPPO.

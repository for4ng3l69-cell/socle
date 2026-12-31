# Marée

Un lanceur Android léger, très animé et très personnalisable, inspiré de ColorOS. Moins de 100 Ko, aucune dépendance, aucun accès à Internet.

## Ce qu'il fait

- **Ouverture des applis** : l'icône s'ouvre jusqu'à couvrir l'écran, dans la couleur de l'écran de démarrage de l'appli. L'appli démarre ensuite, sur un autre fil, et apparaît par-dessus. Si elle tarde, l'icône respire ; si elle n'arrive jamais, l'accueil revient. Au retour, l'appli se referme dans son icône.
- **7 ouvertures** (Déploiement, Marée, Cercle, Mosaïque, Volte, Portes, Envol), **8 passages de page** (Glisse, Vague, Cube, Carrousel, Pile, Zoom, Volte, Éventail) et **3 arrivées d'icônes**, avec vitesse et rebond réglables.
- **Grands dossiers** 2 × 2 dont les applis s'ouvrent directement, tiroir qui suit le doigt, recherche sans accents, alphabet en vague.
- **Icônes** : 7 formes, arrondi et taille au choix, 4 styles, packs d'icônes, pastilles de notification.
- **Accueil** : grille de 3 × 4 à 7 × 9, widgets, 4 horloges, fonds d'écran dessinés, gestes au choix, applis masquées ou renommées, sauvegarde dans un fichier.

## Comment c'est fait

| Fichier | Rôle |
| --- | --- |
| `HomeActivity` | L'accueil : relie tout, ouvre les applis |
| `CoverView`, `Opening` | La couverture pendant le démarrage d'une appli, et son dessin |
| `Workspace`, `PageView`, `TileView` | Pages, grille, icônes ; une seule vue par icône |
| `Board`, `Item` | La disposition, sans aucune vue |
| `Root` | Les déplacements |
| `Spring` | Les ressorts : un mouvement s'interrompt et repart sans à-coup |
| `Icons`, `Apps` | Tout ce qui est lent, hors du fil principal |

## Construire

```sh
gradle :launcher:testReleaseUnitTest
gradle :launcher:assembleRelease
```

Sans `keystore.properties`, l'APK est signé avec la clé de développement de la machine : il s'installe, mais une version signée ailleurs ne pourra pas le mettre à jour.

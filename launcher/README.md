# Marée

Un lanceur Android léger, très animé et très personnalisable, inspiré de ColorOS. Environ 100 Ko, aucune dépendance, aucun accès à Internet.

## Ce qu'il fait

- **Ouverture des applis** : l'icône s'ouvre jusqu'à couvrir l'écran, dans la couleur de l'écran de démarrage de l'appli. L'appli démarre ensuite, sur un autre fil, et apparaît par-dessus. Si elle tarde, l'icône respire ; si elle n'arrive jamais, l'accueil revient. Au retour, l'appli se referme dans son icône.
- **Ambiances** : Crépuscule, Pétales, Fusion, Marée, Néon, Bonbon, Verre, Aurore, Encre, Braise, Minuit et Argent changent d'un coup le fond, les icônes, l'horloge et les animations.
- **Cartes de verre** : batterie, cadran, date, heure carrée et journée, chacune à placer où l'on veut. Derrière, le fond d'écran est dépoli tant que c'est un des nôtres.
- **Fonds en image** : 7 images fabriquées par `tools/walls.py`, à côté des 11 fonds dessinés sur place.
- **Marée vivante** : un fond d'écran dont l'eau penche avec le téléphone et répond au doigt. Il s'arrête après 18 secondes sans geste.
- **Ondes** (Android 13) : l'accueil ondule quand une appli se referme. **Flou** (Android 12) derrière le tiroir et les dossiers.
- **Gravité** : écarte deux doigts et les icônes tombent, rebondissent et suivent l'inclinaison. Une icône retirée s'envole en **poussière**.
- **Spirale** : un nouveau fond d'écran arrive en lames courbes derrière les icônes.
- **Un seul logo** : l’icône se fond dans la couleur avant que l’appli apparaisse, et Android reçoit la consigne de ne pas remettre la sienne. Un réglage permet de la garder.
- **Panneau du bord** : tire la languette, vise une appli, relâche. Elle s'ouvre en fenêtre flottante si le téléphone accepte les fenêtres libres, sinon en plein écran.
- **Verre** : reflets et bords lumineux sur le dock, les dossiers et les cartes.
- **Trois tiroirs** : *Galaxie* (un nid d'abeille qu'on pousse dans tous les sens, les applis préférées au centre), *Thèmes* (rangement automatique, cartes qui se déplient) et *Grille* (bords courbés, alphabet qui éclaire les applis d'une lettre).
- **11 ouvertures** (Déploiement, Marée, Cercle, Mosaïque, Volte, Portes, Envol, Encre, Portail, Stores, Spirale), **8 passages de page** (Glisse, Vague, Cube, Carrousel, Pile, Zoom, Volte, Éventail) et **3 arrivées d'icônes**, avec vitesse et rebond réglables.
- **Grands dossiers** 2 × 2 dont les applis s'ouvrent directement, tiroir qui suit le doigt, recherche sans accents, alphabet en vague.
- **Icônes** : 7 formes, arrondi et taille au choix, 4 styles, packs d'icônes, pastilles de notification.
- **Accueil** : grille de 3 × 4 à 7 × 9, widgets, 7 horloges, dont une remplie d'eau au niveau de la batterie, fonds d'écran dessinés, gestes au choix, applis masquées ou renommées, sauvegarde dans un fichier.

## Comment c'est fait

| Fichier | Rôle |
| --- | --- |
| `HomeActivity` | L'accueil : relie tout, ouvre les applis |
| `CoverView`, `Opening` | La couverture pendant le démarrage d'une appli, et son dessin |
| `Workspace`, `PageView`, `TileView` | Pages, grille, icônes ; une seule vue par icône |
| `Board`, `Item` | La disposition, sans aucune vue |
| `Root` | Les déplacements |
| `Sea`, `SeaWallpaper` | Le fond d'écran vivant |
| `Ripple`, `Dust`, `Falling` | Ondes, poussière, gravité |
| `Swirl`, `Glass`, `SidePanel` | Spirale, verre, panneau du bord |
| `Drawer`, `Galaxy`, `Themes`, `Tabs` | Le tiroir et ses vues |
| `Frost` | Le fond dépoli derrière les cartes |
| `Moods` | Les ambiances |
| `Spring` | Les ressorts : un mouvement s'interrompt et repart sans à-coup |
| `Icons`, `Apps` | Tout ce qui est lent, hors du fil principal |

## Construire

```sh
gradle :launcher:testReleaseUnitTest
gradle :launcher:assembleRelease
```

Sans `keystore.properties`, l'APK est signé avec la clé de développement de la machine : il s'installe, mais une version signée ailleurs ne pourra pas le mettre à jour.

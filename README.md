# TriangleCraft 1.2.1 (Fabric, Minecraft 26.3)

1. **Pixels triangulaires** par-dessus n'importe quel resource pack (4 orientations, coins à 45°).
2. **Bords de blocs arrondis** (biseaux à 45°), réglables en jeu avec `/trianglecraft`.

## Obtenir le .jar (sans rien installer)
1. Dans ton dépôt GitHub, envoie **tous** les fichiers `.java` + `fabric.mod.json` (à plat à la racine, c'est accepté). Il y en a 10 (tous marqués 1.2.1, le build refuse un fichier périmé) : `Triangulator`, `PackBuilder`, `Config`, `BevelGeometry`, `TriangleCraftPreLaunch`, `RoundedModels`, `Settings`, `Diag`, `TriangleCraftClient` + `fabric.mod.json`.
2. **Remplace le contenu de `.github/workflows/build.yml` par le nouveau `build.yml`.** C'est indispensable : l'ancien workflow ne rangeait pas les nouveaux fichiers (c'est ce qui causait le crash `ClassNotFoundException: trianglecraft.client.TriangleCraftClient`).
3. Onglet **Actions** : attends la fin (≈ 5 min), télécharge **trianglecraft-jar**.
4. Vérifie le jar : renomme-le en `.zip` et ouvre-le. Tu dois voir un dossier `trianglecraft/client/` avec `RoundedModels.class`, `Settings.class`, `Diag.class`, `TriangleCraftClient.class`. Le workflow échoue de lui-même s'ils manquent.
5. Mets le jar dans `mods` (instance **26.3 + Fabric + Fabric API**).

Dans les logs du jeu, cherche `[TriangleCraft] Partie client chargee`. Si tu vois `Bords arrondis NON charges`, le jeu tourne quand même (sans arrondi) : envoie-moi la ligne et ce qui suit.

## Bords arrondis
- Seuls les **blocs pleins** sont concernés.
- Une arête est biseautée si ses deux faces **et** la case en diagonale touchent de l'**air** (ou de l'**eau / lave**, réglable). Une arête collée à un autre bloc reste droite.
- **Ligne d'eau** : pour éviter un trou dans la surface du liquide, pas d'arrondi au contact d'une eau/lave *en surface* (liquide avec de l'air au-dessus). Les biseaux sous l'eau restent arrondis. Réglable : `/trianglecraft waterline round`.
- Aux coins, trois biseaux se rejoignent proprement ; un petit triangle de fermeture évite de voir à travers quand un biseau s'arrête contre un voisin.

## Commande `/trianglecraft`
| Commande | Effet |
|---|---|
| `/trianglecraft` | affiche les réglages et l'aide |
| `rounding <0-100>` | taux d'arrondi (100 = biseau de 0,45 bloc) |
| `preset subtle` / `normal` / `strong` | arrondi 12 / 30 / 60 % |
| `bevel on` / `off` | active / désactive les bords arrondis |
| `fluids on` / `off` | arrondir aussi au contact de l'eau et de la lave |
| `waterline skip` / `round` | pas d'arrondi / arrondi au contact d'un liquide en surface |
| `exclude add <bloc>` / `remove <bloc>` / `list` | blocs jamais arrondis, ex. `exclude add minecraft:*_leaves` (`*` accepté, sans namespace = tous) |
| `pixels scale <2-16>` / `blend <0-100>` / `chamfer on\|off` | réglages du pack triangulaire (**redémarre le jeu**) |
| `reload` | recharge les chunks |
| `info` | diagnostic : modèles entourés, blocs biseautés, erreurs |

Tout est sauvegardé dans `config/trianglecraft.properties`.

## Pixels triangulaires
Au démarrage, le mod lit le jeu, les mods et les packs actifs, et écrit `resourcepacks/TriangleCraft_auto.zip` (activé automatiquement tout en haut de la liste). Désactive-le dans Options → Packs de ressources pour revenir aux pixels carrés. Redémarre après un changement de packs ou de réglages `pixels`.

## Limites connues
- Les bords arrondis n'ont pas pu être essayés dans le jeu (tests automatiques de la géométrie : surface fermée, normales vers l'extérieur sur 200 000 voisinages). Utilise `/trianglecraft info` pour voir ce qui se passe.
- Le liquide ne « remplit » pas l'espace libéré par un biseau ; la ligne d'eau est traitée en n'arrondissant pas à cet endroit.
- Compatibilité avec Sodium : le mod utilise l'API de rendu de Fabric, que Sodium prend en charge, mais ce n'est pas vérifié ici.

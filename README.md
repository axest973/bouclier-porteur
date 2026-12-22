# Bouclier Porteur (Fabric 26.1.2)

Un bouclier à porter sur la tête pour transporter jusqu'à 4 joueurs, y compris avec Waystones.

## Utilisation

| Action | Commande |
| --- | --- |
| Mettre le bouclier sur la tête | Accroupi + clic droit, ou via l'inventaire |
| Bloquer | Clic droit, bouclier en main |
| Grimper sur un porteur | Clic droit sur lui, main vide |
| Soulever un joueur | Accroupi + clic droit sur lui, main vide |
| Soulever une créature | Accroupi + clic droit sur elle, main vide |
| Lancer le dernier passager (créature ou joueur) | Maintenir R puis relâcher (15 blocs maximum) |
| Poser le dernier passager | Appuyer brièvement sur R |
| Descendre | S'accroupir |
| Déposer tout le monde | Retirer le bouclier de sa tête |

Les passagers suivent le porteur quand il utilise une waystone, un parchemin ou une pierre.

Recette : selle en haut, perle de l'Ender / bouclier / perle de l'Ender au milieu, cuir en bas.

Sur la tête, le bouclier donne 1 point d'armure et la main gauche doit rester libre.
Enchantements possibles : Raccommodage, Protection et Solidité.

## Obtenir le .jar

**Avec GitHub (rien à installer)** : crée un dépôt, envoie tout le contenu de ce dossier
(y compris `.github`), puis ouvre l'onglet *Actions*. Le .jar est dans *Artifacts*.

**Sur PC** : installe Java 25, puis lance `gradlew build` (Windows) ou `sh gradlew build`.
Le .jar est dans `build/libs`.

## Installation

À mettre dans `mods` sur le serveur **et** chez chaque joueur, avec Fabric API, Balm, Shogi et Waystones.

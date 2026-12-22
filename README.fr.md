# <img src="docs/brand/recora-icon.svg" width="160" height="160" vspace="14" alt="Recora logo"><br>Recora

**Retrouvez ce que vous avez enregistré.**

Un projet open source de [Automology Labs](https://www.automologylabs.com)

[English](README.md) | [Español](README.es.md) | Français | [हिन्दी](README.hi.md) | [日本語](README.ja.md) | [Português (Brasil)](README.pt-BR.md) | [简体中文](README.zh-CN.md)

[![Latest release](https://img.shields.io/badge/release-v0.8.8-0B7A6C?style=flat-square)](https://github.com/AutomologyLabs/Recora/releases/latest)
[![CI](https://github.com/AutomologyLabs/Recora/actions/workflows/ci.yml/badge.svg?branch=main&style=flat-square)](https://github.com/AutomologyLabs/Recora/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-GPL--3.0-0070BA?style=flat-square)](LICENSE)

## Qu'est-ce que Recora ?

Recora est une application Android qui rassemble ce que vous enregistrez sur votre téléphone dans une bibliothèque consultable. Les captures d'écran et les photos sont indexées automatiquement, et les notes vocales, les notes texte, les favoris et les fichiers arrivent par le menu de partage. Une IA qui tourne sur l'appareil décrit chaque élément et l'indexe pour la recherche hors ligne : vous cherchez par ce qu'il dit, longtemps après l'avoir enregistré.

Rien ne quitte le téléphone. Pas de compte, pas de backend dans le cloud, pas de clé d'API. Le réseau sert à deux choses seulement : télécharger un modèle local quand vous le demandez, et lire le titre d'une page mise en favori. Voir [ADR-009](docs/architecture/decisions/ADR-009-local-only-ai.md).

| Domaine | Ce que fait Recora |
| --- | --- |
| **Capture** | Indexation automatique des captures d'écran et des photos, plus le menu de partage pour tout le reste. Les importations de plusieurs images peuvent être regroupées ou gardées séparées. |
| **Compréhension** | OCR sur l'appareil (ML Kit), étiquettes d'image (ML Kit), voix vers texte (Vosk) et enrichissement de texte (LiteRT-LM) décrivent chaque élément. |
| **Recherche** | Recherche hybride lexicale et sémantique qui fonctionne hors ligne. Les résultats renvoient au fichier d'origine. |
| **Confidentialité** | Tout le traitement se fait sur l'appareil. Les éléments supprimés vont dans une corbeille conservée 30 jours. |
| **Interface** | Galerie avec zoom chronologique et densité de grille au pincement, tiroir de navigation, visionneuse détaillée, widgets d'écran d'accueil et retour haptique au toucher. |
| **Langues** | Anglais, espagnol, français, hindi, japonais, portugais du Brésil et chinois simplifié. |

## Fonctionnalités principales

- **Local d'abord.** Chaque souvenir reste sur le téléphone, et la recherche marche sans connexion réseau.
- **IA sur l'appareil.** L'enrichissement, l'OCR, l'étiquetage et la transcription tournent en local via LiteRT-LM, ML Kit, MediaPipe et Vosk. Les modèles sont livrés à part et téléchargés avec un condensat vérifié.
- **Recherche hybride.** Les index lexical et sémantique sont combinés, donc les mots exacts comme le sens retrouvent l'élément.
- **Les originaux font foi.** Les données dérivées, comme les étiquettes et les résumés, peuvent être reconstruites ; le fichier source n'est jamais modifié.
- **Traduit en sept langues.** Chaque texte visible est publié dans les sept locales.

## Installation

Recora nécessite Android 15 ou plus récent.

Téléchargez l'APK depuis la [dernière version](https://github.com/AutomologyLabs/Recora/releases/latest) et installez-le. Au premier lancement, accordez l'autorisation photos pour que les captures soient indexées, puis téléchargez le modèle local depuis les paramètres.

Pour compiler Recora depuis les sources :

```
git clone https://github.com/AutomologyLabs/Recora.git
cd Recora
./gradlew :app:assembleDebug
```

La compilation demande JDK 27 (Temurin recommandé) et le SDK Android avec la plateforme `android-37.2`. Gradle passe par le wrapper, donc aucune installation locale n'est nécessaire. Il n'y a ni clé d'API ni backend à configurer.

## Utilisation

| Tâche | Où |
| --- | --- |
| Enregistrer quelque chose | Partagez-le vers Recora depuis n'importe quelle application, ou déposez une capture ou une photo dans le dossier de l'appareil photo. |
| Retrouver quelque chose | Cherchez depuis la galerie ou un widget. Les filtres resserrent par type et par date. |
| Changer la description des éléments | Les paramètres contiennent le prompt d'enrichissement et les réglages du modèle. |
| Supprimer quelque chose | La suppression déplace l'élément dans la corbeille, où il reste 30 jours. |

## Documentation

- [Architecture](docs/architecture/architecture.md) : frontières des modules et règles de dépendance
- [Modèle de données](docs/architecture/data-model.md) : le schéma Room et le lien entre contenu et données dérivées
- [IA sur l'appareil](docs/architecture/on-device-ai.md) : la pile de modèles locaux et leur livraison
- [Registres de décisions](docs/architecture/decisions/) : neuf ADR sur la frontière du produit, la conception de la recherche, la propriété des données et la politique d'IA locale
- [Méthodologie de benchmark](docs/benchmark/methodology.md) : comment la qualité de la recherche est mesurée
- [État d'implémentation](docs/development/IMPLEMENTATION_STATE.md) : ce qui est livré et ce qui est en cours

## Contribuer

Les rapports de bugs et les pull requests sont bienvenus. [CONTRIBUTING.md](CONTRIBUTING.md) couvre la chaîne d'outils, les commandes de test et les règles à suivre pour un changement, y compris la parité des textes dans les sept locales.

## Licence

Recora est publié sous [GNU GPL v3](LICENSE). Le projet inclut une implémentation Android dérivée de code source tiers sous licence MIT. Voir [NOTICE](NOTICE) pour l'attribution et les licences des dépendances intégrées.

Copyright © 2026 [Automology Labs](https://www.automologylabs.com). Le code et les bibliothèques tiers conservent leurs propres licences.

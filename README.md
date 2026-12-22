<div align="center">
  
# <img src="docs/brand/recora-icon.svg" width="160" height="160" vspace="14" alt="Recora logo"><br>Recora

**Find what you saved.**

An open source project by [Automology Labs](https://www.automologylabs.com)

English | [Español](README.es.md) | [Français](README.fr.md) | [हिन्दी](README.hi.md) | [日本語](README.ja.md) | [Português (Brasil)](README.pt-BR.md) | [简体中文](README.zh-CN.md)

[![Latest release](https://img.shields.io/badge/release-v0.8.8-0B7A6C?style=flat-square)](https://github.com/AutomologyLabs/Recora/releases/latest)
[![License](https://img.shields.io/badge/license-GPL--3.0-0070BA?style=flat-square)](LICENSE)
</div>

## What is Recora?

Recora is an Android app that keeps what you save on your phone in one searchable library. Screenshots and photos are indexed automatically, and voice notes, text notes, bookmarks and files arrive through the share sheet. On-device AI describes each item and indexes it for offline search, so you can search by what it says long after you saved it.

Nothing leaves the phone. There is no account, no cloud backend and no API key. The network is used for two things only: downloading an on-device model when you ask for it, and reading the title of a page you bookmarked. See [ADR-009](docs/architecture/decisions/ADR-009-local-only-ai.md).

| Area | How Recora handles it |
| --- | --- |
| **Capture** | Auto-indexing of screenshots and photos, plus a share sheet for anything else. Multi-image imports can be grouped or kept separate. |
| **Understanding** | On-device OCR (ML Kit), image labels (ML Kit), speech to text (Vosk) and text enrichment (LiteRT-LM) describe each item. |
| **Search** | Hybrid lexical and semantic search that works offline. Results point back to the original file. |
| **Privacy** | All processing runs on the device. Deleted items go to a trash with 30 day retention. |
| **Interface** | Gallery with timeline zoom and pinch grid density, navigation drawer, detail viewer, home screen widgets, and haptic feedback on taps. |
| **Languages** | English, Spanish, French, Hindi, Japanese, Brazilian Portuguese and Simplified Chinese. |

## Key features

- **Local first.** Every memory stays on the phone, and search works with no network connection.
- **On-device AI.** Enrichment, OCR, labeling and transcription all run locally through LiteRT-LM, ML Kit, MediaPipe and Vosk. Models ship separately and are downloaded with a verified digest.
- **Hybrid search.** Lexical and semantic indexes are combined, so both exact words and meaning find the item.
- **Originals stay authoritative.** Derived data such as labels and summaries can be rebuilt; the source file is never modified.
- **Translated in seven languages.** Every user-facing string ships in all seven locales.

## Install

Recora requires Android 15 or newer.

Download the APK from the [latest release](https://github.com/AutomologyLabs/Recora/releases/latest) and install it.

To build Recora from source:
```
git clone https://github.com/AutomologyLabs/Recora.git
cd Recora
./gradlew :app:assembleDebug
```

## Usage

| Task | Where |
| --- | --- |
| Save something | Share it to Recora from any app, or drop a screenshot or photo into the camera folder. |
| Find something | Search from the gallery or a home screen widget. Filters narrow by type and date. |
| Change how items are described | Settings has the enrichment prompt and model controls. |
| Remove something | Delete moves the item to trash, where it stays for 30 days. |

## Documentation

- [Architecture](docs/architecture/architecture.md): module boundaries and dependency rules
- [Data model](docs/architecture/data-model.md): the Room schema and how content relates to derived data
- [On-device AI](docs/architecture/on-device-ai.md): the local model stack and how models are delivered
- [Decision records](docs/architecture/decisions/): nine ADRs covering product boundary, retrieval design, data ownership and the local-only AI policy
- [Benchmark methodology](docs/benchmark/methodology.md): how retrieval quality is measured
- [Implementation state](docs/development/IMPLEMENTATION_STATE.md): what is shipped and what is in progress

## Contributing

Bug reports and pull requests are welcome. [CONTRIBUTING.md](CONTRIBUTING.md) covers the toolchain, the test commands and the rules a change needs to follow, including string parity across all seven locales.

## License

Recora is licensed under the [GNU GPL v3](LICENSE).

Copyright © 2026 [Automology Labs](https://www.automologylabs.com). Third-party code and libraries keep their own licenses, listed in [NOTICE](NOTICE).

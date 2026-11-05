# Recora

**Find what you saved.**

Recora is an Android-first, local-first personal digital library focused on retrieving information saved on your device.

This project includes Android implementation derived from third-party MIT-licensed source code. See [NOTICE](NOTICE) and [LICENSE](LICENSE) for attribution and licensing.

## Build

The project uses Gradle 9.8.2, JDK 17 or newer (JDK 21 recommended), and Android SDK 37 (compileSdk 37, targetSdk 36). Run `./gradlew` from the project root after configuring `JAVA_HOME` and `ANDROID_HOME` for those tools.

Unit tests: `./gradlew :app:testDebugUnitTest`. Lint: `./gradlew :app:lintDebug` (must be error-free). Release builds for all three ABIs: `./gradlew :app:assembleRelease`.

## Project status

Shipped and released through v0.7.1. Recora captures screenshots, photos, voice notes, text notes, bookmarks and chats, enriches them with on-device AI, and makes everything searchable offline with hybrid lexical and semantic search.

Current capabilities: auto-indexing of screenshots and photos, on-device OCR and image labelling, on-device AI enrichment (LiteRT-LM, Vosk, ML Kit, MediaPipe — no cloud provider, no API key), a trash system with 30 day retention, haptic feedback on taps, timeline zoom in the gallery, home screen widgets, and full translation coverage in English, Spanish, French, Hindi, Japanese, Brazilian Portuguese and Simplified Chinese.

Privacy: every memory stays on the phone. The app uses the network only to download an on-device model (an explicit action that carries no personal data) and to read the title of a bookmarked page. See [ADR-009](docs/architecture/decisions/ADR-009-local-only-ai.md).

Releases: see the GitHub releases page. Development state: [docs/development/IMPLEMENTATION_STATE.md](docs/development/IMPLEMENTATION_STATE.md). Architecture: [docs/architecture/architecture.md](docs/architecture/architecture.md).

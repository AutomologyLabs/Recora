# Recora

**Find what you saved.**

Recora is an Android-first, local-first personal digital library focused on retrieving information saved on your device.

This project includes Android implementation derived from third-party MIT-licensed source code. See [NOTICE](NOTICE) and [LICENSE](LICENSE) for attribution and licensing.

## Build

The project uses Gradle 9.8.2, JDK 17 or newer (JDK 21 recommended), and Android SDK 37 (compileSdk 37, targetSdk 36). Run `./gradlew` from the project root after configuring `JAVA_HOME` and `ANDROID_HOME` for those tools.

Unit tests: `./gradlew :app:testDebugUnitTest`. Lint: `./gradlew :app:lintDebug` (must be error-free). Release builds for all three ABIs: `./gradlew :app:assembleRelease`.

## Project status

Shipped and released through v0.7.1. Recora captures screenshots, photos, voice notes, text notes, bookmarks and chats, enriches them with AI (cloud providers or fully on-device models), and makes everything searchable offline with hybrid lexical and semantic search.

Current capabilities: auto-indexing of screenshots and photos, OCR, AI enrichment behind explicit cloud consent, a chat assistant over your own memories, a trash system with 30 day retention, a PIN or device-lock gated Hidden view, timeline zoom in the gallery, home screen widgets, and full translation coverage in English, Spanish, French, Hindi, Japanese, Brazilian Portuguese and Simplified Chinese.

Releases: see the GitHub releases page. Development state: [docs/development/IMPLEMENTATION_STATE.md](docs/development/IMPLEMENTATION_STATE.md). Architecture: [docs/architecture/architecture.md](docs/architecture/architecture.md).

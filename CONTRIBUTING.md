# Contributing to Recora

Thanks for your interest in Recora. This document covers what you need to build, test and send changes.

## Requirements

- **JDK 27** (Temurin recommended). This is the JDK the project builds and tests with.
- **Android SDK** with platform `android-37.2` (AGP downloads missing SDK pieces automatically when the SDK licences are accepted).
- Gradle comes through the wrapper (`./gradlew`); no local install needed.

## Build and test

```bash
./gradlew :app:testQaUnitTest      # unit test suite (the test build type is `qa`)
./gradlew :app:lintDebug           # Android lint (must stay error-free)
./gradlew :app:assembleDebug       # debug APK
```

There is no cloud backend and no API key to configure. Everything runs on device.

### Release signing

Release signing material (`local.properties` with `storePassword`/`keyAlias`/`keyPassword`, and `app/release-key.jks`) lives only on the maintainer's machine and is never committed. Without it you can still:

- build `assembleDebug`,
- build `assembleRelease` (produces an unsigned APK),
- run instrumented tests: the `qa` build type falls back to debug signing, so `./gradlew :app:connectedQaAndroidTest` works against a fresh install (it just cannot install over a release-signed APK).

## Code style

- Kotlin, 4-space indentation, no wildcard imports.
- User-facing text goes in `strings.xml` and is translated in **all seven locales** (`values`, `values-es`, `values-fr`, `values-hi`, `values-ja`, `values-pt-rBR`, `values-zh-rCN`). A string missing from one locale breaks parity.
- Comments explain *why*, not *what*.
- Tests belong with behavior changes; the unit suite is the safety net for refactors.

## Pull requests

1. Keep one change per PR; keep refactors free of behavior changes.
2. Make sure `testQaUnitTest` and `lintDebug` pass (CI runs both).
3. Describe the user-visible behavior, if any.

## What never gets committed

`local.properties`, any `*.jks`/keystore, `.orchestration/`, `.mcp.json`, `build/` output. The `.gitignore` covers all of these, so do not force-add them.

## License

By contributing you agree that your contributions are licensed under the [GNU GPL v3](LICENSE) that covers this project. Third-party components are covered by their own licenses; see [NOTICE](NOTICE).

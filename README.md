# Recora

**Find what you saved.**

Recora is an Android-first, local-first personal digital library focused on retrieving information saved on your device.

This project includes Android implementation derived from third-party MIT-licensed source code. See [NOTICE](NOTICE) and [LICENSE](LICENSE) for attribution and licensing.

## Build

The project uses Gradle 8.13 and targets Java 17. Run `./gradlew` from the project root. This workspace currently has only JDK 25 installed; the inherited Kotlin build script compiler cannot parse its `25.0.4.1` version, so a JDK 17 installation is required to validate Android builds here.

## Project status

The inherited Android implementation is at the start of a forensic audit. Product-facing app identity, package namespace, and UX changes will follow the audit and migration plan.

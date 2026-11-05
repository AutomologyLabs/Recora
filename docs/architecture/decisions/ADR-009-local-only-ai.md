# ADR-009: Recora is local-only

**Date:** 2026-11-05

**Status:** accepted

**Deciders:** Product owner (privacy-first product direction)

## Context

Recora shipped with cloud AI integrations (Gemini/Google GenAI, Groq, a
generic OpenAI-compatible endpoint) next to its on-device engines. In the
shipped build the provider factory already resolved to the local engine
only, so the cloud code was dead weight that still carried SDKs, API-key
storage, settings UI and a consent model for a feature nobody could reach.

Keeping it was a liability: the SDKs grew the dependency graph, the API
keys were stored on the device, and every future change had to reason about
where memories might be sent.

## Decision

Recora has no cloud AI. All inference runs on the phone:

- LiteRT-LM for language enrichment (Qwen 3, downloaded explicitly).
- Vosk for speech recognition.
- ML Kit for OCR and image labelling.
- MediaPipe for text embeddings.

The provider framework, the cloud SDKs, the API-key storage, the provider
settings UI and the per-memory cloud-consent column are removed. The
network is used for exactly two things: downloading a model (an explicit
user action that carries no personal data) and reading the title of a
bookmarked page.

## Consequences

- The app is offline-capable once its models are installed; the internet
  permission remains only for model downloads and bookmark metadata.
- `MemoryEntity.allowCloudProcessing` is dropped in `MIGRATION_28_29`; the
  rows survive, only the flag disappears.
- A regression guard (`CloudAiRemovalTest`) fails the build if a cloud
  provider name, SDK or key field reappears in the shipped sources.
- `CloudAiRemovalTest`, `AppDatabaseMigrationTest` and
  `SettingsRepositoryCredentialPurgeTest` cover the removal.

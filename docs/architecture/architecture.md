# Recora R1 architecture

## Goals

Support local-first content discovery and evidence-backed retrieval. Keep original content authoritative; keep processing restartable; keep AI replaceable and optional. This is the target boundary, not a claim that inherited Recora currently implements it.

## Logical flow

```text
Recora UI
  -> application use cases
  -> domain contracts
  -> repository / processing / search interfaces
  -> Android, Room, file, index, and provider adapters
  -> local database + original references + lexical/semantic indexes
  -> ranked results with actual evidence
  -> original source preview/open/share
```

Optional enrichment path:

```text
processing request -> explicit provider policy -> local or opt-in cloud adapter
                   -> validated derived artifact with provenance -> local store
```

The search path must not require that enrichment path. Metadata and lexical retrieval remain available offline.

## Package boundaries within current app module

```text
domain/       pure product models, invariants, repository/capability contracts
application/  use cases and orchestration; no Compose or provider SDKs
data/         Room, files, settings, repository implementations
ingestion/    discovery, share/import adapters, stable identity integration
processing/   staged extraction/enrichment pipeline and worker adapters
indexing/     lexical and semantic index adapters
search/       query normalization, candidate retrieval, filters, ranker, evidence
ai/           capability interfaces and local/cloud provider adapters
security/     credential handles, content/URL validation, cloud consent policy
diagnostics/  redacted operational events and local processing status
ui/           Compose screens, ViewModels, navigation
```

These are conceptual package boundaries first. Keep one `:app` Gradle module: inherited app already has one Android entry point and module extraction provides no current isolation/build benefit. Revisit modules only with measured dependency/test/build isolation need. `domain` must not import Android, Compose, Room, MediaStore, or provider SDK packages.

## Dependency rules

- UI depends on application-facing use cases, not DAO/provider implementations.
- Application orchestration depends on domain contracts and injected interfaces.
- Data and Android adapters implement interfaces at outer boundary.
- Search depends on content/index contracts and produces evidence from actual signal data.
- AI provider adapters consume operation-specific payloads, never receive library-wide access by default.
- Credential values remain in platform-secure storage; domain/config types contain opaque handles only.
- Diagnostics may record stage, duration, item ID, and error category; never raw content, full URI, prompt, or secret.

## Migration from inherited implementation

1. Keep current application identity and `recora_db` path unchanged until installed-data requirements are resolved.
2. Capture/verify Room v17 schema and migration fixtures once JDK 17 build is available; turn schema export on before the first Recora database migration.
3. Introduce target content tables incrementally. Preserve old tables/columns while adapters read/write through a compatibility boundary.
4. Add each migration with fixture-based tests for rows, references, foreign keys, indexes, file references, duplicates, deletion, and interrupted processing.
5. Backfill derived data resumably; source records stay readable throughout. Do not use destructive migration or reset the database.
6. Namespace/application ID is a separate installation identity boundary: a Room migration cannot access another package's private database. If installed Recora data must transfer, use an explicit, user-controlled export/import or verified migration mechanism before changing the app ID.

Phase 3 defines architecture and migration constraints only. No schema, namespace, application ID, or database filename changes are authorized by this document.

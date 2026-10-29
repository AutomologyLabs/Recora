# Advanced capabilities gap analysis

Audit basis: the current `main` branch of `AutomologyLabs/Recora` (application id
`com.recora.app`, version 0.8.7 / 17), inspected read-only. No advanced
capability was implemented as part of this analysis; every "decision" below
is a recommendation for a later, separately accepted change.

Verified results quoted here come from the runs listed in
[Verification](#verification) (JVM unit tests through
`:app:testDebugUnitTest`, lint through `:app:lintDebug`, and the instrumented
suite through `:app:connectedQaAndroidTest` on the physical device).

Decisions use the vocabulary of the original capability disposition:
KEEP (works as is), EXTEND (works, needs more of the same), FIX (works but
incorrect or unsafe), IMPLEMENT (missing and worth building), DEFER (missing,
not the next thing to build).

---

## 1. Search and gallery scalability

**Existing implementation**

- `app/src/main/java/com/recora/app/ui/viewmodels/GalleryViewModel.kt` loads
  every visible memory (`MemoryDao.getVisibleMemories()`,
  `app/src/main/java/com/recora/app/data/local/dao/MemoryDao.kt:28`) and
  filters the list in memory.
- Ranking runs in `app/src/main/java/com/recora/app/search/HybridSearchEngine.kt`
  (lexical 0.6 + semantic 0.4) over
  `app/src/main/java/com/recora/app/search/LexicalSearchEngine.kt` and
  `app/src/main/java/com/recora/app/search/SemanticSearchEngine.kt`.
- The searchable document is defined once in
  `app/src/main/java/com/recora/app/search/MemoryIndexer.kt`
  (`toIndexedContent()`): title, user text, AI summary, OCR text, source name
  and tags.
- Search evidence (which field matched) is produced by the hybrid engine and
  surfaced in the gallery.

**Existing tests**

- `app/src/test/java/com/recora/app/search/HybridSearchEngineTest.kt` covers
  the hybrid ranking and the evidence records, and the benchmark
  `app/src/test/java/com/recora/app/search/LexicalBenchmarkTest.kt` measures
  the lexical ranker.
- `app/src/test/java/com/recora/app/search/SemanticSearchEngineTest.kt`
  (cosine ranking) and the device benchmark
  `app/src/androidTest/java/com/recora/app/search/SemanticBenchmarkDeviceTest.kt`.
- Verified: unit suites pass; the device benchmark passes on the phone.

**Status** Ranking quality is implemented and tested; result *volume* is not.

**Gap** Every query loads the full visible memory set into the view model and
scores it in memory. There is no Room FTS table, no paginated gallery query
and no index; a library of tens of thousands of memories makes each keystroke
O(n) over full entities, including OCR text and embeddings.

**Decision** IMPLEMENT (FTS4/FTS5 table plus a paginated query), EXTEND the
lexical engine to query FTS.

**Dependencies / migration** Room migration that creates the FTS table and its
triggers, backfill from `toIndexedContent()`, and a search path that keeps the
semantic half in memory (candidates only).

**Risks** Stale FTS rows after edits or deletions; ranking drift between FTS
and the in-memory lexical scorer; larger APK from the FTS dependency.

---

## 2. Multilingual OCR and retrieval (English / Hindi)

**Existing implementation**

- `app/src/main/java/com/recora/app/processing/OcrTextExtractor.kt` uses ML Kit
  `TextRecognizerOptions.DEFAULT_OPTIONS` (Latin script). The Devanagari
  module is declared in `app/build.gradle.kts` but its options class is not
  used, so Devanagari text is not extracted.
- The processor version is stored per memory
  (`MemoryEntity.ocrProcessorVersion`,
  `app/src/main/java/com/recora/app/data/local/entity/MemoryEntity.kt:28`),
  so OCR results can be invalidated when the engine changes.
- Extracted text is part of the searchable document
  (`app/src/main/java/com/recora/app/search/MemoryIndexer.kt`).
- Speech-to-text is separate and local: Vosk models for `en` and `hi` in
  `app/src/main/java/com/recora/app/ai/ondevice/OnDeviceModelRegistry.kt`.

**Existing tests**

- `app/src/test/java/com/recora/app/processing/OcrTextExtractorTest.kt`
  (normalization) and the device test
  `app/src/androidTest/java/com/recora/app/processing/OcrDeviceTest.kt`.
- Verified: both pass; the device test confirms Latin OCR on the phone.

**Status** English (Latin script) works end to end; Hindi is not OCR'd.

**Gap** A Hindi screenshot produces no `ocrText`, so lexical retrieval cannot
find it by its content. The app can still describe such an image through
on-device vision, and can transcribe Hindi audio, but the text path is
English-only.

**Decision** IMPLEMENT (Devanagari recognizer), KEEP the version stamp so
existing memories can be re-OCR'd selectively.

**Dependencies / migration** The Devanagari Dynamite module must resolve on
the device or the feature must fall back to the bundled Latin recognizer.
Re-OCR is a background job that touches `ocrText` and `ocrProcessorVersion`
only, so no schema migration is needed.

**Risks** Larger APK and download for the Play Services module; slower OCR on
mid-range phones; partial OCR text can dilute the lexical ranking.

---

## 3. User-corrected metadata protection

**Existing implementation**

- User corrections live in dedicated columns that the AI never writes:
  `userTitle` and `userText`
  (`app/src/main/java/com/recora/app/data/local/entity/MemoryEntity.kt:31`
  and `:19`).
- Enrichment writes only AI fields
  (`app/src/main/java/com/recora/app/data/repository/MemoryRepository.kt:289`,
  `updatedMemory = it.copy(aiTitle = ..., aiSummary = ..., aiTags = ...)`).
- Renaming a memory writes `userTitle` only
  (`app/src/main/java/com/recora/app/ui/viewmodels/MemoryDetailViewModel.kt:152`).
- The displayed title prefers the user title
  (`app/src/main/java/com/recora/app/domain/DisplayTitle.kt`).
- A changed source clears the AI fields but leaves the user fields
  (`app/src/main/java/com/recora/app/data/repository/MemoryRepository.kt:765`,
  `updateMemoryFromChangedSource`).

**Existing tests**

- `app/src/test/java/com/recora/app/domain/DisplayTitleTest.kt` covers the
  title precedence.
- No test asserts that re-enrichment or reprocessing preserves a user title
  or user text.

**Status** The protection exists in code paths, it is not pinned by tests.

**Gap** The rules are implicit: a future refactor that folds `userTitle` into
the AI update would silently discard user corrections. There is also no
"locked field" concept for user-edited tags or summaries.

**Decision** FIX (add regression tests and a single write path for AI
fields), DEFER a general field-level lock.

**Dependencies / migration** None; repository-level tests are enough.

**Risks** Low. The risk of doing nothing is silent data loss on the user's
own corrections.

---

## 4. Backup integrity, encryption and preflight

**Existing implementation**

- `app/src/main/java/com/recora/app/data/repository/BackupRepository.kt`
  exports a zip with `manifest.json`, `memories.json`, `tasks.json`,
  `collections.json`, `cross_refs.json` and the image assets.
- The manifest carries a checksum of the memory payload
  (`BackupRepository.kt:266`, `manifest.memoriesChecksum`) and the import
  fails when it does not match.
- The import enforces size and entry limits (zip-slip guard, JSON size cap)
  and is exercised by
  `app/src/test/java/com/recora/app/data/repository/BackupRepositoryImportSecurityTest.kt`.
- The app's own Android backup is disabled in the manifest; the export is the
  only user-owned copy.

**Existing tests**

- `app/src/test/java/com/recora/app/data/repository/BackupRepositoryIntegrityTest.kt`
  (checksum mismatch, format versions).
- `app/src/test/java/com/recora/app/data/repository/BackupRepositoryImportSecurityTest.kt`
  (malicious archive, oversize payload).
- Verified: both pass.

**Status** Integrity checking and import hardening exist.

**Gap** The archive is plain zip: memories, OCR text and images are readable
by anyone who gets the file. There is no preflight (a dry run that reports
what would be imported before anything is written), no manifest version
compatibility matrix, and no per-item restore report beyond the imported
count.

**Decision** EXTEND (preflight summary + restore report), DEFER encryption
(a password-protected container is a large change with key-management
consequences and can be offered later as an explicit choice).

**Dependencies / migration** Preflight needs the import logic split into
"read and validate" and "write", both on the same parser; no format change
and no migration.

**Risks** A preflight that disagrees with the real import is worse than none;
it must run the same validation code path.

---

## 5. Natural-language query planning

**Existing implementation**

- There is no planner. The gallery query is a plain string that goes to the
  hybrid engine (`app/src/main/java/com/recora/app/ui/viewmodels/GalleryViewModel.kt:144`).
- The former cloud chat and its tool-calling planner were removed with the
  chat surface (Phase A), so the app has no free-form question path.
- The on-device model can be asked to produce structured output
  (`app/src/main/java/com/recora/app/ai/ondevice/OnDeviceJsonParser.kt`), which
  is the building block a planner would need.

**Existing tests**

- `app/src/test/java/com/recora/app/ai/ondevice/OnDeviceJsonParserTest.kt`
  covers the structured-output parser, not a planner.

**Status** Missing by design, not by accident.

**Gap** "show me the bills from last week" cannot become a filter; the user
must know the app's filter vocabulary.

**Decision** DEFER. A planner is only worth it once retrieval returns
evidence and the query language is stable; a planner over the current
in-memory filter set would mostly produce filters the UI already offers.

**Dependencies / migration** Would depend on capability 1 (query planning
needs a query layer it can plan against), on the on-device model being
installed, and on a structured-output contract that can be validated.

**Risks** A planner that misinterprets a question is worse than no planner;
hallucinated filters must be rejected, not silently ignored.

---

## 6. Visual near-duplicate detection

**Existing implementation**

- `app/src/main/java/com/recora/app/domain/identity/ContentFingerprint.kt`
  computes a SHA-256 over the file bytes and
  `MemoryEntity.sourceFingerprint` is indexed
  (`app/src/main/java/com/recora/app/data/local/dao/MemoryDao.kt:69`). This
  detects *identical* files only.
- `app/src/main/java/com/recora/app/domain/identity/ContentIdentityResolver.kt`
  resolves the identity of a capture, and
  `app/src/main/java/com/recora/app/utils/FileUtils.kt` computes the
  fingerprint for new captures.
- There is no perceptual hash, no thumbnail comparison and no clustering.

**Existing tests**

- `app/src/test/java/com/recora/app/domain/identity/ContentFingerprintTest.kt`,
  `app/src/test/java/com/recora/app/domain/identity/ContentIdentityResolverTest.kt`,
  `app/src/test/java/com/recora/app/utils/FileUtilsFingerprintTest.kt`.
- Verified: all pass.

**Status** Exact-duplicate protection exists; near-duplicates do not.

**Gap** The same screenshot saved twice with a changed byte (different
quality, re-encoded, or one pixel different) becomes two separate memories.
The gallery shows both; the user has no way to see that they are the same
picture.

**Decision** IMPLEMENT (perceptual hash, e.g. dHash on a 64px thumbnail,
stored next to the fingerprint), EXTEND the gallery with a "similar" action.

**Dependencies / migration** A new column (`perceptualHash`) plus a Room
migration and a backfill that computes the hash for existing images. The
embedding model is not required; the hash is computed locally.

**Risks** False positives on images that share layout (forms, blank pages);
the backfill is I/O heavy on a large library and must be a resumable
background job.

---

## 7. Persistent saved searches

**Existing implementation**

- There is no saved-search entity, table or screen.
- The closest feature is the private recent-query list in
  `app/src/main/java/com/recora/app/data/repository/SettingsRepository.kt`
  (DataStore key `recent_search_queries`, max 5 entries, user-clearable),
  surfaced in the gallery search field.
- Queries are not persisted with the gallery, not named and not re-run.

**Existing tests**

- `app/src/test/java/com/recora/app/data/repository/SettingsRepositoryRecentQueriesTest.kt`
  (storage, cap, clearing).
- Verified: passes.

**Status** Recent queries exist, saved searches do not.

**Gap** A query the user found useful is one swipe away from being lost; the
user has to retype it. There is also no place for a query that is meant to
run again ("waiting for invoices").

**Decision** IMPLEMENT (a `saved_searches` table with a name, query, filter
and optional schedule), EXTEND the gallery with a saved-searches sheet.

**Dependencies / migration** New entity plus a Room migration (version 28),
a repository, and a sheet in the gallery; the query itself stays a string
plus the existing filter vocabulary, so capability 1 (a query layer) makes
this easier, not harder.

**Risks** A saved search that returns different results over time (the
library changes) may be read as a bug; the sheet should show the last run
count.

---

## 8. Model revision tracking and selective reprocessing

**Existing implementation**

- The model catalogue pins every model to a size and a SHA-256 digest
  (`app/src/main/java/com/recora/app/ai/ondevice/OnDeviceModelRegistry.kt`).
- Installed payloads are verified against that catalogue
  (`app/src/main/java/com/recora/app/ai/ondevice/OnDeviceModelManager.kt`,
  `verifyInstalled()`); an extracted archive carries an install marker with
  the catalogue digest and a digest of the unpacked tree.
- The OCR processor version (`MemoryEntity.ocrProcessorVersion`) and the
  embedding model version (`MemoryEntity.embeddingModelVersion`) are stored
  per memory.
- Enrichment results carry no model version: `aiTitle`, `aiSummary`,
  `aiTags`, `aiImageAnalysis` and `aiAudioTranscription` do not record which
  model produced them.
- Reprocessing exists as a whole-memory operation (processing worker status
  `PENDING`/`PROCESSING`/`COMPLETED`/`FAILED` in
  `app/src/main/java/com/recora/app/data/local/dao/MemoryDao.kt:72`); there
  is no selective re-run per field.

**Existing tests**

- `app/src/test/java/com/recora/app/ai/ondevice/OnDeviceModelIntegrityTest.kt`
  (reuse only a verified model, reject wrong size/digest, reject a tampered
  extraction, keep the previous model after a failed replacement, no
  re-download when the catalogue entry is unchanged, concurrency).
- `app/src/test/java/com/recora/app/ai/ondevice/OnDeviceModelManagerTest.kt`
  (download, resume, zip-slip, extraction).
- `app/src/test/java/com/recora/app/ai/ondevice/OnDeviceModelRegistryTest.kt`.
- Verified: all pass.

**Status** The *model* side is covered; the *data* side is not.

**Gap** After an on-device model update (for example Core 0.6B to Pro 1.7B)
there is no way to tell which memories were enriched by which model, and no
way to re-enrich only the stale ones. OCR and embeddings already track their
processor version, so the pattern exists but is not applied to the LLM
fields.

**Decision** EXTEND (store the enrichment model id/version with the AI
fields, and add a "re-enrich stale memories" background job), IMPLEMENT a
per-field reprocess request.

**Dependencies / migration** New columns on `memories` (Room migration to
version 28, same migration that capability 7 needs) and a worker that selects
rows whose stored version differs from the installed model version.

**Risks** Re-enriching changes titles and tags; the user edits are
protected (capability 3), but AI tags merge
(`mergeTags(...)` in `MemoryRepository.kt`) and can accumulate over repeated
runs. The job must be interruptible and rate limited.

---

## Verification

| Check | Command | Result |
|---|---|---|
| JVM unit tests | `./gradlew :app:testDebugUnitTest` | pass (all suites, including the new model-integrity, viewer-page and diagnostics-sanitizer suites) |
| Lint | `./gradlew :app:lintDebug` | pass, no new warnings |
| Release build | `./gradlew :app:assembleRelease` | pass (`lintVitalRelease` included) |
| QA build + tests | `./gradlew :app:assembleQa :app:assembleQaAndroidTest` | pass |
| Instrumented tests | `./gradlew :app:connectedQaAndroidTest` (phone, arm64) | pass, including the new full-screen viewer suite |

Device note: on MIUI/HyperOS the instrumented runner cannot start its test
activity unless the background-pop-up app op is allowed
(`adb shell appops set com.recora.app 10021 allow`). The same restriction
applies to `adb install` of a new APK.

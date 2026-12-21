# Recora implementation audit

> **Status: historical Phase 1 snapshot.** This document records the source
> audit of the imported upstream code, before the Recora rewrite. It is kept
> as the record of that decision, not as a description of the current app.
> Statements below about the application id, the Room version, the OCR and
> embedding support, the on-device AI, the search stack and the provider
> set were true for the imported code and are **not** true today. For the
> current state see `docs/development/IMPLEMENTATION_STATE.md` and
> `docs/audit/ADVANCED_CAPABILITIES_GAP_ANALYSIS.md`.
>
> Known stale claims, corrected by reference: the app id is `com.recora.app`
> (not `com.example.recora`), the schema is at version 29, OCR is local
> (ML Kit), embeddings and hybrid lexical/semantic search exist, the
> on-device engine ("Recorai") is the only AI provider, the cloud providers
> (with their SDKs, API-key storage and settings UI) and the chat surface
> were removed, and the app was verified on a physical device.

Audit basis: cloned the upstream Recora repository HEAD and imported the Android project source. Findings below describe inspected source, not verified runtime behavior. Initial build attempt was blocked by missing JDK 17 and Android SDK; both are now installed locally, and baseline compile/unit-test tasks pass. No emulator/device runtime audit has been performed.

## Repository and build map

- Android project is nested in upstream `Recora/`; source of truth is a single `:app` module.
- Kotlin, Jetpack Compose, MVVM, Hilt, Room, DataStore, WorkManager, Retrofit/OkHttp, Gemini SDK, Groq SDK, MediaPipe GenAI, Coil, and Jsoup are declared in `app/build.gradle.kts` and `gradle/libs.versions.toml`.
- Gradle wrapper is 8.13. Android config declares compile/target SDK 36, min SDK 24, Java/Kotlin target 17, namespace and application ID `com.example.recora`.
- Android source is under `app/src/main/java/com/example/recora`; Compose screens and ViewModels share this package with persistence, network, workers, services, and utilities.
- Upstream repository also contains marketing pages, release notes, and a draft service outside the Android app. These were not imported into Recora baseline.
- Upstream top-level `LICENSE` is MIT, copyright upstream author (2025). Recora retains it and records source attribution in `NOTICE`.
- The root project has one Android unit-test sample and one instrumentation-test sample; no meaningful migration, ingestion, search, provider, or security test suite was found.

## Current architecture

Observed flow:

```text
Compose screens
  -> Hilt ViewModels
  -> MemoryRepository / SettingsRepository
  -> Room DAOs, FileUtils, GeminiService, WorkManager
  -> Room / app-private files / provider SDKs / GitHub API / URL fetches
```

There is no distinct domain or use-case layer. `MemoryRepository` depends directly on Android `Context`, WorkManager, DAOs, settings, GeminiService, file utilities, URL extraction, and widget refresh. ViewModels also access Android exceptions and settings directly. `ChatTools` is a Kotlin object with mutable global DAO/provider state, `runBlocking`, and direct Room queries. `AIProvider` abstracts providers but lives under `data.remote.ai` and is chat/analysis-oriented rather than a domain capability contract.

## Persistence

`AppDatabase` is Room version 17 with schema export disabled. Tables/entities: `memories`, `tasks`, `collections`, `memory_collection_cross_ref`, `chats`, `chat_messages`. IDs are auto-generated integers. `MemoryEntity` is a broad row combining source references, user text, bookmark metadata, AI title/summary/tags/image analysis/transcript/actions, timestamp, string status, visibility, and chat export. No stable content hash, source identity abstraction, index version, OCR artifact entity, embedding, or processing history is present.

Migration objects cover 8→9 through 16→17, not versions 1-7. Existing migration tests/schema snapshots are absent. `MIGRATION_14_15` catches all exceptions and continues, risking a Room schema mismatch. Several migrations tolerate duplicate-column errors based on exception-message text. No destructive fallback was seen. The app database is named `recora_db`.

`tasks.memoryId` has an `ON DELETE CASCADE` foreign key. The memory/collection cross-reference uses `NO_ACTION`; `MemoryRepository.deleteMemory` deletes the memory without deleting cross-reference rows first. Current file deletion removes `imageUri` and `audioFilePath`; it does not iterate `imageUris`. Optional "sync deletion" may delete the original MediaStore item after a user setting is enabled. These semantics need targeted tests before any persistence migration.

## Ingestion and processing

- **Screenshots:** `ScreenshotObserver` registers a `MediaStore.Images` content observer. It checks names for "screenshot", does not perform an initial full-library scan, uses `MediaStore.Images.Media.DATA` for path dedupe, and keeps dedupe sets only in process memory. If media permission is absent, it registers a non-recursive observer; no permission-change restart path was found in app startup. `onChange` enqueues non-unique expedited workers and displays a Toast.
- Screenshot-specific worker input calls `createMemoryFromUri`, which copies the image and inserts a `PENDING` placeholder; AI analysis occurs only through later pending-memory processing.
- **Images, text, audio, URLs, camera, share:** source has capture screens/activities, SEND aliases, PROCESS_TEXT, bookmark extraction, and app-private file copies. `MemoryRepository.savePendingMemory` persists source data before enqueueing AI processing. Document/PDF discovery was not found.
- **URL capture:** Jsoup fetches a supplied URL and extracts page metadata; an image URL may be downloaded via `URLConnection`. No scheme/host allowlist, redirect policy, response-size bound, or content-type validation is evident in these paths.
- **Processing:** WorkManager has a 15-minute periodic memory worker plus one-time workers. Statuses observed are `PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`; DAO claims only pending/failed rows. A killed worker can leave `PROCESSING` rows unclaimed on later runs. Retry is selected for network exceptions; other provider/processing failures become `FAILED`. There is no visible stage-level progress/version state, cancellation contract, battery/storage policy, or consistent unique-work policy.
- **AI processing locality:** images are resized to max dimension 1024 and JPEG quality 80 in `GeminiService`; extraction/analysis is delegated to selected AI provider. Groq sends audio to Whisper transcription. No local OCR implementation or OCR library use was found. `LocalAIProvider` explicitly describes its media paths as text-only and ignores image/audio inputs.

## Search and retrieval

- `GalleryViewModel` loads all visible memories and filters in memory by substring over AI title, summary, and tags; type filters are also in-memory.
- `ChatTools.queryMemories` loads all visible memories and performs substring matching over AI title, summary, tags, user text, image analysis, and audio transcription, with optional dates/collection/order/limit. This is exposed to remote chat providers as tool execution.
- `ChatDao.searchChats` is SQL `LIKE` over chat title/summary. No Room FTS table, query normalization, OCR text index, embedding generation, vector index, semantic candidate retrieval, ranking model, reranker, or result evidence implementation was found.
- The "semantic retrieval" description in upstream README is not supported by these inspected retrieval paths. Cloud LLM function-calling can translate a request into local substring/database filters; it is not semantic vector search.

## AI and network flows

| Caller/provider | Destination | Content leaving device / purpose | Authentication and storage |
|---|---|---|---|
| `MemoryRepository` → `GeminiService` → Gemini provider | Google GenAI SDK; explicit model-list request to `generativelanguage.googleapis.com` | Processed image bytes, full audio bytes, user text, bookmark URL/title/description, system prompt, and collection names for analysis; chat messages and optional media for chat | Gemini key stored in `EncryptedSharedPreferences`; model-list helper places key in URL query. SDK endpoint details are delegated to library. |
| `MemoryRepository` → `GeminiService` → Groq provider | Groq SDK | Image bytes and prompt data for vision; audio bytes sent to Whisper transcription; resulting transcript and user/bookmark metadata used in analysis | Groq key stored in `EncryptedSharedPreferences`; SDK endpoint not explicit in app source. |
| `MemoryRepository` / chat → OpenAI-compatible provider | User-configured base URL plus `/chat/completions` | System prompt, user text, bookmark metadata, image data encoded into request; chat history and tool results may contain saved memory fields | Custom key stored encrypted; endpoint URL/model in DataStore. No HTTPS-only validation for custom URL was found. |
| `MemoryRepository` → `GeminiService` → `LocalAIProvider` | On-device MediaPipe model file | Text prompt only for supported paths; image/audio explicitly ignored | Model path in DataStore; local model file selected by user. |
| `UpdateCheckWorker` → `GitHubService` | the upstream repository's GitHub releases API URL | Scheduled daily GET for release metadata; no saved-content payload seen | No auth for GET. |
| `FeedbackRepository` → `GitHubService` | GitHub issue API for Recora | User message, device info, and optional Logcat dump (user-selected) | `GITHUB_TOKEN` inserted into `BuildConfig` from `local.properties`; therefore bundled in built app when configured. Authorization header is redacted, but debug BODY logging is enabled for this Retrofit client. |
| `UrlMetadataExtractor` / `FileUtils` | URL supplied by user or extracted page image URL | Page fetch and image download for metadata/preview | No provider credential; URL validation and size limits not evident. |

Provider choice and encrypted API-key settings exist, but screenshot auto-index preference is not a distinct cloud-consent control. The worker may send content to configured cloud provider as background processing. No analytics SDK was found in declared dependencies; raw content and URIs are nevertheless written to Android logs in several paths (`MemoryRepository`, `ScreenshotObserver`, `FileUtils`, `ChatTools`, chat services). `LogUtils` can collect Logcat for explicitly submitted feedback.

## Android permissions and security observations

Manifest requests INTERNET, network state, microphone, foreground services, camera, storage/media image access, notifications, overlay, and boot-receiver permission. Camera is declared required, which excludes devices without camera despite retrieval not requiring one. Several components are exported for launcher, share, PROCESS_TEXT, calendar, and Quick Settings contracts; each intent input requires validation review. `recora://detail` is declared as deep link. Backup is disabled. FileProvider is non-exported with URI grants.

User-saved text, URLs, images, and audio are passed to models as data, but no structural boundary or prompt-injection defense was identified in the inspected app path. AI-derived `actions` can be persisted as tasks when auto-reminders is enabled, while notification intents rely on explicit user taps. Raw content/URI logging is present. Arbitrary OpenAI-compatible URLs, Jsoup fetches, download size/type validation, and provider response parsing need security tests. No hard-coded credential pattern was found in imported source; `BuildConfig.GITHUB_TOKEN` remains a build-time credential exposure risk.

## Inherited capability disposition

| Capability | Decision | Evidence and rationale |
|---|---|---|
| Android Gradle app, Compose, Hilt, single `:app` module | ADAPT | Useful build/UI foundation; keep module count small and establish product boundaries incrementally. |
| Room/DAOs/local persistence | ADAPT | Useful local store, but schema is memory/chat/task-centric, has no stable content identity/search indexes, no exported schemas/tests, and deletion concerns. |
| Screenshot MediaStore observer | ADAPT | Useful signal source, but filename-only filtering, no initial scan, path column usage, permission lifecycle, and process-local dedupe are inadequate for reliable indexing. |
| Image/photo capture and original preview/share | ADAPT | Reusable Android handling; align around immutable source references, permissions, accessibility, and Recora UX. |
| URL/text/Share Sheet capture | ADAPT | Supports "save anything"; URL fetching needs validation and these remain ingestion support, not primary product surface. |
| Audio capture/transcription | DEFER | Potential supporting input, but current cloud-only/large-payload behavior and R1 priorities require separate acceptance and privacy assessment. |
| PDF/document discovery | REPLACE | No discovery implementation found; R1 needs broader supported source discovery and local text extraction. |
| Background WorkManager foundation | ADAPT | Existing workers provide a starting point; status recovery, uniqueness, cancellation, constraints, idempotency, and observability need redesign. |
| Cloud image analysis/OCR-like descriptions | ADAPT | Can remain optional enrichment; does not provide local OCR or deterministic offline search. |
| LocalAIProvider | ADAPT | Reusable optional local text model adapter; source explicitly ignores image/audio, and no embedding/OCR capability is implemented. |
| AI provider interface/factory | ADAPT | Multi-provider seam exists but couples data-layer AI to chat and whole-memory analysis; evolve into capability-based interfaces without domain SDK coupling. |
| Gemini/Groq/OpenAI-compatible remote adapters | ADAPT | Candidate optional Tier 2 providers behind explicit opt-in and minimum-payload controls; audit payload/privacy/error paths before enabling. |
| Gallery substring filters | ADAPT | Deterministic baseline idea exists, but searchable fields omit user text and source metadata in UI and all data is filtered in memory. |
| ChatTools memory lookup / LLM tool calling | REPLACE | It is substring filtering wrapped in a cloud chat flow, not semantic retrieval; Recora needs local lexical/semantic retrieval and evidence. |
| OCR, embeddings, vector retrieval, hybrid ranking, search evidence | REPLACE | No local OCR, embeddings, vector index, hybrid ranker, or real evidence layer found. |
| Chatbot and chat persistence | DEFER | General AI chat is outside R1 FIND; preserve source during audit, then isolate or remove only after dependency and data decisions. |
| Tasks, reminders, calendar actions, task export | DEFER | R2/R3 scope; keep out of R1 retrieval priorities. |
| Collections | DEFER | Manual organization is not core R1; simple metadata filters take precedence. Reassess only if benchmark shows retrieval need. |
| Widgets, edge overlay, gesture service, Quick Settings capture | DEFER | Not needed to prove retrieval; costly permissions/services and branding/privacy burden. Reassess after core UX. |
| Update checker and Recora GitHub endpoints | REMOVE | Product-specific release URL and feedback issue endpoint do not belong in Recora baseline; do not migrate old endpoint/token behavior. |
| Feedback/log export | DEFER | User-submitted diagnostics are not required for R1; any future implementation needs explicit disclosure and removal of embedded GitHub token. |
| Backup/restore code | ADAPT | Local export supports user agency, but inspect format and test integrity/deletion before relying on or changing it. |
| Recora marketing website and release materials | REMOVE | Not required Android implementation; product-facing Recora docs should be written for Recora rather than globally replacing historical source content. |
| MIT license and upstream copyright | REUSE | Preserve applicable notice in `LICENSE` and source attribution in `NOTICE`. |

## Phase 1 conclusion and gate

The existing app is a useful Android capture/persistence/UI foundation, not an R1 search implementation. Keep the project build baseline and adapters for incremental work. Before schema or namespace changes, obtain a working JDK 17 build environment and add database fixture/migration tests. Do not claim local OCR, semantic embeddings, offline AI enrichment, or cloud opt-in from existing code.

Gate: audit complete from source inspection; baseline build/tests subsequently pass with local JDK 17 and SDK 36, but device runtime behavior remains unverified. No major rewrite or schema migration was performed in this phase.

## Unresolved questions

- Which Android API/device versions define supported media access and representative performance targets?
- What stable Recora application ID/domain is authorized for release and deep links?
- Must data from an installed copy of the upstream app be imported into Recora, or is Recora a clean install with optional user-controlled backup restore?
- Which cloud providers, if any, should remain available in R1, and what exact consent moment governs each operation?
- What local OCR/embedding libraries and device resource limits pass the R1 benchmark? Decide only after benchmark and dependency/license review.
- What license notices are required by each resolved Gradle dependency? The upstream MIT code license is verified; full third-party license compliance remains unaudited.

# Implementation State

Current phase: Toolchain modernization and local-only AI (v0.8.7)
Completed phases: R1 complete; R2 UNDERSTAND; R3 ACT; security passes 1 and 2; releases v0.3.0, v0.4.0-v0.4.3, v0.5.0, v0.6.0, v0.7.0, v0.7.1
Current milestone: Cloud AI removed, build stack on Gradle 9.8.2 / AGP 9.5.0 / Kotlin 2.4.21
Release commit: 038c196 chore: release v0.7.1
Test status: Full unit suite green; `assembleQa`, `assembleRelease` (R8 + resource shrinking) and `lintQa` pass.

## Toolchain modernization and local-only AI (2026-11-05)

PHASE: modernize the build stack, add tap haptics, remove every cloud AI integration
OBJECTIVE: current stable Gradle/AGP/Kotlin/KSP, haptic feedback on taps, and a local-only app with no Gemini/Groq/OpenAI-compatible code left.
IMPLEMENTED:
- Build stack: Gradle 9.8.2, AGP 9.5.0, Kotlin 2.4.21, KSP 2.3.13, Hilt 2.60.1, Compose BOM 2026.09.00, Room 2.8.5, WorkManager 2.12.0, compileSdk 37 / targetSdk 36. AGP 9's built-in Kotlin replaced the `kotlin-android` plugin; the root buildscript pins KGP and KSP so both stay on one compiler line.
- JDK: the build runs on JDK 21 LTS (Gradle daemon), the app bytecode target stays at Java 17 (the highest level AGP 9 needs for the current AndroidX set). JDK 25 was not adopted because the Kotlin/KSP/Hilt/R8 line is verified on 21.
- Haptics: one shared helper (`ui/components/Haptics.kt`) drives Compose `LocalHapticFeedback` with the platform keyboard-tap channel on every primary tap target. No new dependency, no VIBRATE permission; the system touch-feedback setting still governs.
- Cloud AI removed: the Gemini/Google GenAI SDK, the Groq SDK, the OpenAI-compatible endpoint, the provider interface, the provider factory, the API-key storage (EncryptedSharedPreferences), the provider settings UI, the model selectors, the cloud consent settings and the per-memory cloud-consent column are gone. The local engine moved to `ai/ondevice/OnDeviceEnricher.kt` behind `ai/MemoryAnalysisService.kt`.
- Schema: Room 28 -> 29 drops `allowCloudProcessing`; every memory row survives.
- Cleanup: 78 unused strings removed from all seven locales, the stale cloud onboarding copy rewritten as local-only, the AI settings card no longer asks for a provider and an API key, the analysis DTOs moved out of the `data.remote` package, the debug/release network-security duplicates collapsed into one HTTPS-only policy in `main/res/xml`, and the dead R8 keep rules (GenAI, Jackson, Groq, ChatTools, Room Paging) removed.
- The user system prompt (Advanced settings) is now actually applied: `OnDevicePrompts` appends it to the enrichment prompt, which the local-only path had silently ignored.
REUSED:
- The on-device stack (LiteRT-LM, Vosk, ML Kit OCR/labeling, MediaPipe embedder), the existing model download manager with digest verification, and the Room/FTS search stack.
ADAPTED:
- `SettingsRepository` now purges the retired cloud credentials from the device instead of migrating them, and keeps no secret store at all. The purge logs a failure instead of crashing the app start.
DEFERRED:
- Coil 3, Paging 3, Media3, a baseline profile module and macrobenchmark: each needs its own measurement round (see the audit report).
TESTS:
- `CloudAiRemovalTest` fails the build if a cloud provider name, SDK or key field reappears in the shipped sources or the version catalog.
- `AppDatabaseMigrationTest` covers the 28 -> 29 migration.
- `SettingsRepositoryCredentialPurgeTest` proves the retired cloud keys are deleted from the device.
- Full unit suite green (265 tests), `assembleQa`, `assembleRelease` and `lintQa` pass.
DOCUMENTATION:
- `docs/architecture/decisions/ADR-009-local-only-ai.md`, `docs/architecture/on-device-ai.md`, `README.md`.
KNOWN RISKS:
- minSdk stays 35: the media permission path is the API 33+ granular model only, and there is no legacy `READ_EXTERNAL_STORAGE` path, so lowering it would ship broken indexing on Android 12 and older.
- The device suite has one known flake (`GalleryDrawerNavigationTest`) that passes standalone and fails only under load.

## Brief phases A-G gate

PHASE: A-G - product brief execution (navigation, utility polish, runtime model delivery)
OBJECTIVE: Ship the approved brief end to end: chat removal, one-tap menu, image-first detail with gallery-wide viewing, runtime model delivery, P1 utility polish, and release validation.
IMPLEMENTED:
- Phase B: chat product and tables removed (Room v27 folds legacy chat text into `userText` so old rows stay searchable); top menu now carries Tasks, Activity Stats, Trash, Hidden, Indexing status and Settings; the `taskScreenEnabled` toggle is retired.
- Phase C: gallery overflow menu opens on a single tap, guarded by `GalleryMenuOneTapTest`. No product change was needed: the pre-Phase-B build also opened on one tap, so the earlier failures were device interference, not a code defect.
- Phase D: detail route keeps a collapsed sheet over a full-bleed image-first hero; the gallery passes the visible order to the detail route, the viewer browses across memories with previous/next chevrons, and the viewer session (open, memory id, attachment index) is persisted with `rememberSaveable`.
- Phase E: no models ship in the APK. Recorai models download at runtime through `ModelDownloadWorker` with resumable range requests (206 plus `Content-Range` validation), verified archive extraction, atomic install with `.previous` fallback, and device capability checks (RAM, free storage, 200 MB reserve). Debug APK dropped from 517 MB to 160 MB.
- Phase F search: clear action in the field, visible active query and filter with reset, actionable empty result state (natural-language examples, supported content types, indexing note), thin non-blocking progress hint, and private recent queries stored in the app DataStore with a user-visible clear.
- Phase F indexing: gallery menu entry opens a status sheet with queued, processing, indexed and failed counts, model readiness, explanations for items that are not searchable yet, and retry for failed memories. Settings now reports failed items separately.
- Phase F metadata: OCR text is copyable from the details panel, Share and Edit sit inside the panel, original date and source appear only when the source metadata is reliable, and trash or hide actions offer an Undo snackbar. Delete copy no longer claims a permanent delete.
- Phase F performance and accessibility: one Coil image loader with a bounded 64 MB disk cache, viewer decodes capped to the viewport, TalkBack labels for tiles, viewer overlay and the collapsed sheet handle, 48 dp touch targets, and the viewer bottom overlay no longer overlaps the back button.
REUSED:
- Existing Room store, WorkManager scheduling, hybrid search ranker, Coil, Hilt worker factory and the seven-locale string set.
ADAPTED:
- `SettingsRepository` gained the private recent-query key; `SettingsViewModel.ProcessingCounts` now separates failed from queued.
REPLACED:
- The chat feature, chat tables and the task-screen preference are gone; the legacy `type` and `chatExport` columns stay only for schema and backup compatibility.
DEFERRED:
- Bulk export, bulk actions, P2 items and every feature outside the approved five Phase F groups.
- The device keeps its 931 MB Recorai Pro model installed after the runtime download check; removal is a one-tap action in Settings.
TESTS:
- `testDebugUnitTest` green, including the new `IndexingCountsTest` and `SettingsRepositoryRecentQueriesTest`.
- `assembleDebug`, `assembleDebugAndroidTest` and `assembleRelease` pass; `lintVitalRelease` reports no errors.
- Physical device (MIUI, API 35): search clear, reset, empty state, recent queries, indexing status sheet, OCR copy, Undo snackbar, viewer next and previous chevrons with two memories, and a full 931 MB runtime model download that installed successfully. Font scale 1.5 checked on gallery, search and detail screens.
VALIDATION:
- Debug APK installed over the previous build; release build re-verified after the final change.
KNOWN RISKS:
- The emulator on this host still segfaults, so device verification stays on physical hardware.
- The leftover gallery item "Memorial Charges Calculation" was left in place: it is the user's own capture, so removing it stays their call.
DOCUMENTATION:
- `docs/development/IMPLEMENTATION_STATE.md`.
GIT STATUS:
- Clean after the phase commits; build output ignored.
COMMIT:
- `aed13db` refactor chat removal, `20191de` feat tasks in top menu, `3344e99` test menu one tap, `1974e42` feat image-first detail and gallery viewer, `c630f15` feat runtime model delivery, `8af4ce6` feat search, indexing status, metadata and accessibility polish.
PHASE GATE: PASS - all seven brief phases implemented, validated on device and committed.
NEXT PHASE: release packaging and store submission.

## Final integration repairs and acceptance validation

PHASE: integration repairs (viewer, model install, viewer context) and acceptance validation
OBJECTIVE: Put the details panel inside the full-screen viewer, make the archive-model install transactional, replace the id list in the navigation arguments with a bounded, restorable viewer context, and align the backup-encryption plan with the approved advanced scope.
IMPLEMENTED:
- Viewer: the details panel now belongs to the viewer. A swipe up opens it over the image, a swipe down closes it again, and a tap still only toggles the title overlay. The panel shows the metadata of the memory that is on screen (title, date, source, processing status, summary, tags, OCR text) and its actions (Share, Edit, Copy text, Add task, Move to trash, Open details). The TalkBack action "Show details" opens the same panel, and the full detail route stays the place for the related items and the remaining actions.
- Viewer browsing: the viewer pages through the memories of the active browsing context in gallery, search or collection order, keeps the panel and the memory chevrons on the visible memory, resets the zoom per image, and keeps a zoomed pan from paging. An unreadable or deleted file shows "Image unavailable" instead of an empty screen.
- Viewer context: the navigation route carries a small descriptor (kind of list, identifier, search query and filter, selected memory, attachment index) instead of the id list of the whole gallery. The descriptor is base64url encoded, because the navigation route decodes its query argument once and a plain url-encoded string would be decoded twice. The viewer keeps a bounded window of neighbours: gallery and collection contexts resolve them with bounded database queries, a search context rebuilds the ranking the gallery showed (off the main thread), and a single memory is the fallback. A memory that no longer exists falls back to the single-item viewer instead of an empty one, and the selection survives a process recreation.
- Collection navigation: a collection detail opens the viewer with the collection as its context, so the viewer pages through the collection in the collection's own order. A collection lists the live memories only, so the collection grid and the viewer page through exactly the same items.
- Late-arriving pages: the browsing window is loaded in the background, so the viewer can open before its pages are there. The viewer then shows the restored selection instead of the first page of the list.
- Model install: an archive is unpacked into a staging directory, the install marker is written there and the staged tree is verified before anything is promoted. The marker now lives inside the model directory, so the promotion is a single rename and model and marker always move together. A marker that cannot be written fails the installation, the previous model stays on disk until the new one verifies, a failed promotion puts the old model back, and an interrupted promotion is recovered from the backup directory on the next check.
- Backups: the gap analysis now separates what exists (zip export, payload checksum, import hardening) from what is missing (encryption, restore preflight, recovery guarantees), and records password-protected authenticated encryption as an approved later phase with the scope, the key-derivation rules and the tests and security review that must be in place before encrypted-backup support can be claimed. Existing backups are not encrypted.
REUSED:
- Existing Room store and DAO queries, the hybrid search engine, the seven-locale strings, the gallery and collection screens, the model catalogue and the download worker.
ADAPTED:
- `MemoryDetailViewModel` resolves the viewer window and the visible memory; `GalleryViewModel` and `CollectionDetailScreen` describe the browsing context instead of handing over a list of ids; the detail route takes a `context` argument.
DEFERRED:
- The eight advanced capabilities and the encrypted backup format stay unimplemented; the encryption work needs its own phase with a security review.
TESTS:
- New `ViewerContextTest` (round trip, broken descriptor, a query with special characters, no id list in the argument) and `ViewerWindowTest` (bounded window, neighbour resolution, extension, deleted memory, single item).
- New `ViewerNeighbourQueryTest` against a real Room database: the gallery and the collection neighbour queries return the same order as the list the user was looking at, the id is the tie-break, and trashed or hidden memories are skipped on both sides.
- New `OnDeviceModelInstallTest` (marker-write failure, failed promotion keeps the previous model, interrupted promotion recovery, missing marker, empty archive, zip-slip entry, reuse of a valid model).
- Rewritten `FullscreenImageViewerTest`: the panel opens inside the viewer, swipe-down collapses it without navigating away, the panel follows the visible image, a zoomed image does not page, an unreadable image shows the placeholder, the viewer asks for more of the list at the edge, the shown image survives a process recreation, and the viewer opens on the selection when the pages arrive late.
- `testDebugUnitTest` green (242 tests, 0 failures); `lintDebug` 0 errors and no new warnings; `assembleDebug`, `assembleQa`, `assembleQaAndroidTest` and `assembleRelease` pass.
VALIDATION:
- Instrumented suite on the physical phone (MIUI, API 35): 17 tests green in the previous pass, including the rewritten viewer suite (panel opens inside the viewer, swipe-down collapses it without navigating away, the panel follows the visible image, a zoomed image does not page, the placeholder for an unreadable image, the edge request for more of the list, and the restored selection).
- Manual check on the phone with the user's own memory: the viewer opens on the image alone, a swipe up shows the panel inside the viewer (title, date, source, tags, summary, Share, Edit, Move to trash, Open details) while the image stays visible, a swipe down collapses the panel without leaving the viewer, and Back returns to the detail screen.
- Not re-run in the last pass: no device was reachable. The MIUI phone stopped advertising its wireless-debugging service, and every local AVD (`fresh33`, `fresh29`, `api36`) dies with a segmentation fault 20 to 40 seconds into the boot, with and without KVM acceleration, with and without snapshots and with different GPU and memory settings. The viewer suite grew to 18 tests (the late-arriving pages case) and still has to be run on a device before the next release; the JVM suites cover the same decisions.
- MIUI note: the background-pop-up app op has to be allowed right before each run (`adb shell appops set com.recora.app 10021 allow`); MIUI resets it, and without it the runner hangs instead of starting the test activity.
KNOWN RISKS:
- A search context rebuilds the ranking in the detail screen, so it loads the corpus the same way the gallery does. That is the existing search architecture and not a new scaling problem, but it is the heaviest path of the viewer.
- The local AVDs (`api36`, `fresh33`, `fresh29`) die during startup on this host, so device verification depends on the physical phone being reachable.
- The gallery, hidden and collection queries now order by `creationTimestamp DESC, id DESC`. The tie-break only changes the order of items captured in the same millisecond.
- A collection now lists the live memories only. A trashed or hidden memory stays in the collection itself and is still reachable through Trash and Hidden, but it no longer shows up in the collection grid.
DOCUMENTATION:
- `docs/audit/ADVANCED_CAPABILITIES_GAP_ANALYSIS.md` (backup-encryption scope, model install), `docs/development/IMPLEMENTATION_STATE.md`.
PHASE GATE: PASS for the repairs, the unit tests, lint and all builds. The instrumented device run is still open: no device was reachable in the last pass (see VALIDATION).

## Final acceptance repair and advanced audit

PHASE: acceptance repairs, advanced capability audit, release validation
OBJECTIVE: Repair the full-screen viewer and the installed-model integrity, keep the branding and diagnostic export honest, audit the eight advanced capabilities without building them, and validate on the device.
IMPLEMENTED:
- Viewer: opens on the image alone (no title, date or action overlay), the overlay no longer hides itself after four seconds, a tap only toggles that overlay, a vertical swipe up opens the details panel and a vertical swipe down closes it, and TalkBack gets a "Show details" custom action as the gesture-free alternative.
- Viewer browsing: the viewer pages horizontally through the images of the memories in the active gallery, search or collection order instead of only the attachments of one memory; the details panel follows the shown memory, zoom resets when the image changes, a zoomed pan never pages, and an unreadable or deleted file shows an "Image unavailable" placeholder instead of a black screen. The per-memory chevrons stay and now move a whole memory inside the same page list.
- Model integrity: an installed model counts as installed only when it matches its catalogue entry (size, SHA-256, revision). `download()` reuses only a verified payload, a catalogue change forces a re-download, an app update does not, extracted archives carry an install marker with the archive digest and a digest of the unpacked tree, verification and installation share one lock, and a failed replacement leaves the previous model in place. The settings screen distinguishes not installed, verified and failed integrity, with a re-download action for a failed model.
- Diagnostics: the support report no longer carries file paths or file names (absolute paths and file names are stripped from the error buffer, the crash reports and the own logcat), and the app no longer logs model paths or a resolved location.
- Branding: "Recora" is the app and "Recorai" is the on-device engine; that split is now stated in the audit instead of being renamed.
REUSED:
- Existing hybrid search, Room store, WorkManager worker, Coil loader, seven-locale strings and the SAF backup format.
ADAPTED:
- `MemoryDetailViewModel` loads the gallery-ordered siblings for the viewer; `GalleryViewModel` and `SettingsViewModel` keep their contracts and now report model integrity.
DEFERRED:
- The eight advanced capabilities (FTS scale-up, Devanagari OCR, saved searches, perceptual near-duplicates, natural-language query planning, backup encryption and preflight, model revision tracking for enrichment) are analysed in `docs/audit/ADVANCED_CAPABILITIES_GAP_ANALYSIS.md` and not implemented.
TESTS:
- `testDebugUnitTest` green, including the new model-integrity, viewer-page and diagnostics-sanitizer suites; `lintDebug` reports 0 errors and no new warnings; `assembleRelease` and `assembleQa` pass.
- Instrumented suite on the physical phone: 12 tests green, including the new `FullscreenImageViewerTest` (image-only start, tap shows the overlay without opening the panel, horizontal swipe moves to the next memory, vertical swipe up opens and down closes the details panel). The stale Room version expectation in `DeviceDatabaseTest` was corrected to 27.
VALIDATION:
- Device (MIUI, API 35): viewer opens on the image only, tap reveals the overlay, horizontal swipe moves to the next memory and updates the title and date, swipe up opens the details panel of the shown memory, swipe down closes it again, and an unreadable file shows the placeholder. The user's memory was restored from the app's own backup after the reinstall; the temporary test memory used for the paging check was moved to trash again.
- Release APK (arm64, 0.8.7/17) was rebuilt from this source and installed on the phone over the QA build.
KNOWN RISKS:
- The published v0.8.7 GitHub release artifact still points at commit `56eb3f1` and therefore predates these repairs. No new tag or release was created for this work, so the published artifact is older than the source; the local release APK matches the source.
- On MIUI/HyperOS the instrumented runner cannot start its test activity until the background-pop-up app op is allowed (`adb shell appops set com.recora.app 10021 allow`); the same op resets itself over time.
- The emulator on this host still segfaults, so device verification stays on physical hardware.
DOCUMENTATION:
- `docs/audit/ADVANCED_CAPABILITIES_GAP_ANALYSIS.md`, `docs/audit/RECORA_AUDIT.md` (marked as a historical Phase 1 snapshot with the stale claims listed), `docs/development/IMPLEMENTATION_STATE.md`.
PHASE GATE: PASS - viewer and model integrity repaired and verified on device, diagnostics export sanitized, advanced capabilities audited without being built, tests and builds green.

## v0.7.1 quality pass

- Lint went from 36 errors to 0 so lint gates now pass clean in CI-style runs.
- 28 strings that had shipped English-only were translated into es, fr, hi, ja, pt-rBR and zh-rCN (navigation, camera capture flow, post-capture tags, processing status, timeline zoom labels, custom provider help, cleartext warning).
- MediaStore column indexes are checked before use in the capture timestamp reader (a missing column on OEM providers could crash the save path).
- A misindented block in the AI enrichment persistence path was fixed.
- Widgets read dark mode through LocalConfiguration instead of resources.configuration, and the widget preview layout uses app:tint as AppCompat requires.
- No behavior changes beyond translation coverage; safe upgrade for all 0.7.0 users.

## v0.7.0 hidden view and PIN gate

- Hidden memories sit behind a gate: a 6 digit Recora PIN or the device lock (fingerprint, face, pattern or phone PIN). Opening Hidden asks every time; leaving locks again and nothing inside renders while locked.
- The PIN is never stored: only a random per-install salt and a salted SHA-256 hash, both encrypted at rest.
- Forgot PIN warns first, then permanently deletes every hidden item and clears the PIN. Originals in the system gallery are kept.
- Gallery overflow menu at the top right: Settings, Activity Stats, Trash, Hidden.
- Verified end to end on emulator and on a physical Mi 3W (ARM32): first-run PIN setup, wrong PIN rejection, unlock, re-lock, forgot-PIN wipe, device-lock setup and persistence across restarts.

## v0.6.0 chat and gallery

- Chat crashed on every message in release builds because R8 minification broke the google-genai SDK and its Jackson reflection. Both are now kept and a contract test pins the rules.
- Chat failures caused by an unavailable model now name the model to change and where to pick another.
- Hidden view filter chip, Trash retention banner, and filter chips that wrap instead of scrolling.
- Deleting an image from the system gallery now moves the matching memory to trash on the next pass; the check only trusts a confirmed missing MediaStore row.
- Gallery polish: roomier grid, pinch to switch timeline zoom, translated Today/Yesterday headers, empty states for every view.
- Fresh-install race that could import entire photo history before the capture baseline existed was fixed; heatmap and upcoming pulse exclude trashed and hidden items.

v0.5.0: Memories keep the source media's own DATE_TAKEN/DATE_ADDED instead of the import time; new memories seed searchable tags (month-year, weekday, time-of-day, best-effort EXIF locality via platform geocoder) that AI tags merge on top of; the gallery groups into Today/Yesterday/date, month, and year sections with a Days/Months/Years zoom selector; capture and processing work coalesces into single chains and the periodic sweep dropped from 15 minutes to a 12-hour safety net (UPDATE replaces old schedules); chat tool calling keeps parameter names through R8 (MethodParameters attribute + ChatTools kept, bytecode test added). Live-verified on emulator: post-baseline capture indexed under Today with the evening tag surfaced in Featured; OSV reports 0 advisories across 228 runtime coordinates after the Jackson 2.21.7 bump.
Capture UX (v0.4.3): New photos and screenshots are indexed by default (observer registers at app start; kill switch still wins; tag notifications fire only for observer captures via Room v26 isAutoCapture). Backfill is bounded by a capture baseline recorded at first registration, so granting gallery access never dumps photo history; new captures still flow through. Verified live on emulator: pre-baseline images stay out of the gallery, a post-baseline capture is indexed and shows the tag prompt. Gallery scroll/search: stable grid keys, search ranking debounced and moved off the main thread, crossfade card images.
Gson/R8 fix (v0.4.2): API key validation crashed on release builds because R8 obfuscated the private nested Gemini models response class out of Gson's reach. Moved the models response into the kept dto package, added keep rules for BackupManifest and WidgetMemoryItem, and preserved generic signatures. Release mapping now shows identity mapping and retained constructors for every Gson-reflected type; release APK boots on emulator.
Dependency status: OSV queried 228 resolved releaseRuntimeClasspath Maven coordinates; 0 runtime advisories after Jackson 2.21.6 and jsoup 1.23.1 upgrades. OSV also reports advisories in the Gradle build classpath (AGP/Kotlin tooling), which is not packaged in the APK. Kotlin 2.4.20 was tested but incompatible with current KSP processors; retained supported Kotlin 2.0.21. No remote Gradle build cache is configured. Dependabot alerts and GitHub code scanning are disabled.
Security tooling: Secret and code heuristic checks pass. Strix 1.4.1 could not run because Docker daemon unavailable. AgentShield matched 0 files and provides no project security evidence.
Benchmark status: On-device benchmark with Universal Sentence Encoder embeddings: lexical Top-1/3/5 = 1.00, semantic 0.87/0.90/0.90, hybrid 1.00; zero results 0/30 for all methods.
Known issues: Non-loopback HTTP blocked by platform policy (ADR-010); automated prompt-injection tests remain open; on-device reliability scenarios (battery, Doze, storage pressure) remain open.
Deferred work: Widget tag entry; per-endpoint runtime cleartext consent (platform limitation); Privacy/Storage Center screens (settings covers the essentials); automated prompt-injection tests
Next phase: On-device AI (offline Qwen 2.5 + Vosk + ML Kit vision) on the feature/on-device-ai branch, pending one hardware smoke run; Gradle build-tool advisories remain tracked separately

## v0.4.1 security patch

- Blocks SSRF from bookmark metadata and preview-image fetches: rejects non-public DNS answers, disables automatic redirects, and validates every redirect destination.
- Hardens imported backups: stages assets, rejects duplicate/unsupported entries, caps JSON extraction, installs collision-safe local assets, and drops untrusted source/media paths.
- Makes overlay activity non-exported; validates shared image URIs and restricts persisted thumbnails to existing files under private `files/images`.
- Redacts provider URLs, response bodies, local paths, bookmark metadata, and query details from logs.
- Upgrades resolved runtime Jackson to 2.21.6 and jsoup to 1.23.1; OSV batch scan found 0 advisories across 228 resolved runtime coordinates.
- Build-tool advisory findings remain separated from released runtime dependencies; GitHub alert features unavailable; Strix run blocked by missing Docker.

## Phase 3 gate (v0.4.0 P2 UX hardening)

PHASE: 3, UX hardening
OBJECTIVE: Progressive permissions, trash safety, reconciled privacy copy.
IMPLEMENTED:
- Onboarding offers only core indexing/notification permissions; camera and microphone are requested when a capture feature is used.
- Photo permission copy reconciled: detection requires broad access; everything processed on-device; nothing uploaded without cloud AI.
- Trash system: Room v24→25 migration adds trashedAt; deleting moves items to trash; gallery Trash filter shows trashed items with Restore and Delete permanently; startup purges items older than 30 days (removing app-owned files only).
- Cold-install crash fixed: repository WorkManager access deferred past Hilt injection.
REUSED: Inherited delete flows adapted to the trash state machine.
ADAPTED: Delete semantics; gallery filters.
REPLACED: Direct permanent delete replaced with trash-first flow.
DEFERRED: Processing-stage UI in detail view; per-result evidence badges; search date filters.
TESTS: Migration tests (v24→25), full unit suite (61) and instrumented suite (4) pass; trash paths verified.
VALIDATION: Phase 3 gate checklist satisfied; gallery queries exclude trashed items.
KNOWN RISKS: None new.
DOCUMENTATION: IMPLEMENTATION_STATE.
GIT STATUS: Clean after phase commits.
COMMIT: 59528a6 trash + crash fix.
PHASE GATE: PASS
NEXT PHASE: 4, operational polish (deferred; settings covers the essentials)

## Phase 1 gate (v0.4.0 P0)

PHASE: 1, Production Security and Boundary Hardening
OBJECTIVE: Separate debug/release configuration, audit components, harden untrusted intents, verify credentials.
IMPLEMENTED:
- Network config split: permissive config moved to src/debug; release requires HTTPS with loopback-only exemptions (localhost, 127.0.0.1, ::1, 10.0.2.2) for on-device AI runtimes; non-loopback HTTP surfaces a clear warning with alternatives.
- Release verified in the built APK: no debuggable attribute, no PreviewActivity/tooling, strict network config resource present; R8 strips log calls.
- All exported components inventoried and classified in docs/audit/COMPONENT_INVENTORY.md; ShortcutOverlayActivity is private; navigation routes validated against an allowlist; bookmark URLs require http/https.
- Untrusted-intent hardening: InputGuard bounds shared text and URLs at every entry point; PROCESS_TEXT READONLY-flag fallback removed; type-safe parcel reads.
- Credentials verified: encrypted prefs, secure_settings excluded from backups, keys never logged or in URLs.
REUSED: Inherited share-sheet/integration surfaces preserved with validation.
ADAPTED: Network policy, intent validation.
REPLACED: Global permissive network config removed from release.
DEFERRED: Per-endpoint runtime cleartext consent (platform limitation, documented in ADR-010).
TESTS: InputGuard tests pass; full unit suite (56) and instrumented suite (4) pass; debug and release builds pass.
VALIDATION: Release APK inspected (manifest, resource table); Phase 1 gate checklist satisfied.
KNOWN RISKS: Non-loopback HTTP blocked by platform policy; warning dialog explains alternatives.
DOCUMENTATION: docs/audit/COMPONENT_INVENTORY.md, ADR-010.
GIT STATUS: Clean after phase commit.
COMMIT: 8e0a993 fix: split network policy per build type and harden intents.
PHASE GATE: PASS
NEXT PHASE: 2, Privacy boundary and reliability core

## Phase 2 gate (v0.4.0 P1)

PHASE: 2, Privacy Boundary and Reliability Core
OBJECTIVE: Explicit AI privacy boundary, persist-vs-process invariant, background control, backup integrity.
IMPLEMENTED:
- Per-item cloud consent: Room v23→24 migration adds a nullable allowCloudProcessing flag that wins over the global setting; null follows global. Worker respects the override before any cloud call.
- AI provider labels state data destination (Gemini/Groq send memories; Local stays on device).
- Background kill switch: pause switch stops the observer and skips worker scheduling; default active.
- Backup integrity: SHA-256 of the memories payload written into the manifest; imports verify the checksum and refuse tampered/truncated backups. RED/GREEN tests for tampered/valid cases.
- Persist-vs-AI invariant verified by code review: originals are persisted before processing; no failure path deletes memories; worker failures mark FAILED/retry and recovery reclaims stuck rows.
- AI resilience verified: SDK retries and timeouts, network errors retried, embedder/OCR failures non-fatal, provider failures surface user-visible errors.
REUSED: Inherited WorkManager scheduling, provider retry/timeouts.
ADAPTED: Worker consent resolution, backup manifest.
REPLACED: Unconditional cloud enrichment replaced with consent-aware path.
DEFERRED: Per-endpoint runtime cleartext consent (ADR-010); "Local AI paused" degraded state.
TESTS: Integrity tests (tampered/valid), background pause tests, migration tests (v23→24), full unit suite (61) and instrumented suite (4) pass.
VALIDATION: Phase 2 gate checklist satisfied; no cloud call without consent remains.
KNOWN RISKS: None new.
DOCUMENTATION: IMPLEMENTATION_STATE, ADR-010.
GIT STATUS: Clean after phase commits.
COMMIT: 3395095 kill switch, ab86765 per-item consent, 8b3f180 backup integrity.
PHASE GATE: PASS
NEXT PHASE: 3, UX hardening

## Icon, R8, and v0.2.0 release

- Launcher icon: R monogram adaptive icon with a solid brand background and monochrome layer replaces the inherited art for Android 8+; pre-8 devices keep the inherited raster assets.
- Release signing: PKCS12 keystore generated at app/release-key.jks (gitignored); credentials recorded in local.properties. Back up the keystore before any machine change.
- R8: minify and resource shrinking enabled with keep rules for Room/Gson entities, Groq SDK reflection, and dontwarn entries for unbundled Markwon decoders and MediaPipe protobuf internals. Verified: assembleRelease passes; signed APK installs and launches without crash.
- Download sizes: signed release arm64-v8a 38 MB, armeabi-v7a 27 MB, x86_64 42 MB.
- Release v0.2.0 published with all three signed APKs and release notes.
- Storage folders: media copies kept in images, audio, and videos subfolders of app-private storage; backup export/import mirrors the folder layout; downloads land in the images folder with unique names and partial-file cleanup.
- Production release v0.3.0: signed, minified, smoke-tested on the emulator, published with per-ABI APKs.

## Phase 4 progress

- Added test-first SHA-256 streaming fingerprint contract. It produces known hashes for empty, short, and 8193-byte inputs and distinguishes changed content.
- RED: targeted test compile failed because `ContentFingerprint` was absent.
- GREEN: targeted `testDebugUnitTest --tests com.example.recora.domain.identity.ContentFingerprintTest` passed after implementation.
- Fingerprint is a content revision marker, not the stable item ID.
- Enabled Room schema export and recorded inherited v17, v18, and target v19 schemas.
- Added Room v17→18 migration that stores nullable SHA-256 source fingerprint plus a lookup index; existing rows remain with null fingerprint.
- Added Room v18→19 migration adding nullable source modification time/size columns and an originalMediaUri lookup index; existing fingerprints are preserved.
- Added a Robolectric migration fixture that builds v17 from exported schema and verifies preserved source data, null backfill, and index creation. Targeted migration test and full unit suite passed.
- Emulator attempts with 37.1.11 and 37.3.1 crash in SwiftShader regardless of GPU/acceleration flags; local migration tests avoid that host blocker.
- File-copy fingerprint test followed RED/GREEN; SHA-256 is computed while copying, without rereading the app-private file.
- Single-image imports and screenshot copies write source fingerprints during the app-private copy. Grouped multi-image saves keep null because inherited one-row storage has no per-file fingerprint model.
- Identity resolver matches exact references first, identifies unique content fingerprints, and returns ambiguity instead of merging multiple matches.
- Exact-reference changes retain memory ID, replace the local copy, clear stale enrichment, and requeue processing. Unique fingerprint matches can rebind an inaccessible prior URI; if prior source remains accessible, new item is retained as a duplicate.
- Screenshot observer rescans existing screenshot-named images when permission and auto-index setting are enabled, refreshes after permission/setting changes, and coalesces per-URI work. Removed deprecated filesystem path lookup.
- Startup scan compares MediaStore modification time/size against stored source metadata and re-enqueues changed or interrupted rows; unchanged sources stay untouched.
- Ingestion records source modification time/size for new saves and refreshes them on unchanged re-ingest without discarding existing analysis.
- v18→v19 migration test updated to run 17→19 through both migrations; targeted test and full unit suite passed.
- Recovery test followed RED/GREEN: a DAO reclaim returns only PROCESSING rows to PENDING. App startup reclaims orphaned rows before scheduling workers, so a killed process resumes instead of leaving stuck rows.
- Photo indexing setting followed RED/GREEN; keystore access in settings is deferred to first API-key use so preference flows work without AndroidKeyStore. Observer scans non-screenshot photos when the photo setting is enabled, and settings expose a separate photo toggle. Translated strings fall back to the new default English entries.

## Phases 5-8 progress

- Room v19→20 migration stores nullable OCR text and processor version; migration tests run 17→20, 18→20, and 19→20 with preserved rows.
- ML Kit bundled text recognition is the local OCR engine; OCR runs locally before cloud enrichment and persists extracted text with processor version. OCR failure is non-fatal.
- Lexical engine ranks by token matches over titles, extracted text, and types with normalized scores and matched-field evidence; benchmark gates pass on all 30 queries offline.
- Gallery search ranks through the lexical engine over titles, summaries, OCR text, tags, and user text instead of unranked substring filtering.
- Semantic engine ranks by cosine similarity with RED/GREEN tests for ordering, empty queries, dimension mismatches, normalization, and zero vectors.

## Phases 9-10 progress

- Cloud enrichment consent follows RED/GREEN and defaults to disabled. Workers complete memories with local data only when consent is off, so no content leaves the device without explicit opt-in.
- Removed the update checker, feedback endpoints, GitHub issue/release services, change-log sheet, and version-tracking storage inherited from upstream; telemetry surface no longer targets the old product.
- Rebranded namespace and application ID to `com.recora.app`, application class to RecoraApplication, themes to Theme.Recora/RecoraTheme, deep link to `recora://detail`, database file to `recora_db`, app label and user-facing strings to Recora across all locales, and exported schema directory to the new package.
- Privacy hardening: removed raw-content logging (URIs, user text, bookmark URLs, provider payloads, full results) from production paths, deleted dead log-collection code, moved the Gemini model-list API key from URL query to a header, added http(s)-only URL validation with size/type/redirect limits for page fetches and image downloads, and made the camera feature optional so no-camera devices can install.
- Retrieval-first home: the app lands on the gallery page with the "Find something..." search prompt visible in all locales, and the lexical engine ranks results in benchmark order.
- Set Recora R1 release identity: versionName 0.1.0, versionCode 1.

## Phase 5-10 gate

PHASE: 5-10
OBJECTIVE: Local-first processing, benchmarked retrieval, provider consent, privacy hardening, and Recora identity.
IMPLEMENTED:
- OCR, lexical, semantic, and hybrid search engines with RED/GREEN tests and matched-field evidence.
- Embedding persistence (v21), worker embedding generation, and hybrid query wiring with lexical fallback.
- Cloud enrichment opt-in; Recora service removal; raw-content log scrubbing; URL validation; API-key header fix; optional camera.
- Complete namespace/application ID/theme/deep-link/database/label rebrand and R1 version identity.
REUSED:
- Inherited Compose screens, capture flows, provider adapters, WorkManager scheduling.
ADAPTED:
- Search replaced unranked substring filtering; processing gained local OCR/embedding stages; settings gained photo indexing, embedding model path, and cloud consent controls.
REPLACED:
- Recora update/feedback services and embedded token build field removed; legacy substring search removed.
DEFERRED:
- Launcher icon artwork redesign; prompt-injection boundary tests; device performance validation; multi-reference history; stale/deleted source state.
TESTS:
- 44 tests pass under Robolectric; full `testDebugUnitTest` and `assembleDebug` pass; lexical benchmark gates pass on all 30 queries.
VALIDATION:
- `git diff --check` clean on Recora-authored changes; no secrets; no raw-content logging; no silent upload path remains; clean rebuild verified after namespace migration.
KNOWN RISKS:
- Emulator SIGSEGV on this host blocks device/instrumented verification, prompt-injection tests, and performance measurement; core dumps recorded.
- Semantic/hybrid quality against real embeddings awaits a device model run; lexical-only fallback is the verified baseline.
DOCUMENTATION:
- `docs/development/IMPLEMENTATION_STATE.md`, `docs/architecture/`, `docs/benchmark/`, `docs/audit/RECORA_AUDIT.md`.
GIT STATUS:
- Clean after phase commits; build output ignored.
COMMIT:
- See Git history from `92ce32a` through `303acc1` for search, consent, privacy, and rebrand increments.
PHASE GATE: PASS (repository-side); device-dependent validation recorded as environment blocker.
NEXT PHASE: R1 device validation and release decision when a device/emulator is available

## R1 release readiness (repository-side)

- Fresh Recora repository with clean history: verified.
- Recora source audited with evidence-based dispositions: verified.
- License/attribution compliant (MIT + NOTICE): verified; third-party dependency license review remains open.
- Recora branding complete: namespace, application ID, themes, deep link, database, labels, strings across locales verified. Launcher icon artwork deferred pending design assets.
- Recora architecture established: boundaries, data model, and eight ADRs recorded.
- Persistence model verified: schema export on, migrations 17→21 tested with preserved rows; versions 1-7 upgrade support remains unresolved.
- Content identity reliable: fingerprints, source metadata, conservative resolver tested; multi-reference history deferred.
- Ingestion resumable: startup recovery, metadata comparison scans, unique work; worker cancellation contracts deferred.
- OCR/extraction functional: ML Kit local OCR; device recognition quality awaits device run.
- Lexical retrieval functional: benchmark-green on all 30 queries offline.
- Semantic/hybrid retrieval functional: engines tested; real-embedding comparisons await device model run.
- Search evidence functional: matched-field evidence carried through results.
- AI provider abstraction: capability seams (OCR, embedder) isolated; cloud consent opt-in; chat payload isolation deferred.
- Secrets protected: secret-pattern scan clean; embedded token build field removed; keys in EncryptedSharedPreferences.
- No raw-content telemetry: production logging scrubbed; no analytics SDK.
- Repository clean: no generated artifacts, no agent files, .gitignore current.
- Documentation current: architecture, benchmark, audit, doctrine, implementation state.

Blocked without a device/emulator (environment): prompt-injection boundary tests, device performance validation, reliability scenarios on-device, representative-device testing, semantic/hybrid benchmark with real embeddings.

Stop condition: R2/R3 require separate approved scope.

## Device validation and release

- Emulator boots on API 36 with host GPU passthrough; SwiftShader software rendering crashes remain a host-specific limitation.
- Three instrumented tests pass on device: Room v21 opens at version 21 with persistence and recovery, ML Kit OCR extracts expected tokens from a rendered image, and the instrumentation framework runs.
- App smoke test on device: install succeeds, permissions grant, MainActivity launches, process stays alive without crashes, and the launcher shows Recora.
- Published release v0.1.0 at the GitHub Releases page with per-ABI split APKs (arm64-v8a and x86_64) attached; the stale pre-hardening universal APK was removed. Main branch and tag pushed to the AutomologyLabs repository.
- Semantic benchmark with real embeddings: instrumented device test embeds the 30-query corpus with Universal Sentence Encoder and measures lexical, semantic, and hybrid results; recorded in the benchmark methodology.
- APK size review: per-ABI split APKs enabled (arm64-v8a 66 MB, armeabi-v7a 55 MB, x86_64 70 MB) replacing the 160 MB universal build for installs; legacy 32-bit x86 dropped. Instrumented tests pass with splits. Both the universal and arm64 APKs are attached to release v0.1.0.
- Third-party dependency license audit: NOTICE lists Apache 2.0, MIT, and Google ML Kit terms for all declared dependencies.
- Security review with fixes: backup import hardened against zip-slip/path traversal with entry allowlists and size caps; content removed from all logcat logging; keystore failure falls back to volatile in-memory preferences with secure_settings excluded from backups; network security config blocks cleartext except localhost for locally hosted runtimes; invisible overlay handles pass through touches; image downloads capped; malformed backup JSON normalized. Regression tests added for backup import security.
- Second security pass: R8 now strips all log calls from release builds; AI chat output no longer triggers remote image fetches (local-only rendering); notification id namespaces split; bookmark URLs and navigation routes validated; exported overlay activity requires the shortcut extra; file:// reads restricted to app-private storage; temp audio files deleted on failure; printStackTrace removed; entry counting covers all backup entries.
- Item naming: Room v21→22 migration adds user title and source name columns; ingestion records the source display name; placeholder titles removed; display chain is user title, then AI title, then source name; rename dialog in detail view; names indexed in lexical search; indexing status shown in settings.
- Capture tagging: Room v22→23 migration adds a video file path column; post-capture screen gains tag input with chips; camera captures multiple photos and videos in one session with a Done summary; indexed captures post a notification that opens the tagging screen via deep link. Release APKs refreshed.
- R2 related memories: detail view shows a Related row ranking other items by embedding similarity with a shared-tags fallback when no embeddings exist; RED/GREEN tests for the fallback ranking.
- R3 scope verified: task screen enabled by default, AI task extraction creates unapproved tasks requiring per-item approval, reminder and calendar notifications require explicit user taps, task export available. All inherited and wired.

## Phase 0 gate

PHASE: 0 - Create clean Recora repository
OBJECTIVE: Establish a fresh Recora Git boundary from the required Recora Android source.
IMPLEMENTED:
- Imported tracked Android source, resources, Gradle configuration, wrapper, and sample tests.
- Set root project name to Recora; added Recora README, ignore rules, MIT license, and attribution notice.
REUSED:
- Android app, Kotlin source, resources, test scaffolding, Gradle wrapper/catalog.
ADAPTED:
- Set project root identity to Recora and wrapper executable mode.
REPLACED:
- Replaced upstream top-level marketing README with Recora project overview.
DEFERRED:
- App namespace, application ID, UI/visual rebrand pending audit and migration decision.
- Website/release materials omitted; R2/R3 features deferred.
TESTS:
- Initial `./gradlew testDebugUnitTest` blocked by JDK 25 Kotlin compiler parsing and missing Android SDK.
- Later revalidation with JDK 17/SDK 36: `testDebugUnitTest` and `assembleDebug` passed.
VALIDATION:
- `git diff --check` passed for Recora-authored files; secret-pattern scan found no hard-coded key/token/private key.
- Fresh Git history contains no commits from the upstream Recora repository; existing remote preserved and not pushed.
KNOWN RISKS:
- Existing `origin` points to `git@github.com:AutomologyLabs/Recora.git`; do not push without authorization.
DOCUMENTATION:
- `README.md`, `LICENSE`, `NOTICE`, `.gitignore`, `docs/development/IMPLEMENTATION_STATE.md`.
GIT STATUS:
- Clean after phase commit; generated build output ignored.
COMMIT:
- `7cc3c96 chore: establish Recora Android baseline`.
PHASE GATE: PASS WITH INITIAL TOOLCHAIN BLOCKER; build/test subsequently revalidated successfully.
NEXT PHASE: 1 - Forensic Recora audit

## Phase 1 gate

PHASE: 1 - Forensic Recora audit
OBJECTIVE: Record source-evidenced architecture, persistence, ingestion, search, provider, background-work, and security findings.
IMPLEMENTED:
- Added audit map, database and migration findings, processing/search/network/security trace, capability dispositions, and unresolved questions.
REUSED:
- No runtime subsystem changed during audit.
ADAPTED:
- Audit records target Recora decisions without assuming upstream README claims are implemented.
REPLACED:
- None in audit phase.
DEFERRED:
- Runtime/device confirmation, migration implementation, and full third-party license audit.
TESTS:
- Static source inspection; baseline `testDebugUnitTest` and `assembleDebug` later passed with JDK 17/SDK 36.
VALIDATION:
- Source inventory and targeted code inspection completed; no schema or runtime changes made.
KNOWN RISKS:
- No device/emulator runtime test; dependency license obligations remain to audit.
DOCUMENTATION:
- `docs/audit/RECORA_AUDIT.md`.
GIT STATUS:
- Clean after phase commit.
COMMIT:
- `edb405b docs: record Recora implementation audit`.
PHASE GATE: PASS FOR SOURCE AUDIT; build compiles, device behavior remains unverified.
NEXT PHASE: 2 - R1 contracts and retrieval benchmark

## Phase 2 gate

PHASE: 2 - R1 contracts and retrieval benchmark
OBJECTIVE: Define provider-neutral R1 domain contracts and repeatable queries before search changes.
IMPLEMENTED:
- Defined domain contract semantics independent of Room/Android/provider SDKs.
- Added benchmark methodology and 30 queries over 22 synthetic records across eight content kinds.
REUSED:
- Search-quality metrics and R1 scope from the approved product requirements.
ADAPTED:
- Converted requirements into expected, acceptable, and hard-negative IDs.
REPLACED:
- None; no retrieval engine exists yet.
DEFERRED:
- Lexical/semantic/hybrid outcome comparison until Phases 6-8 implementations exist.
TESTS:
- Python standard-library JSON/reference validation passed; baseline Gradle unit tests and APK assembly pass.
VALIDATION:
- 30 unique scenarios, 22 unique corpus IDs, all references valid, no expected/acceptable versus irrelevant overlap.
KNOWN RISKS:
- Product thresholds and target device coverage remain open.
DOCUMENTATION:
- `docs/architecture/domain-contracts.md`, `docs/benchmark/methodology.md`, `docs/benchmark/scenarios/r1-scenarios.json`.
GIT STATUS:
- Clean after phase commit.
COMMIT:
- `b8ae180 docs: define R1 retrieval contracts and benchmark`.
PHASE GATE: PASS - contracts/scenarios ready before search implementation.
NEXT PHASE: 3 - Recora architecture and persistence foundation

## Phase 3 gate

PHASE: 3 - Recora architecture and persistence foundation
OBJECTIVE: Define logical boundaries, target data model, and safe migration constraints without speculative modules or destructive changes.
IMPLEMENTED:
- Added architecture boundaries and dependency rules.
- Documented target logical persistence model, identity constraints, and migration/data-transfer strategy.
- Recorded eight approved architecture decisions.
REUSED:
- Single `:app` Gradle module, Android platform foundation, Room baseline for incremental adaptation.
ADAPTED:
- Defined conceptual `domain`, `application`, `data`, `ingestion`, `processing`, `indexing`, `search`, `ai`, `security`, `diagnostics`, and `ui` boundaries.
REPLACED:
- None; no runtime architecture or schema code changed.
DEFERRED:
- Kotlin package migration and separate modules until boundaries/build need justify them.
- Room schema changes until target schema, application identity, and migration fixtures are resolved.
TESTS:
- `./gradlew testDebugUnitTest` passed; `./gradlew assembleDebug` passed with JDK 17/SDK 36.
- No migration tests applicable because no schema change was made.
VALIDATION:
- Design reviewed against audit and domain contracts; no destructive migration path proposed.
KNOWN RISKS:
- Final application ID and installed Recora data-transfer requirement unresolved; Room cannot bridge separate package sandboxes.
DOCUMENTATION:
- `docs/architecture/architecture.md`, `docs/architecture/data-model.md`, and `docs/architecture/decisions/`.
GIT STATUS:
- Phase 3 docs staged for commit; verify clean status after commit.
COMMIT:
- Phase 3 architecture/persistence design commit; see Git history.
PHASE GATE: PASS - target boundaries and preservation requirements documented; no database changes made.
NEXT PHASE: 4 - Content identity and ingestion

## Phase 5 progress

- Added Room v19→20 migration storing nullable OCR text and processor version; existing rows keep source records with null OCR fields.
- Migration tests run 17→20, 18→20, and 19→20 through full migration paths and preserve source data; targeted and full unit suites pass.
- Added ML Kit bundled text recognition as the local OCR engine with a RED/GREEN normalization test; OCR runs locally before cloud enrichment and persists extracted text with processor version. OCR failure is non-fatal.
- Gradle daemon memory reduced to 2g after host OOM kills; full unit suite and debug APK assembly pass with the OCR pipeline in the build.
- Added a token-based lexical search engine over titles, extracted text, and types; it returns normalized scores with matched-field evidence and no network or AI dependency.
- Lexical benchmark gates pass: zero zero-result scenarios, Top-5 inclusive at or above 0.8, Top-1 inclusive at or above 0.4, hard negatives do not dominate Top-3, and all results carry evidence.
- Gallery search now ranks through the lexical engine over titles, summaries, OCR text, tags, and user text in benchmark order instead of unranked substring filtering.
- Remaining: semantic retrieval, hybrid ranking, evidence plumbing into UI, and phase gate documentation.

## Phase 4 gate

PHASE: 4 - Content identity and ingestion
OBJECTIVE: Implement stable content identity and a resumable, idempotent discovery pipeline.
IMPLEMENTED:
- Streaming SHA-256 fingerprint contract with RED/GREEN tests.
- Room v17→18 and v18→19 migrations adding source fingerprint, modification time/size, and reference/fingerprint lookup indexes, tested against exported schemas with preserved rows.
- Identity resolver: exact reference wins and changed hashes reprocess under the same ID; unique fingerprint matches rebind only inaccessible prior references; ambiguity is never auto-merged.
- App-private image copy computes fingerprints during copy; single-image and screenshot imports persist them.
- Startup recovery reclaims orphaned PROCESSING rows; startup scan re-enqueues only changed or interrupted sources.
- Photo auto-indexing behind a separate opt-in setting with permission prompt; screenshot scanning unchanged in behavior.
REUSED:
- Inherited Room store, WorkManager scheduling, MediaStore observer pattern, capture flows.
ADAPTED:
- Observer dedupe moved from process-local sets to database-backed source metadata; permission/setting changes refresh scanning.
REPLACED:
- Deprecated filesystem path lookup removed; per-URI work is unique-named.
DEFERRED:
- Multi-reference history, moved-and-modified resolution, stale/deleted source state, multi-image fingerprints, worker cancellation contracts.
- Emulator/device validation; translated strings for the new photo toggle.
TESTS:
- Fingerprint, resolver, file-copy, migration, recovery, and photo-indexing tests pass; full `testDebugUnitTest` and `assembleDebug` pass with JDK 17/SDK 36.
VALIDATION:
- TDD RED/GREEN evidence recorded per feature; `git diff --check` clean on Recora-authored changes; no destructive migration; no silent data deletion path introduced.
KNOWN RISKS:
- Emulator SIGSEGV on this host blocks device/instrumented verification; core dumps recorded.
- Full cross-location identity awaits multi-reference model work; existing rows keep null fingerprints until re-indexing exists.
DOCUMENTATION:
- `docs/architecture/data-model.md`, ADR-006, `docs/development/IMPLEMENTATION_STATE.md`.
GIT STATUS:
- Clean after phase commits; build output ignored.
COMMIT:
- `4d71e98` test, `e997694` feat fingerprints, `6d40161` test migration fixture, `38c8b9c` feat fingerprint persistence, `dcfeaa8` test ingestion, `933b4f1` feat fingerprinted copies, `02e8963` test resolver, `51ec337` feat identity reconciliation, `90395cd` test metadata preservation, `42b27c4` feat source metadata, `823b98e` test recovery, `b8dfdb2` feat recovery, `168ff17` test photo setting, `ae2e2ed` feat photo indexing.
PHASE GATE: PASS - stable identity policy and resumable discovery pipeline implemented and tested; deferred items recorded.
NEXT PHASE: 5 - Content processing and derived intelligence

# Recora modernization and local-only audit (2026-11-05)

Scope: dependency and toolchain modernization, removal of every cloud AI
integration, cleanup of the Kotlin/resources, release configuration and the
privacy audit of everything that still touches the network.

Result: the app builds with Gradle 9.8.2 / AGP 9.5.0 / Kotlin 2.4.21, the
cloud providers are gone, 265 unit tests pass, `lintQa` is clean, the
R8-minified release build succeeds, and every native library in the release
APK is 16 KB page-size compatible.

## 1. Build stack

| Item | Before | Now | Why |
|---|---|---|---|
| Gradle | 8.13 | 9.8.2 | required by AGP 9.5 |
| AGP | 8.x | 9.5.0 | current stable, max API 37 |
| Kotlin | 2.1.x | 2.4.21 | AGP 9 built-in Kotlin line |
| KSP | 2.1.x | 2.3.13 | matches KGP 2.4.21 |
| compileSdk | 36 | 37 | Compose 1.12 / navigation 2.10 / hilt-navigation 1.4 require 37 |
| targetSdk | 36 | 36 | current Play requirement |
| minSdk | 35 | 35 | see section 5 |
| Java bytecode | 17 | 17 | highest level the current AndroidX set needs |
| JDK running Gradle | 17/21 | 21 LTS | see below |

The `kotlin-android` plugin is gone: AGP 9 has a built-in Kotlin support, so
the root `buildscript` pins KGP and KSP and the app applies only
`org.jetbrains.kotlin.plugin.compose`. The Gradle wrapper (jar, scripts and
properties) was regenerated for 9.8.2 instead of only repointing the
distribution URL.

### JDK 21, not JDK 25

JDK 25 LTS is newer, but the verified combination (AGP 9.5.0, Kotlin 2.4.21,
KSP 2.3.13, Hilt 2.60.1, R8) is only tested here on JDK 21. The brief's
fallback rule applies: use JDK 21 LTS when the newer LTS is not verified with
the whole plugin set. The app bytecode stays at Java 17 — the JDK that runs
Gradle is not the bytecode target of the app.

### Gradle performance (measured)

| Run | Without cache | With configuration cache |
|---|---|---|
| `:app:compileQaKotlin` (up to date) | 12.5 s | 1.0 s |
| `:app:assembleQa` + `testQaUnitTest` | 2 m 13 s (first, cache stored) | cache reused, no failures |
| `:app:assembleRelease` (R8) | 3 m 40 s (cache stored) | no cache problems |

`org.gradle.configuration-cache=true` and
`org.gradle.configuration-cache.problems=fail` are set in
`gradle.properties`, so an incompatible task fails the build instead of
silently disabling the cache.

## 2. Dependency changes

Removed, because the code they served is gone:

| Dependency | Reason |
|---|---|
| `com.google.genai:google-genai` 1.80.0 | Gemini provider removed |
| `io.github.debajitkumarphukan:groq-java-sdk` 1.0.4 | Groq provider removed |
| `com.squareup.okhttp3:okhttp-sse` | no SSE client in the app |
| `com.squareup.okhttp3:logging-interceptor` | no HTTP logging in the app |
| `androidx.security:security-crypto` | the only secret store held cloud API keys |
| `com.fasterxml.jackson:jackson-bom` | pulled in by the GenAI SDK only |

Kept, with a reason: OkHttp (model downloads and the guarded page fetch),
Jsoup (bookmark title/description), Gson (Room converters, backup payload,
LLM output parsing).

Upgraded to the latest stable compatible release: Compose BOM 2026.09.00,
Navigation 2.10.2, Room 2.8.5, WorkManager 2.12.0, Hilt 2.60.1,
DataStore 1.3.0, Lifecycle 2.11.0, Activity 1.13.0, Glance 1.2.0,
ExifInterface 1.4.2, Markwon 4.6.2, LiteRT-LM 0.19.0, MediaPipe 1.2.2,
ML Kit text-recognition 16.0.1 / image-labeling 17.0.9, Vosk 0.3.75,
Robolectric 4.17, JUnit 4.13.2, UIAutomator 2.4.0.

## 3. Cloud AI removal

Deleted: `GeminiProvider`, `GroqProvider`, `GroqModels`,
`OpenAICompatibleProvider`, `ApiConnectionSupport`, `AIProviderFactory`, the
`AIProvider` interface, `GeminiService` (renamed and rewritten),
`GeminiModelsListResponse`, the Gemini system-prompt raw resource, the
provider settings UI (provider picker, API key fields, model sheets), the
API-key storage (EncryptedSharedPreferences plus the in-memory fallback),
the cloud-enrichment preference, the per-memory cloud-consent column, the
Gemini/Groq/custom-provider strings in all seven locales, and the R8 keep
rules for the GenAI SDK, Jackson, Groq and the removed `ChatTools`.

Kept and still local: LiteRT-LM (Qwen 3), Vosk, ML Kit OCR, ML Kit image
labelling, MediaPipe text embeddings. None of them makes a network call at
inference time.

Follow-up cleanup in the same pass: the analysis DTOs moved from
`data.remote.dto` to `ai.dto`, so no package in the app is still named after
the removed cloud; the AI settings card no longer asks for a provider and an
API key; the credential purge can no longer crash the app start.

Guards: `CloudAiRemovalTest` fails the build when a cloud provider name, SDK
or key field reappears in the shipped sources or the version catalog;
`AppDatabaseMigrationTest` covers the 28 -> 29 migration;
`SettingsRepositoryCredentialPurgeTest` proves the retired cloud keys are
deleted from the device, not merely ignored.

## 4. Network audit — every remaining network feature

| Feature | Where | What leaves the device | Why it stays |
|---|---|---|---|
| On-device model download | `OnDeviceModelManager`, `ModelDownloadWorker` | Only the model file request: URL, range and nothing else. No memory, no identifier, no telemetry | The LLM (Qwen 3) and the speech model (Vosk) are ~330 MB and ~40 MB; they cannot ship in the APK. The download is an explicit tap in Settings, the file is verified against a pinned SHA-256 digest and then the app works offline |
| Bookmark metadata | `UrlMetadataExtractor` via `MemoryCreationViewModel` | The bookmarked URL the user typed | The bookmark needs a title, a description and a favicon. The fetch goes through `PublicUrlGuard`: public addresses only (no private, loopback or link-local targets), no embedded credentials, at most 5 redirects, body size and content type capped, HTTPS only by the network security policy |
| Everything else | — | Nothing | OCR, image labelling, transcription, embeddings, enrichment, search, backup export and widgets are all on the device |

`INTERNET` stays for the two rows above. `ACCESS_NETWORK_STATE` was removed
because nothing in the app checks the network state any more.

## 5. SDK levels

- **compileSdk 37 / targetSdk 36**: current stable AGP maximum and the
  current Play target requirement.
- **minSdk 35 stays.** The dependencies do not force it (LiteRT-LM and
  MediaPipe ask for 24, Vosk and ML Kit for 21), but the app's media
  permission model is the API 33+ granular model only: screenshot detection
  and photo indexing use `READ_MEDIA_IMAGES`, and there is no
  `READ_EXTERNAL_STORAGE` path for Android 12 and older. Lowering minSdk
  without that path would ship broken indexing on those devices, and the
  legacy path could not be verified here (no device below API 35, no
  emulator). minSdk is therefore a product decision with a technical
  reason, not an accident.

## 6. 16 KB page-size support (measured on the release APK)

`app/build/outputs/apk/release/app-arm64-v8a-release.apk` contains 9 native
libraries:

```
libandroidx.graphics.path.so      libdatastore_shared_counter.so
libjnidispatch.so                 liblitertlm_jni.so
libmediapipe_tasks_jni.so         libmediapipe_tasks_textgenai_jni.so
libmlkit_google_ocr_pipeline.so   libmlkitcommonpipeline.so
libvosk.so
```

Every ELF `LOAD` segment in every one of them is aligned to `0x4000`
(16 KiB) — checked with `readelf -lW` on the extracted libraries, not on the
Gradle declarations. The x86_64 split APK passes the same check. The app is
16 KB page-size compatible.

## 7. Release configuration

- R8 minification and resource shrinking are on for the release build.
- The keep rules were cut down to what the app still needs: Room entities,
  the Gson-serialized DTO/backup/widget payloads and generic signatures.
  The broad `-keep class com.google.genai.**`, Jackson, Groq and
  `ChatTools` rules are gone.
- The duplicate debug/release network security configs collapsed into one
  HTTPS-only policy in `main/res/xml`, so every build type gets the same
  policy.
- `android:allowBackup="false"` stays, and the extraction rules now exclude
  nothing because the app never uploads anything.

## 8. Evaluated and deliberately not done

| Item | Decision | Reason |
|---|---|---|
| Coil 3 | not adopted (follow-up) | The app loads local content URIs only, through one app-wide `ImageLoader` with a 64 MB disk cache. Coil 3 adds no capability this app needs; the migration is an import swap plus a dependency change and needs a device pass over the gallery and the viewer, which was not possible in this session |
| Paging 3 | not adopted | The gallery deliberately holds the whole corpus in memory because the hybrid search ranks across it (there is a retrieval benchmark in `docs/benchmark`). Paging would fight that design; the viewer already uses bounded `LIMIT` queries for its neighbour window |
| Media3 | not adopted | The app stores captured videos but has no in-app video playback. Audio uses the platform `MediaPlayer`. Adding ExoPlayer would be a new feature, not a fix |
| Baseline profile | not adopted (follow-up) | A hand-written rules file adds little next to the library profiles, and a generated profile needs a profile run on a physical device plus the `profileinstaller` dependency. The device was not reachable in this session |
| Macrobenchmark | not adopted (follow-up) | Needs a separate Gradle module and an emulator; the brief rules out emulators for verification here |
| JDK 25 | not adopted | Not verified against the whole plugin set; JDK 21 LTS is the fallback the brief allows |
| `libmediapipe_tasks_textgenai_jni.so` (16 MB per ABI) | not excluded yet (follow-up) | The app only uses the MediaPipe text embedder; the text-generation runtime that ships inside the `tasks-text` AAR is unused. Excluding it needs `packaging { jniLibs { excludes += "**/libmediapipe_tasks_textgenai_jni.so" } }`, but no device was reachable to prove the embedder still loads without it, so it stays until it can be measured |

## 9. Review findings that were fixed

An independent review of the four session commits produced the following
findings; all of them are fixed in the commits that follow the review.

| Finding | Fix |
|---|---|
| The credential purge ran as a blocking DataStore write in the repository constructor, which Hilt builds on the main thread during `Application.onCreate`: a write failure could kill the app at launch, and a slow disk added the write latency to every cold start | The purge moved into the application's existing startup work, so it runs on the background scope; every step is guarded on its own, and the retired Keystore master key is deleted with it |
| The ML Kit image labeler was never closed after the cloud provider's `disable()` call disappeared, so its native memory stayed resident for the whole process | `releaseMemory()` closes the labeler; it is recreated lazily on the next image |
| Any `IOException` was classified as retryable, so a permanently unreadable preferences file kept a memory pending forever | Corruption is terminal, a transient failure is retried at most three times |
| The MediaPipe embedder version constant still named the old release, and a model that no longer loaded was only visible in logcat, which release builds strip | The version follows the library in use, and a load failure is written to the diagnostics buffer that feeds the support report |
| The Gradle wrapper scripts and jar were still the 8.13 ones | Regenerated for 9.8.2 |

Two findings were deliberately not changed:

- `org.gradle.configuration-cache.problems=fail` stays: it is the Gradle 9
  default, and it turns a silently disabled cache into a visible build
  failure.
- An unreadable audio file now completes the memory without a transcript
  instead of failing it. The old behaviour failed the memory, and that
  failure was an `IOException`, so the worker retried the same missing file
  forever. The new behaviour is deliberate; the drop is only visible in the
  log.

## 10. Open risks that need a device

| Risk | Why it cannot be closed here |
|---|---|
| LiteRT-LM 0.16.1 -> 0.19.0 against the pinned `.litertlm` files | The model catalogue was not changed with the library. If 0.19.0 rejects the container, `Engine.initialize()` fails and every memory falls back to the deterministic enrichment. The failure is logged to the diagnostics buffer, but only a real device can prove the pinned model still loads |
| MediaPipe tasks-text 0.10.29 -> 1.2.2 against user-imported embedder bundles | The embedder model is a file the user imports. A bundle from the old release may not load any more; the failure is now recorded in the diagnostics buffer, but the compatibility can only be confirmed on a device with an imported model |
| The physical instrumented suite | The phone's wireless ADB was unreachable for the whole session (no route, connection refused, no mdns entry) |

## 11. Verification

| Check | Result |
|---|---|
| `:app:testQaUnitTest` | 265 tests, 0 failures |
| `:app:lintQa` | clean |
| `:app:assembleQa` | success |
| `:app:assembleRelease` (R8 + resource shrinking) | success |
| 16 KB check of the release APKs | all native libraries aligned to 16 KiB (9 libs, arm64-v8a and x86_64) |
| Release APK size | arm64-v8a 100.8 MB, armeabi-v7a 59.0 MB, x86_64 114.3 MB (the LLM and speech models are downloaded, not bundled) |
| Physical device suite | not re-run in this session: the phone's wireless ADB was not reachable (no route, connection refused). The previous session ran it twice on the same code base (34 tests, one known MIUI timing flake in `GalleryDrawerNavigationTest` that passes standalone) |

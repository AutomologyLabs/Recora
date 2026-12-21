# Recora First MVP Baseline

> Scope: pre-implementation baseline for the first MVP (onboarding, multi-image
> import, search scrolling, navigation menu, gallery fundamentals).
> Basis: the **current working tree** at branch `main`, commit `9795abd`
> ("fix: complete viewer and model installation safety"), inspected 2026-10-31.
> Older audit files (`docs/audit/RECORA_AUDIT.md`) are historical snapshots and
> are not used as a description of the current app.

## 1. Repository and build map

| Item | Observed value | Source |
| --- | --- | --- |
| Branch / HEAD | `main` / `9795abd` | `git status`, `git log` |
| Remote | `origin git@github.com:AutomologyLabs/Recora.git` (fetch == push) | `git remote -v` |
| Application ID | `com.recora.app` | `app/build.gradle.kts:24` |
| versionName / versionCode | `0.8.7` / `17` (unchanged by this MVP) | `app/build.gradle.kts:27-28` |
| minSdk / targetSdk / compileSdk | 35 / 36 / 36 | `app/build.gradle.kts:21,25-26` |
| AGP / Kotlin / Gradle | 8.12.3 / 2.2.21 / 8.13 | `gradle/libs.versions.toml`, wrapper |
| Room schema version | 27, exported to `app/schemas/…/27.json` | `AppDatabase.kt:23-24` |
| Modules | single `:app` | `settings.gradle.kts` |
| Live UI screens | `GalleryScreen`, `OnboardingScreen`, `PostCaptureScreen`, `MemoryDetailScreen`, `CollectionDetailScreen`, `SettingsScreen`, `TaskScreen`, `AdvancedSettingsScreen`, `TextInputScreen`, `AudioCaptureScreen`, `CameraCaptureScreen`, `BookmarkInputScreen` | `app/src/main/java/com/recora/app/ui/screens/` |

### Working tree state at baseline

Tracked tree clean. Untracked, **pre-existing, not owned by this MVP** (left
untouched, never staged):

- `.mcp.json`
- `.orchestration/` (backlog/planning artifacts)
- `app/src/main/java/com/recora/app/domain/contracts/ComponentPorts.kt`
- `app/src/main/java/com/recora/app/domain/model/DomainEntities.kt`

The two `domain/` files are unreferenced by tracked code (hexagonal-architecture
scaffolding). They compile as part of `:app` and were verified by the baseline
build.

## 2. Environment limitations

| Limitation | Detail | Consequence |
| --- | --- | --- |
| Host JDK 25 incompatible with Gradle 8.13 | `./gradlew` fails immediately with `25.0.4.1` on the default `JAVA_HOME` | Builds run with `JAVA_HOME=$HOME/.local/share/jdks/jdk-21.0.13+9` |
| Robolectric needs JDK 21 | LiteRT-LM classes (`com/google/ai/edge/litertlm/*`) are class-file v65; on JDK 17 the Hilt graph fails with `UnsupportedClassVersionError` → `NoClassDefFoundError: LocalAIProvider` (9 test failures) | Unit tests run on JDK 21; on JDK 17 the same 9 suites fail |
| Host RAM pressure | ~2 GiB free; the default `org.gradle.jvmargs=-Xmx2g` daemon was OOM-killed mid-build | Builds use `--max-workers=2 -Dorg.gradle.jvmargs=-Xmx1400m -Pkotlin.daemon.jvmargs=-Xmx900m` |
| Instrumented test device | Physical device `192.168.1.154:43413`, model `23053RN02I`, Android 15 (SDK 35), which meets `minSdk 35`; wireless ADB | Instrumented tests require that device; results recorded per phase |

## 3. Existing test and build results (baseline)

Commands, run from the repository root with JDK 21:

```bash
JAVA_HOME=$HOME/.local/share/jdks/jdk-21.0.13+9 ./gradlew :app:testDebugUnitTest :app:assembleDebug \
  --console=plain --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx1400m -Dfile.encoding=UTF-8" \
  -Pkotlin.daemon.jvmargs="-Xmx900m"
```

Result: **BUILD SUCCESSFUL**, 242 unit tests across 50 suites, 0 failures,
0 errors, 0 skipped. `assembleDebug` produced `app/build/outputs/apk/debug/`.

Existing test surfaces (reused, not rebuilt):

- JVM unit tests: `app/src/test/java/com/recora/app/**` (repository, Room DAO,
  migration, search, identity, security, provider tests).
- Instrumented tests: `app/src/androidTest/java/com/recora/app/ui/`,
  `GalleryMenuOneTapTest`, `GalleryPinchGestureTest`, `FullscreenImageViewerTest`,
  plus `data/local/database/DeviceDatabaseTest`, `processing/OcrDeviceTest`,
  `search/SemanticBenchmarkDeviceTest`.
- Robolectric 4.14.1 + `androidx-compose-ui-test-junit4` are on the test
  classpath, so Compose UI behaviour can also be asserted on the JVM.

## 4. Confirmed defects (verified in the current source)

### 4.1 Onboarding (`app/src/main/java/com/recora/app/ui/screens/OnboardingScreen.kt`)

| Defect | Evidence |
| --- | --- |
| Pager has 4 pages but renders 5 progress indicators | `rememberPagerState(pageCount = { 4 })` L72 vs `repeat(5)` L133 |
| Next FAB is shown on the last page and animates to the invalid page 4 | `if (pagerState.currentPage < 4)` L155, `animateScrollToPage(currentPage + 1)` L159 |
| No Back handling for intermediate pages | no `BackHandler` in the file |
| Permission button requests 2 permissions but its enabled/label state checks 4 | requests `POST_NOTIFICATIONS` + `READ_MEDIA_IMAGES` L374-376; condition uses notification+camera+mic+media L500-502 |
| Camera and microphone rows are dead clickables | `PermissionItem` default `onClick = {}` but `clickable(enabled = !isGranted)` L529-532; rows L454-468 pass no action |
| Permission state is not read on first composition | `checkPermissions()` only runs from the `ON_RESUME` observer L393-403 and the launcher callback |
| Permissions page cannot scroll | fixed `Column` with `Arrangement.Center` L410-416, no `verticalScroll` |
| Absolute privacy claims contradict shipped cloud providers | `onboarding_privacy_chip` "Stays on your device. No cloud.", `onboarding_meet_recorai_body` "nothing leaves your device", `onboarding_media_access_explainer` "nothing is uploaded" (`app/src/main/res/values/strings.xml` L354, L365, L392) while Settings offers "Auto (cloud when online)", Groq, Gemini and OpenAI-compatible providers (L150-153) |
| Stale onboarding strings for a removed flow | `onboarding_choose_intelligence_*`, `onboarding_connect_ai_*`, `onboarding_provider_*`, `onboarding_field_*`, `onboarding_status_connected` are referenced by no code (dead cloud-credential onboarding copy) |

### 4.2 Image import

| Defect | Evidence |
| --- | --- |
| Gallery "Add Memory" image action is single-image | `ActivityResultContracts.GetContent()` in `GalleryScreen.kt:225`, route carries one `imageUri` |
| PostCapture multi-select silently appends everything to one draft | `ActivityResultContracts.GetMultipleContents()` in `PostCaptureScreen.kt:124`, `uris.forEach { addDraftImageUri(...) }`, with no group/separate choice |
| Share contract handles only one shared item | `ACTION_SEND` only in `MainActivity.kt:48,78` and `ShareActivity.kt:40,45`; no `ACTION_SEND_MULTIPLE` |
| Routes carry raw URI strings | `Screen.PostCapture.createRoute(imageUri=…)`, `videoUris` query parameter (`AppNavigation.kt:36-38`) |

### 4.3 Search scrolling (`GalleryScreen.kt`)

| Defect | Evidence |
| --- | --- |
| Search controls live in a fixed overlay above the scrolling grid | header `Column` aligned `TopCenter` (~L540) over the `LazyVerticalGrid` (L358), grid padded by `top = headerHeightDp + 16.dp` (L318, L378) |
| Vertical gestures over the search/filter/recent-query area cannot scroll results | those elements are outside the lazy container |
| Overlay height is measured after layout and fed back into grid padding | `onGloballyPositioned` → `headerHeightDp` (~L534) |

### 4.4 Primary navigation menu

| Defect | Evidence |
| --- | --- |
| Primary destinations are presented as a transient popup | Material 3 `DropdownMenu` with local `menuOpen` state (`GalleryScreen.kt:627-713`) hosting Tasks, Activity Stats, Trash, Hidden, Indexing status, Settings |
| Menu affordance is not a navigation affordance | hamburger-style popup for top-level destinations, no selected-destination state |

## 5. Existing behaviour that must be reused (not rebuilt)

| Capability | Source | Why reuse |
| --- | --- | --- |
| Grouped-memory creation with ordered attachments | `MemoryRepository.savePendingMemory(imageUris: List<String>, …)` copies every image into internal storage, keeps order, continues past per-image failures | satisfies "group into one memory" without new persistence code |
| Per-image fingerprinting (single-image saves) | `FileUtils.copyFileToInternalStorageWithFingerprint`, `MemoryEntity.sourceFingerprint` | gives idempotent separate-memory creation |
| Staging into app-private storage | `FileUtils.copyFileToInternalStorage` | required for URI grants that die with the process |
| Draft image list in the composer | `MemoryCreationViewModel.draftImageUris`, `setDraftImageUris` | supports group mode and "add more" |
| Trash / restore / permanent delete | `MemoryRepository.trashMemory`, `restoreMemory`, `deletePermanently`, `purgeExpiredTrash` | out of scope, must not regress |
| Hidden access control | `HiddenGateController` + `settingsRepository` hidden PIN | drawer must preserve the gate |
| Collections | `MemoryRepository.addMemoryToCollection`, `removeMemoryFromCollection`, `CollectionDetailScreen` | drawer destination and collection mode |
| OCR, hybrid lexical/semantic search, indexing counts | `OcrTextExtractor`, `HybridSearchEngine`, `IndexingCounts` | existing retrieval stack |
| Timeline pinch density control | `GalleryScreen.pinchZoomDetector`, `GalleryPinchGestureTest` | must keep working after the layout change |
| On-device model catalogue with real sizes | `OnDeviceModelRegistry` (`sizeBytes`, `minimumRamBytes`), `settings_ondevice_download` ("Download (%1$d MB)") | onboarding copy must quote these, not invented numbers |
| System Photo Picker contract available | `androidx.activity.compose` 1.11.0, `minSdk 35` | `PickMultipleVisualMedia` needs no new dependency and no broad media permission |

## 6. Phase A gate

- [x] Repository, branch, HEAD, remotes, application ID, version, Gradle
      configuration, dependencies and tests inspected.
- [x] Staged/unstaged/untracked/ignored user content identified and protected
      (nothing cleaned, nothing staged).
- [x] Baseline unit tests and debug build executed and recorded.
- [x] Onboarding, import, search layout, menu, viewer, selection/batch actions,
      Trash/Hidden/collections behaviour mapped to exact paths.
- [x] Old audit documents treated as historical, not as current truth.

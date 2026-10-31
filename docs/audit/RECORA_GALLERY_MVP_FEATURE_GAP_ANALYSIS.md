# Recora Gallery — First MVP Feature Gap Analysis

> Scope: the 15 gallery capabilities that make up the first MVP, audited
> against the code in this branch after phases B–E of the first MVP plan.
> Basis: the branch after phases B–E of the first MVP plan plus the phase F
> cleanup and this analysis.
> Method: source inspection, JVM unit tests, and device checks on the
> connected physical device (`23053RN02I`, Android 15 / SDK 35).
> Companion document: `RECORA_FIRST_MVP_BASELINE.md` (pre-implementation
> baseline and confirmed defects).

## 1. Status legend

| Status | Meaning |
| --- | --- |
| Present | Implemented and reachable from the gallery; reused as is |
| Fixed | Was broken or missing in the baseline; fixed in this MVP |
| Partial | Works for the main path, with a documented limitation |
| Deferred | Deliberately out of the first MVP (no implementation, no promise) |

## 2. The 15-point matrix

| # | Capability | Status | Evidence | Notes |
| --- | --- | --- | --- | --- |
| 1 | Capture — photo | Present | `ui/screens/CameraCaptureScreen.kt:102-125` (photo/video batch → composer), route `Screen.CameraCapture` | Camera writes to a `FileProvider` URI and hands the batch to the composer |
| 2 | Capture — audio | Present | `ui/screens/AudioCaptureScreen.kt`, route `Screen.AudioCapture`, `MemoryEntity.audioFilePath` | Audio is copied to app-private storage on save (`MemoryRepository.savePendingMemory`) |
| 3 | Capture — text note | Present | `ui/screens/TextInputScreen.kt`, route `Screen.TextInput`, `MemoryEntity.userText` | Reachable from the add sheet (`AddMemorySheet.onTextNote`) |
| 4 | Capture — bookmark | Present | `ui/screens/BookmarkInputScreen.kt`, route `Screen.BookmarkInput`, `urlMetadataExtractor` in `MemoryRepository.savePendingMemory:160-183` | Title/description/image are fetched and stored with the memory |
| 5 | Import — images (multi, grouped or separate) | **Fixed** | `ui/screens/GalleryScreen.kt:243-283` (Photo Picker, max = `MediaStore.getPickImagesMaxLimit()`), `ui/components/sheets/ImageImportChoiceSheet.kt`, `importer/` package, `data/repository/MemoryRepository.kt:281-340` | Baseline offered one image only. Now: system Photo Picker → staging into app-private storage → choice sheet → one grouped memory or one memory per image |
| 6 | Import — shared content | **Fixed** | `MainActivity.kt` (`ACTION_SEND_MULTIPLE`), `OpenInAppActivity.kt:forwardMultipleImages`, `AndroidManifest.xml` (`SEND_MULTIPLE` filter on `.ShareOpenInApp`) | Multi-image shares now use the same staging/import path as in-app picks |
| 7 | Timeline — sections and density | Present | `domain/` timeline grouping (`groupMemoriesByZoom`), `GalleryScreen.pinchZoomDetector`, `GalleryPinchGestureTest.pinchOutSwitchesTimelineToMonths` | Pinch changes columns (2–5) and the zoom level (days/months/years); column count persists in settings |
| 8 | Search — hybrid, recent queries, reset | Present | `ui/viewmodels/GalleryViewModel.kt:175` (`HybridSearchEngine.search`), `:78` (`recentSearchQueriesFlow`), `search/HybridSearchEngine.kt`, `search/LexicalSearchEngine.kt`, `search/SemanticSearchEngine.kt` | Lexical + semantic ranking, recent queries stored on device only |
| 9 | Search — layout scrolls with results | **Fixed** | `GalleryScreen.kt:454` (search controls are a full-span grid item), `GalleryPinchGestureTest.swipeOverSearchAreaScrollsTheResults` | Baseline kept the controls in a fixed overlay, so gestures over them could not scroll the list |
| 10 | Filters | Present | `GalleryScreen.kt:540` (filter chips), `GalleryViewModel.onFilterSelected:284` | All / Images / Notes / Audio / Bookmarks / Collections / Trash / Hidden |
| 11 | Detail and fullscreen viewer | Present | `ui/screens/MemoryDetailScreen.kt`, `ui/components/FullscreenImageViewer.kt:86`, `FullscreenImageViewerTest` | Detail opens from the grid; the viewer swipes through all images of the memory and across the gallery context |
| 12 | Edit a memory | Present | `ui/screens/PostCaptureScreen.kt:68` (`isEditMode`), route `Screen.PostCaptureEdit` (`AppNavigation.kt:299`), `MemoryUpdateViewModel.updateMemory` | Editing never offers the separate-memory option (`availableImportChoices(isEditing = true)`) |
| 13 | Trash | Present | `MemoryRepository.kt:467` trash, `:472` restore, `:498` delete permanently, `:477` purge; purge runs at app start (`RecoraApplication.kt:85`) | Trash and Hidden views have their own banner and are reachable from the drawer |
| 14 | Hidden (PIN / device lock) | Present | `domain/HiddenGateController.kt`, `GalleryScreen.kt:164` (`showHiddenGate`), `hidden_pin_*` strings | The drawer only switches the filter; the gate still decides what is shown, and leaving the view re-locks it (`GalleryScreen.kt:154-160`) |
| 15 | Collections | Present | `MemoryRepository.kt:120` create, `:132` add, `:138` remove, `ui/screens/CollectionDetailScreen.kt` | Collections are a drawer destination and a filter; memories can be added in bulk from selection mode |

## 3. Processing, shell and background work (outside the 15 matrix)

| Area | Status | Evidence |
| --- | --- | --- |
| AI title, summary and tags | Present | `MemoryProcessingWorker`, `data/remote/ai/` providers, `MemoryEntity.aiTitle/aiSummary/aiTags` |
| OCR text | Present | `processing/OcrTextExtractor`, `LocalAIProvider.kt:219`, `MemoryEntity.ocrText` (schema v27) |
| Indexing status and retry | Present | `ui/components/sheets/IndexingStatusSheet.kt`, `GalleryViewModel.retryFailedMemories:237` |
| Navigation shell | **Fixed** | `ModalNavigationDrawer` + `GalleryDrawerContent` (`GalleryScreen.kt:1200`), `GalleryDrawerNavigationTest` — the baseline used a transient `DropdownMenu` |
| Selection and bulk actions | Present | `GalleryViewModel.toggleMemorySelection:328`, multi-delete and add-to-collection in selection mode |
| Quick capture outside the app | Present | `service/OverlayService.kt`, `ui/widget/MemoryPulseWidget`, `ui/widget/CaptureBarWidget` |
| Tags | Present | `MemoryCreationViewModel.draftTags`, tag chip editing in the composer |

## 4. Gaps found by this audit and how they were handled

| Gap | Evidence | Handling |
| --- | --- | --- |
| Onboarding advertised features the app did not have (4 pages, 5 indicators, dead cloud-credential copy, permissions the button never requested) | `docs/audit/RECORA_FIRST_MVP_BASELINE.md` §4.1 | Fixed in phase B (`dffa0f3`): one page source of truth, honest permissions, truthful privacy copy in 7 locales |
| Only one image could be imported, and every multi-select was appended to one draft | Baseline §4.2 | Fixed in phase C (`10bce06`): Photo Picker with the platform limit, staging, group/separate choice, per-item failures, idempotent retry |
| Shared multi-image intents were dropped | Baseline §4.2 | Fixed in phase C (`10bce06`): `ACTION_SEND_MULTIPLE` through the same staging path |
| Gestures over the search area could not scroll the results | Baseline §4.3 | Fixed in phase D (`c3e2617`): search controls became grid items |
| Primary destinations lived in a transient popup | Baseline §4.4 | Fixed in phase E (`a6a593a`): Material 3 navigation drawer |
| An abandoned multi-image import left its staged copies in app-private storage | Phase C review | Fixed in phase F: the composer discards the pending import before it closes (`PostCaptureScreen.leaveComposer`) |
| The navigation drawer was drawn without a sheet, so it covered the whole screen and had no scrim to tap | Phase G device check (`GalleryDrawerNavigationTest`: the outside tap did not close the drawer) | Fixed in phase G: the drawer content sits in a `ModalDrawerSheet`, so the drawer is narrow and a tap on the scrim closes it |
| The pinch-to-zoom detector multiplied Compose's `calculateZoom()`, which needs the pointer history of an event | Phase G device check (`GalleryPinchGestureTest`: the density did not change) | Fixed in phase G: the detector compares the distance between the fingers with the previous frame |

## 5. Known limitations (accepted, not fixed in this MVP)

| Limitation | Why it is accepted |
| --- | --- |
| The Collections view has no filter chips; the search controls are part of the memories grid | Collections are a destination, not a searchable list in this MVP; the drawer switches back to the gallery |
| Images added inside the composer stay staged in app-private storage when the draft is abandoned | Deleting them on cancel would also delete images that belong to an edited memory, which share the same storage |
| Camera captures are not staged before the composer | The capture happens in the same process, so the temporary grant is still valid; staging the camera path is a separate change |
| `aapt2` prints `string too large to encode using UTF-8` six times while linking resources | Pre-existing (same count before this MVP) and harmless: no string is corrupted in the built APK (`resources.arsc` contains no `STRING_TOO_LARGE`) |
| Instrumented tests need an unlocked device | The connected phone has a secure lock; the test run must happen while the user keeps it unlocked |

## 6. Deferred on purpose

Image editing, cloud sync, chat, and shared collections are not part of the
first MVP and were not started. No database migration was needed: the
existing `memories.imageUris` list and `sourceFingerprint` column already
cover grouped and separate imports.

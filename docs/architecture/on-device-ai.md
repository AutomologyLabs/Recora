# On-Device AI (Offline Provider)

Recora can run **all** of its AI workloads completely on the phone — memory
enrichment, chat, user-context profiles, audio transcription and image
understanding — with zero network traffic. The on-device provider is
selectable in Settings → AI Configuration as **"On-Device (stays on this
phone)"**.

## Why this stack

| Workload | Cloud path | On-device path | Cost on phone |
|---|---|---|---|
| Enrichment (title/summary/tags/actions/collections) | Gemini / Groq LLM | Qwen 2.5 (.task) via MediaPipe LlmInference | ~1-5 s per memory |
| Audio transcription | Whisper large-v3 / Gemini multimodal | Vosk small en-US | faster than real-time on one core, ~50 MB RAM |
| Image understanding | Multimodal LLM vision | ML Kit image labelling + ML Kit OCR (already bundled) | tens of ms |
| Chat assistant | Cloud LLM + function calling | Qwen 2.5 + prompt-retrieval preamble | streaming via `generateResponseAsync` |
| User-context profile | Cloud summarisation | Qwen 2.5 map-reduce summarisation | seconds, batched |

Design constraints that drove the choices:

- **Small models only.** 0.5B-1.5B parameters, 8-bit or 4-bit quantised.
  A phone should not run a 4B+ model to summarize a screenshot.
- **Downloaded once, verified, cached.** Models are fetched from their
  upstream open-source publishers (HuggingFace LiteRT community, alphacephei)
  on first use, pinned to exact sizes and SHA-256 digests, and stored in
  app-private storage. Nothing is proxied; no telemetry is sent.
- **No account, no token.** Every curated model is ungated (Apache-2.0 for
  Qwen and Vosk). No sign-in wall to use your own AI on your own phone.
- **Never hard-fails.** If the LLM is missing or produces garbage, the
  deterministic enrichment path (OCR + vision labels + transcript) still
  produces a valid analysis. See `OnDeviceFallback`.

## Curated models (`OnDeviceModelRegistry`)

| Model | Purpose | Size | How it arrives |
|---|---|---|---|
| Qwen 3 0.6B (dynamic int4) | built-in LLM, zero setup | ~330 MB | bundled in the APK |
| Vosk small en-US 0.15 | speech-to-text | ~40 MB | bundled in the APK |
| Qwen 3 1.7B (dynamic int4) | best quality tier | ~977 MB | on-demand download |

A fresh install works fully offline immediately: the bundled Qwen 3 and
Vosk models ship inside the APK and are copied into private storage (digest
verified) on first use. The binaries are fetched at build time by the
`downloadBundledModels` Gradle task (which also sweeps stale artifacts from
older bundle definitions), so git stays free of 400MB+ blobs while the APK
still carries them. The optional Qwen 3 1.7B download wins over the bundled
0.6B when present; the bundled model is the floor that never goes away.

The LLM runs on Google's LiteRT-LM engine (com.google.ai.edge.litertlm),
the production runtime behind Chrome and the AI Edge Gallery. Three
runtimes were tried against real hardware before this one: MediaPipe
tasks-genai 0.10.27 and 0.10.35 both segfaulted inside the engine during
generation (24 identical native crashes recorded), and the legacy
`.tflite`-era model formats fail to load on it entirely. LiteRT-LM loads
the litert-community model files natively, completes generation, and
unloads cleanly.

The engine loads a model only while work exists: after a processing burst
the worker releases it, returning hundreds of MB to the system, because on
6 GB phones a permanently resident model made Recora the first target of
the low memory killer and dragged the whole device.

Resolution order: largest installed download, then the bundled model
(installing from assets if needed), then the legacy custom-file path.

## Architecture

```
ui/settings ──download/delete──▶ OnDeviceModelManager ──https──▶ publisher
                                     │ verified SHA-256, stored in
                                     │ filesDir/ondevice_models
MemoryProcessingWorker
  ├─ ML Kit OCR (unchanged, always local)
  ├─ MediaPipe embedder (unchanged, always local)
  └─ AIProviderFactory.getProvider() == LOCAL
        └─ LocalAIProvider
              ├─ OnDeviceSpeechTranscriber (Vosk + AudioPcmDecoder)
              ├─ OnDeviceImageAnalyzer (ML Kit labels) + OcrTextExtractor
              ├─ OnDevicePrompts (compact, small-model-tuned)
              ├─ LlmInference (Qwen 2.5 .task)   ← serialized by inferenceMutex
              ├─ OnDeviceJsonParser (extract/repair/sanitize)
              └─ OnDeviceFallback (deterministic safety net)
```

Key implementation details:

- `AudioPcmDecoder` decodes m4a/aac/mp3 via `MediaCodec` to 16 kHz mono PCM
  and feeds Vosk directly; no temp WAV files, no `AudioTrack` round-trip.
- `TranscriptFormatter` renders word timings into the same
  `[mm:ss] text` transcript shape the cloud providers emit, so detail screens
  and search treat both identically.
- `OnDeviceJsonParser` tolerates the JSON habits of small models (markdown
  fences, prose around braces, trailing commas) and sanitizes fields
  (tag caps, action type/date/time validation) before anything reaches Room.
- `LocalAIProvider` holds a single `inferenceMutex` around MediaPipe
  generations — worker enrichment and chat streaming can never interleave
  inside the single native LLM session.
- Chat media (voice notes, photos) is converted to text by the same
  perception pipeline and prepended to the prompt, since the small local
  model is text-only.
- Cloud-consent gating in `MemoryProcessingWorker` is bypassed for the
  LOCAL provider: nothing leaves the device, so "no cloud" consent does not
  apply. Cloud providers still respect the opt-in as before.

## Known limitations

- Chat tool calling (`queryDatabase`, `webSearch`, `displayMemoriesById`) is
  cloud-only; reliable function-calling needs a bigger model than we want
  to ship. Local chat answers from conversation context and attached media.
- Vosk model is English-only (more languages can be added to the registry).
- Quality is below Gemini/Groq by design; the deterministic fallback path
  guarantees structure is always valid.

## APK size impact

Vosk native lib (~9 MB per-ABI, split APKs) + ML Kit image labelling (~3 MB).
The LLM and STT models are **not** bundled — downloaded on demand.

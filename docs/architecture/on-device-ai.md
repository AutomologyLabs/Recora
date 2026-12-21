# On-Device AI (Local-Only)

Recora runs **all** of its AI workloads on the phone: memory enrichment,
audio transcription and image understanding. There is no cloud provider in
the app any more, so nothing a user stores can be sent anywhere. The app
keeps working offline once the models are on the device.

## Why this stack

| Workload | Engine | Cost on phone |
|---|---|---|
| Enrichment (title/summary/tags/actions/collections) | Qwen 3 via LiteRT-LM | ~1-5 s per memory |
| Audio transcription | Vosk small en-US | faster than real-time on one core, ~50 MB RAM |
| Image understanding | ML Kit image labelling + ML Kit OCR | tens of ms |
| Text embeddings (semantic search) | MediaPipe text embedder | tens of ms per memory |

Design constraints that drove the choices:

- **Small models only.** 0.6B-1.7B parameters, dynamic int4 quantised.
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
| Qwen 3 0.6B (dynamic int4) | default LLM | ~330 MB | on-demand download |
| Qwen 3 1.7B (dynamic int4) | best quality tier | ~977 MB | on-demand download |
| Vosk small en-US 0.15 | speech-to-text | ~40 MB | on-demand download |

The download is explicit: the user taps the model in Settings → AI, and the
app fetches the file over HTTPS, verifies its SHA-256 digest, and installs
it into private storage. The download request carries no user data, and
inference afterwards never touches the network.

The LLM runs on Google's LiteRT-LM engine (com.google.ai.edge.litertlm),
the production runtime behind Chrome and the AI Edge Gallery. Two earlier
MediaPipe runtimes (0.10.27 and 0.10.35) segfaulted inside the engine
during generation (24 identical native crashes recorded), and the legacy
`.tflite`-era model formats fail to load on it entirely. LiteRT-LM loads
the litert-community model files natively, completes generation, and
unloads cleanly.

The engine loads a model only while work exists: after a processing burst
the worker releases it, returning hundreds of MB to the system, because on
6 GB phones a permanently resident model made Recora the first target of
the low memory killer and dragged the whole device.

Resolution order: largest installed download, then the legacy custom-file
path imported by the user.

## Architecture

```
ui/settings ──download/delete──▶ OnDeviceModelManager ──https──▶ publisher
                                     │ verified SHA-256, stored in
                                     │ filesDir/ondevice_models
MemoryProcessingWorker
  ├─ ML Kit OCR (always local)
  ├─ MediaPipe embedder (always local)
  └─ MemoryAnalysisService
        └─ OnDeviceEnricher
              ├─ OnDeviceSpeechTranscriber (Vosk + AudioPcmDecoder)
              ├─ OnDeviceImageAnalyzer (ML Kit labels) + OcrTextExtractor
              ├─ OnDevicePrompts (compact, small-model-tuned)
              ├─ LiteRT-LM engine (Qwen 3)   ← serialized by inferenceMutex
              ├─ OnDeviceJsonParser (extract/repair/sanitize)
              └─ OnDeviceFallback (deterministic safety net)
```

Key implementation details:

- `AudioPcmDecoder` decodes m4a/aac/mp3 via `MediaCodec` to 16 kHz mono PCM
  and feeds Vosk directly; no temp WAV files, no `AudioTrack` round-trip.
- `TranscriptFormatter` renders word timings into the `[mm:ss] text`
  transcript shape the detail screens and search expect.
- `OnDeviceJsonParser` tolerates the JSON habits of small models (markdown
  fences, prose around braces, trailing commas) and sanitizes fields
  (tag caps, action type/date/time validation) before anything reaches Room.
- `OnDeviceEnricher` holds a single `inferenceMutex` around generation, so
  two enrichments can never interleave inside the native LLM session.
- `OnDevicePrompts` appends the user's own system prompt (Advanced
  settings) to the memory prompt, so the setting has a real effect.
- Tags produced by the model are grounded in the memory's own text and
  labels before they are stored, so invented terms never reach the database.

## Known limitations

- The Vosk model is English-only (more languages can be added to the
  registry).
- Quality is limited by small models; the deterministic fallback path
  guarantees the structure of every analysis is always valid.

## APK size impact

Vosk native lib (~9 MB per-ABI, split APKs) + ML Kit image labelling (~3 MB).
The LLM and STT models are **not** bundled; they download on demand.

package com.recora.app.ai.ondevice

/**
 * Curated catalogue of open-source on-device AI models that Recora can
 * download and run fully offline. Data never leaves the device.
 *
 * Every entry is published by its upstream authors under a permissive
 * license, downloadable without any account or token, and pinned to an
 * exact size + SHA-256 digest. [OnDeviceModelManager] re-verifies every
 * download before installing it.
 */
object OnDeviceModelRegistry {

    enum class Kind { LLM, STT }

    data class OnDeviceModel(
        val id: String,
        val kind: Kind,
        val displayName: String,
        val description: String,
        val license: String,
        val url: String,
        val fileName: String,
        val sizeBytes: Long,
        val sha256: String,
        /** True when the download is an archive that must be extracted. */
        val isArchive: Boolean = false,
        /** Directory (relative to the STT folder) containing the model after extraction. */
        val extractedDirName: String? = null,
        /** True when the model ships inside the APK assets and needs no download. */
        val bundled: Boolean = false,
        /** Path inside APK assets when [bundled] is true. */
        val assetPath: String? = null
    )

    /**
     * Default local LLM, bundled in the APK. Qwen 2.5 0.5B instruct, q8
     * quantised for MediaPipe LlmInference. A fresh install works offline
     * immediately: the bytes ship inside the app and install on first use.
     */
    val QWEN2_5_0_5B = OnDeviceModel(
        id = "qwen25-0b5-q8",
        kind = Kind.LLM,
        displayName = "Qwen 2.5 0.5B",
        description = "Built into the app, works immediately with no download. Download Qwen 2.5 1.5B for the best quality.",
        license = "Apache-2.0",
        url = "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
        fileName = "qwen25-0.5b-instruct-q8.task",
        sizeBytes = 546_660_344L,
        sha256 = "e608953f169aeb1bd7b9155fec2559825e08453fc209b84eda3a781ed0452fd2",
        bundled = true,
        assetPath = "models/qwen25-0.5b-instruct-q8.task"
    )

    /**
     * Higher-quality tier for phones with RAM to spare (~1.6 GB resident).
     * Same pipeline, noticeably smarter enrichment and chat. Optional
     * download; the bundled 0.5B already covers the base experience.
     */
    val QWEN2_5_1_5B = OnDeviceModel(
        id = "qwen25-1b5-q8",
        kind = Kind.LLM,
        displayName = "Qwen 2.5 1.5B",
        description = "Higher quality. ~1.5 GB download, needs more RAM.",
        license = "Apache-2.0",
        url = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_seq128_q8_ekv4096.task",
        fileName = "qwen25-1.5b-instruct-q8.task",
        sizeBytes = 1_567_364_648L,
        sha256 = "98c289e1c43cc592ac535594d5de4bdde449e8dc012ac66909064b6880f8b717"
    )

    /**
     * Offline speech-to-text. Vosk small en-US runs at real-time speed on a
     * single CPU core with ~50 MB RAM. English only for now.
     * Bundled in the APK so voice notes transcribe offline out of the box.
     */
    val VOSK_SMALL_EN = OnDeviceModel(
        id = "vosk-small-en-us",
        kind = Kind.STT,
        displayName = "Vosk Speech (small, en-US)",
        description = "Offline audio transcription. English. Built into the app.",
        license = "Apache-2.0",
        url = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
        fileName = "vosk-small-en-us-0.15.zip",
        sizeBytes = 41_205_931L,
        sha256 = "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498",
        isArchive = true,
        extractedDirName = "vosk-model-small-en-us-0.15",
        bundled = true,
        assetPath = "models/vosk-small-en-us-0.15.zip"
    )

    val all: List<OnDeviceModel> = listOf(QWEN2_5_0_5B, QWEN2_5_1_5B, VOSK_SMALL_EN)

    val llmModels: List<OnDeviceModel> = all.filter { it.kind == Kind.LLM }

    val sttModels: List<OnDeviceModel> = all.filter { it.kind == Kind.STT }

    fun byId(id: String): OnDeviceModel? = all.firstOrNull { it.id == id }
}

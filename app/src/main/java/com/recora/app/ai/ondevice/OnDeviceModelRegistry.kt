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
        /** BCP-47/ISO language code for locale-first STT selection (null = default/any). */
        val languageCode: String? = null,
        /** RAM the device needs to run this model. */
        val minimumRamBytes: Long = 512L * 1024 * 1024
    )

    /**
     * Default local LLM. Qwen 3 0.6B with dynamic int4 weights runs on the
     * LiteRT-LM engine. It is downloaded once on demand and then works fully
     * offline, so the app itself stays small. Qwen 3 gives noticeably better
     * tags and titles than the 2.5 0.5B it replaces, from a smaller file.
     */
    val QWEN3_0_6B = OnDeviceModel(
        id = "qwen3-0b6",
        kind = Kind.LLM,
        displayName = "Recorai Core (Qwen 3 0.6B)",
        description = "Download once, then it works fully offline. Download Recorai Pro for the best quality.",
        license = "Apache-2.0",
        url = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        fileName = "qwen3-0.6b-wi4b32.litertlm",
        sizeBytes = 344_671_744L,
        sha256 = "03e7da1eb1108b50dffaa9bb52cc7bcbad2eb0c66ca990267f480c1e545d2856",
        minimumRamBytes = 2L * 1024 * 1024 * 1024
    )

    /**
     * Higher-quality tier for phones with RAM to spare. Qwen 3 1.7B with
     * dynamic int4 weights, the same engine, noticeably smarter enrichment
     * and chat. Optional download; the 0.6B covers the base
     * experience.
     */
    val QWEN3_1_7B = OnDeviceModel(
        id = "qwen3-1b7",
        kind = Kind.LLM,
        displayName = "Recorai Pro (Qwen 3 1.7B)",
        description = "Higher quality. ~1 GB download, needs more RAM.",
        license = "Apache-2.0",
        url = "https://huggingface.co/litert-community/Qwen3-1.7B/resolve/main/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
        fileName = "qwen3-1.7b-wi4b32.litertlm",
        sizeBytes = 977_184_032L,
        sha256 = "2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8",
        minimumRamBytes = 4L * 1024 * 1024 * 1024
    )

    /**
     * Offline speech-to-text. Vosk small en-US runs at real-time speed on a
     * single CPU core with ~50 MB RAM. English only for now. Downloaded once
     * and then used offline.
     */
    val VOSK_SMALL_EN = OnDeviceModel(
        id = "vosk-small-en-us",
        kind = Kind.STT,
        displayName = "Recorai Voice (Vosk, en-US)",
        description = "Offline voice transcription. English.",
        license = "Apache-2.0",
        url = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
        fileName = "vosk-small-en-us-0.15.zip",
        sizeBytes = 41_205_931L,
        sha256 = "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498",
        isArchive = true,
        extractedDirName = "vosk-model-small-en-us-0.15",
        languageCode = "en"
    )

    val VOSK_SMALL_HI = OnDeviceModel(
        id = "vosk-small-hi",
        kind = Kind.STT,
        displayName = "Recorai Voice (Vosk, hi-IN)",
        description = "Offline voice transcription. Hindi.",
        license = "Apache-2.0",
        url = "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip",
        fileName = "vosk-small-hi-0.22.zip",
        sizeBytes = 44_458_845L,
        sha256 = "7c50a10866889f0ac21d912c20537a055a597ed09fc1d3e5bcd798f9f0017e48",
        isArchive = true,
        extractedDirName = "vosk-model-small-hi-0.22",
        languageCode = "hi"
    )

    val all: List<OnDeviceModel> = listOf(QWEN3_0_6B, QWEN3_1_7B, VOSK_SMALL_EN, VOSK_SMALL_HI)

    val llmModels: List<OnDeviceModel> = all.filter { it.kind == Kind.LLM }

    val sttModels: List<OnDeviceModel> = all.filter { it.kind == Kind.STT }

    fun byId(id: String): OnDeviceModel? = all.firstOrNull { it.id == id }
}

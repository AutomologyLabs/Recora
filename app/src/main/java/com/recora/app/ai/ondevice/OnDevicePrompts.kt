package com.recora.app.ai.ondevice

/**
 * Compact prompts tuned for 0.3B-1B local models. Small models need short,
 * rigid instructions with the JSON contract restated inline — the giant
 * cloud system prompt actively hurts them.
 */
object OnDevicePrompts {

    private const val JSON_CONTRACT = """
{"title": "<= 6 word title",
 "summary": "1-2 sentence summary",
 "tags": ["3-6 short lowercase tags"],
 "image_analysis": "what the image shows",
 "audio_transcription": "verbatim transcript",
 "actions": [{"type": "TODO|EVENT|REMINDER", "description": "...", "date": "YYYY-MM-DD", "time": "HH:MM"}],
 "suggested_collections": ["existing collection names only"]}
"""

    fun enrichmentPrompt(
        userText: String?,
        ocrText: String?,
        imageLabels: List<String>,
        transcription: String?,
        bookmarkTitle: String?,
        bookmarkDescription: String?,
        bookmarkUrl: String?,
        existingCollections: List<String>,
        photoLocation: String? = null
    ): String = buildString {
        append("You are a memory-archiving assistant. Analyze the memory content and answer with JSON only. No markdown, no commentary.\n")
        append("Output exactly this JSON shape (omit keys you have no content for, but always include title, summary, tags):\n")
        append(JSON_CONTRACT)
        append("Rules: title is at most 6 words. Only use information present below — never invent facts. Only emit an action when the content clearly states a task, event or reminder with a date. suggested_collections may only reuse names from the existing list.\n")
        append("TAGS: give 5 to 8 tags a person would actually search for. Each tag is one specific lowercase word or two words joined by a space, describing WHAT the content is about (topic, object, activity, place), like: invoice, groceries, car insurance, gym plan, birthday, train ticket, meeting notes.\n")
        append("NEVER use empty words as tags: image, photo, picture, screenshot, text, file, document, memory, note, content, title, summary, tags, json.\n")
        append("SPELLING: copy every word, name, number and place EXACTLY as written in the content below. Never invent, translate or guess spellings. The title and summary must reuse the exact words of the content; if a word matters, quote it as written.\n")
        append("IMAGE ANALYSIS: describe what the image actually shows. If it is a document, textbook page, form or receipt, the image_analysis must NAME the document from its heading text (for a textbook page: the subject, chapter and topic), then summarize its content in detail: headings, topics, questions or fields visible. Use the detected text as the source of truth.\n")
        photoLocation?.let {
            append("LOCATION: this photo was taken in $it. Mention the place in the summary and add it as a tag.\n")
        }
        append("\n=== MEMORY CONTENT ===\n")
        if (!userText.isNullOrBlank()) {
            append("[User note]\n").append(userText.take(4000)).append("\n\n")
        }
        if (!ocrText.isNullOrBlank()) {
            append("[Text detected in image]\n").append(ocrText.take(4000)).append("\n\n")
        }
        if (imageLabels.isNotEmpty()) {
            append("[Visual labels: ").append(imageLabels.joinToString(", ")).append("]\n\n")
        }
        if (!transcription.isNullOrBlank()) {
            append("[Audio transcript]\n").append(transcription.take(4000)).append("\n\n")
        }
        if (!bookmarkTitle.isNullOrBlank() || !bookmarkUrl.isNullOrBlank()) {
            append("[Bookmark] ").append(bookmarkTitle ?: "")
            if (!bookmarkDescription.isNullOrBlank()) append(" — ").append(bookmarkDescription.take(500))
            if (!bookmarkUrl.isNullOrBlank()) append("\n").append(bookmarkUrl.take(300))
            append("\n\n")
        }
        if (existingCollections.isNotEmpty()) {
            append("[Existing collections: ").append(existingCollections.joinToString("; ") { it.substringBefore(':').trim() }).append("]\n\n")
        }
        append("=== END ===\n")
        append("Respond with the JSON object only.")
    }.trim()

    fun chatSystemPrompt(): String = """
        You are Recorai, the personal memory assistant on the user's phone.
        Answer the user's question directly and helpfully in 1-3 short paragraphs.
        Use the conversation history as context. If the user asks about their memories, summarize what you know from the conversation.
        Copy names, places, numbers and dates exactly as written.
        If you do not know something or the information is not in the conversation, say "I don't have that information" plainly.
        Do not repeat the user's question back. Go straight to the answer.
    """.trimIndent()

    fun userContextPrompt(): String = """
        Summarize the following memories into a compact user profile.
        Write at most 150 words of dense, factual bullet points about interests, topics and recurring themes.
        Memories:
    """.trimIndent()

    fun userContextMergePrompt(partSummaries: List<String>): String = buildString {
        append("Merge these partial memory summaries into one compact user profile of at most 150 words, as dense factual bullets.\n")
        partSummaries.forEachIndexed { i, s ->
            append("\nPart ").append(i + 1).append(":\n").append(s.trim()).append('\n')
        }
    }.trim()

    fun mediaPreamble(
        transcription: String?,
        imageLabels: List<String>,
        ocrText: String?
    ): String? = buildString {
        if (!transcription.isNullOrBlank()) {
            append("[User's voice message transcript]\n").append(transcription.take(2000)).append("\n\n")
        }
        if (imageLabels.isNotEmpty()) {
            append("[Attached photo shows: ").append(imageLabels.joinToString(", ")).append("]\n\n")
        }
        if (!ocrText.isNullOrBlank()) {
            append("[Text in attached image]\n").append(ocrText.take(1000)).append("\n\n")
        }
    }.trim().ifBlank { null }
}

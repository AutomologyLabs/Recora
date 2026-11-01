package com.recora.app.domain

/**
 * The source of a memory decides whether it is a screenshot.
 *
 * The enrichment used to guess from the presence of text, so every photo of
 * a receipt or a document was called a screenshot. The media name is the
 * truth the app already uses to tell screenshots from photos.
 */
fun isScreenshotName(displayName: String?): Boolean =
    displayName != null &&
        displayName.contains("screenshot", ignoreCase = true) &&
        !displayName.contains("thumbnail", ignoreCase = true)

/**
 * The screenshot label follows the source: a photo that was called a
 * screenshot becomes a photo, a real screenshot keeps its label.
 */
fun correctedTags(tags: List<String>, isScreenshot: Boolean): List<String> =
    tags
        .map { tag ->
            if (!isScreenshot && tag.equals("screenshot", ignoreCase = true)) "photo" else tag
        }
        .distinct()

/**
 * The title follows the source too. A photo called "Screenshot" was
 * mislabelled by the enrichment, so it is renamed.
 */
fun correctedImageTitle(title: String?, isScreenshot: Boolean): String? {
    if (isScreenshot || title == null) return title
    if (title.equals("Screenshot", ignoreCase = true)) return "Photo"
    if (title.startsWith("Screenshot ", ignoreCase = true)) {
        return "Photo" + title.substring("Screenshot".length)
    }
    return title
}

package com.recora.app.utils

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.nodes.Document
import org.jsoup.Jsoup
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class UrlMetadata(
    val url: String,
    val title: String?,
    val description: String?,
    val imageUrl: String?,
    val faviconUrl: String?
)

@Singleton
class UrlMetadataExtractor @Inject constructor() {

    suspend fun extract(url: String): UrlMetadata = withContext(Dispatchers.IO) {
        try {
            val fetched = executePublicGet(url)
            fetched.use { safeResponse ->
                if (!safeResponse.response.isSuccessful) {
                    return@withContext UrlMetadata(url, null, null, null, null)
                }
                val body = safeResponse.response.body ?: return@withContext UrlMetadata(url, null, null, null, null)
                if (body.contentLength() > MAX_METADATA_BYTES) {
                    return@withContext UrlMetadata(url, null, null, null, null)
                }
                val bytes = body.byteStream().use { readAtMost(it, MAX_METADATA_BYTES) }
                val doc = Jsoup.parse(ByteArrayInputStream(bytes), null, safeResponse.url.toString())
                extractMetadata(url, safeResponse.url.toString(), doc)
            }
        } catch (e: Exception) {
            UrlMetadata(url, null, null, null, null)
        }
    }

    private fun extractMetadata(sourceUrl: String, finalUrl: String, doc: Document): UrlMetadata {

            // Extract Title
            var title = doc.select("meta[property=og:title]").attr("content")
            if (title.isEmpty()) {
                title = doc.title()
            }

            // Extract Description
            var description = doc.select("meta[property=og:description]").attr("content")
            if (description.isEmpty()) {
                description = doc.select("meta[name=description]").attr("content")
            }

            // Extract Image
            var imageUrl = doc.select("meta[property=og:image]").attr("content")
            if (imageUrl.isEmpty()) {
                // Try twitter card image
                imageUrl = doc.select("meta[name=twitter:image]").attr("content")
            }
            if (imageUrl.isEmpty()) {
                // Try finding the first significant image
                val firstImg = doc.select("img[src~=(?i)\\.(png|jpe?g)]").first()
                imageUrl = firstImg?.absUrl("src") ?: ""
            }

            // Extract Favicon (simplified)
            var faviconUrl = doc.select("link[rel~=(?i)^(shortcut|icon|apple-touch-icon)]").attr("href")
            if (faviconUrl.isNotEmpty() && !faviconUrl.startsWith("http")) {
                // Handle relative URLs for favicon is tricky without base URI, but Jsoup absUrl helps if used on element
                val faviconEl = doc.select("link[rel~=(?i)^(shortcut|icon|apple-touch-icon)]").first()
                faviconUrl = faviconEl?.absUrl("href") ?: ""
            }
            if (faviconUrl.isEmpty()) {
                // Fallback to default location
                val uri = java.net.URI(finalUrl)
                faviconUrl = "${uri.scheme}://${uri.host}/favicon.ico"
            }

            return UrlMetadata(
                url = sourceUrl,
                title = title.takeIf { it.isNotEmpty() },
                description = description.takeIf { it.isNotEmpty() },
                imageUrl = imageUrl.takeIf { it.isNotEmpty() },
                faviconUrl = faviconUrl.takeIf { it.isNotEmpty() }
            )
    }

    private fun readAtMost(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > maxBytes) throw IOException("Metadata response exceeds size limit")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }
}

private const val MAX_METADATA_BYTES = 2 * 1024 * 1024

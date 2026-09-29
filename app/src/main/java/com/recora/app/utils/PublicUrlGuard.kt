package com.recora.app.utils

import java.io.Closeable
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.UnknownHostException
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal data class PublicHttpResponse(val response: Response, val url: HttpUrl) : Closeable {
    override fun close() = response.close()
}

private const val MAX_REDIRECTS = 5
private val REDIRECT_CODES = setOf(300, 301, 302, 303, 305, 307, 308)

private val publicHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = resolvePublicAddresses(hostname)
        })
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
}

internal fun validatePublicUrl(
    value: String,
    resolver: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() }
): HttpUrl {
    val url = value.trim().toHttpUrlOrNull()
        ?: throw IllegalArgumentException("Expected an absolute HTTP(S) URL")
    require(url.scheme == "http" || url.scheme == "https") { "Only HTTP(S) URLs are supported" }
    require(url.username.isEmpty() && url.password.isEmpty()) { "URLs with embedded credentials are not allowed" }
    resolvePublicAddresses(url.host, resolver)
    return url
}

internal fun resolvePublicRedirect(
    baseUrl: HttpUrl,
    location: String,
    resolver: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() }
): HttpUrl {
    val target = baseUrl.resolve(location)
        ?: throw IOException("Invalid redirect URL")
    return validatePublicUrl(target.toString(), resolver)
}

internal fun executePublicGet(value: String): PublicHttpResponse {
    var currentUrl = validatePublicUrl(value)
    repeat(MAX_REDIRECTS + 1) { redirectCount ->
        val response = publicHttpClient.newCall(
            Request.Builder().url(currentUrl).get().build()
        ).execute()

        if (response.code !in REDIRECT_CODES) return PublicHttpResponse(response, currentUrl)

        val location = response.header("Location")
        response.close()
        if (location.isNullOrBlank() || redirectCount == MAX_REDIRECTS) {
            throw IOException("URL redirected too many times or omitted redirect target")
        }
        currentUrl = resolvePublicRedirect(currentUrl, location)
    }
    throw IOException("URL redirected too many times")
}

private fun resolvePublicAddresses(host: String): List<InetAddress> =
    resolvePublicAddresses(host) { InetAddress.getAllByName(it).toList() }

private fun resolvePublicAddresses(
    host: String,
    resolver: (String) -> List<InetAddress>
): List<InetAddress> {
    val addresses = try {
        resolver(host)
    } catch (error: Exception) {
        throw UnknownHostException("Could not resolve URL host").also { it.initCause(error) }
    }
    if (addresses.isEmpty() || addresses.any { !it.isPublicInternetAddress() }) {
        throw UnknownHostException("URL host resolves to a non-public address")
    }
    return addresses
}

private fun InetAddress.isPublicInternetAddress(): Boolean {
    if (isAnyLocalAddress || isLoopbackAddress || isLinkLocalAddress || isSiteLocalAddress || isMulticastAddress) {
        return false
    }
    val bytes = address.map { it.toInt() and 0xff }
    if (this is Inet4Address) {
        val first = bytes[0]
        val second = bytes[1]
        val third = bytes[2]
        return when {
            first == 0 || first == 10 || first == 127 || first >= 224 -> false
            first == 100 && second in 64..127 -> false // Shared address space (RFC 6598)
            first == 169 && second == 254 -> false
            first == 172 && second in 16..31 -> false
            first == 192 && second == 168 -> false
            first == 192 && second == 0 && third == 0 -> false
            first == 192 && second == 0 && third == 2 -> false
            first == 192 && second == 88 && third == 99 -> false
            first == 198 && second in 18..19 -> false
            first == 198 && second == 51 && third == 100 -> false
            first == 203 && second == 0 && third == 113 -> false
            else -> true
        }
    }

    // Globally routable IPv6 unicast is within 2000::/3. Exclude transition and
    // special-purpose ranges that can tunnel or map to non-public destinations.
    if (bytes[0] and 0xe0 != 0x20) return false
    if (bytes[0] == 0x20 && bytes[1] == 0x01 && (bytes[2] and 0xfe) == 0) return false
    if (bytes[0] == 0x20 && bytes[1] == 0x01 && bytes[2] == 0x0d && bytes[3] == 0xb8) return false
    if (bytes[0] == 0x20 && bytes[1] == 0x02) return false // 6to4
    return true
}

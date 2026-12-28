package com.truesight.truesight

import com.truesight.truesight.shared.SiteSoftware
import com.truesight.truesight.shared.UrlGuard
import com.truesight.truesight.shared.SiteSoftwareProfiles
import java.io.ByteArrayOutputStream
import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.Response

/** Reads a bounded prefix without running scripts or sending the shared link's path or query. */
internal object HomepageSoftwareDetector {
    private const val maxHomepageBytes = 256 * 1024
    private val redirectCodes = setOf(301, 302, 303, 307, 308)

    fun detect(homepage: HttpUrl, followRedirects: Boolean = true, request: (String) -> Response): Set<SiteSoftware> {
        var target = homepage
        repeat(2) { attempt ->
            request(target.toString()).use { response ->
                if (response.code in redirectCodes) {
                    if (!followRedirects) return emptySet()
                    target = redirectTarget(homepage, response, attempt)
                } else {
                    return classifyResponse(response)
                }
            }
        }
        throw IOException("Homepage redirect limit")
    }

    private fun redirectTarget(homepage: HttpUrl, response: Response, attempt: Int): HttpUrl {
        val next = response.header("Location")?.takeIf { !UrlGuard.preserve(it) }?.let { response.request.url.resolve(it) }
            ?: throw IOException("Invalid homepage redirect")
        val sameOrigin = next.scheme == homepage.scheme && next.host == homepage.host && next.port == homepage.port
        if (attempt != 0 || !sameOrigin || NetworkDestinationPolicy.parse(next.toString()) == null) {
            throw IOException("Unsupported homepage redirect")
        }
        return next.newBuilder().query(null).fragment(null).build()
    }

    private fun classifyResponse(response: Response): Set<SiteSoftware> {
        val type = response.body.contentType()
        if (!response.isSuccessful || type?.type != "text" || type.subtype != "html") {
            throw IOException("HTML unavailable")
        }
        val bytes = readPrefix(response)
        val charset = type.charset(Charsets.UTF_8) ?: Charsets.UTF_8
        val software = SiteSoftwareProfiles.detect(String(bytes, 0, minOf(bytes.size, maxHomepageBytes), charset))
        // A complete fingerprint in the prefix is usable even if the rest of the page is large.
        // Do not cache an absence of fingerprints when we did not inspect the entire document.
        if (bytes.size > maxHomepageBytes && software.isEmpty()) throw IOException("Incomplete homepage evidence")
        return software
    }

    private fun readPrefix(response: Response): ByteArray = response.body.byteStream().use { input ->
        val content = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (content.size() <= maxHomepageBytes) {
            val read = input.read(buffer, 0, minOf(buffer.size, maxHomepageBytes + 1 - content.size()))
            if (read == -1) break
            content.write(buffer, 0, read)
        }
        content.toByteArray()
    }
}

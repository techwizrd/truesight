package com.truesight.truesight.shared

/** Shared work limits. Never shorten an input to make it fit. */
object UrlGuard {
    private const val maxUrlBytes = 32 * 1024
    private const val maxFieldBytes = 16 * 1024
    private const val maxParameters = 512
    private const val escapeLength = 3
    private const val maxBytesPerCodeUnit = 3
    private val protectedKeys = setOf(
        "x-amz-signature", "x-goog-signature", "signature", "sig", "oauth_signature",
        "access_token", "refresh_token", "id_token", "client_secret", "api_key", "x-api-key"
    )

    fun withinLimits(url: String): Boolean {
        if (url.length > maxUrlBytes) return false
        if (url.length > maxUrlBytes / maxBytesPerCodeUnit && url.encodeToByteArray().size > maxUrlBytes) return false
        val query = url.substringBefore('#').substringAfter('?', "")
        if (query.count { it == '&' } >= maxParameters) return false
        if (query.length <= maxFieldBytes / maxBytesPerCodeUnit) return true
        return query.splitToSequence('&').all {
            fitsField(it.substringBefore('=')) && fitsField(it.substringAfter('=', ""))
        }
    }

    private fun fitsField(value: String): Boolean {
        val bytes = value.encodeToByteArray()
        if (bytes.size <= maxFieldBytes) return true
        var index = 0
        var size = 0
        while (index < bytes.size) {
            val escaped = bytes[index] == '%'.code.toByte() &&
                index + escapeLength <= bytes.size &&
                bytes[index + 1].toInt().toChar().digitToIntOrNull(16) != null &&
                bytes[index + 2].toInt().toChar().digitToIntOrNull(16) != null
            index += if (escaped) escapeLength else 1
            if (++size > maxFieldBytes) return false
        }
        return true
    }

    internal fun protectedFields(fields: String?): Boolean = fields?.splitToSequence('&')?.any {
        decodeUrlValue(it.substringBefore('=')).lowercase() in protectedKeys
    } == true

    fun preserve(url: String): Boolean {
        if (!withinLimits(url)) return true
        val authority = url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#')
        val query = url.substringBefore('#').substringAfter('?', "")
        return '@' in authority ||
            protectedFields(query.replace("&amp;", "&")) ||
            protectedFields(url.substringAfter('#', ""))
    }

    /** Recheck wrapper depth at the transport boundary, even for an unchanged local result. */
    fun localOnly(url: String, policy: CleanerPolicy): Boolean {
        if (preserve(url)) return true
        val parts = UrlPartsParser.parse(url) ?: return true
        if (!policy.canUnwrap(parts.host)) return false
        val target = RedirectUnwrapper.unwrapBounded(url, parts, policy) ?: return true
        return target != url && preserve(target)
    }

    /** Structural checks only. The transport must additionally check the addresses it connects to. */
    fun httpsHost(url: String): String? {
        if (url.length > maxUrlBytes || url.any { it <= ' ' || it == '\\' || it == '\u007f' }) return null
        val parts = UrlPartsParser.parse(url) ?: return null
        val host = parts.host
        val authority = parts.authority.lowercase()
        val canonical = authority == host || authority == "$host:443"
        val local = host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")
        if (parts.scheme != "https" || !canonical || local) return null
        if ('.' !in host || host.endsWith('.') || host.none { it.isLetter() }) return null
        return host.takeUnless { it.any { c -> c == '@' || c == '%' || c == ':' } }
    }
}

package com.truesight.truesight.shared

/** Pure software detection. Homepage evidence is supplied by the platform, never fetched here. */
object SiteSoftwareProfiles {
    // Shopify documents these as discovery attribution, distinct from product selections:
    // https://shopify.dev/docs/api/liquid/objects/variant
    internal val shopifyKeys = setOf("_pos", "_sid", "_ss", "_fid")
    private val articlePath = Regex("^/(?:pub/[^/]+/)?p/[^/]+/?$")
    private val comments = Regex("<!--[\\s\\S]*?-->")
    private val scripts = Regex("<script\\b([^>]*)>([\\s\\S]*?)</script\\s*>", RegexOption.IGNORE_CASE)
    private val meta = Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val attributes = Regex("([a-zA-Z_:][a-zA-Z0-9_:.-]*)\\s*=\\s*([\"'])(.*?)\\2")
    private val shopAssignment = Regex("\\bShopify\\.shop\\s*=\\s*[\"']([a-zA-Z0-9-]+)\\.myshopify\\.com[\"']")
    private val themeAssignment = Regex("\\bShopify\\.theme\\s*=\\s*\\{")

    fun fromHost(host: String): Set<SiteSoftware> = buildSet {
        if (isUnder(host, "myshopify.com")) add(SiteSoftware.SHOPIFY)
        if (isUnder(host, "wordpress.com")) add(SiteSoftware.WORDPRESS)
        if (isUnder(host, "substack.com")) add(SiteSoftware.SUBSTACK)
    }

    fun detect(html: String): Set<SiteSoftware> {
        val content = html.replace(comments, "")
        val scriptMatches = scripts.findAll(content).toList()
        val inline = scriptMatches.joinToString("\n") { it.groupValues[2] }
        val generators = meta.findAll(content).map { attrs(it.value) }.filter {
            it["name"]?.equals("generator", ignoreCase = true) == true
        }.mapNotNull { it["content"] }.toList()
        return buildSet {
            if (shopAssignment.containsMatchIn(inline) && themeAssignment.containsMatchIn(inline)) {
                add(SiteSoftware.SHOPIFY)
            }
            // https://developer.wordpress.org/reference/functions/wp_generator/
            if (generators.any { it.matches(Regex("WordPress(?:\\s+.*)?", RegexOption.IGNORE_CASE)) }) {
                add(SiteSoftware.WORDPRESS)
            }
            if (generators.any { it.equals("Substack", ignoreCase = true) } && scriptMatches.any {
                    val src = attrs(it.groupValues[1])["src"].orEmpty()
                    val url = if (src.startsWith("//")) "https:$src" else src
                    val parts = UrlPartsParser.parse(url)
                    parts != null && parts.scheme == "https" && isUnder(parts.host, "substackcdn.com")
                }) add(SiteSoftware.SUBSTACK)
        }
    }

    /** Only request evidence if a remaining, applicable rule could change the output. */
    fun needsDetection(url: String, policy: CleanerPolicy): Boolean {
        val parts = UrlPartsParser.parse(url) ?: return false
        if (parts.isSigned() || !policy.isStripEnabledForHost(parts.host)) return false
        val keys = parts.rawQuery?.split('&')?.map {
            decodeUrlValue(it.substringBefore('=')).lowercase()
        }.orEmpty()
        val known = fromHost(parts.host)
        return (SiteSoftware.SHOPIFY !in known && keys.any { it in shopifyKeys }) ||
            (SiteSoftware.SUBSTACK !in known && isSubstackArticle(parts.path) && "r" in keys)
    }

    internal fun isSubstackArticle(path: String): Boolean = articlePath.matches(path)

    private fun attrs(text: String): Map<String, String> = attributes.findAll(text).associate {
        it.groupValues[1].lowercase() to it.groupValues[3]
    }

    private fun isUnder(host: String, root: String): Boolean {
        val normalized = host.lowercase()
        return normalized == root || normalized.endsWith(".$root")
    }
}

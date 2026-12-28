package com.truesight.truesight.shared

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

enum class PostSource {
    Discussion,
    Bluesky,
    Reddit;

    companion object {
        fun of(url: String): PostSource = when (UrlPartsParser.parse(url)?.host) {
            "news.ycombinator.com", "lobste.rs" -> Discussion
            "bsky.app" -> Bluesky
            else -> Reddit
        }
    }
}

// Only a validated identifier goes to a fixed service endpoint. Never forward
// the shared URL, search parameters, post text or a caller-supplied API host.
internal class PostLookup private constructor(
    val endpoint: String,
    private val provider: String,
    private val extract: (JsonObject) -> String?
) {
    fun destination(body: String): String? {
        val root = Json.parseToJsonElement(body) as? JsonObject ?: return null
        val url = extract(root) ?: return null
        val parts = UrlPartsParser.parse(url) ?: return null
        return url.takeIf {
            parts.scheme == "https" && '@' !in parts.authority && parts.host != provider && !parts.host.endsWith(".$provider")
        }
    }

    companion object {
        private val storyId = Regex("[1-9][0-9]{0,17}")
        private val storyPath = Regex("/s/([a-z0-9]{6})(?:/[a-zA-Z0-9_-]+)?/?")
        private val postPath = Regex("/profile/([^/]{1,253})/post/([a-zA-Z0-9_~-]{1,128})/?")
        private val handle = Regex("([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{0,62}")
        private val did = Regex("did:(?:plc:[a-z2-7]{24}|web:[a-z0-9.-]+)")

        fun from(url: String): PostLookup? {
            val parts = UrlPartsParser.parse(url) ?: return null
            if (parts.scheme != "https" || !parts.authority.equals(parts.host, ignoreCase = true) || parts.isSigned()) return null
            return when (parts.host) {
                "news.ycombinator.com" -> hackerNews(parts)
                "lobste.rs" -> lobsters(parts)
                "bsky.app" -> bluesky(parts)
                else -> null
            }
        }

        private fun hackerNews(parts: UrlParts): PostLookup? {
            if (parts.path != "/item") return null
            val id = parts.rawQuery?.split('&')?.singleOrNull { it.startsWith("id=") }?.removePrefix("id=") ?: return null
            if (!storyId.matches(id)) return null
            return PostLookup("https://hacker-news.firebaseio.com/v0/item/$id.json", parts.host) { item ->
                val story = item.value("id") == id && item.value("type") == "story"
                if (story && !item.flag("deleted") && !item.flag("dead")) item.value("url") else null
            }
        }

        private fun lobsters(parts: UrlParts): PostLookup? {
            val id = storyPath.matchEntire(parts.path)?.groupValues?.get(1) ?: return null
            return PostLookup("https://lobste.rs/s/$id.json", parts.host) { item ->
                item.value("url")?.takeIf { item.value("short_id") == id }
            }
        }

        private fun bluesky(parts: UrlParts): PostLookup? {
            val (rawActor, key) = postPath.matchEntire(parts.path)?.destructured ?: return null
            val actor = rawActor.replace("%3A", ":", ignoreCase = true).lowercase()
            if (!handle.matches(actor) && !did.matches(actor)) return null
            val uri = "at%3A%2F%2F" + actor.replace(":", "%3A") + "%2Fapp.bsky.feed.post%2F$key"
            val api = "https://public.api.bsky.app/xrpc/app.bsky.feed.getPostThread"
            return PostLookup("$api?uri=$uri&depth=0&parentHeight=0", parts.host) { root ->
                val post = root.child("thread")?.child("post")
                post?.externalCard(actor, key)
            }
        }

        private fun JsonObject.externalCard(actor: String, key: String): String? {
            val author = child("author") ?: return null
            val identity = author.value("did") ?: return null
            if (actor != identity && !actor.equals(author.value("handle"), true)) return null
            if (value("uri") != "at://$identity/app.bsky.feed.post/$key") return null
            val embed = child("record")?.child("embed") ?: return null
            if (embed.value("\$type") != "app.bsky.embed.external") return null
            return embed.child("external")?.value("uri")
        }

        private fun JsonObject.child(key: String) = this[key] as? JsonObject
        private fun JsonObject.value(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.flag(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull == true
    }
}

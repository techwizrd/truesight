package com.truesight.truesight.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostLookupTest {
    private val policy = CleanerPolicy(remoteResolutionEnabled = true, redditRedirectEnabled = false)
    private val hn = "https://news.ycombinator.com/item?id=123"
    private val lobsters = "https://lobste.rs/s/abc123/test_story"
    private val bluesky = "https://bsky.app/profile/example.com/post/xyz"
    private val page = "https://example.org/article?id=42&utm_source=post"
    private val card = """{"thread":{"post":{"uri":"at://did:plc:test/app.bsky.feed.post/xyz",
        "author":{"did":"did:plc:test","handle":"example.com"},
        "record":{"embed":{"${'$'}type":"app.bsky.embed.external","external":{"uri":"$page"}}}}}}"""

    private fun resolve(url: String, body: String, check: (String) -> Unit = {}) = RemoteRedirectResolver.followWithResult(
        url,
        policy,
        { error("The external page must wait for selection") },
        {
            check(it)
            body
        }
    )

    @Test fun onlineGatesSuppressRequestsAndAllowDirectRedditLookupIndependently() {
        val reddit = "https://www.reddit.com/r/test/comments/123/story/"
        val rules = mapOf(
            hn to policy.copy(hackerNewsPagesEnabled = false),
            lobsters to policy.copy(lobstersPagesEnabled = false),
            bluesky to policy.copy(blueskyPagesEnabled = false),
            reddit to policy.copy(redditPagesEnabled = false)
        )
        for ((url, disabled) in rules) {
            for (off in listOf(disabled, policy.copy(findLinkedPagesEnabled = false), policy.copy(remoteResolutionEnabled = false))) {
                RemoteRedirectResolver.followWithResult(url, off, { error("redirect") }, { error("metadata") })
            }
        }
        val noRedirects = policy.copy(followRedirectsEnabled = false)
        var calls = 0
        RemoteRedirectResolver.followWithResult(reddit, noRedirects, { error("redirect") }, {
            calls++
            null
        })
        assertEquals(1, calls)
        RemoteRedirectResolver.followLinkedPage(page, noRedirects) { error("selected page") }
        RemoteRedirectResolver.followWithResult("https://amzn.to/short", noRedirects, { error("redirect") }, { error("metadata") })
    }

    @Test fun embeddedTargetsStayLocalAndRespectTheirOwnSwitches() {
        val target = "https://example.com/post"
        val offline = CleanerPolicy(remoteResolutionEnabled = false, followRedirectsEnabled = false)
        for ((url, disabled) in mapOf(
            "https://www.google.com/url?q=$target" to offline.copy(googleSearchUnwrapEnabled = false),
            "https://l.facebook.com/l.php?u=$target" to offline.copy(facebookUnwrapEnabled = false),
            "https://out.reddit.com/?url=$target" to offline.copy(redditUnwrapEnabled = false),
            "https://share.google.com/?url=$target" to offline.copy(googleShareUnwrapEnabled = false),
            "https://www.amazon.com/slredirect?url=$target" to offline.copy(amazonUnwrapEnabled = false),
            "https://example.cdn.ampproject.org/c/s/example.com/post" to offline.copy(ampCacheRedirectEnabled = false)
        )) {
            assertEquals(target, RedirectUnwrapper.unwrap(url, offline))
            assertEquals(url, RedirectUnwrapper.unwrap(url, disabled))
        }
    }

    @Test fun discussionMetadataUsesOnlyId() {
        val result = resolve("$hn&private=value#comment", """{"id":123,"type":"story","url":"$page"}""") {
            assertEquals("https://hacker-news.firebaseio.com/v0/item/123.json", it)
        }
        assertEquals(page, result.linkedPage)
        assertEquals(0, result.redirectCount)
        val story = resolve("$lobsters?private=value", """{"short_id":"abc123","url":"$page"}""") {
            assertEquals("https://lobste.rs/s/abc123.json", it)
        }
        assertEquals(page, story.linkedPage)
        assertEquals(PostSource.Discussion, PostSource.of(story.resolvedUrl))
    }

    @Test fun ignoresUnrelatedMetadataAndComments() {
        assertNull(resolve(hn, """{"id":123,"type":"comment","url":"$page"}""").linkedPage)
        assertNull(resolve(hn, """{"id":456,"type":"story","url":"$page"}""").linkedPage)
        assertNull(resolve(lobsters, """{"short_id":"abc123","comments":[{"url":"$page"}]}""").linkedPage)
        assertNull(resolve(lobsters, """{"short_id":"abc123","url":"http://example.com"}""").linkedPage)
        assertTrue(resolve(hn, "{").metadataFailed)
    }

    @Test fun blueskyOnlyUsesMatchingPostExternalEmbed() {
        val result = resolve("$bluesky?private=value", card) {
            assertEquals(
                "https://public.api.bsky.app/xrpc/app.bsky.feed.getPostThread?uri=at%3A%2F%2Fexample.com%2Fapp.bsky.feed.post%2Fxyz&depth=0&parentHeight=0",
                it
            )
        }
        assertFalse(result.metadataFailed)
        assertEquals(page, result.linkedPage)
        assertEquals(PostSource.Bluesky, PostSource.of(result.resolvedUrl))
        assertNull(resolve(bluesky, card.replace("embed.external", "embed.record")).linkedPage)
        assertNull(resolve(bluesky, card.replace("xyz", "other")).linkedPage)
        assertNull(resolve(bluesky, card.replace("example.com", "other.example")).linkedPage)
        val did = "did:plc:z72i7hdynmk6r22z27h6tvur"
        assertEquals(page, resolve(bluesky.replace("example.com", did), card.replace("did:plc:test", did)).linkedPage)
    }

    @Test fun rejectsAmbiguousInputsAndOfflineLookups() {
        for (url in listOf("$hn&id=456", "$lobsters/other", "$bluesky/extra", bluesky.replace("example.com", "a%26b"), hn.replace(".com", ".com.invalid"))) {
            assertNull(resolve(url, "") { error("Unexpected request") }.linkedPage)
        }
        for (url in listOf(hn, lobsters, bluesky)) {
            val offline = RemoteRedirectResolver.followWithResult(url, CleanerPolicy(), { error("offline") }, { error("offline") })
            assertEquals(url, offline.resolvedUrl)
            assertNull(offline.linkedPage)
        }
    }
}

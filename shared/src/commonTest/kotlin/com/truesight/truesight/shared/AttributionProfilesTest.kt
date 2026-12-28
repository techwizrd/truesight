package com.truesight.truesight.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class AttributionProfilesTest {
    private val base = "https://example.org/item?view=grid&variant=a%2Bb&variant=a+b"
    private val campaigns = listOf(
        "_kx=secret" to AdTrackingPolicy(klaviyoEnabled = false),
        "w_adid=1&wickedsource=google&wickedid=2&w_campaignid=3" to AdTrackingPolicy(wickedReportsEnabled = false),
        "hsa_acc=1&hsa_cam=2&hsa_grp=3&hsa_ad=4&hsa_src=g&hsa_net=adwords&hsa_ver=3&hsa_kw=x&hsa_mt=b&hsa_tgt=5" to
            AdTrackingPolicy(hubSpotEnabled = false),
        "nbt=nb%3Aadwords%3Ag%3A123" to AdTrackingPolicy(northbeamEnabled = false),
        "gc_id=1&h_ga_id=2&h_ad_id=3&h_keyword_id=4&h_keyword=hat&h_placement=" to AdTrackingPolicy(hyrosEnabled = false),
        "fb_ad=hat&fb_adid=1&fb_adset=summer&fb_adsetid=2&fb_campaign=sale&fb_campaignid=3" to
            AdTrackingPolicy(rockerboxEnabled = false)
    )

    @Test fun removesOnlyEnabledVendorsAcrossRedirects() {
        val destination = base + "&" + campaigns.joinToString("&") { it.first } + "#details"
        val result = UrlCleanerCore.cleanWithStats("https://example.net/go") { destination }
        assertEquals("$base#details", result.cleanedUrl)
        assertEquals(28, result.paramsRemoved)
        for ((query, policy) in campaigns) {
            assertEquals("$base&$query#details", UrlCleanerCore.clean(destination, CleanerPolicy(adTracking = policy)))
        }
    }

    @Test fun exactNamesAreDecodedAndCaseInsensitive() {
        val kept = "$base&_kx_extra=1&hsa_custom=2&wickedpage=3&ps_xid=4&ps_partner_key=5"
        for (field in listOf("%5FKX=a&_kx=b", "HSA_CAM=4", "wickedID=1&w_adid=2", "WickedSource=google&w_campaignid=3")) {
            assertEquals(kept, UrlCleanerCore.clean("$kept&$field"))
        }
    }

    @Test fun northbeamChecksEachDecodedValueOnce() {
        val kept = "$base&nbt=data&nbt=nb%253Ax&nbt=prefixnb:x&nbt="
        val url = "$base&nbt=nb:facebook&nbt=data&NBT=nb%3aadwords&nbt=nb%253Ax&nbt=prefixnb:x&nbt="
        assertEquals(kept, UrlCleanerCore.clean(url))
    }

    @Test fun contextRequiresDistinctNonblankEvidence() {
        for (query in listOf(
            "fb_campaign=sale&fb_ad=&fb_custom=1",
            "fb_adid=1&fb_adid=2",
            "gc_id=1&h_keyword=blue&h_placement=home",
            "h_ad_id=1&h_ga_id=%20",
            "h_ga_id=1&h_ga_id=2&gc_id=3",
            "w_adid=1&w_campaignid=2"
        )) {
            assertEquals("$base&$query", UrlCleanerCore.clean("$base&$query"))
        }
        assertEquals("$base&w_adid=1", UrlCleanerCore.clean("$base&w_adid=1&wickedid="))
        assertEquals(base, UrlCleanerCore.clean("$base&fb_ad=hat&FB_CAMPAIGN=sale"))
        assertEquals(base, UrlCleanerCore.clean("$base&h_ga_id=1&gc_id=2"))
    }

    @Test fun signedAndExcludedHostsAreUnchanged() {
        val query = campaigns.joinToString("&") { it.first }
        val signed = "$base&$query&sig=secret"
        assertEquals(signed, UrlCleanerCore.clean(signed))
        val excluded = "https://www.reddit.com/r/test/?$query"
        assertEquals(excluded, UrlCleanerCore.clean(excluded, CleanerPolicy(redditStripEnabled = false)))
    }
}

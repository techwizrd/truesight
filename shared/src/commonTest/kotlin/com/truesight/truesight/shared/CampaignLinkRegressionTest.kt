package com.truesight.truesight.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class CampaignLinkRegressionTest {
    private val metaCampaign = "https://offers.example.com/?utm_source=facebook&utm_medium=cpc&utm_campaign=mock_campaign&utm_content=mock_ad&fbclid=mock_click_id&campaign_id=123456&ad_id=789012&utm_id=123456&utm_term=mock_audience"
    private val stubhub = "https://www.stubhub.com/gianmarco-soresi-tickets/performer/101880770?pcid=PSCAFACCONCONCEDB238E6082&ps_p=3&ps_ev=162323478&ps_c=120248400648670720&ps_ag=120248915337390720&ps_ad=120248915337470720&ps_placement=Instagram_Feed&ps_knv=3&media_type=image&fbclid=PAb21jcAVLsWRleHRuA2FlbQEwAHBkb2YCYWRpZAGrOIVvoQnQc3J0YwZhcHBfaWQPNTY3MDY3MzQzMzUyNDI3AAGnbpxf45xGUQP01wgbySU8iKnEGxa6NZUrgHglBaqBiWDlcv1cc2wPEzi-fvM_aem_QbP_8y4bKleZXH-gMKbtiw&utm_medium=paid&utm_source=ig&utm_id=120248915337390720_v2_s07_i97938792_af2&utm_content=120248915337470720&utm_term=120248915337390720&utm_campaign=120248400648670720"
    private val metaCampaignClean = "https://offers.example.com/"
    private val stubhubClean = "https://www.stubhub.com/gianmarco-soresi-tickets/performer/101880770"

    @Test
    fun exactCampaignLinksCleanLocallyAndCountEveryRemovedParameter() {
        for ((url, expected, count) in listOf(
            Triple(metaCampaign, metaCampaignClean, 9),
            Triple(stubhub, stubhubClean, 16)
        )) {
            val result = UrlCleanerCore.cleanWithStats(url)
            assertEquals(expected, result.cleanedUrl)
            assertEquals(count, result.paramsRemoved)
        }
    }

    @Test
    fun stubhubRulesMatchDecodedKeysOnRealDomainsOnly() {
        val query = "PC%49D=campaign&PS%5Fp=3&ps_ev=1&ps_c=2&ps_ag=3&ps_ad=4&ps_placement=feed&ps_knv=3&MEDIA_TYPE=image"
        val functional = "quantity=2&listingId=123&currency=USD&value=a%2Bb&value=a+b&empty=&ps_custom=keep"
        for (host in listOf("stubhub.com", "www.stubhub.com", "tickets.stubhub.com")) {
            val url = "https://$host/item?$query&$functional"
            val result = UrlCleanerCore.cleanWithStats(url)
            assertEquals("https://$host/item?$functional", result.cleanedUrl)
            assertEquals(9, result.paramsRemoved)
        }
        for (host in listOf("example.com", "stubhub.com.attacker.example", "notstubhub.com")) {
            val url = "https://$host/item?$query&$functional"
            assertEquals(url, UrlCleanerCore.clean(url))
        }
    }

    @Test
    fun mediaTypeNeedsOriginalStubhubCampaignContextRegardlessOfOrder() {
        val base = "https://stubhub.com/item"
        assertEquals("$base?media_type=image", UrlCleanerCore.clean("$base?media_type=image"))
        assertEquals("$base?media_type=image", UrlCleanerCore.clean("$base?media_type=image&fbclid=click"))
        for (query in listOf("media_type=image&ps_ad=123", "ps_ad=123&media_type=image")) {
            assertEquals(base, UrlCleanerCore.clean("$base?$query"))
        }
        val signed = "$stubhub&sig=secret"
        val result = UrlCleanerCore.cleanWithStats(signed)
        assertEquals(signed, result.cleanedUrl)
        assertEquals(0, result.paramsRemoved)
    }

    @Test
    fun metaAndUtmControlsStillApplyIndependently() {
        val noMeta = CleanerPolicy(adTracking = AdTrackingPolicy(metaEnabled = false))
        val noUtm = CleanerPolicy(utmTrackingStripEnabled = false)
        fun retaining(url: String, matches: (String) -> Boolean): String {
            return url.substringBefore('?') + "?" + url.substringAfter('?').split('&').filter(matches).joinToString("&")
        }
        assertEquals(
            retaining(metaCampaign) { it.substringBefore('=') in setOf("fbclid", "campaign_id", "ad_id") },
            UrlCleanerCore.clean(metaCampaign, noMeta)
        )
        assertEquals(retaining(metaCampaign) { it.startsWith("utm_") }, UrlCleanerCore.clean(metaCampaign, noUtm))
        assertEquals(retaining(stubhub) { it.startsWith("fbclid=") }, UrlCleanerCore.clean(stubhub, noMeta))
        assertEquals(retaining(stubhub) { it.startsWith("utm_") }, UrlCleanerCore.clean(stubhub, noUtm))
    }
}

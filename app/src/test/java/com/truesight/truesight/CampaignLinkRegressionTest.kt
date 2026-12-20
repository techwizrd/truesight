package com.truesight.truesight

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CampaignLinkRegressionTest {
    private val metaCampaign = "https://offers.example.com/?utm_source=facebook&utm_medium=cpc&utm_campaign=mock_campaign&utm_content=mock_ad&fbclid=mock_click_id&campaign_id=123456&ad_id=789012&utm_id=123456&utm_term=mock_audience"
    private val stubhub = "https://www.stubhub.com/gianmarco-soresi-tickets/performer/101880770?pcid=PSCAFACCONCONCEDB238E6082&ps_p=3&ps_ev=162323478&ps_c=120248400648670720&ps_ag=120248915337390720&ps_ad=120248915337470720&ps_placement=Instagram_Feed&ps_knv=3&media_type=image&fbclid=PAb21jcAVLsWRleHRuA2FlbQEwAHBkb2YCYWRpZAGrOIVvoQnQc3J0YwZhcHBfaWQPNTY3MDY3MzQzMzUyNDI3AAGnbpxf45xGUQP01wgbySU8iKnEGxa6NZUrgHglBaqBiWDlcv1cc2wPEzi-fvM_aem_QbP_8y4bKleZXH-gMKbtiw&utm_medium=paid&utm_source=ig&utm_id=120248915337390720_v2_s07_i97938792_af2&utm_content=120248915337470720&utm_term=120248915337390720&utm_campaign=120248400648670720"
    private val metaCampaignClean = "https://offers.example.com/"
    private val stubhubClean = "https://www.stubhub.com/gianmarco-soresi-tickets/performer/101880770"

    @Test
    fun exactCampaignLinksCleanThroughAndroidFacade() {
        assertEquals(metaCampaignClean, UrlCleaner.clean(metaCampaign))
        assertEquals(stubhubClean, UrlCleaner.clean(stubhub))
    }

    @Test
    fun exactCampaignLinksCleanThroughAsyncAndroidEntryPointOnlineAndOffline() = runBlocking {
        for (online in listOf(false, true)) {
            val policy = CleanerPolicy(remoteResolutionEnabled = online)
            for ((url, expected, count) in listOf(
                Triple(metaCampaign, metaCampaignClean, 9),
                Triple(stubhub, stubhubClean, 16)
            )) {
                val result = UrlCleaner.cleanWithResolvedRedirectsWithStats(url, policy)
                assertEquals(expected, result.cleanedUrl)
                assertEquals(count, result.paramsRemoved)
                assertEquals(0, result.redirectsFollowed)
                assertFalse(result.resolutionUnavailable)
            }
        }
    }
}

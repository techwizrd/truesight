package com.truesight.truesight.shared

/** Independently composable software identities; these never authorize generic key removal. */
enum class SiteSoftware { SHOPIFY, WORDPRESS, SUBSTACK }

internal data class TrackingContext(
    val parts: UrlParts,
    val policy: CleanerPolicy,
    val software: Set<SiteSoftware>,
    val query: Map<String, List<String>>
) {
    fun values(key: String): List<String> = query[key].orEmpty()
    fun has(key: String): Boolean = query.containsKey(key)
    fun hasEvidence(key: String): Boolean = !values(key).singleOrNull().isNullOrBlank()
    fun matches(key: String, others: List<String>): Boolean = values(key).any { it.isNotEmpty() && it in others }
}

/** Rules are compiled into the app. Detection evidence and removal authorization are separate. */
internal object TrackingProfiles {
    private data class Profile(
        val id: String,
        val keys: Set<String> = emptySet(),
        val prefixes: List<String> = emptyList(),
        val enabled: (TrackingContext) -> Boolean = { true }
    )
    private val exactTrackingKeys = setOf(
        "yclid",
        "amp",
        "amp_js_v",
        "__amp_source_origin",
        "mc_cid",
        "mc_eid",
        "igshid",
        "ref_src",
        "mkt_tok",
        "s_cid",
        "cmpid",
    )

    private val trackingPrefixes = listOf(
        "ga_",
        "vero_"
    )

    private val amazonTrackingKeys = setOf(
        "linkcode",
        "ascsubtag",
        "camp",
        "creative",
        "creativeasin",
        "pd_rd_i",
        "pd_rd_r",
        "pd_rd_w",
        "pd_rd_wg",
        "pd_rd_plhdr",
        "ref_"
    )

    private val amazonTrackingPrefixes = listOf(
        "pd_rd_",
        "pf_rd_"
    )

    private val googleAdsTrackingKeys = setOf(
        "gclid",
        "dclid",
        "rdclid",
        "gclsrc",
        "gbraid",
        "wbraid",
        "gad_source",
        "gad_campaignid",
        "gad_adgroupid",
        "gad_keywordid",
        "gad_adid"
    )

    private val metaAdsTrackingKeys = setOf("fbclid", "fbadid")
    private val metaAdsContextualKeys = setOf("campaign_id", "ad_id")
    private val microsoftAdsTrackingKeys = setOf("msclkid")
    private val tiktokAdsTrackingKeys = setOf("ttclid", "ttadid")
    private val twitterAdsTrackingKeys = setOf("twclid")
    private val linkedInAdsTrackingKeys = setOf("li_fat_id")
    private val pinterestAdsTrackingKeys = setOf("epik")
    private val snapchatAdsTrackingKeys = setOf("sccid", "sc_click_id")
    private val tripleWhaleTrackingKeys = setOf(
        "tw_source", "tw_medium", "tw_campaign", "tw_adid", "tw_adsetid",
        "tw_kwdid", "tw_bid_type", "tw_match_type", "tw_search_q", "tw_profile_id"
    )

    private val wickedReportsKeys = setOf("wickedsource", "wickedid")
    private val hubSpotKeys = setOf(
        "hsa_acc", "hsa_cam", "hsa_grp", "hsa_ad", "hsa_src",
        "hsa_net", "hsa_ver", "hsa_kw", "hsa_mt", "hsa_tgt"
    )
    private val hyrosKeys = setOf("h_ad_id", "h_ga_id", "h_keyword_id", "h_keyword", "h_placement", "gc_id")
    private val rockerboxKeys = setOf("fb_ad", "fb_adid", "fb_adset", "fb_adsetid", "fb_campaign", "fb_campaignid")

    private val instagramHostTrackingKeys = setOf("igsh", "igshid", "shid")
    private val zillowHostTrackingKeys = setOf("rtoken", "mibextid")
    private val redfinHostTrackingKeys = setOf("riftinfo", "rf_source", "rf_referrer")
    private val stubhubCampaignKeys = setOf(
        "pcid",
        "ps_p",
        "ps_ev",
        "ps_c",
        "ps_ag",
        "ps_ad",
        "ps_placement",
        "ps_knv"
    )
    private val redditHostTrackingKeys = setOf("share_id", "rdt")
    private val mediumHostTrackingKeys = setOf("source")

    private val profiles = listOf(
        Profile("common", exactTrackingKeys, trackingPrefixes),
        Profile("google", googleAdsTrackingKeys, enabled = { it.policy.adTracking.googleEnabled }),
        Profile("google-aggressive", prefixes = listOf("gad_"), enabled = {
            it.policy.adTracking.googleEnabled && it.policy.adTracking.googleAggressiveEnabled
        }),
        Profile("meta", metaAdsTrackingKeys, enabled = { it.policy.adTracking.metaEnabled }),
        Profile("meta-context", metaAdsContextualKeys, enabled = {
            it.policy.adTracking.metaEnabled && (it.has("fbclid") || it.has("fbadid"))
        }),
        Profile("microsoft", microsoftAdsTrackingKeys, enabled = { it.policy.adTracking.microsoftEnabled }),
        Profile("tiktok", tiktokAdsTrackingKeys, enabled = { it.policy.adTracking.tiktokEnabled }),
        Profile("twitter", twitterAdsTrackingKeys, enabled = { it.policy.adTracking.twitterEnabled }),
        Profile("linkedin", linkedInAdsTrackingKeys, enabled = { it.policy.adTracking.linkedInEnabled }),
        Profile("pinterest", pinterestAdsTrackingKeys, enabled = { it.policy.adTracking.pinterestEnabled }),
        Profile("snapchat", snapchatAdsTrackingKeys, enabled = { it.policy.adTracking.snapchatEnabled }),
        Profile("triple-whale", tripleWhaleTrackingKeys, enabled = { it.policy.adTracking.tripleWhaleEnabled }),
        Profile("klaviyo", setOf("_kx"), enabled = { it.policy.adTracking.klaviyoEnabled }),
        Profile("wicked-reports", wickedReportsKeys, enabled = { it.policy.adTracking.wickedReportsEnabled }),
        Profile("wicked-reports-context", setOf("w_adid", "w_campaignid"), enabled = {
            it.policy.adTracking.wickedReportsEnabled && wickedReportsKeys.any(it::hasEvidence)
        }),
        Profile("hubspot", hubSpotKeys, enabled = { it.policy.adTracking.hubSpotEnabled }),
        Profile("hyros", hyrosKeys, enabled = {
            it.policy.adTracking.hyrosEnabled &&
                (it.hasEvidence("h_ad_id") || it.hasEvidence("h_ga_id")) &&
                hyrosKeys.count(it::hasEvidence) >= 2
        }),
        Profile("rockerbox", rockerboxKeys, enabled = {
            it.policy.adTracking.rockerboxEnabled && rockerboxKeys.count(it::hasEvidence) >= 2
        }),
        Profile("instagram", instagramHostTrackingKeys, enabled = { DomainMatchers.isInstagramHost(it.parts.host) }),
        Profile("zillow", zillowHostTrackingKeys, enabled = { DomainMatchers.isZillowHost(it.parts.host) }),
        Profile("redfin", redfinHostTrackingKeys, enabled = { DomainMatchers.isRedfinHost(it.parts.host) }),
        Profile("stubhub", stubhubCampaignKeys, enabled = { DomainMatchers.isStubHubHost(it.parts.host) }),
        Profile("stubhub-media", setOf("media_type"), enabled = {
            DomainMatchers.isStubHubHost(it.parts.host) && stubhubCampaignKeys.any(it::has)
        }),
        Profile("reddit", redditHostTrackingKeys, enabled = { DomainMatchers.isRedditHost(it.parts.host) }),
        Profile("medium", mediumHostTrackingKeys, enabled = { DomainMatchers.isMediumHost(it.parts.host) }),
        Profile("amazon", amazonTrackingKeys + "ref", amazonTrackingPrefixes, enabled = {
            DomainMatchers.isAmazonHost(it.parts.host)
        }),
        Profile("amazon-affiliate", setOf("tag"), enabled = {
            DomainMatchers.isAmazonHost(it.parts.host) && it.policy.amazonRemoveAffiliateTagEnabled
        }),
        Profile("shopify-discovery", SiteSoftwareProfiles.shopifyKeys, enabled = {
            SiteSoftware.SHOPIFY in it.software
        }),
        // https://support.substack.com/hc/en-us/articles/16142857300372
        // Only article referral attribution; subscription and token parameters remain functional.
        Profile("substack-referral", setOf("r"), enabled = {
            SiteSoftware.SUBSTACK in it.software && SiteSoftwareProfiles.isSubstackArticle(it.parts.path)
        })
    )

    fun shouldStrip(key: String, value: String, context: TrackingContext): Boolean {
        // Only remove the matching occurrence when nbt also carries application data.
        if (key == "nbt") return context.policy.adTracking.northbeamEnabled && value.startsWith("nb:")
        val matched = profiles.any { profile ->
            (key in profile.keys || profile.prefixes.any(key::startsWith)) && profile.enabled(context)
        }
        if (matched) return true
        if (context.policy.utmTrackingStripEnabled && isUtmLikeKey(key)) return true
        return shouldStripMatchedMetaId(key, context)
    }

    private fun shouldStripMatchedMetaId(key: String, context: TrackingContext): Boolean {
        if (!context.policy.adTracking.metaEnabled || key !in metaAdsContextualKeys) return false
        // Conflicting duplicates are ambiguous: do not infer attribution from them.
        val source = context.values("utm_source").singleOrNull()?.lowercase()
        val medium = context.values("utm_medium").singleOrNull()?.lowercase()
        val isMetaSource = source in setOf("ig", "instagram", "fb", "facebook")
        val isPaid = medium in setOf("paid_social", "paid", "cpc")
        if (!isMetaSource || !isPaid) return false
        val ids = context.values(key)
        if (ids.size != 1) return false
        val attribution = if (key == "campaign_id") {
            context.values("utm_campaign") + context.values("utm_id")
        } else {
            context.values("utm_content")
        }
        return attribution.isNotEmpty() && context.matches(key, attribution)
    }

    private fun isUtmLikeKey(key: String): Boolean {
        if (key.startsWith("utm_")) return true
        val marker = "_utm_"
        val index = key.indexOf(marker)
        return index != -1 && index + marker.length < key.length
    }
}

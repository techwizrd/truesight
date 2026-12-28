package com.truesight.truesight

internal enum class RuleSection(val title: Int) {
    General(R.string.settings_general_tracking_title),
    Vendors(R.string.settings_ad_tracking_title),
    Amazon(R.string.domain_amazon),
    Amp(R.string.domain_amp_cache),
    Bluesky(R.string.domain_bluesky),
    Facebook(R.string.domain_facebook),
    GoogleSearch(R.string.domain_google_search),
    GoogleShare(R.string.domain_google_share),
    HackerNews(R.string.domain_hacker_news),
    Instagram(R.string.domain_instagram),
    Lobsters(R.string.domain_lobsters),
    Reddit(R.string.domain_reddit)
}

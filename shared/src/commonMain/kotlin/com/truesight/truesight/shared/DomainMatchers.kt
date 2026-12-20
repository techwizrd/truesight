package com.truesight.truesight.shared

internal object DomainMatchers {
    private fun isHostOrSubdomain(host: String, root: String): Boolean {
        return host == root || host.endsWith(".$root")
    }

    private val googleSearchRoots = setOf(
        "google.com", "google.co.uk", "google.ca", "google.de", "google.fr", "google.it",
        "google.es", "google.co.jp", "google.co.in", "google.in", "google.com.au",
        "google.com.br", "google.nl", "google.pl", "google.se", "google.co.nz"
    )

    fun isGoogleSearchHost(host: String): Boolean = googleSearchRoots.any { host == it || host == "www.$it" }

    fun isGoogleShareHost(host: String): Boolean {
        return host == "share.google.com" || host == "share.google"
    }

    fun isRedditHost(host: String): Boolean {
        return host == "redd.it" || isHostOrSubdomain(host, "reddit.com")
    }

    private val amazonRoots = setOf(
        "amazon.com", "amazon.ca", "amazon.co.uk", "amazon.de", "amazon.fr", "amazon.it",
        "amazon.es", "amazon.co.jp", "amazon.in", "amazon.com.au", "amazon.com.br",
        "amazon.com.mx", "amazon.nl", "amazon.se", "amazon.pl", "amazon.sg", "amazon.ae",
        "amazon.sa", "amazon.com.tr", "amazon.eg", "amazon.com.be", "amazon.co.za"
    )

    fun isAmazonHost(host: String): Boolean {
        return host == "amzn.to" || host == "a.co" || amazonRoots.any { isHostOrSubdomain(host, it) }
    }

    fun isInstagramHost(host: String): Boolean {
        return isHostOrSubdomain(host, "instagram.com")
    }

    fun isAmpCacheHost(host: String): Boolean {
        return isHostOrSubdomain(host, "cdn.ampproject.org")
    }

    fun isZillowHost(host: String): Boolean {
        return isHostOrSubdomain(host, "zillow.com")
    }

    fun isRedfinHost(host: String): Boolean {
        return isHostOrSubdomain(host, "redfin.com")
    }

    fun isStubHubHost(host: String): Boolean {
        return isHostOrSubdomain(host, "stubhub.com")
    }

    fun isMediumHost(host: String): Boolean {
        return isHostOrSubdomain(host, "medium.com")
    }
}

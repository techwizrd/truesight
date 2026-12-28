package com.truesight.truesight

import com.truesight.truesight.shared.UrlGuard
import java.net.InetAddress
import java.net.UnknownHostException
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Validates the addresses OkHttp actually connects to, rather than doing a separate DNS preflight. */
internal object NetworkDestinationPolicy {
    private const val httpsPort = 443

    fun parse(url: String): HttpUrl? {
        val host = UrlGuard.httpsHost(url) ?: return null
        val parsed = url.toHttpUrlOrNull() ?: return null
        val secure = parsed.isHttps && parsed.port == httpsPort && parsed.host == host
        val anonymous = parsed.username.isEmpty() && parsed.password.isEmpty()
        return parsed.takeIf { secure && anonymous && isPublicHost(it.host) }
    }

    private fun isPublicHost(host: String): Boolean {
        val localName = host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")
        if (localName || !host.contains('.') && !host.contains(':')) return false
        val literal = host.contains(':') || host.all { it.isDigit() || it == '.' }
        return !literal || runCatching { isPublic(InetAddress.getByName(host)) }.getOrDefault(false)
    }

    fun dns(delegate: Dns = Dns.SYSTEM): Dns = Dns { host ->
        val addresses = delegate.lookup(host)
        if (addresses.isEmpty() || addresses.any { !isPublic(it) }) {
            throw UnknownHostException("Destination is not a public address")
        }
        addresses
    }

    private val blockedV4 = listOf(
        "0.0.0.0/8", "10.0.0.0/8", "100.64.0.0/10", "127.0.0.0/8",
        "169.254.0.0/16", "172.16.0.0/12", "192.0.0.0/24", "192.0.2.0/24",
        "192.88.99.0/24", "192.168.0.0/16", "198.18.0.0/15", "198.51.100.0/24",
        "203.0.113.0/24", "224.0.0.0/3"
    ).map(::Cidr)
    private val globalV6 = Cidr("2000::/3")
    private val blockedV6 = listOf("2001::/23", "2001:db8::/32", "2002::/16", "3ffe::/16", "3fff::/20").map(::Cidr)

    fun isPublic(address: InetAddress): Boolean = when (address.address.size) {
        ipv4Size -> blockedV4.none { it.contains(address.address) }
        else -> globalV6.contains(address.address) && blockedV6.none { it.contains(address.address) }
    }

    private const val ipv4Size = 4

    /** CIDR comparisons avoid DNS lookups and cover alternative representations of literal IPs. */
    @Suppress("MagicNumber")
    private class Cidr(value: String) {
        private val network = InetAddress.getByName(value.substringBefore('/')).address
        private val prefix = value.substringAfter('/').toInt()

        fun contains(address: ByteArray): Boolean {
            if (address.size != network.size) return false
            val wholeBytes = prefix / 8
            val extraBits = prefix % 8
            if ((0 until wholeBytes).any { address[it] != network[it] }) return false
            val mask = (255 shl (8 - extraBits)) and 255
            return extraBits == 0 ||
                (address[wholeBytes].toInt() and mask) == (network[wholeBytes].toInt() and mask)
        }
    }
}

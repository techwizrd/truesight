package com.truesight.truesight

import java.net.InetAddress
import java.net.UnknownHostException
import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkDestinationPolicyTest {
    @Test
    fun rejectsUnsafeSchemesCredentialsPortsAndLiteralDestinations() {
        listOf(
            "http://example.com", "file:///etc/passwd", "intent://example.com",
            "https://user:secret@example.com", "https://example.com:8443",
            "https://localhost", "https://printer.local", "https://127.0.0.1",
            "https://127.1", "https://169.254.169.254", "https://[::1]",
            "https://[::ffff:127.0.0.1]", "https://10.0.0.1"
        ).forEach { assertNull(it, NetworkDestinationPolicy.parse(it)) }
        assertNotNull(NetworkDestinationPolicy.parse("https://example.com/path?q=1"))
    }

    @Test
    fun rejectsReservedRangesIncludingMappedIpv6() {
        listOf(
            "0.0.0.0", "10.1.2.3", "100.64.1.1", "127.0.0.1", "169.254.169.254",
            "172.16.0.1", "172.31.255.255", "192.168.1.1", "192.0.0.1",
            "192.0.2.1", "198.18.1.1", "198.51.100.1", "203.0.113.1",
            "224.0.0.1", "255.255.255.255", "::", "::1", "fc00::1",
            "fe80::1", "ff02::1", "2001:db8::1", "2002:7f00:1::1", "::ffff:10.0.0.1"
        ).forEach { assertFalse(it, NetworkDestinationPolicy.isPublic(InetAddress.getByName(it))) }
        listOf("8.8.8.8", "1.1.1.1", "172.32.0.1", "2606:4700:4700::1111").forEach {
            assertTrue(it, NetworkDestinationPolicy.isPublic(InetAddress.getByName(it)))
        }
    }

    @Test
    fun dnsRejectsMixedAnswersAndValidatesAgainOnEachLookup() {
        var calls = 0
        val dns = NetworkDestinationPolicy.dns(
            Dns {
                calls++
                if (calls == 1) {
                    listOf(InetAddress.getByName("8.8.8.8"))
                } else {
                    listOf(InetAddress.getByName("8.8.8.8"), InetAddress.getByName("127.0.0.1"))
                }
            }
        )
        assertEquals(1, dns.lookup("example.com").size)
        assertThrows(UnknownHostException::class.java) { dns.lookup("example.com") }
    }
}

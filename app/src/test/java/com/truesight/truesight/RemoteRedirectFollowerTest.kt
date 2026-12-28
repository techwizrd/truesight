package com.truesight.truesight

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteRedirectFollowerTest {
    @Test
    fun readBodyWithLimitReturnsEntireBodyWhenUnderLimit() {
        val body = "{\"kind\":\"Listing\",\"data\":{\"children\":[]}}"

        val result = RemoteRedirectFollower.readBodyWithLimit(
            inputStream = ByteArrayInputStream(body.toByteArray()),
            maxBytes = body.length + 10
        )

        assertEquals(body, result)
    }

    @Test(expected = java.io.IOException::class)
    fun rejectsIncompleteMetadata() {
        RemoteRedirectFollower.readBodyWithLimit(ByteArrayInputStream("abcdefghi".toByteArray()), maxBytes = 8)
    }

    @Test(expected = java.io.IOException::class)
    fun byteBudgetAppliesAfterDecompression() {
        val output = ByteArrayOutputStream()
        GZIPOutputStream(output).use { it.write("é".repeat(1000).toByteArray()) }
        GZIPInputStream(output.toByteArray().inputStream()).use {
            RemoteRedirectFollower.readBodyWithLimit(it, maxBytes = 1500)
        }
    }

    @Test(expected = java.io.IOException::class)
    fun rejectsInvalidUtf8() {
        RemoteRedirectFollower.readBodyWithLimit(byteArrayOf(-1).inputStream())
    }
}

package com.mtga.legacy.nexaview.feature.player.engine

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DashLocalHttpProxyRangeTest {
    private val proxy = DashLocalHttpProxy(OkHttpClient())

    @Test
    fun parseRequestRange_openEnded() {
        val r = proxy.parseRequestRange("bytes=45460493-")
        assertEquals(45460493L, r?.start)
        assertNull(r?.end)
    }

    @Test
    fun parseRequestRange_bounded() {
        val r = proxy.parseRequestRange("bytes=0-1023")
        assertEquals(0L, r?.start)
        assertEquals(1023L, r?.end)
    }

    @Test
    fun parseRequestRange_invalid() {
        assertNull(proxy.parseRequestRange(null))
        assertNull(proxy.parseRequestRange("bytes=-500"))
        assertNull(proxy.parseRequestRange("bytes=200-100"))
    }

    @Test
    fun parseContentRangeInfo_carriesTotal() {
        val info = proxy.parseContentRangeInfo("bytes 45460493-378582503/378582504")
        assertEquals(45460493L, info?.start)
        assertEquals(378582503L, info?.end)
        assertEquals(378582504L, info?.total)
    }

    @Test
    fun parseContentRangeInfo_unknownTotal() {
        val info = proxy.parseContentRangeInfo("bytes 100-200/*")
        assertEquals(100L, info?.start)
        assertEquals(200L, info?.end)
        assertNull(info?.total)
    }
}
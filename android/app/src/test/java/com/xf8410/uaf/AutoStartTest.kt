package com.xf8410.uaf
import org.junit.Assert.*
import org.junit.Test
/** 自动拉起纯逻辑单测：status 解析与状态行渲染（网络真机验）。
 *  状态行必须明示 UAF 帧生产者未实装，不假装已通。 */
class AutoStartTest {
    @Test fun parseActiveWithWrittenTotal() {
        val s = SoClient.parseStatus("""{"active":true,"written":42,"last_error":null}""")!!
        assertTrue(s.active); assertEquals(42L, s.written); assertEquals("", s.lastError)
    }
    @Test fun parseWrittenPrimaryPlusDownload() {
        val s = SoClient.parseStatus(
            """{"active":true,"written_primary":10,"written_download":5}""")!!
        assertEquals(15L, s.written)
    }
    @Test fun parseInactiveKeepsLastError() {
        val s = SoClient.parseStatus(
            """{"active":false,"written":0,"last_error":"builder not registered"}""")!!
        assertFalse(s.active); assertEquals("builder not registered", s.lastError)
    }
    @Test fun parseMalformedReturnsNull() {
        assertNull(SoClient.parseStatus("not json"))
        assertNull(SoClient.parseStatus(""))
    }
    @Test fun statusLinesExplicitGap() {
        val active = SoClient.statusLine(SoClient.Probe.Active(7))
        assertTrue(active.contains("active")); assertTrue(active.contains("written=7"))
        assertTrue(active.contains("UAF 帧生产者未实装"))
        val waiting = SoClient.statusLine(SoClient.Probe.Waiting("连接被拒"))
        assertTrue(waiting.contains("等待游戏/so")); assertTrue(waiting.contains("连接被拒"))
        assertTrue(waiting.contains("未实装"))
    }
    @Test fun endpointsAndGamePackage() {
        assertEquals("jp.co.cygames.umamusume", SoClient.GAME_PACKAGE)
        assertEquals("http://127.0.0.1:18765/matsuri-on", SoClient.URL_ON)
        assertEquals("http://127.0.0.1:18765/matsuri/status", SoClient.URL_STATUS)
    }
}

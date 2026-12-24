package com.xf8410.uaf
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
/** 自动拉起：App 自己调用 so 的育成帧开关，用户不再手动开浏览器。
 *  安全顺序：先查 /matsuri/status，已 active 就不再调 /matsuri-on
 *  （防重复安装 hook）；status 通但未 active 才调一次 on 再复查；
 *  status 不通（游戏/so 没起）只重试 status，间隔由调用方控制。
 *  只放行 127.0.0.1 明文 HTTP（network_security_config），不连外网。
 *  只开育成帧生产者，不开赛道 capture，不执行任何游戏动作。
 *  缺口如实：现行 so 育成帧只认骏大祭(15)，UAF(7) 帧生产者未实装，
 *  开关打开也只产骏大祭帧；UAF 帧落入 hachimi/uaf 双目录后本 App
 *  才有真帧可决策（so 扩展需求见 README，不假装已通）。 */
object SoClient {
    const val GAME_PACKAGE = "jp.co.cygames.umamusume"
    const val BASE = "http://127.0.0.1:18765"
    const val URL_ON = "$BASE/matsuri-on"
    const val URL_STATUS = "$BASE/matsuri/status"

    data class Status(val active: Boolean, val written: Long, val lastError: String)

    sealed class Probe {
        data class Active(val written: Long) : Probe()
        data class Waiting(val reason: String) : Probe()
    }

    /** 解析 so status JSON；written 优先总数，缺失时 written_primary+written_download。 */
    fun parseStatus(json: String): Status? = try {
        val o = JSONObject(json)
        val written = when {
            o.has("written") && !o.isNull("written") -> o.optLong("written", 0)
            else -> o.optLong("written_primary", 0) + o.optLong("written_download", 0)
        }
        Status(o.optBoolean("active", false), written,
            if (o.isNull("last_error")) "" else o.optString("last_error", ""))
    } catch (e: Exception) { null }

    fun statusLine(p: Probe): String = when (p) {
        is Probe.Active -> "so 育成帧开关已开 active，written=${p.written}" +
            "（现行 so 只产骏大祭15帧，UAF 帧生产者未实装，等 UAF 帧落双目录）"
        is Probe.Waiting -> "等待游戏/so…自动重试开育成帧中：${p.reason}" +
            "（UAF 帧生产者未实装，见 README 缺口）"
    }

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 800; conn.readTimeout = 1500
        conn.requestMethod = "GET"
        try {
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IOException("so 返回 HTTP $code：${body.take(120)}")
            return body
        } finally { conn.disconnect() }
    }

    private fun friendly(e: Exception): String = when (e) {
        is ConnectException -> "连接 127.0.0.1:18765 被拒，游戏/so 还没起来"
        is SocketTimeoutException -> "连接 so 超时，游戏可能还在启动"
        is UnknownHostException -> "本机地址解析失败：${e.message}"
        else -> e.message ?: e.javaClass.simpleName
    }

    /** 一次探测：status -> (未 active 时) on -> 复查 status。失败明示原因，不静默。 */
    fun probeOnce(): Probe {
        val first = try { parseStatus(get(URL_STATUS)) }
            catch (e: Exception) { return Probe.Waiting(friendly(e)) }
            ?: return Probe.Waiting("so status 响应不是可解析 JSON")
        if (first.active) return Probe.Active(first.written)
        try { get(URL_ON) } catch (e: Exception) {
            return Probe.Waiting("已连上 so 但开育成帧失败：${friendly(e)}")
        }
        val second = try { parseStatus(get(URL_STATUS)) }
            catch (e: Exception) { return Probe.Waiting("开育成帧后复查失败：${friendly(e)}") }
            ?: return Probe.Waiting("开育成帧后 status 响应不可解析")
        return if (second.active) Probe.Active(second.written)
            else Probe.Waiting("so 已响应但 active=false" +
                if (second.lastError.isNotEmpty()) "，last_error=${second.lastError}" else "，等待游戏进主页后自动重试")
    }
}

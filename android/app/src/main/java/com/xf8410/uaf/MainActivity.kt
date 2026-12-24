package com.xf8410.uaf
import android.app.Activity
import android.content.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.*
/** 主界面 v0.1.0：真引擎 + 档位 + 自动拉起游戏 + 双目录监听 +
 *  样本帧试算。点「启动游戏」只拉起日服 App 本体并自动开育成帧
 *  开关+监听，不自动进剧本、不点训练、不执行任何游戏动作，
 *  推荐照着手动点。档位 search_n：8192 上游生产同档（默认，8核）
 *  / 4096 / 2048 / 1024 / 512 / 0 手写，可降档，状态行明示耗时。
 *  缺口：现行 so 只产骏大祭(15)帧，UAF(7) 帧生产者未实装——真帧
 *  落入 hachimi/uaf 双目录前，先用样本帧试算验证引擎链。 */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var soStatus: TextView
    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == FrameWatchService.ACTION_SO_STATUS) {
                soStatus.text = i.getStringExtra("line") ?: soStatus.text; return
            }
            val src = i.getStringExtra("source") ?: ""
            val file = i.getStringExtra("file") ?: ""
            status.text = Engine.perfLine() + "\n" + DecisionText.render(i.getStringExtra("json") ?: "") +
                if (src.isNotEmpty()) "\n来源：$src/$file" else ""
        }
    }
    /** 启动监听+悬浮窗；育成帧开关由 FrameWatchService 自动开启并重试。 */
    private fun startListening() {
        startForegroundService(Intent(this, FrameWatchService::class.java))
        if (Settings.canDrawOverlays(this)) {
            startService(Intent(this, OverlayService::class.java))
            status.text = "监听中（当前档：${Engine.tierLabel(Engine.searchN)}）：hachimi/uaf（优先）+ Download/uma_so/uaf，等待 UAF 帧"
        } else {
            Toast.makeText(this, "监听已启动；悬浮窗未授权，点上方按钮开权限", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
    }
    /** 样本帧试算：assets/samples 合成样本（非真机帧）喂真引擎，
     *  验证装配/决策/运气链；结果只显示，不执行游戏动作。 */
    private fun runSample(asset: String, label: String) {
        status.text = "样本帧试算中（$label，当前档：${Engine.tierLabel(Engine.searchN)}）…"
        Thread {
            val text = runCatching {
                Engine.ensure(this)
                val frame = assets.open(asset).bufferedReader().readText()
                val t0 = System.currentTimeMillis()
                val out = NativeBridge.handleFrame(frame)
                Engine.lastElapsedMs = System.currentTimeMillis() - t0
                Engine.perfLine() + "\n" + DecisionText.render(out) +
                    "\n（样本帧试算，非真机帧）"
            }.getOrElse { "样本帧试算失败：${it.message}" }
            runOnUiThread { status.text = text }
        }.start()
    }
    override fun onCreate(b: Bundle?) { super.onCreate(b)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 32) }
        status = TextView(this).apply { textSize = 18f; text = "引擎初始化中…（v0.1.0）" }
        root.addView(status)
        soStatus = TextView(this).apply { textSize = 16f
            text = "育成帧：点「启动游戏」或「启动监听+悬浮窗」后自动开启，不用手动开浏览器；现行 so 只产骏大祭帧，UAF 帧生产者未实装" }
        root.addView(soStatus)
        val tiers = listOf(8192 to "8192·默认", 4096 to "4096", 2048 to "2048", 1024 to "1024", 512 to "512", 0 to "手写(0)")
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((n, label) in tiers) row.addView(Button(this).apply {
            text = label; setOnClickListener {
                status.text = "切换到${Engine.tierLabel(n)}，初始化中…"
                Thread { val s = Engine.init(this@MainActivity, n)
                    runOnUiThread { status.text = s } }.start()
            } })
        root.addView(row)
        val sampleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        sampleRow.addView(Button(this).apply { text = "样本帧试算(T32)"
            setOnClickListener { runSample("samples/game0_turn32.json", "T32 回合帧") } })
        sampleRow.addView(Button(this).apply { text = "样本终局帧"
            setOnClickListener { runSample("samples/game0_finalScore.json", "终局帧") } })
        root.addView(sampleRow)
        root.addView(Button(this).apply { text = "启动游戏（自动开育成帧开关+监听）"; setOnClickListener {
            val launch = packageManager.getLaunchIntentForPackage(SoClient.GAME_PACKAGE)
            if (launch == null) {
                soStatus.text = "没找到日服游戏 ${SoClient.GAME_PACKAGE}，请确认已安装日服（或被系统隐藏），育成帧未开启"
                Toast.makeText(this@MainActivity, "没找到日服游戏，请确认已安装", Toast.LENGTH_LONG).show()
            } else {
                startListening()
                soStatus.text = "已拉起游戏，等待 so 起来后自动开育成帧开关…（UAF 帧生产者未实装）"
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
            } } })
        root.addView(Button(this).apply { text = "开悬浮窗权限"; setOnClickListener {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) } })
        root.addView(Button(this).apply { text = "开全部文件访问（读 hachimi + Download 双帧目录）"; setOnClickListener {
            if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager())
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")))
            else Toast.makeText(this@MainActivity, "已授权或系统版本不需要", Toast.LENGTH_SHORT).show() } })
        root.addView(Button(this).apply { text = "启动监听+悬浮窗（自动开育成帧开关）"; setOnClickListener {
            startListening() } })
        root.addView(Button(this).apply { text = "重置会话（新一局）"; setOnClickListener {
            Thread { NativeBridge.nativeReset(); FrameStore.markLatestSeen()
                runOnUiThread { status.text = "会话已重置（运气清零），等待新帧（旧帧不重喂）" } }.start() } })
        setContentView(ScrollView(this).apply { addView(root) })
        registerReceiver(rx, IntentFilter().apply {
            addAction(FrameWatchService.ACTION_DECISION)
            addAction(FrameWatchService.ACTION_SO_STATUS)
        }, RECEIVER_NOT_EXPORTED)
        Thread { val s = Engine.ensure(this); runOnUiThread { status.text = s } }.start()
    }
    override fun onDestroy() { unregisterReceiver(rx); super.onDestroy() }
}

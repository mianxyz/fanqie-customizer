package io.github.mianxyz.fanqiecustomizer

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 已识别控件清单（中文名 + 技术标识）。
 *
 * 用途：让用户看清「模块到底认出了哪些控件」，而不是盲猜开关。
 * 这里记录的是**本模块已经适配并确认过的**控件，不是宿主全部控件——
 * 未适配的控件不在其中，这一点必须如实呈现，不能假装覆盖了整页。
 *
 * 宿主进程通过 reportHit() 去重并批量异步上报到 SettingsProvider("record_hits")；
 * 设置页进程在自己的 control_catalog 偏好里读取（两侧严格按 KNOWN_IDS 白名单过滤）。
 */
object ControlCatalog {
    const val PREFS = "control_catalog"
    const val METHOD_RECORD_HITS = "record_hits"
    private const val MAX_ENTRIES = 200
    private const val FLUSH_DELAY_MS = 800L
    private var cachedHits: MutableSet<String>? = null
    private var cacheLoaded = false
    private val SENT: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val PENDING: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val FLUSH_SCHEDULED = AtomicBoolean(false)
    @Volatile private var flushExecutor: ScheduledExecutorService? = null
    @Volatile private var knownIds: Set<String>? = null

    /** 一条记录：技术标识 + 中文名。 */
    class Entry(
        @JvmField val id: String,
        @JvmField val label: String,
        @JvmField val page: String
    )

    /** 模块内置的已适配控件表：id = 类名或规则名，label = 中文名。 */
    private val KNOWN = arrayOf(
        // 底部导航
        arrayOf("com.dragon.read.widget.BottomTabBarLayout", "底部导航栏", "导航"),
        arrayOf("hide_store", "书城入口", "导航"),
        arrayOf("hide_series", "短剧入口", "导航"),
        arrayOf("hide_earn", "赚钱入口", "导航"),
        arrayOf("hide_shelf", "书架入口", "导航"),
        arrayOf("hide_mine", "我的入口", "导航"),
        // 书城
        arrayOf("com.dragon.read.component.biz.impl.NewBookMallFragment", "书城页面", "书城"),
        arrayOf("channel_recommend", "推荐频道", "书城"),
        arrayOf("channel_novel", "小说频道", "书城"),
        arrayOf("channel_audio", "听书频道", "书城"),
        arrayOf("channel_drama", "看剧频道", "书城"),
        arrayOf("channel_classic", "经典频道", "书城"),
        arrayOf("channel_story", "短篇频道", "书城"),
        arrayOf("channel_video", "视频频道", "书城"),
        arrayOf("channel_knowledge", "知识频道", "书城"),
        arrayOf("channel_comic", "漫画频道", "书城"),
        arrayOf("channel_new", "新书频道", "书城"),
        arrayOf("channel_shop", "商城频道", "书城"),
        // 阅读
        arrayOf("com.dragon.read.reader.ad.ReaderAdManager", "阅读广告管理器", "阅读"),
        arrayOf("com.dragon.read.pop.PopProxy", "弹窗调度器", "阅读"),
        arrayOf("hide_banner", "原生横幅广告", "阅读"),
        arrayOf("hide_reader_ads", "阅读广告组件", "阅读"),
        arrayOf("hide_reader_live_popup", "阅读页直播弹窗", "阅读"),
        arrayOf("hide_reader_video_entry", "章末免广告入口", "阅读"),
        arrayOf("hide_reader_audio", "快捷听书按钮", "阅读"),
        arrayOf("hide_games", "章末小游戏", "阅读"),
        // 我的
        arrayOf("com.dragon.read.component.biz.impl.mine.FanqieMineFragmentV2", "我的页面", "我的"),
        arrayOf("hide_income", "收益记录", "我的"),
        arrayOf("hide_frequent_games", "常玩游戏", "我的"),
        // 悬浮
        arrayOf("hide_welfare_float", "福利浮图", "悬浮"),
        arrayOf("hide_post_float", "发帖快捷按钮", "悬浮"),
        arrayOf("hide_drama_resume", "短剧续播浮窗", "悬浮"),
        // 开屏与系统
        arrayOf("com.dragon.read.pages.splash.AttributionManager", "开屏广告判定", "开屏"),
        arrayOf("com.dragon.read.pages.splash.SplashActivity", "启动页", "开屏"),
        arrayOf("com.dragon.read.ad.openingscreenad.OpeningScreenADActivity", "开屏广告页", "开屏"),
        arrayOf("hide_splash_ad", "启动开屏广告", "开屏"),
        arrayOf("hide_status_bar", "系统状态栏", "系统")
    )

    /** 白名单校验：仅允许清单内已登记的技术标识，拒绝任意文本。 */
    @JvmStatic
    fun isKnownId(id: String?): Boolean {
        if (id.isNullOrEmpty()) return false
        var set = knownIds
        if (set == null) {
            val built = HashSet<String>()
            for (row in KNOWN) built.add(row[0])
            Collections.addAll(built, *Rules.MINE_KEYS)
            Collections.addAll(built, *TabletRules.KEYS)
            set = Collections.unmodifiableSet(built)
            knownIds = set
        }
        return set.contains(id)
    }

    /** 全部内置条目。 */
    @JvmStatic
    fun all(): List<Entry> {
        val out = ArrayList<Entry>(KNOWN.size)
        for (row in KNOWN) out.add(Entry(row[0], row[1], row[2]))
        return out
    }

    /** 运行期实际命中过的条目（在模块自身进程读取）。 */
    @JvmStatic
    fun observed(context: Context?): Set<String> {
        val out = LinkedHashSet<String>()
        if (context == null) return out
        try {
            val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val raw = prefs.getString("hits", "")
            if (!raw.isNullOrEmpty()) {
                for (part in raw.split('\n')) if (part.isNotEmpty()) out.add(part)
            }
        } catch (_: Throwable) {
            // 清单只是诊断辅助，读失败不影响开关。
        }
        return out
    }

    /** 模块进程写入单次命中；白名单过滤 + 内存缓存去重 + 异步 apply。 */
    @JvmStatic
    @Synchronized
    fun record(context: Context?, id: String?) {
        if (context == null || !isKnownId(id)) return
        recordBatch(context, listOf(id!!))
    }

    /** 模块进程批量写入命中记录，返回本次新增条数。 */
    @JvmStatic
    @Synchronized
    fun recordBatch(context: Context?, ids: List<String?>?): Int {
        if (context == null || ids.isNullOrEmpty()) return 0
        var added = 0
        try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!cacheLoaded) {
                val loaded = LinkedHashSet<String>()
                val raw = prefs.getString("hits", "")
                if (!raw.isNullOrEmpty()) {
                    for (part in raw.split('\n')) if (part.isNotEmpty()) loaded.add(part)
                }
                cachedHits = loaded
                cacheLoaded = true
            }
            val hits = cachedHits!!
            val limit = minOf(ids.size, MAX_ENTRIES)
            for (i in 0 until limit) {
                val id = ids[i]
                if (id != null && isKnownId(id) && hits.add(id)) added++
            }
            if (added == 0) return 0
            while (hits.size > MAX_ENTRIES) {
                val first = hits.iterator().next()
                hits.remove(first)
            }
            prefs.edit().putString("hits", hits.joinToString("\n")).apply()
        } catch (_: Throwable) {
            // 诊断功能不参与主流程。
        }
        return added
    }

    /**
     * 宿主进程上报一次真实命中：每条标识在当前宿主进程内最多上报一次，
     * 经后台守护线程合并后通过 SettingsProvider 跨进程写入模块自身存储。
     */
    @JvmStatic
    fun reportHit(context: Context?, id: String?) {
        if (context == null || !isKnownId(id)) return
        if (!SENT.add(id!!)) return
        val app = context.applicationContext ?: context
        if (Rules.PACKAGE == app.packageName || SettingsApp.runningInsideHost(app)) {
            record(app, id)
            return
        }
        PENDING.add(id)
        scheduleFlush(app)
    }

    private fun executor(): ScheduledExecutorService {
        val exec = flushExecutor
        if (exec != null) return exec
        synchronized(ControlCatalog::class.java) {
            if (flushExecutor == null) {
                flushExecutor = Executors.newSingleThreadScheduledExecutor { r ->
                    Thread(r, "Pulp-catalog-hits").apply { isDaemon = true }
                }
            }
            return flushExecutor!!
        }
    }

    private fun scheduleFlush(app: Context) {
        if (!FLUSH_SCHEDULED.compareAndSet(false, true)) return
        try {
            executor().schedule({ flushPending(app) }, FLUSH_DELAY_MS, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
            FLUSH_SCHEDULED.set(false)
        }
    }

    private fun flushPending(app: Context) {
        try {
            val batch = ArrayList<String>()
            for (item in PENDING) {
                if (PENDING.remove(item) && isKnownId(item)) batch.add(item)
                if (batch.size >= MAX_ENTRIES) break
            }
            if (batch.isNotEmpty()) {
                val extras = Bundle().apply { putStringArrayList("ids", batch) }
                app.contentResolver.call(
                    Uri.parse("content://${SettingsProvider.AUTHORITY}"),
                    METHOD_RECORD_HITS, null, extras
                )
            }
        } catch (_: Throwable) {
            // 诊断通道失败绝不影响宿主运行。
        } finally {
            FLUSH_SCHEDULED.set(false)
            if (PENDING.isNotEmpty()) scheduleFlush(app)
        }
    }

    /** 「我的」九宫格与平板入口的中文名来自既有规则表。 */
    @JvmStatic
    fun grouped(): List<Entry> {
        val out = ArrayList<Entry>()
        for (i in Rules.MINE_KEYS.indices) {
            out.add(Entry(Rules.MINE_KEYS[i], Rules.MINE_LABELS[i], "我的"))
        }
        for (key in TabletRules.KEYS) {
            out.add(Entry(key, labelForTablet(key), "平板"))
        }
        return out
    }

    private fun labelForTablet(key: String): String {
        for (i in TabletRules.KEYS.indices) {
            if (TabletRules.KEYS[i] == key) return TabletRules.LABELS[i]
        }
        return key
    }
}

package io.github.mianxyz.fanqiecustomizer

import android.app.Activity
import android.app.Application
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import io.github.libxposed.api.XposedModule
import java.util.Collections
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.Consumer

class BookmallBusinessConfig {
    @Volatile
    private var values: Map<String, Boolean> = emptyMap()

    @Volatile
    private var intValues: Map<String, Int> = emptyMap()

    private val loading = AtomicBoolean(false)

    @Volatile
    private var accepted = false

    private var log: Consumer<String> = Consumer {}
    private var lastGlobalConfig: String? = null
    private var remote: SharedPreferences? = null
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun value(key: String?): Boolean? =
        if (accepted && (globalKey(key) || Rules.MINE_KEYS.contains(key) || TabletRules.KEYS.contains(key))) {
            effective(values, key)
        } else {
            values[key]
        }

    fun intValue(key: String?): Int? =
        if (key != null && accepted && managedIntKey(key)) {
            intValues[key] ?: Rules.intDefault(key)
        } else {
            if (key == null) null else intValues[key]
        }

    @Suppress("DEPRECATION")
    fun install(module: XposedModule, app: Application, log: Consumer<String>) {
        this.log = log
        val refresh = Runnable {
            if (!loading.compareAndSet(false, true)) return@Runnable
            try {
                executor().execute {
                    try {
                        val prefs = module.getRemotePreferences(Rules.PREFS)
                        val all = prefs.all
                        if (all["enabled"] is Boolean) {
                            accept(all)
                            if (remote !== prefs) {
                                remote?.let { prev ->
                                    listener?.let { prev.unregisterOnSharedPreferenceChangeListener(it) }
                                }
                                remote = prefs
                                val nextListener = SharedPreferences.OnSharedPreferenceChangeListener { p, _ ->
                                    accept(p.all)
                                }
                                listener = nextListener
                                prefs.registerOnSharedPreferenceChangeListener(nextListener)
                            }
                            log.accept("Bookmall business config: source=remote search=${values["hide_search_bar"]} refresh=${values["refresh_confirm"]}")
                        } else {
                            val b = app.contentResolver.call(
                                Uri.parse("content://${SettingsProvider.AUTHORITY}"),
                                SettingsProvider.METHOD, null, null
                            )
                            if (b != null && b.containsKey("enabled")) {
                                val m = HashMap<String, Any?>()
                                for (k in b.keySet()) m[k] = b.get(k)
                                accept(m)
                                log.accept("Bookmall business config: source=provider")
                            }
                        }
                    } catch (e: Throwable) {
                        log.accept("Bookmall business config FAILED: ${e.javaClass.simpleName}")
                    } finally {
                        loading.set(false)
                    }
                }
            } catch (e: Throwable) {
                loading.set(false)
                log.accept("Bookmall business config FAILED: ${e.javaClass.simpleName}")
            }
        }
        refresh.run()
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) {
                refresh.run()
                RankImageClient.refresh(module, app)
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    @Synchronized
    private fun accept(all: Map<String, *>) {
        val next = HashMap<String, Boolean>()
        val nextInts = HashMap<String, Int>()
        for ((k, v) in all) {
            if (manages(k) && v is Boolean) next[k] = v
            else if (managedIntKey(k) && v is Int) nextInts[k] = Rules.clampInt(k, v)
        }
        // Migrate legacy dual liquid switches into the single global material selector when unset.
        if (!nextInts.containsKey("glass_global_material") &&
            (next["glass_global_store_liquid"] == true || next["glass_global_mine_liquid"] == true)
        ) {
            nextInts["glass_global_material"] = 1
        }
        values = Collections.unmodifiableMap(next)
        intValues = Collections.unmodifiableMap(nextInts)
        accepted = true
        RankGlassStyle.applyConfig(
            style = nextInts["glass_rank_style"] ?: Rules.intDefault("glass_rank_style"),
            radiusDp = nextInts["glass_rank_radius"] ?: Rules.intDefault("glass_rank_radius"),
            mistPct = nextInts["glass_rank_mist"] ?: Rules.intDefault("glass_rank_mist"),
            blurDp = nextInts["glass_rank_blur"] ?: Rules.intDefault("glass_rank_blur"),
            saturationPct = nextInts["glass_rank_saturation"] ?: Rules.intDefault("glass_rank_saturation"),
            rimPct = nextInts["glass_rank_rim"] ?: Rules.intDefault("glass_rank_rim"),
            sheenPct = nextInts["glass_rank_sheen"] ?: Rules.intDefault("glass_rank_sheen"),
        )
        GlobalGlassSurfaces.configurationChanged()
        val state = "GlobalGlass config: enabled=${effective(next, "enabled")}" +
            " global=${effective(next, "glass_global_enabled")}" +
            " cardText=${effective(next, "glass_global_card_text")}" +
            " panels=${effective(next, "glass_global_panels")}" +
            " rankCover=${effective(next, "glass_global_rank_cover")}" +
            " storeLiquid=${effective(next, "glass_global_store_liquid")}" +
            " mineLiquid=${effective(next, "glass_global_mine_liquid")}" +
            " material=${nextInts["glass_global_material"] ?: Rules.intDefault("glass_global_material")}" +
            " gMist=${nextInts["glass_global_mist"] ?: Rules.intDefault("glass_global_mist")}" +
            " gBlur=${nextInts["glass_global_blur"] ?: Rules.intDefault("glass_global_blur")}" +
            " rankStyle=${nextInts["glass_rank_style"] ?: Rules.intDefault("glass_rank_style")}"
        if (state != lastGlobalConfig) {
            lastGlobalConfig = state
            log.accept(state)
        }
    }

    companion object {
        @Volatile private var worker: ExecutorService? = null

        private fun executor(): ExecutorService =
            worker ?: synchronized(BookmallBusinessConfig::class.java) {
                worker ?: Executors.newSingleThreadExecutor { r ->
                    Thread(r, "Pulp-bookmall-config").apply { isDaemon = true }
                }.also { worker = it }
            }

        @JvmStatic
        fun manages(key: String?): Boolean =
            Rules.MINE_KEYS.contains(key) ||
                TabletRules.KEYS.contains(key) ||
                key == "enabled" ||
                key == "refresh_confirm" ||
                key == "hide_search_bar" ||
                globalKey(key) ||
                Rules.CHANNEL_KEYS.contains(key)

        /** Shared effective boolean contract for accepted maps and diagnostic snapshots. */
        @JvmStatic
        fun effective(all: Map<String, *>, key: String?): Boolean {
            val value = all[key]
            return if (value is Boolean) value else Rules.defaultOn(key)
        }

        private fun globalKey(key: String?): Boolean =
            key == "glass_global_enabled" ||
                key == "glass_global_card_text" ||
                key == "glass_global_panels" ||
                key == "rank_equal_columns" ||
                key == "glass_global_rank_cover" ||
                key == "glass_rank_edge_feather" ||
                key == "glass_global_store_liquid" ||
                key == "glass_global_mine_liquid"

        @JvmStatic
        fun managedIntKey(key: String?): Boolean =
            key == "glass_rank_style" ||
                key == "glass_rank_radius" ||
                key == "glass_rank_mist" ||
                key == "glass_rank_blur" ||
                key == "glass_rank_saturation" ||
                key == "glass_rank_rim" ||
                key == "glass_rank_sheen" ||
                key == "glass_global_material" ||
                key == "glass_global_mist" ||
                key == "glass_global_blur"
    }
}

package io.github.mianxyz.fanqiecustomizer

import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import io.github.libxposed.api.XposedModule

/** A live plugin Activity can look like a popup while never calling Dialog.show(). */
class ReaderLiveLaunchHooks internal constructor(
    private val module: XposedModule,
    private val host: FeatureHooks.Host,
    private val loader: ClassLoader?
) {
    fun install() {
        if (!host.on("hide_reader_ads") || !host.on("hide_reader_live_popup")) return
        launchMethods("com.bytedance.mira.hook.delegate.MiraInstrumentation", "execStartActivity")
        launchMethods("android.app.Activity", "startActivityForResult")
    }

    private fun launchMethods(className: String, methodName: String) {
        var count = 0
        try {
            val type = Class.forName(className, false, loader)
            for (method in type.declaredMethods) {
                if (method.name != methodName) continue
                val parameters = method.parameterTypes
                var intentIndex = -1
                for (i in parameters.indices) {
                    if (parameters[i] == Intent::class.java) {
                        if (intentIndex >= 0) {
                            intentIndex = -1
                            break
                        }
                        intentIndex = i
                    }
                }
                if (intentIndex < 0 ||
                    !(method.returnType == Void.TYPE || method.returnType.name == "android.app.Instrumentation\$ActivityResult")
                ) continue
                val index = intentIndex
                module.hook(method).intercept { chain ->
                    try {
                        val target = liveTarget(chain.getArg(index) as? Intent)
                        if (target != null) {
                            var owner = readerOwner(chain.thisObject)
                            if (owner == null) {
                                for (arg in chain.args) {
                                    owner = readerOwner(arg)
                                    if (owner != null) break
                                }
                            }
                            if (ReaderAdRules.blockLiveLaunch(
                                    host.on("hide_reader_ads"),
                                    host.on("hide_reader_live_popup"),
                                    owner,
                                    host.readerVisible(),
                                    target
                                )
                            ) {
                                host.log("Reader live Activity launch refused: $target via $className.$methodName")
                                return@intercept null
                            }
                        }
                    } catch (error: Throwable) {
                        host.log("Reader live launch adaptation failed: ${error.javaClass.simpleName}")
                    }
                    chain.proceed()
                }
                count++
            }
        } catch (error: Throwable) {
            host.log("Reader live launch hook unavailable: $className ${error.javaClass.simpleName}")
        }
        host.log("Reader live Activity launch hooks registered: $className.$methodName = $count")
    }

    fun created(activity: Activity, lastPage: String?, sinceReaderPaused: Long) {
        val target = activity.javaClass.name
        if (!ReaderAdRules.livePlayer(target)) return
        host.log("Reader live Activity observed: $target")
        val enabled = host.on("hide_reader_ads")
        val guard = host.on("hide_reader_live_popup")
        if (!ReaderAdRules.blockLiveLaunch(enabled, guard, null, host.readerVisible(), target) &&
            !ReaderAdRules.blockLiveTransition(enabled, guard, lastPage, sinceReaderPaused, target)
        ) return
        try {
            activity.finish()
            host.log("Reader live Activity closed before foreground: $target")
        } catch (error: Throwable) {
            host.log("Reader live Activity cleanup failed: ${error.javaClass.simpleName}")
        }
    }

    companion object {
        @Suppress("DEPRECATION")
        private fun liveTarget(initial: Intent?): String? {
            var intent = initial
            for (depth in 0 until 4) {
                if (intent == null) break
                val name = intent.component?.className
                if (ReaderAdRules.livePlayer(name)) return name
                if (name == null || !name.startsWith("com.bytedance.mira.stub.")) return null
                val info = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra("target_activityinfo", ActivityInfo::class.java)
                } else {
                    intent.getParcelableExtra("target_activityinfo")
                }
                if (info != null && ReaderAdRules.livePlayer(info.name)) return info.name
                val next = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra("target_intent", Intent::class.java)
                } else {
                    intent.getParcelableExtra("target_intent")
                }
                if (next === intent) return null
                intent = next
            }
            return null
        }

        private fun readerOwner(initial: Any?): String? {
            var owner = initial
            for (i in 0 until 12) {
                if (owner == null) break
                val name = owner.javaClass.name
                if (BookRules.isReaderPage(name)) return name
                if (owner !is ContextWrapper) return null
                val next = owner.baseContext
                if (next === owner) return null
                owner = next
            }
            return null
        }
    }
}

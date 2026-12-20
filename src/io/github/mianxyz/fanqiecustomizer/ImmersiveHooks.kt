package io.github.mianxyz.fanqiecustomizer

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import io.github.libxposed.api.XposedModule

/**
 * 常驻隐藏系统状态栏。
 * 只挂 Activity 生命周期；只在 enabled 且开关打开时安装。
 */
class ImmersiveHooks internal constructor(
    private val module: XposedModule,
    private val host: FeatureHooks.Host,
    private val loader: ClassLoader?
) {
    fun install() {
        var hits = 0
        try {
            val activity = Class.forName("android.app.Activity", false, loader)
            for (method in activity.declaredMethods) {
                if (method.name != "onCreate") continue
                val params = method.parameterTypes
                if (params.size != 1 || params[0] != Bundle::class.java) continue
                module.hook(method).intercept { chain ->
                    val result = chain.proceed()
                    try {
                        hideSystemBars(chain.thisObject as? Activity)
                    } catch (error: Throwable) {
                        host.log("Immersive apply failed: ${PrivacyRules.errorType(error)}")
                    }
                    result
                }
                hits++
            }
        } catch (error: Throwable) {
            host.log("Immersive hook unavailable: ${PrivacyRules.errorType(error)}")
        }
        host.log("Immersive hooks registered: $hits")
    }

    companion object {
        @Suppress("DEPRECATION")
        private fun hideSystemBars(activity: Activity?) {
            val window = activity?.window ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.setDecorFitsSystemWindows(false)
                val controller = window.insetsController
                if (controller != null) {
                    controller.hide(WindowInsets.Type.statusBars())
                    controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                val decor = window.decorView
                decor.systemUiVisibility = (
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_FULLSCREEN
                    )
            }
            window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        }
    }
}

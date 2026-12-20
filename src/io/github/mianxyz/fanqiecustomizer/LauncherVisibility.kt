package io.github.mianxyz.fanqiecustomizer

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** Local launcher state belongs to PackageManager, independently of hook preferences. */
object LauncherVisibility {
    const val ALIAS: String = ".LauncherAlias"

    interface ComponentAccess {
        fun state(): Int
        fun set(state: Int)
    }

    @JvmStatic
    fun isHidden(context: Context): Boolean = hidden(access(context).state())

    @JvmStatic
    fun setHidden(context: Context, hide: Boolean): Boolean = setHidden(access(context), hide)

    private fun access(context: Context): ComponentAccess {
        val manager = context.packageManager
        val alias = ComponentName(context.packageName, context.packageName + ALIAS)
        return object : ComponentAccess {
            override fun state(): Int = manager.getComponentEnabledSetting(alias)
            override fun set(state: Int) {
                manager.setComponentEnabledSetting(alias, state, PackageManager.DONT_KILL_APP)
            }
        }
    }

    @JvmStatic
    fun setHidden(access: ComponentAccess, hide: Boolean): Boolean {
        if (hidden(access.state()) == hide) return true
        access.set(if (hide) PackageManager.COMPONENT_ENABLED_STATE_DISABLED else PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        return hidden(access.state()) == hide
    }

    @JvmStatic
    fun hidden(state: Int): Boolean = when (state) {
        // LauncherAlias is enabled by default in the manifest.
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> false
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> true
        else -> throw IllegalStateException("Unknown component state")
    }
}

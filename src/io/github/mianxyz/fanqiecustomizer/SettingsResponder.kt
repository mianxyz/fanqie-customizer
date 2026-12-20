package io.github.mianxyz.fanqiecustomizer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * provider 不可用时的第二顺位后备：用有序广播回答宿主进程的开关查询。
 * 与 [SettingsProvider] 导出同一份键值，行为保持一致。
 *
 * Android 14+ (API 34+) 强制校验 AMS 签发的 [sentFromPackage]（需调用方通过
 * BroadcastOptions#setShareIdentityEnabled 声明身份），阻止其他应用或 shell
 * 冒充宿主读取配置；API < 34 受系统限制无发送方包名接口，仅回应有序广播。
 */
class SettingsResponder : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null || ACTION != intent.action || !isOrderedBroadcast) return
        if (Build.VERSION.SDK_INT >= 34) {
            val caller = sentFromPackage
            if (caller == null || (caller != Rules.PACKAGE && !Rules.isTargetPackage(caller))) return
        }
        // 同 SettingsProvider：只回真实存过的键，空表表示这里没有配置。
        setResultExtras(SettingsKeys.dump(
            context.getSharedPreferences(Rules.PREFS, Context.MODE_PRIVATE)
        ))
    }

    companion object {
        const val ACTION: String = "${Rules.PACKAGE}.REQUEST_SETTINGS"
    }
}

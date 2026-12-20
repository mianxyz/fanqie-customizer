package io.github.mianxyz.fanqiecustomizer

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import java.io.File
import java.io.FileNotFoundException

/**
 * 免 Root 内嵌框架（LSPatch / FPA）使用的同步配置通道。
 *
 * 只在远程偏好不可用时被查询，LSPosed 安装永远不会调用它。
 */
class SettingsProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    private fun callerAllowed(): Boolean {
        if (Binder.getCallingUid() == Process.myUid()) return true
        val caller = callingPackage
        return caller != null && (caller == Rules.PACKAGE || Rules.isTargetPackage(caller))
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (!callerAllowed()) return null
        val ctx = context
        if (method == "rank_image_revision") {
            return Bundle().apply { putString("revision", RankImageStore.revision(ctx)) }
        }
        if (method == ControlCatalog.METHOD_RECORD_HITS) {
            var added = 0
            if (ctx != null && extras != null) {
                val ids = extras.getStringArrayList("ids")
                added = ControlCatalog.recordBatch(ctx, ids)
            }
            return Bundle().apply { putInt("recorded", added) }
        }
        if (method != METHOD || ctx == null) return null
        return SettingsKeys.dump(ctx.getSharedPreferences(Rules.PREFS, Context.MODE_PRIVATE))
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        args: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    @Throws(FileNotFoundException::class)
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (!callerAllowed()) throw FileNotFoundException("Denied")
        val parts = uri.pathSegments
        if (mode != "r" || parts.size != 2 || parts[0] != "rank" ||
            !RankImageStore.validRevision(parts[1]) || parts[1] == "default"
        ) throw FileNotFoundException("Unknown image")
        val ctx = context ?: throw FileNotFoundException("No context")
        return try {
            val dir = ctx.filesDir.canonicalFile
            val target = File(dir, RankImageStore.fileName(parts[1])).canonicalFile
            if (target.parentFile != dir) throw FileNotFoundException("Unknown image")
            ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (e: FileNotFoundException) {
            throw e
        } catch (_: Throwable) {
            throw FileNotFoundException("Unknown image")
        }
    }

    override fun getType(uri: Uri): String = "image/jpeg"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int = 0

    companion object {
        const val AUTHORITY: String = "${Rules.PACKAGE}.settings"
        const val METHOD: String = "settings"
    }
}

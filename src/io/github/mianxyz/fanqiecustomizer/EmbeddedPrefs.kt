package io.github.mianxyz.fanqiecustomizer

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/** 免 Root 内嵌框架（LSPatch / FPA）的共享配置文件后备通道。 */
object EmbeddedPrefs {
    const val FILE_NAME: String = "settings.txt"

    private fun writeTargets(context: Context?): List<File> {
        val out = ArrayList<File>()
        val own = context?.getExternalFilesDir(null)
        if (own != null) out.add(File(own, FILE_NAME))
        return out
    }

    private fun readTargets(): List<File> = listOf(
        File("/sdcard/Android/data/${Rules.PACKAGE}/files", FILE_NAME),
        File("/storage/emulated/0/Android/data/${Rules.PACKAGE}/files", FILE_NAME)
    )

    @JvmStatic
    fun write(context: Context?, values: Map<String, Boolean>?, ints: Map<String, Int>?): Int {
        if (values == null) return 0
        val data = serialize(values, ints).toByteArray(StandardCharsets.UTF_8)
        var ok = 0
        for (file in writeTargets(context)) {
            if (writeFile(file, data)) ok++
        }
        return ok
    }

    private fun serialize(values: Map<String, Boolean>, ints: Map<String, Int>?): String {
        val keys = Rules.allSettingKeys().sorted()
        val text = StringBuilder()
        for (key in keys) {
            if (!PrivacyRules.settingKey(key)) continue
            if (Rules.isIntKey(key)) {
                val effective = ints?.get(key) ?: Rules.intDefault(key)
                text.append(key).append('=').append(effective).append('\n')
            } else {
                val effective = values[key] ?: Rules.defaultOn(key)
                text.append(key).append('=').append(effective).append('\n')
            }
        }
        return text.toString()
    }

    @JvmStatic
    fun writeHost(values: Map<String, Boolean>?, ints: Map<String, Int>?): Boolean {
        if (values.isNullOrEmpty()) return false
        val data = serialize(values, ints).toByteArray(StandardCharsets.UTF_8)
        for (file in readTargets()) {
            if (writeFile(file, data)) return true
        }
        return false
    }

    private fun writeFile(file: File, data: ByteArray): Boolean {
        val dir = file.parentFile ?: return false
        var tmp: File? = null
        return try {
            if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) return false
            val staged = File.createTempFile("settings-", ".tmp", dir)
            tmp = staged
            FileOutputStream(staged).use { it.write(data) }
            if (staged.renameTo(file)) return true
            if (file.exists() && !file.delete()) return false
            copy(staged, file)
        } catch (_: Throwable) {
            false
        } finally {
            try {
                tmp?.delete()
            } catch (_: Throwable) {
            }
        }
    }

    @Throws(Exception::class)
    private fun copy(src: File, dst: File): Boolean {
        FileInputStream(src).use { input ->
            FileOutputStream(dst).use { out ->
                val buffer = ByteArray(4096)
                while (true) {
                    val n = input.read(buffer)
                    if (n <= 0) break
                    out.write(buffer, 0, n)
                }
            }
        }
        return true
    }

    @JvmStatic
    fun read(): Map<String, Boolean>? {
        val result = read(null)
        return if (result.isNullOrEmpty()) null else result
    }

    @JvmStatic
    fun read(intOut: MutableMap<String, Int>?): Map<String, Boolean>? {
        val candidates = readTargets().filter { it.isFile }.sortedByDescending { it.lastModified() }
        for (file in candidates) {
            val result = parse(file, intOut)
            if (result != null) return result
        }
        return null
    }

    private fun parse(file: File?, intOut: MutableMap<String, Int>?): Map<String, Boolean>? {
        if (file == null || !file.isFile || file.length() > 65536) return null
        val values = HashMap<String, Boolean>()
        return try {
            BufferedReader(InputStreamReader(FileInputStream(file), StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val split = line.indexOf('=')
                    if (split <= 0) continue
                    val key = line.substring(0, split).trim()
                    val value = line.substring(split + 1).trim()
                    if (!PrivacyRules.settingKey(key)) continue
                    if (Rules.isIntKey(key)) {
                        try {
                            val parsed = value.toInt()
                            val clamped = SettingsKeys.acceptInt(key, parsed)
                            if (clamped != null && intOut != null) intOut[key] = clamped
                        } catch (_: NumberFormatException) {
                        }
                    } else if (value.equals("true", ignoreCase = true) || value.equals("false", ignoreCase = true)) {
                        values[key] = value.toBoolean()
                    }
                }
            }
            values
        } catch (_: Throwable) {
            null
        }
    }
}

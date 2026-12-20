package io.github.mianxyz.fanqiecustomizer

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import java.io.File
import java.io.InterruptedIOException
import java.nio.charset.StandardCharsets.UTF_8
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.Executors

class ShelfQueue(private val app: Context) {
    @JvmField
    val prefs: SharedPreferences = app.getSharedPreferences("pulp_queue_v1", Context.MODE_PRIVATE)

    @Volatile
    private var running = false

    @Volatile
    private var paused = prefs.getBoolean("paused", false)

    @Volatile
    private var message = ""

    @Volatile
    private var total = 0

    @Volatile
    private var count = 0

    @Volatile
    private var thread: Thread? = null

    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Pulp-shelf-queue").apply { isDaemon = true }
    }

    init {
        if (pending()) {
            val n = prefs.getInt("chapter", 0)
            message = "上次任务尚未完成${if (n > 0) "，上次记录到第 $n 章" else ""}。\n点「继续下载」会核对已存章节。"
        }
        io.execute {
            app.cacheDir.listFiles { _, name ->
                name.startsWith("pulp-book-") && name.endsWith(".part")
            }?.forEach { if (it.isFile) it.delete() }
        }
    }

    fun tree(): Uri? {
        val url = app.getSharedPreferences("pulp_export_v1", 0).getString("tree", null)
        return if (url == null) null else Uri.parse(url)
    }

    fun destination(): Uri? {
        if (!pending()) return tree()
        val path = prefs.getString("tree", null)
        return if (path == null) null else Uri.parse(path)
    }

    fun stopping(): Boolean = paused
    fun status(): String = message.ifEmpty { prefs.getString("report", "选择书籍和格式，切到桌面后仍可继续。") ?: "" }
    fun pending(): Boolean = !prefs.getString("ids", "").isNullOrEmpty()
    fun busy(): Boolean = running
    fun progress(): Int = if (total == 0) 0 else (1000L * count / total).toInt()

    @Synchronized
    fun start(ids: List<String>, owner: String, text: Boolean, epub: Boolean) {
        if (running || pending() || ids.isEmpty() || (!text && !epub)) return
        val dir = tree()
        count = 0
        total = 0
        prefs.edit().clear()
            .putString("ids", ids.joinToString(","))
            .putString("owner", owner)
            .putString("tree", dir?.toString())
            .putBoolean("txt", text)
            .putBoolean("epub", epub)
            .putInt("total", ids.size)
            .apply()
        resume()
    }

    @Synchronized
    fun resume() {
        if (running || !pending()) return
        running = true
        paused = false
        message = "正在读取目录…"
        prefs.edit().putBoolean("paused", false).apply()
        io.execute { work() }
    }

    @Synchronized
    fun pause() {
        if (!running) return
        paused = true
        prefs.edit().putBoolean("paused", true).apply()
        thread?.interrupt()
    }

    private fun folder(owner: String, id: String): File {
        if (!(owner == "0" || OfflineIndex.validId(owner)) || !OfflineIndex.validId(id)) {
            throw IllegalArgumentException()
        }
        return File(app.noBackupFilesDir, "pulp-part-$owner-$id")
    }

    @Synchronized
    fun discard() {
        if (running || !pending()) return
        val owner = prefs.getString("owner", "") ?: ""
        val ids = prefs.getString("ids", "") ?: ""
        prefs.edit().clear().apply()
        message = "任务已清除，已导出的文件保留。"
        total = 0
        count = 0
        io.execute {
            for (id in ids.split(",")) {
                val trimmed = id.trim()
                if (trimmed.isEmpty()) continue
                try {
                    ChapterStore.remove(folder(owner, trimmed))
                } catch (_: IllegalArgumentException) {
                }
            }
        }
    }

    @Throws(Exception::class)
    private fun check(api: ShelfBooks, owner: String) {
        if (paused || Thread.currentThread().isInterrupted) throw InterruptedIOException()
        if (owner != api.account()) throw BookExport.Failure("账号变化，已暂停")
        if (app.filesDir.usableSpace < 32L * 1024 * 1024) throw BookExport.Failure("存储空间不足")
        val network = HostNetworkState.read(app)
        if (network != HostNetworkState.State.UNMETERED) {
            throw BookExport.Failure(
                if (network == HostNetworkState.State.PERMISSION_MISSING) "无法确认网络，已暂停"
                else "连接非计费网络后继续"
            )
        }
    }

    private fun work() {
        Thread.interrupted()
        thread = Thread.currentThread()
        var stage = "书架"
        val owner = prefs.getString("owner", "") ?: ""
        try {
            val api = ShelfBooks(app)
            check(api, owner)
            val options = BookExport.Options(
                prefs.getBoolean("txt", true),
                prefs.getBoolean("epub", true),
                true, true, null, destination()
            )
            val todo = ArrayDeque((prefs.getString("ids", "") ?: "").split(","))
            val books = prefs.getInt("total", todo.size)
            val items = api.books()
            while (todo.isNotEmpty()) {
                check(api, owner)
                val id = todo.element()
                val item = items[id] ?: throw BookExport.Failure("此书已不在当前书架，或书架尚未加载")
                stage = "章节目录"
                count = 0
                total = 0
                val book = api.directory(item)
                total = book.entries.size
                val dir = folder(owner, id)
                val store = ChapterStore(dir)
                val pictures = BookPictures(app, owner, id)
                val reuse = intArrayOf(0)
                val artCount = intArrayOf(0)
                val title = "第 ${books - todo.size + 1} / $books 本  ·  ${item.title}"
                stage = "下载"
                message = "$title\n正在获取封面…"
                BookExport.generate(
                    app, book, item.cover, options,
                    { i ->
                        count = i
                        message = "$title\n$i / $total 章  ·  已复用 ${reuse[0]} 章  ·  图片 ${artCount[0]} 张"
                        if (i % 25 == 0) prefs.edit().putInt("chapter", i).putInt("reuse", reuse[0]).apply()
                    },
                    { entry ->
                        if (paused) throw InterruptedIOException()
                        if (count % 12 == 0) check(api, owner)
                        val key = "c${entry.id}"
                        val bytes = store.load(key)
                        if (bytes != null) {
                            reuse[0]++
                            return@generate BookPictures.parse(String(bytes, UTF_8))
                        }
                        val raw = api.chapter(id, entry)
                        val part = BookPictures.parse(raw)
                        store.put(key, raw.toByteArray(UTF_8))
                        part
                    },
                    { url ->
                        if (paused) throw InterruptedIOException()
                        val key = "i${UUID.nameUUIDFromBytes(url.toByteArray(UTF_8))}"
                        var bytes = store.load(key)
                        if (bytes == null) {
                            bytes = try {
                                pictures.load(url)
                            } catch (interrupted: InterruptedException) {
                                Thread.currentThread().interrupt()
                                throw InterruptedIOException()
                            } catch (interrupted: InterruptedIOException) {
                                throw interrupted
                            } catch (_: Exception) {
                                if (paused) throw InterruptedIOException()
                                throw BookExport.Failure("图片获取失败，请稍后继续")
                            }
                            store.put(key, bytes)
                        }
                        artCount[0]++
                        bytes
                    }
                )
                todo.remove()
                val reused = prefs.getInt("resumed", 0) + reuse[0]
                val images = prefs.getInt("images", 0) + artCount[0]
                val saved = prefs.getInt("saved", 0) + total
                val report = "已保存 ${books - todo.size} 本，共 $saved 章，图片 $images 张\n" +
                    "复用 $reused 章  ·  ${BookExport.location(options.tree)}"
                prefs.edit()
                    .putString("ids", todo.joinToString(","))
                    .putInt("saved", saved)
                    .putInt("images", images)
                    .putInt("resumed", reused)
                    .putString("report", report)
                    .remove("chapter")
                    .commit()
                ChapterStore.remove(dir)
                message = report
            }
        } catch (ex: Throwable) {
            if (ex !is Exception && ex !is LinkageError) throw ex
            val why = if (ex is BookExport.Failure) ex.message else "${stage}暂时失败，请检查网络和可用空间"
            message = "${if (paused) "已暂停" else why}  ·  已完成 $count / $total 章\n可继续未完成的任务。"
            prefs.edit().putString("report", message).apply()
        } finally {
            Thread.interrupted()
            synchronized(this) {
                thread = null
                running = false
            }
        }
    }
}

package io.github.mianxyz.fanqiecustomizer

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.DocumentsContract
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.RelativeLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import io.github.mianxyz.fanqiecustomizer.OfflineIndex.Book
import io.github.mianxyz.fanqiecustomizer.OfflineIndex.Entry
import io.github.mianxyz.fanqiecustomizer.OfflineIndex.Inventory
import io.github.mianxyz.fanqiecustomizer.OfflineIndex.Pace
import io.github.mianxyz.fanqiecustomizer.OfflineIndex.Result
import io.github.mianxyz.fanqiecustomizer.OfflineIndex.validId
import java.io.IOException
import java.io.InterruptedIOException
import java.util.ArrayDeque
import java.util.Locale
import java.util.Objects
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Reader-only UI for the stock download control. Export and download are explicitly user-initiated. */
class OfflinePanel internal constructor(
    private val a: Activity,
    private val navigator: BookTools
) {
    private val ui = Handler(Looper.getMainLooper())
    private val menuId: Int
    private val backId: Int
    private var chip: TextView? = null
    private var title: TextView? = null
    private var author: TextView? = null
    private var summary: TextView? = null
    private var hint: TextView? = null
    private var bytes: TextView? = null
    private var primary: TextView? = null
    private var detail: TextView? = null
    private var percent: TextView? = null
    private var bar: ProgressBar? = null
    private var actions: ViewGroup? = null
    private var dialog: Dialog? = null
    private var job: Future<*>? = null
    private var generation = 0
    private var clickedAt = 0L
    private var pace: Pace? = null
    private var viewTask = false
    private var secondary: Dialog? = null
    private var uiPalette: DownloadUiStyle.Palette = DownloadUiStyle.Palette(false)
    private var refreshList: Runnable? = null
    private var current: Result? = null
    private var coverURL: String? = null
    private var exportButton: TextView? = null
    private var chooseButton: TextView? = null
    private var queueButton: TextView? = null
    private var account: String? = null
    private var returning = false
    private var exporting = false
    private var reopen = false
    private var picker = 0
    private var image: Uri? = null
    private var text = true
    private var epub = true
    private var toc = true
    private var cover = true

    init {
        val profile = HostSymbols.books() ?: throw NullPointerException()
        menuId = id(profile.menu)
        backId = id(profile.back)
    }

    private fun id(name: String): Int = a.resources.getIdentifier(name, "id", a.packageName)
    private fun dp(px: Int): Int = (px * a.resources.displayMetrics.density).roundToInt()
    private fun alive(): Boolean = !a.isFinishing && !a.isDestroyed
    private fun toast(t: String) {
        Toast.makeText(a, t, Toast.LENGTH_SHORT).show()
    }

    private fun label(value: String, size: Int, color: Int, bold: Boolean): TextView = TextView(a).apply {
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        text = value
    }

    private fun action(value: String, filled: Boolean, click: View.OnClickListener): TextView =
        DownloadUiStyle.pillButton(a, uiPalette, value, filled, if (filled) 46 else 42, if (filled) 14.5f else 13.5f, click)

    private fun box(row: Boolean): LinearLayout = LinearLayout(a).apply {
        orientation = if (row) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        if (row) gravity = Gravity.CENTER_VERTICAL
    }

    private fun add(parent: LinearLayout, child: View, gap: Int) {
        val params = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(gap) }
        parent.addView(child, params)
    }

    private fun half(row: LinearLayout, child: View, margin: Int) {
        val p = LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(margin) }
        row.addView(child, p)
    }

    private fun nativeButton(): View? {
        val group = actions ?: return null
        if (!group.isShown) return null
        val target = HostSymbols.books()?.downloadView ?: return null
        for (i in 0 until group.childCount) {
            val v = group.getChildAt(i)
            if (v.isShown && v.isEnabled && v.width > 0 && v.javaClass.name == target) return v
        }
        return null
    }

    fun attach() {
        if (menuId == 0 || backId == 0 || !alive()) return
        if (chip == null) {
            try {
                if (!validId(bookId())) return
            } catch (_: Exception) {
                return
            }
        }
        if (chip != null && chip!!.isAttachedToWindow && actions != null && actions!!.isAttachedToWindow) {
            resumeJob()
            return
        }
        if (chip != null) detach()
        val menu = a.findViewById<View>(menuId)
        if (menu !is LinearLayout || menu.parent !is RelativeLayout) return
        val root = menu.parent as RelativeLayout
        val back = root.findViewById<View>(backId)
        if (back == null || back.parent !== root || menu.width == 0) return
        actions = menu
        val space = menu.left - back.right - dp(14)
        if (space < dp(42)) return
        val p = DownloadUiStyle.palette(a)
        uiPalette = p
        val created = label(if (space >= dp(88)) "↓  离线下载" else "下载", 12, p.chipText, true).apply {
            gravity = Gravity.CENTER
            isSingleLine = true
            background = DownloadUiStyle.chipDrawable(a, p, 16f)
            contentDescription = "离线下载"
            isFocusable = true
            setOnClickListener {
                try {
                    show()
                } catch (_: RuntimeException) {
                    pause()
                    toast("请使用番茄原下载按钮")
                } catch (_: LinkageError) {
                    pause()
                    toast("请使用番茄原下载按钮")
                }
            }
        }
        chip = created
        val lp = RelativeLayout.LayoutParams(minOf(space, dp(92)), dp(32)).apply {
            addRule(RelativeLayout.RIGHT_OF, backId)
            addRule(RelativeLayout.CENTER_VERTICAL)
            leftMargin = dp(8)
        }
        root.addView(created, lp)
        resumeJob()
    }

    fun pause() {
        dialog?.dismiss()
    }

    fun detach() {
        pause()
        val c = chip
        if (c != null && c.parent is ViewGroup) (c.parent as ViewGroup).removeView(c)
        chip = null
        actions = null
    }

    private fun stop() {
        val activeBatch = batch
        val cur = current
        if (activeBatch != null && activeBatch.deadline == 0L && cur != null &&
            activeBatch.todo.isNotEmpty() && activeBatch.todo.element().id == cur.book.id
        ) {
            batch = null
        }
        exporting = false
        secondary?.dismiss()
        refreshList = null
        secondary = null
        generation++
        ui.removeCallbacksAndMessages(null)
        job?.cancel(true)
        current = null
        dialog = null
        job = null
        title = null
        author = null
        summary = null
        hint = null
        bytes = null
        primary = null
        detail = null
        percent = null
        bar = null
    }

    @Throws(ReflectiveOperationException::class)
    private fun bookId(): String? = call(a, "getBookId") as? String

    @Throws(ReflectiveOperationException::class)
    private fun activeFolder(): String {
        val service = Class.forName("com.dragon.read.component.download.base.ns.IDownloadModuleService", false, a.classLoader)
        return service.getMethod("getUserId").invoke(service.getField("IMPL").get(null)) as String
    }

    private class Catalog(
        val id: String,
        val title: String,
        val author: String,
        val items: Array<Any?>
    )

    @Throws(ReflectiveOperationException::class)
    private fun snapshot(client: Any, id: String): Catalog {
        val provider = call(client, "getBookProviderProxy")!!
        val proxy = Class.forName("com.dragon.reader.lib.datalevel.AbsBookProviderProxy", false, a.classLoader)
        val book = proxy.getField("b").get(provider)!!
        if (id != call(book, "getBookId")) throw IllegalStateException()
        val map = call(book, "getChapterLinkedHashMap") as Map<*, *>
        coverURL = Objects.toString(call(book, "getBookCoverUrl"), "")
        return Catalog(
            id,
            Objects.toString(call(book, "getBookName"), "当前书籍"),
            Objects.toString(call(book, "getAuthorName"), ""),
            map.values.toTypedArray()
        )
    }

    @Throws(ReflectiveOperationException::class, InterruptedIOException::class)
    private fun catalog(c: Catalog): Book {
        val items = c.items
        val entries = ArrayList<Entry>(items.size)
        if (items.isEmpty()) throw IllegalStateException()
        val first = items[0] ?: throw IllegalStateException()
        val itemId = first.javaClass.getMethod("getChapterId")
        val itemTitle = first.javaClass.getMethod("getChapterName")
        for (item in items) {
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
            val key = itemId.invoke(item) as? String
            if (!validId(key)) throw IllegalStateException()
            entries.add(Entry(key!!, Objects.toString(itemTitle.invoke(item), "未命名章节")))
        }
        if (entries.isEmpty()) throw IllegalStateException()
        return Book(c.id, c.title, c.author, entries)
    }

    private fun show() {
        if (!alive() || dialog != null) return
        val source: Catalog = try {
            val id = bookId()
            val client = call(a, "getReaderClient")
            if (!validId(id) || client == null) throw IllegalStateException()
            snapshot(client, id!!)
        } catch (_: Exception) {
            toast("目录尚未就绪，请进入正文后重试")
            return
        } catch (_: LinkageError) {
            toast("目录尚未就绪，请进入正文后重试")
            return
        }
        val p = DownloadUiStyle.palette(a)
        uiPalette = p
        val d = Dialog(a)
        dialog = d
        val cardRoot = DownloadUiStyle.glassCard(a, p, 28f)
        val root = box(false)
        val head = box(true)
        half(head, label("PULP  ·  离线书籍", 12, p.sub, true).apply { letterSpacing = 0.04f }, 0)
        head.addView(DownloadUiStyle.closePill(a, p) { d.dismiss() }, LinearLayout.LayoutParams(dp(32), dp(32)))
        add(root, head, 0)
        title = label("正在读取目录…", 19, p.ink, true).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        add(root, title!!, 10)
        author = label("", 13, p.sub, false)
        add(root, author!!, 4)
        val card = DownloadUiStyle.surfaceCard(a, p, 18f)
        val top = box(true)
        summary = label("正在核对本机章节", 15, p.ink, true)
        half(top, summary!!, 0)
        percent = label("", 18, p.ink, true)
        top.addView(percent)
        add(card, top, 0)
        bar = DownloadUiStyle.progressBar(a, p)
        card.addView(bar!!, LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(10) })
        bytes = label("", 12, p.muted, false)
        add(card, bytes!!, 8)
        add(root, card, 14)
        hint = label("由番茄下载，可能自动加入书架。", 12, p.sub, false).apply {
            minLines = 2
            setLineSpacing(DownloadUiStyle.dpf(a, 2f), 1f)
        }
        add(root, hint!!, 12)
        primary = action("正在核对…", true) { download() }.apply { isEnabled = false }
        add(root, primary!!, 14)
        val more = box(true)
        detail = action("查看章节", false) { chapters() }.apply { isEnabled = false }
        half(more, detail!!, 0)
        half(more, action("下载管理", false) { manage() }, 10)
        add(root, more, 10)
        buttons(root)
        val scroll = ScrollView(a).apply {
            isVerticalScrollBarEnabled = false
            addView(root)
        }
        cardRoot.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        d.setOnDismissListener { stop() }
        val w = DownloadUiStyle.attachGlassDialog(a, d, cardRoot, p)
        d.show()
        DownloadUiStyle.layoutDialog(a, w, 370)
        pace = Pace()
        clickedAt = 0
        viewTask = false
        val token = ++generation
        job = IO.submit {
            try {
                val folder = activeFolder()
                val index = Inventory(a.filesDir, folder, catalog(source))
                ui.post {
                    if (showing(token)) {
                        if (folder != owner) {
                            choices.clear()
                            batch = null
                            owner = folder
                        }
                        account = folder
                    }
                }
                inspect(token, index)
            } catch (_: Exception) {
                ui.post { failed(token) }
            } catch (_: LinkageError) {
                ui.post { failed(token) }
            }
        }
    }

    private fun showing(token: Int): Boolean =
        token == generation && alive() && dialog != null && dialog!!.isShowing

    private fun failed(token: Int) {
        if (!showing(token)) return
        batch = null
        current = null
        detail!!.isEnabled = false
        title!!.text = "暂时无法核对章节"
        summary!!.text = "可使用番茄下载管理"
        percent!!.text = ""
        bytes!!.text = ""
        bar!!.progress = 0
        hint!!.text = "请让正文加载完成，再重新打开。"
        primary!!.text = "打开下载管理"
        primary!!.isEnabled = true
        primary!!.setOnClickListener { manage() }
    }

    private fun inspect(token: Int, index: Inventory) {
        try {
            val r = index.scan(false)
            ui.post { render(token, r, index) }
        } catch (_: Exception) {
            ui.post { failed(token) }
        }
    }

    private fun render(token: Int, r: Result, index: Inventory) {
        if (!showing(token) || exporting) return
        try {
            if (r.book.id != bookId()) {
                dialog!!.dismiss()
                return
            }
        } catch (_: Exception) {
            dialog!!.dismiss()
            return
        }
        current = r
        selectionLabels()
        if (reopen) {
            reopen = false
            options()
        }
        val now = SystemClock.elapsedRealtime()
        pace!!.sample(r.saved(), now)
        refreshList?.run()
        title!!.text = r.book.title
        author!!.text = "${r.book.author}   ·   共 ${r.size()} 章"
        summary!!.text = r.summary()
        val progress = (1000L * r.saved() / r.size()).toInt()
        bar!!.progress = progress
        percent!!.text = "${progress / 10}%"
        var speed = ""
        if (pace!!.rate() > 0 && !r.full()) {
            val rate = pace!!.rate()
            speed = String.format(Locale.ROOT, "  ·  %.1f 章/秒，约 %d 秒", rate, ceil((r.size() - r.saved()) / rate).toInt())
        }
        bytes!!.text = String.format(Locale.ROOT, "章节文件 %.2f MB  ·  可用 %.1f GB", r.bytes / 1e6, r.free / 1e9)
        val missing = r.size() - r.saved()
        detail!!.isEnabled = true
        detail!!.text = if (r.full()) "查看目录" else "缺章 $missing"
        if (r.full()) {
            primary!!.text = "继续阅读"
            primary!!.isEnabled = true
            hint!!.text = "本机章节已齐。连载更新后，重新打开这里检查新章。"
            drive(r)
            return
        }
        val recent = clickedAt > 0 && now - clickedAt < 15000
        val info = if (r.suspect > 0) "有 ${r.suspect} 章需重新检查。" else ""
        viewTask = recent || speed.isNotEmpty()
        hint!!.text = if (viewTask) {
            "${info}还差 $missing 章$speed。\n在「下载管理 → 下载中」暂停或继续。"
        } else {
            "${info}缺第 ${r.missingRanges()} 章。\n由番茄下载，可能自动加入书架。"
        }
        primary!!.text = if (viewTask) "查看下载任务" else "下载全书"
        primary!!.isEnabled = true
        drive(r)
        ui.postDelayed(
            { if (showing(token)) job = IO.submit { inspect(token, index) } },
            if (viewTask) 1100L else 3500L
        )
    }

    private fun manage() {
        try {
            val intent = Intent().setClassName(a, "com.dragon.read.component.download.impl.DownloadManagementActivity")
            a.startActivity(intent)
            pause()
        } catch (_: RuntimeException) {
            toast("请使用番茄「我的下载」")
        }
    }

    private fun download() {
        val r = current ?: return
        if (r.full()) {
            dialog?.dismiss()
            return
        }
        if (viewTask || batch != null) {
            manage()
            return
        }
        if (nativeButton() == null) {
            toast("此书没有可用的下载按钮")
            return
        }
        if (r.free > 0 && r.free < 32L * 1024 * 1024) {
            toast("存储空间不足，请先清理空间")
            return
        }
        try {
            val network = HostNetworkState.read(a)
            if (network == HostNetworkState.State.PERMISSION_MISSING) {
                toast("无法确认网络，请使用原下载按钮")
                return
            }
            if (network == HostNetworkState.State.DISCONNECTED) {
                toast("当前没有网络，可先阅读已存章节")
                return
            }
            if (network == HostNetworkState.State.METERED) {
                secondary?.dismiss()
                secondary = DownloadUiStyle.showNotice(
                    a,
                    "当前网络可能计费",
                    "是否继续使用当前网络下载？",
                    "继续下载",
                    "取消"
                ) { submit(r) }
                return
            }
        } catch (_: RuntimeException) {
            toast("无法确认网络，请使用原下载按钮")
            return
        }
        submit(r)
    }

    private fun submit(r: Result) {
        if (dialog == null || !alive()) return
        try {
            val cur = current ?: return
            if (cur.full() || viewTask || r.book.id != bookId()) return
            val button = nativeButton() ?: run {
                toast("此书没有可用的下载按钮")
                return
            }
            val t = SystemClock.uptimeMillis()
            val x = button.width / 2f
            val y = button.height / 2f
            for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(t, t + action * 32L, action, x, y, 0)
                try {
                    if (!button.dispatchTouchEvent(event)) {
                        toast("请使用番茄原下载按钮")
                        return
                    }
                } finally {
                    event.recycle()
                }
            }
            if (dialog == null || !dialog!!.isShowing) return
            clickedAt = SystemClock.elapsedRealtime()
            viewTask = true
            pace = Pace().apply { sample(cur.saved(), clickedAt) }
            primary!!.text = "查看下载任务"
            hint!!.text = "已请求番茄下载。若有确认提示，请按提示操作。"
        } catch (_: Exception) {
            toast("未能启动，请使用原下载按钮")
        }
    }

    private fun chapters() {
        val r = current ?: return
        val p = uiPalette
        val root = box(false)
        val headerTitle = label("已存 ${r.summary()}", 17, p.ink, true)
        val filter = EditText(a).apply {
            setHint("输入序号或章节名")
            setHintTextColor(p.muted)
            setTextColor(p.ink)
            textSize = 14f
            isSingleLine = true
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = DownloadUiStyle.shape(a, p.surfaceBg, p.surfaceStroke, 14f)
        }
        add(root, filter, 0)
        val missing = DownloadUiStyle.checkBox(a, p, "只看缺章", !r.full())
        add(root, missing, 6)
        val listBox = DownloadUiStyle.surfaceCard(a, p, 16f).apply {
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }
        val list = ListView(a).apply {
            divider = null
            dividerHeight = 0
        }
        listBox.addView(list, LinearLayout.LayoutParams(-1, minOf(dp(320), a.resources.displayMetrics.heightPixels / 3)))
        add(root, listBox, 4)
        val adapter = object : BaseAdapter() {
            var rows = IntArray(0)
            var data = r
            fun refresh() {
                val cur = current ?: return
                data = cur
                rows = cur.filter(missing.isChecked, filter.text.toString())
                notifyDataSetChanged()
                headerTitle.text = "已存 ${cur.summary()}"
            }

            override fun getCount(): Int = maxOf(1, rows.size)
            override fun getItem(p: Int): Any? = if (rows.isEmpty()) null else data.book.entries[rows[p]]
            override fun getItemId(p: Int): Long = if (rows.isEmpty()) -1L else rows[p].toLong()
            override fun isEnabled(p: Int): Boolean = false
            override fun areAllItemsEnabled(): Boolean = false
            override fun getView(pos: Int, recycled: View?, parent: ViewGroup): View {
                val line = if (recycled == null) label("", 14, p.ink, false) else recycled as TextView
                line.setPadding(dp(10), dp(10), dp(10), dp(10))
                if (rows.isEmpty()) {
                    line.text = if (missing.isChecked && data.full()) "本机章节已齐" else "没有匹配的章节"
                    line.setTextColor(p.sub)
                } else {
                    val i = rows[pos]
                    val saved = data.found.get(i)
                    line.text = "${if (saved) "✓   " else "○   "}${i + 1}    ${data.book.entries[i].title}"
                    line.setTextColor(if (saved) p.ink else p.sub)
                }
                return line
            }
        }
        list.adapter = adapter
        secondary?.dismiss()
        val d = Dialog(a)
        val card = DownloadUiStyle.glassCard(a, p, 26f)
        val head = box(true)
        half(head, headerTitle, 0)
        head.addView(DownloadUiStyle.closePill(a, p) { d.dismiss() }, LinearLayout.LayoutParams(dp(32), dp(32)))
        card.addView(head)
        card.addView(root, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        card.addView(action("返回", false) { d.dismiss() }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(12) })
        d.setOnDismissListener {
            if (secondary === d) {
                secondary = null
                refreshList = null
            }
        }
        secondary = d
        refreshList = Runnable { adapter.refresh() }
        missing.setOnCheckedChangeListener { _, _ -> adapter.refresh() }
        filter.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(e: Editable?) {
                adapter.refresh()
            }
        })
        adapter.refresh()
        val w = DownloadUiStyle.attachGlassDialog(a, d, card, p)
        d.show()
        DownloadUiStyle.layoutDialog(a, w, 380)
    }

    private data class Selection(val id: String, val title: String)

    private class Batch(selected: List<Selection>, val export: BookExport.Options?) {
        val todo = ArrayDeque(selected)
        val count = selected.size
        var deadline = 0L
        var lastChange = 0L
        var last = -1
        var completed = 0
        var requested = false
    }

    private fun preferences(): SharedPreferences = a.getSharedPreferences("pulp_export_v1", Context.MODE_PRIVATE)
    private fun tree(): Uri? = preferences().getString("tree", null)?.let { Uri.parse(it) }

    private fun buttons(root: LinearLayout) {
        exportButton = action("导出 TXT / EPUB", false) { options() }.apply { isEnabled = false }
        add(root, exportButton!!, 10)
        val row = box(true)
        chooseButton = action("加入清单", false) {
            val cur = current ?: return@action
            if (batch != null) return@action
            val b = cur.book
            if (choices.remove(b.id) == null) choices[b.id] = Selection(b.id, b.title)
            selectionLabels()
        }.apply { isEnabled = false }
        queueButton = action("批量下载", false) { queue() }.apply { isEnabled = false }
        half(row, chooseButton!!, 0)
        half(row, queueButton!!, 10)
        add(root, row, 10)
    }

    private fun selectionLabels() {
        val cur = current ?: return
        chooseButton!!.isEnabled = batch == null && !exporting
        queueButton!!.isEnabled = !exporting
        chooseButton!!.text = if (choices.containsKey(cur.book.id)) "移出清单" else "加入清单"
        queueButton!!.text = when {
            exporting -> "导出中"
            batch != null -> "停止批量"
            choices.isEmpty() -> "批量下载"
            else -> "批量下载  ${choices.size}"
        }
        exportButton!!.isEnabled = !exporting && batch == null
        exportButton!!.text = if (cur.full()) "导出 TXT / EPUB" else "下载并导出"
    }

    private fun check(l: LinearLayout, name: String, value: Boolean): CheckBox =
        DownloadUiStyle.checkBox(a, uiPalette, name, value).also { l.addView(it) }

    private fun form(): LinearLayout = box(false)

    private fun popup(titleText: String, root: LinearLayout): Dialog {
        val p = uiPalette
        secondary?.dismiss()
        val d = Dialog(a)
        val card = DownloadUiStyle.glassCard(a, p, 26f)
        val head = box(true)
        half(head, label(titleText, 18, p.ink, true), 0)
        head.addView(DownloadUiStyle.closePill(a, p) { d.dismiss() }, LinearLayout.LayoutParams(dp(32), dp(32)))
        card.addView(head)
        val s = ScrollView(a).apply {
            isVerticalScrollBarEnabled = false
            addView(root)
        }
        card.addView(s, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        card.addView(action("返回", false) { d.dismiss() }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(10) })
        d.setOnDismissListener { if (secondary === d) secondary = null }
        secondary = d
        val w = DownloadUiStyle.attachGlassDialog(a, d, card, p)
        d.show()
        DownloadUiStyle.layoutDialog(a, w, 370)
        return d
    }

    private fun options() {
        val cur = current ?: return
        if (exporting || batch != null) return
        val l = form()
        val formats = box(true)
        val txt = check(formats, "TXT", text)
        val book = check(formats, "EPUB", epub)
        add(l, formats, 0)
        val directory = check(l, "在开头列出章节目录", toc)
        val jacket = check(l, "附封面，TXT 另存为 JPG", cover)
        val remember = Runnable {
            text = txt.isChecked
            epub = book.isChecked
            toc = directory.isChecked
            cover = jacket.isChecked
        }
        val coverRow = box(true)
        half(coverRow, action(if (image == null) "选封面图片" else "更换封面", false) {
            remember.run()
            pick(IMAGE)
        }, 0)
        half(coverRow, action("自动封面", false) {
            image = null
            jacket.isChecked = true
            remember.run()
            secondary?.dismiss()
            options()
        }, 8)
        add(l, coverRow, 6)
        add(l, label(if (image == null) "优先原书封面，取不到时用书名封面" else "已选本机图片", 12, uiPalette.sub, false), 6)
        add(l, label("保存至  ${BookExport.location(tree())}", 13, uiPalette.ink, true), 14)
        val folderRow = box(true)
        half(folderRow, action("选择文件夹", false) {
            remember.run()
            pick(FOLDER)
        }, 0)
        half(folderRow, action("恢复默认", false) {
            remember.run()
            resetFolder()
            secondary?.dismiss()
            options()
        }, 8)
        add(l, folderRow, 6)
        add(l, label("仅导出有权保存的书。缺章时先由番茄下载，请保持阅读页打开。", 12, uiPalette.sub, false), 12)
        add(l, action(if (cur.full()) "开始导出" else "下载并导出", true) {
            remember.run()
            if (!text && !epub) {
                toast("请选择 TXT 或 EPUB")
                return@action
            }
            secondary?.dismiss()
            val latest = current ?: return@action
            if (latest.full()) export(latest, settings(), null)
            else begin(listOf(Selection(latest.book.id, latest.book.title)), settings())
        }, 12)
        popup("导出电子书", l)
    }

    private fun settings(): BookExport.Options = BookExport.Options(text, epub, toc, cover, image, tree())

    private fun resetFolder() {
        val old = tree()
        preferences().edit().remove("tree").apply()
        if (old != null) {
            try {
                a.contentResolver.releasePersistableUriPermission(
                    old, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: RuntimeException) {
            }
        }
    }

    private fun pick(code: Int) {
        val i = Intent(if (code == FOLDER) Intent.ACTION_OPEN_DOCUMENT_TREE else Intent.ACTION_OPEN_DOCUMENT)
        if (code == IMAGE) i.setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        else i.addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        )
        try {
            picker = code
            a.startActivityForResult(i, code)
        } catch (_: RuntimeException) {
            picker = 0
            toast("系统文件选择器不可用")
        }
    }

    fun picked(code: Int, result: Int, data: Intent?): Boolean {
        if (picker == 0 || code != picker) return false
        picker = 0
        val uri = data?.data
        if (result == Activity.RESULT_OK && uri != null && "content" == uri.scheme) {
            if (code == IMAGE) {
                image = uri
                cover = true
            } else if (DocumentsContract.isTreeUri(uri)) {
                try {
                    a.contentResolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                    if (uri != tree()) resetFolder()
                    preferences().edit().putString("tree", uri.toString()).apply()
                } catch (_: RuntimeException) {
                    toast("没有获得文件夹权限，请重选")
                }
            }
        }
        returning = true
        return true
    }

    private fun queue() {
        if (batch != null) {
            abort("已停止批量处理。已提交的下载可在下载管理中暂停。")
            return
        }
        if (choices.isEmpty()) {
            toast("请先在每本书的阅读页点「加入清单」")
            return
        }
        val l = form()
        add(l, label("按清单顺序打开阅读页，已下齐的书会跳过下载。请保持前台，退出番茄后清单会清空。", 12, uiPalette.sub, false), 0)
        val rows = LinkedHashMap<Selection, CheckBox>()
        for (s in choices.values) rows[s] = check(l, s.title, true)
        val txt = check(l, "同时保存 TXT", false)
        val ep = check(l, "同时保存 EPUB", false)
        add(l, label("保存至  ${BookExport.location(tree())}。优先原书封面，图片与目录沿用本页导出选项。", 12, uiPalette.sub, false), 8)
        add(l, action("开始批量下载", true) {
            val todo = ArrayList<Selection>()
            for ((s, cb) in rows) if (cb.isChecked) todo.add(s)
            if (todo.isEmpty()) {
                toast("请至少选择一本书")
                return@action
            }
            val o = BookExport.Options(txt.isChecked, ep.isChecked, toc, cover, image, tree())
            secondary?.dismiss()
            begin(todo, if (o.text || o.epub) o else null)
        }, 12)
        add(l, action("清空清单", false) {
            choices.clear()
            selectionLabels()
            secondary?.dismiss()
        }, 8)
        popup("批量下载", l)
    }

    private fun begin(todo: List<Selection>, o: BookExport.Options?) {
        val cur = current ?: return
        if (batch != null || exporting) return
        if (!cur.full() || todo.size > 1) {
            try {
                val network = HostNetworkState.read(a)
                if (network != HostNetworkState.State.UNMETERED) {
                    toast(
                        if (network == HostNetworkState.State.PERMISSION_MISSING) "无法确认网络"
                        else "请连上不限流量的网络后批量下载"
                    )
                    return
                }
            } catch (_: RuntimeException) {
                toast("无法确认网络")
                return
            }
        }
        val b = Batch(todo, o)
        batch = b
        next(b)
    }

    private fun next(b: Batch) {
        if (b !== batch) return
        if (b.todo.isEmpty()) {
            batch = null
            selectionLabels()
            toast("处理完成，共 ${b.completed} 本")
            hint?.text = "已完成 ${b.completed} 本${if (b.export == null) "下载" else "，已保存至 ${BookExport.location(b.export.tree)}"}"
            return
        }
        b.requested = false
        b.last = -1
        b.lastChange = SystemClock.elapsedRealtime()
        val id = b.todo.element().id
        val cur = current
        if (cur != null && id == cur.book.id) {
            drive(cur)
            return
        }
        b.deadline = SystemClock.elapsedRealtime() + 18000
        pause()
        if (!navigator.open(a, id, true)) {
            abort("无法打开下一本书，已停止")
            return
        }
        val appContext = a.applicationContext
        scheduleBatchTimeout(appContext, b)
    }

    private fun abort(message: String) {
        clearBatchTimeout()
        batch = null
        selectionLabels()
        hint?.text = message
        toast(message)
    }

    private fun done(b: Batch) {
        if (b !== batch) return
        b.todo.remove()
        b.completed++
        next(b)
    }

    private fun resumeJob() {
        if (dialog != null || !alive() || actions == null || !actions!!.isAttachedToWindow) return
        if (returning) {
            returning = false
            reopen = true
            show()
            return
        }
        val b = batch
        if (b == null || b.deadline == 0L || SystemClock.elapsedRealtime() > b.deadline) return
        try {
            val id = bookId() ?: return
            if (b.todo.element().id != id) return
            val client = call(a, "getReaderClient") ?: return
            if (snapshot(client, id).items.isEmpty()) return
            show()
        } catch (_: Exception) {
        }
    }

    private fun drive(r: Result) {
        val b = batch ?: return
        if (b.todo.isEmpty() || b.todo.element().id != r.book.id) return
        b.deadline = 0
        clearBatchTimeout()
        if (r.full()) {
            if (b.export != null) export(r, b.export, b) else done(b)
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (r.saved() != b.last) {
            b.last = r.saved()
            b.lastChange = now
        }
        if (now - b.lastChange > 45000) {
            abort("45 秒没有新增章节，请在下载管理中检查任务")
            return
        }
        if (!b.requested && !viewTask) {
            if (r.free > 0 && r.free < 32L * 1024 * 1024) {
                abort("空间不足，已停止批量下载")
                return
            }
            try {
                val network = HostNetworkState.read(a)
                if (network != HostNetworkState.State.UNMETERED) {
                    abort(
                        if (network == HostNetworkState.State.PERMISSION_MISSING) "无法确认网络，已停止"
                        else "网络发生变化，已停止"
                    )
                    return
                }
            } catch (_: RuntimeException) {
                abort("无法确认网络，已停止")
                return
            }
            if (nativeButton() == null) {
                if (now - b.lastChange >= 10000) abort("请在正文打开工具栏，确认此书可下载")
                else hint?.text = "正在等待番茄的下载按钮…"
                return
            }
            b.requested = true
            submit(r)
        }
        hint?.text = "第 ${b.completed + 1} / ${b.count} 本   ·   ${r.summary()}\n可在下载管理中查看任务。"
        selectionLabels()
    }

    private fun export(r: Result, o: BookExport.Options, batchAtStart: Batch?) {
        if (exporting || dialog == null) return
        val client = try {
            call(a, "getReaderClient") ?: throw IllegalStateException()
        } catch (_: Exception) {
            abort("阅读器不可用")
            return
        }
        exporting = true
        selectionLabels()
        val token = generation
        val book = r.book
        primary!!.isEnabled = false
        primary!!.text = "正在导出…"
        bar!!.progress = 0
        percent!!.text = "0%"
        hint!!.text = "正在核对章节，请保持阅读页打开。关闭面板可取消。"
        val user = account
        job = IO.submit {
            val last = intArrayOf(0)
            var msg: String
            var ok = false
            try {
                if (user == null || user != activeFolder() || !Inventory(a.filesDir, user, book).scan(true).full()) {
                    throw BookExport.Failure("本机章节有变化，请重新检查")
                }
                val result = BookExport.run(a, book, client, coverURL, o) { i ->
                    if (i % 32 == 0) {
                        try {
                            if (user != activeFolder()) throw InterruptedIOException()
                        } catch (ex: ReflectiveOperationException) {
                            throw IOException(ex)
                        }
                    }
                    last[0] = i
                    if (i % 10 == 0 || i == r.size()) {
                        ui.post {
                            if (!showing(token) || !exporting) return@post
                            primary!!.text = "已导出 $i / ${r.size()} 章"
                            percent!!.text = "${100L * i / r.size()}%"
                            bar!!.progress = (1000L * i / r.size()).toInt()
                        }
                    }
                }
                ok = true
                msg = "${BookExport.location(o.tree)}\n$result"
            } catch (e: BookExport.Failure) {
                msg = e.message ?: "导出失败"
            } catch (_: Exception) {
                msg = if (last[0] < r.size()) "无法导出目录第 ${last[0] + 1} 项。请确认正文可读。"
                else "保存失败，请检查文件夹权限和可用空间。"
            } catch (_: LinkageError) {
                msg = if (last[0] < r.size()) "无法导出目录第 ${last[0] + 1} 项。请确认正文可读。"
                else "保存失败，请检查文件夹权限和可用空间。"
            }
            val message = msg
            val success = ok
            ui.post {
                if (!showing(token)) return@post
                exporting = false
                if (success) {
                    primary!!.text = "继续阅读"
                    percent!!.text = "100%"
                    bar!!.progress = 1000
                } else {
                    primary!!.text = "重新导出"
                    bar!!.progress = 0
                    percent!!.text = ""
                }
                primary!!.isEnabled = true
                if (!success) batch = null
                selectionLabels()
                hint!!.text = if (success) "已保存到 ${BookExport.location(o.tree)}" else message
                if (success && batchAtStart != null) {
                    done(batchAtStart)
                    return@post
                }
                secondary?.dismiss()
                secondary = DownloadUiStyle.showNotice(
                    a,
                    if (success) "已保存 ${r.size()} 章" else "未导出",
                    message,
                    "知道了"
                )
            }
        }
    }

    companion object {
        private const val FOLDER = 0x7231
        private const val IMAGE = 0x7232
        private val IO = Executors.newSingleThreadExecutor { r ->
            Thread(r, "Pulp offline").apply { isDaemon = true }
        }
        private val choices = LinkedHashMap<String, Selection>()
        private var owner: String? = null
        private val main = Handler(Looper.getMainLooper())
        private var batch: Batch? = null
        private var batchTimeout: Runnable? = null

        private fun clearBatchTimeout() {
            batchTimeout?.let { main.removeCallbacks(it) }
            batchTimeout = null
        }

        private fun scheduleBatchTimeout(appContext: Context, expected: Batch) {
            clearBatchTimeout()
            val task = Runnable {
                batchTimeout = null
                if (batch === expected && expected.deadline != 0L && SystemClock.elapsedRealtime() >= expected.deadline) {
                    batch = null
                    Toast.makeText(appContext, "没有打开目标阅读页，请重新选择", Toast.LENGTH_SHORT).show()
                }
            }
            batchTimeout = task
            main.postDelayed(task, 18200)
        }

        @Throws(ReflectiveOperationException::class)
        private fun call(o: Any, getter: String): Any? = o.javaClass.getMethod(getter).invoke(o)
    }
}

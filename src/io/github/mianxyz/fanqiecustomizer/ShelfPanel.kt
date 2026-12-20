package io.github.mianxyz.fanqiecustomizer

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executors
import kotlin.math.min

class ShelfPanel(private val a: Activity) {
    private val root: View = a.window.decorView
    private val filter: Int = a.resources.getIdentifier(HostSymbols.books()!!.shelfFilter, "id", a.packageName)
    private val fallbackFilter: Int = a.resources.getIdentifier("filter_layout", "id", a.packageName)
    private var badge: TextView? = null
    private var badgeNight: Boolean? = null
    private var listenerBound = false
    private val ui = Handler(Looper.getMainLooper())
    private val selection = LinkedHashSet<String>()
    private var owner: String? = null

    private val layoutListener = object : ViewTreeObserver.OnGlobalLayoutListener {
        override fun onGlobalLayout() {
            if (a.isDestroyed || attach()) {
                unbindListener()
            }
        }
    }

    init {
        if (!attach() && !a.isDestroyed) {
            bindListener()
        }
    }

    private fun bindListener() {
        if (listenerBound || a.isDestroyed) return
        val obs = root.viewTreeObserver
        if (obs.isAlive) {
            listenerBound = true
            obs.addOnGlobalLayoutListener(layoutListener)
        }
    }

    private fun unbindListener() {
        if (!listenerBound) return
        listenerBound = false
        val obs = root.viewTreeObserver
        if (obs.isAlive) obs.removeOnGlobalLayoutListener(layoutListener)
    }

    private fun dp(i: Int): Int = DownloadUiStyle.dp(a, i)

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView = TextView(a).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun styleBadge(view: TextView, p: DownloadUiStyle.Palette) {
        if (badgeNight == p.night) return
        badgeNight = p.night
        view.setTextColor(p.chipText)
        view.background = DownloadUiStyle.chipDrawable(a, p, 14f)
    }

    private fun containsFilterLabel(view: View, depth: Int): Boolean {
        if (depth > 2) return false
        if (view is TextView && isShelfFilterLabel(view.text?.toString())) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (containsFilterLabel(view.getChildAt(i), depth + 1)) return true
            }
        }
        return false
    }

    /** Phone bookshelf layout keeps dz2 GONE and shows the sibling filter_layout ("筛选 |"). */
    private fun filterTarget(): LinearLayout? {
        val primary = if (filter != 0) root.findViewById<View>(filter) else null
        if (primary is LinearLayout && primary.isShown) return primary
        val parent = primary?.parent as? ViewGroup
        if (parent != null) {
            for (i in 0 until parent.childCount) {
                val sibling = parent.getChildAt(i)
                if (sibling !== primary && sibling is LinearLayout && sibling.isShown &&
                    sibling.orientation == LinearLayout.HORIZONTAL && containsFilterLabel(sibling, 0)
                ) {
                    return sibling
                }
            }
        }
        if (fallbackFilter != 0) {
            val fb = root.findViewById<View>(fallbackFilter)
            if (fb is LinearLayout && fb.isShown) return fb
        }
        return null
    }

    private fun attach(): Boolean {
        if (a.isDestroyed) return true
        val current = badge
        val target = filterTarget()
        if (current != null && current.isAttachedToWindow && current.parent === target && current.isShown) {
            styleBadge(current, DownloadUiStyle.palette(a))
            return true
        }
        if (target == null) return false
        if (current != null && current.parent is ViewGroup) {
            (current.parent as ViewGroup).removeView(current)
        }
        val p = DownloadUiStyle.palette(a)
        badgeNight = null
        val next = label("批量下载", 12f, p.chipText, true).apply {
            gravity = Gravity.CENTER
            isSingleLine = true
            setPadding(dp(11), 0, dp(11), 0)
            minHeight = dp(28)
            isFocusable = true
            isClickable = true
            setOnClickListener { show() }
        }
        styleBadge(next, p)
        badge = next
        val lp = LinearLayout.LayoutParams(-2, dp(28)).apply {
            rightMargin = dp(if (target === (if (filter != 0) root.findViewById<View>(filter) else null)) 10 else 8)
            gravity = Gravity.CENTER_VERTICAL
        }
        target.addView(next, 0, lp)
        return true
    }

    private fun refreshState() {
        if (a.isDestroyed) {
            unbindListener()
            return
        }
        if (!attach()) bindListener()
    }

    private fun show() {
        val q = queue ?: return
        val p = DownloadUiStyle.palette(a)
        val d = Dialog(a)
        val card = DownloadUiStyle.glassCard(a, p, 28f)

        val header = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(label("书架批量下载", 19f, p.ink, true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(DownloadUiStyle.closePill(a, p) { d.dismiss() }, LinearLayout.LayoutParams(dp(32), dp(32)))
        card.addView(header)

        card.addView(label("保存至  ${BookExport.location(q.destination())}  ·  原书封面与插图", 12f, p.sub).apply {
            setPadding(0, dp(6), 0, dp(14))
        })

        val statusCard = DownloadUiStyle.surfaceCard(a, p, 18f)
        val state = label(q.status(), 13.5f, p.ink).apply {
            minLines = 2
            setLineSpacing(DownloadUiStyle.dpf(a, 2f), 1f)
        }
        statusCard.addView(state)
        val progress = DownloadUiStyle.progressBar(a, p)
        statusCard.addView(progress, LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(10) })
        card.addView(statusCard, LinearLayout.LayoutParams(-1, -2))

        val pickerBox = DownloadUiStyle.surfaceCard(a, p, 18f).apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val txt = DownloadUiStyle.checkBox(a, p, "TXT", true)
        val epub = DownloadUiStyle.checkBox(a, p, "EPUB", true)
        val all = DownloadUiStyle.checkBox(a, p, "全选", false)
        val formats = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(txt)
            addView(epub, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
            addView(View(a), LinearLayout.LayoutParams(0, 0, 1f))
            addView(all)
        }
        pickerBox.addView(formats)
        pickerBox.addView(DownloadUiStyle.hairline(a, p), LinearLayout.LayoutParams(-1, DownloadUiStyle.strokePx(a)).apply {
            topMargin = dp(4)
            bottomMargin = dp(4)
        })
        val list = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(a).apply {
            isVerticalScrollBarEnabled = false
            addView(list)
        }
        pickerBox.addView(scroll, LinearLayout.LayoutParams(-1, min(dp(290), a.resources.displayMetrics.heightPixels / 3)))
        card.addView(pickerBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        val run = DownloadUiStyle.pillButton(a, p, "开始下载  ·  0 本", true, 46, 14.5f)
        card.addView(run, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(14) })

        val footer = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val reset = DownloadUiStyle.pillButton(a, p, "清除未完成任务", false, 40, 13f)
        val close = DownloadUiStyle.pillButton(a, p, "关闭，后台继续", false, 40, 13f) { d.dismiss() }
        footer.addView(reset, LinearLayout.LayoutParams(0, dp(40), 1f).apply { rightMargin = dp(10) })
        footer.addView(close, LinearLayout.LayoutParams(0, dp(40), 1f))
        card.addView(footer, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        selection.clear()
        val paint = object : Runnable {
            override fun run() {
                if (!d.isShowing || a.isFinishing || a.isDestroyed) {
                    if (d.isShowing) d.dismiss()
                    return
                }
                state.text = q.status()
                progress.progress = q.progress()
                val pending = q.pending()
                val busy = q.busy()
                reset.visibility = if (pending && !busy) View.VISIBLE else View.GONE
                val resetLp = close.layoutParams as LinearLayout.LayoutParams
                resetLp.leftMargin = 0
                run.text = when {
                    busy -> if (q.stopping()) "正在暂停…" else "暂停下载"
                    pending -> "继续下载"
                    else -> "开始下载  ·  ${selection.size} 本"
                }
                pickerBox.visibility = if (pending || busy) View.GONE else View.VISIBLE
                ui.postDelayed(this, 350)
            }
        }
        var confirmDialog: Dialog? = null
        val detachWatcher = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                confirmDialog?.dismiss()
                if (d.isShowing) d.dismiss()
            }
        }
        a.window?.decorView?.addOnAttachStateChangeListener(detachWatcher)
        d.setOnDismissListener {
            ui.removeCallbacks(paint)
            confirmDialog?.dismiss()
            confirmDialog = null
            a.window?.decorView?.removeOnAttachStateChangeListener(detachWatcher)
        }
        val w = DownloadUiStyle.attachGlassDialog(a, d, card, p)
        d.show()
        DownloadUiStyle.layoutDialog(a, w, 390)
        paint.run()
        reset.setOnClickListener {
            confirmDialog?.dismiss()
            confirmDialog = DownloadUiStyle.showNotice(
                a,
                "清除未完成任务？",
                "将清理未完成的任务和临时章节，已导出的文件会保留。",
                "清除",
                "返回"
            ) { q.discard() }
        }
        run.setOnClickListener {
            when {
                q.busy() && q.stopping() -> return@setOnClickListener
                q.busy() -> q.pause()
                q.pending() -> q.resume()
                selection.isNotEmpty() && (txt.isChecked || epub.isChecked) ->
                    q.start(ArrayList(selection), owner ?: "", txt.isChecked, epub.isChecked)
                else -> Toast.makeText(a, "请选择书籍和格式", Toast.LENGTH_SHORT).show()
            }
        }
        all.isEnabled = false
        all.setOnCheckedChangeListener { _, on ->
            for (i in 0 until list.childCount) {
                (list.getChildAt(i) as? CheckBox)?.isChecked = on
            }
        }
        loader.execute {
            try {
                val api = ShelfBooks(a.applicationContext)
                val account = api.account()
                val items = api.books()
                ui.post {
                    if (!d.isShowing || a.isFinishing || a.isDestroyed) return@post
                    owner = account
                    all.isEnabled = true
                    for (book in items.values) {
                        val row = DownloadUiStyle.checkBox(a, p, book.title, false).apply {
                            isSingleLine = true
                            ellipsize = TextUtils.TruncateAt.END
                            setOnCheckedChangeListener { _, on ->
                                if (on) selection.add(book.id) else selection.remove(book.id)
                            }
                        }
                        list.addView(row, -1, dp(42))
                    }
                    if (items.isEmpty()) list.addView(label("没有可选择的在线小说", 13.5f, p.sub).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(24), 0, dp(24))
                    })
                }
            } catch (_: Exception) {
                ui.post {
                    if (!d.isShowing || a.isFinishing || a.isDestroyed) return@post
                    list.addView(label("书架未就绪，请稍后重试", 13.5f, p.sub).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(24), 0, dp(24))
                    })
                }
            }
        }
    }

    companion object {
        private const val MAIN = "com.dragon.read.pages.main.MainFragmentActivity"
        private val loader = Executors.newSingleThreadExecutor { r ->
            Thread(r, "Pulp-shelf-loader").apply { isDaemon = true }
        }
        private val panels: MutableMap<Activity, ShelfPanel> = Collections.synchronizedMap(WeakHashMap())
        private var queue: ShelfQueue? = null

        @JvmStatic
        fun isShelfFilterLabel(text: String?): Boolean =
            text != null && text.trim().startsWith("筛选")

        @JvmStatic
        fun check(a: Activity) {
            if (queue == null || a.javaClass.name != MAIN || a.isDestroyed) return
            val existing = panels[a]
            if (existing != null) {
                existing.refreshState()
                return
            }
            try {
                panels[a] = ShelfPanel(a)
            } catch (_: RuntimeException) {
                panels.remove(a)
            }
        }

        @JvmStatic
        fun refresh(a: Activity?) {
            if (a != null && queue != null) check(a)
        }

        @JvmStatic
        @Throws(Exception::class)
        fun install(module: ModuleHook, context: Context) {
            val app = context.applicationContext
            queue = ShelfQueue(app ?: context)
            module.hook(Activity::class.java.getDeclaredMethod("onWindowFocusChanged", Boolean::class.javaPrimitiveType!!))
                .intercept { chain ->
                    val r = chain.proceed()
                    val activity = chain.thisObject as Activity
                    if (chain.getArg(0) == true) check(activity)
                    r
                }
        }
    }
}

package io.github.mianxyz.fanqiecustomizer

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/** The image-post tile is a native sibling of the Compose book cards. */
class PostCardGlass private constructor(
    private val anchor: ViewGroup,
    private val single: Boolean
) : View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
    private var cover: ImageView? = null
    private var posterContainer: FrameLayout? = null
    private var cachedBookCover: ImageView? = null
    private var card: ViewGroup? = null
    private var header: View? = null
    private var glass: Glass? = null
    private var backdropColor: Int? = null
    private var posterRefresh: Runnable? = null
    private var inPosterDraw = false

    private fun bindVideoCard(): Boolean {
        if (BOOK_COVER == anchor.javaClass.name) return false
        val root = anchor.parent as? ViewGroup ?: return false
        val list = root.parent as? View ?: return false
        if (CARD != root.javaClass.name || !isFeedContainer(list, true)) return false
        var headerBox: FrameLayout? = null
        var image: ImageView? = null
        var title: String? = null
        var author: String? = null
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            val name = child.javaClass.name
            if (headerBox == null && child is FrameLayout) {
                var foundImg: ImageView? = null
                var imgCount = 0
                for (j in 0 until child.childCount) {
                    val inner = child.getChildAt(j)
                    if (inner is ImageView) {
                        imgCount++
                        if (inner.javaClass.name == "com.facebook.drawee.view.SimpleDraweeView") {
                            foundImg = inner
                        }
                    }
                }
                if (imgCount == 1 && foundImg != null) {
                    headerBox = child
                    image = foundImg
                }
            }
            if (child is TextView && (name == "com.dragon.read.base.basescale.ScaleTextView" ||
                    name == "com.dragon.read.base.basescale.ScaleBDTextView")
            ) title = name
            if (name == AUTHOR) author = name
        }
        val box = headerBox ?: return false
        val img = image ?: return false
        if (!videoShape(box.javaClass.name, root.javaClass.name, img.javaClass.name, title, author, true)) return false
        card = root
        header = box
        cover = img
        posterContainer = null
        return true
    }

    private fun bindSingleCard(): Boolean {
        if (bindVideoCard()) return true
        val box = anchor.parent as? ViewGroup ?: return false
        val root = box.parent as? ViewGroup ?: return false
        val list = root.parent as? View ?: return false
        val book = BOOK_COVER == anchor.javaClass.name
        var image: ImageView? = null
        var poster: FrameLayout? = null
        if (!book) {
            for (i in 0 until box.childCount) {
                val candidate = box.getChildAt(i)
                if (candidate is ImageView) {
                    if (image != null) return false
                    image = candidate
                } else if (candidate is FrameLayout && poster == null) {
                    poster = candidate
                }
            }
            if (image == null) return false
        }
        var title: String? = null
        var tags: String? = null
        var footer = false
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            val name = child.javaClass.name
            if (child is TextView && (name == "com.dragon.read.base.basescale.ScaleTextView" ||
                    name == "com.dragon.read.base.basescale.ScaleBDTextView")
            ) title = name
            if (name == "com.dragon.read.widget.tag.CommonTagLayout" ||
                name == "com.dragon.read.widget.tag.RecommendTagLayout"
            ) tags = name
            if (child is FrameLayout) footer = true
        }
        val listItem = isFeedContainer(list, true)
        if (book) {
            if (!bookShape(box.javaClass.name, root.javaClass.name, title, tags, listItem)) return false
        } else if (!activityShape(box.javaClass.name, root.javaClass.name, image!!.javaClass.name, title, tags, footer, listItem)) {
            return false
        }
        card = root
        header = box
        cover = image
        posterContainer = poster
        return true
    }

    override fun onViewAttachedToWindow(v: View) {
        if (single) {
            if (bindSingleCard()) anchor.viewTreeObserver.addOnPreDrawListener(this)
            return
        }
        val box = anchor.parent as? FrameLayout ?: return
        val root = box.parent as? ViewGroup ?: return
        val list = root.parent as? View ?: return
        if (!isFeedContainer(list, false) || CARD != root.javaClass.name) return
        var title = false
        var author = false
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child is TextView) title = true
            if (AUTHOR == child.javaClass.name) author = true
        }
        if (!title || !author) return
        card = root
        header = box
        val tree = anchor.viewTreeObserver
        tree.removeOnPreDrawListener(this)
        tree.addOnPreDrawListener(this)
    }

    override fun onViewDetachedFromWindow(v: View) {
        if (card == null) return
        val tree = v.viewTreeObserver
        if (tree.isAlive) tree.removeOnPreDrawListener(this)
        restore()
        cover = null
        posterContainer = null
        cachedBookCover = null
        header = null
        card = null
    }

    private fun cancelPosterRefresh() {
        val pending = posterRefresh ?: return
        card?.removeCallbacks(pending)
        posterRefresh = null
    }

    private fun restore() {
        cancelPosterRefresh()
        val currentGlass = glass ?: return
        val currentCard = card
        if (currentCard != null && currentCard.background === currentGlass) {
            currentCard.background = currentGlass.drawable
        }
        if (Build.VERSION.SDK_INT >= 29 && currentGlass.layer != null) {
            currentGlass.layer.discardDisplayList()
        }
        glass = null
    }

    // Only walk the already matched cover container, never the feed. Skip icons and badges.
    private fun bookImage(group: ViewGroup, depth: Int): ImageView? {
        val currentCard = card ?: return null
        val currentHeader = header ?: return null
        if (depth > 3) return null
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child.visibility != View.VISIBLE) continue
            if (child is ImageView &&
                fits(currentCard.width, currentCard.height, currentHeader.bottom, child.width, child.height) &&
                child.drawable != null
            ) return child
            if (child is ViewGroup) {
                val found = bookImage(child, depth + 1)
                if (found != null) return found
            }
        }
        return null
    }

    private fun currentImage(): ImageView? {
        val currentCard = card ?: return null
        val currentHeader = header ?: return null
        if (single) {
            val c = cover
            if (c == null && currentHeader.top == 0 && anchor.isShown) {
                val cached = cachedBookCover
                if (cached != null && cached.isAttachedToWindow && cached.isShown && cached.drawable != null &&
                    fits(currentCard.width, currentCard.height, currentHeader.bottom, cached.width, cached.height)
                ) {
                    return cached
                }
                val found = bookImage(anchor, 0)
                cachedBookCover = found
                return found
            }
            return if (c != null && c.parent === currentHeader && c.isShown &&
                c.left == 0 && c.top == 0 && currentHeader.top == 0 &&
                fits(currentCard.width, currentCard.height, currentHeader.bottom, c.width, c.height) &&
                c.drawable != null
            ) c else null
        }
        backdropColor = null
        for (i in 0 until anchor.childCount) {
            val page = anchor.getChildAt(i) as? FrameLayout ?: continue
            if (page.visibility != View.VISIBLE || !centered(page.x, page.width, anchor.width)) continue
            for (j in 0 until page.childCount) {
                val image = page.getChildAt(j)
                if (image is ImageView && image.isShown &&
                    fits(currentCard.width, currentCard.height, currentHeader.bottom, image.width, image.height) &&
                    image.drawable != null
                ) return image
            }
            // Stacked multi-book recommendation card: fall back to the largest visible front SimpleBookCover.
            var bestCover: ImageView? = null
            var bestArea = 0
            var pageBackdrop: Int? = null
            for (j in 0 until page.childCount) {
                val child = page.getChildAt(j)
                if (pageBackdrop == null && child.javaClass == View::class.java && child.isShown &&
                    child.width >= currentCard.width - 2 && child.height >= currentHeader.bottom - 2
                ) {
                    val bg = child.background
                    if (bg is ColorDrawable && Color.alpha(bg.color) > 0) pageBackdrop = bg.color
                }
                if (child is ViewGroup && child.isShown && SIMPLE_BOOK_COVER == child.javaClass.name) {
                    val candidate = stackedImage(child, currentCard.width, currentCard.height, currentHeader.bottom, 0)
                        ?: continue
                    val area = candidate.width * candidate.height
                    if (area > bestArea) {
                        bestArea = area
                        bestCover = candidate
                    }
                }
            }
            if (bestCover != null) {
                backdropColor = pageBackdrop
                return bestCover
            }
        }
        return null
    }

    private fun stackedImage(group: ViewGroup, cardW: Int, cardH: Int, top: Int, depth: Int): ImageView? {
        if (depth > 2) return null
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child.visibility != View.VISIBLE) continue
            if (child is ImageView && child.drawable != null &&
                stackedCoverFits(cardW, cardH, top, child.width, child.height)
            ) return child
            if (child is ViewGroup) {
                val found = stackedImage(child, cardW, cardH, top, depth + 1)
                if (found != null) return found
            }
        }
        return null
    }

    private fun currentPoster(): FrameLayout? {
        if (!single || cover == null) return null
        val currentCard = card ?: return null
        val currentHeader = header ?: return null
        val p = posterContainer ?: return null
        if (p.parent !== currentHeader || !p.isShown || !p.isLaidOut || p.left != 0 || p.top != 0 || currentHeader.top != 0) {
            return null
        }
        if (!fits(currentCard.width, currentCard.height, currentHeader.bottom, p.width, p.height)) return null
        var hasFullChild = false
        for (i in 0 until p.childCount) {
            val child = p.getChildAt(i)
            if (child.isShown && child.isLaidOut &&
                posterChildFits(p.width, p.height, child.width, child.height, child.javaClass.name, child is ImageView)
            ) {
                hasFullChild = true
                break
            }
        }
        return if (hasFullChild) p else null
    }

    override fun onPreDraw(): Boolean {
        if (inPosterDraw) return true
        val currentCard = card ?: return true
        val currentHeader = header ?: return true
        if (Build.VERSION.SDK_INT < 31 || !currentCard.isAttachedToWindow) return true
        try {
            val g = GlobalGlassSurfaces.instance()
            if (glass != null && currentCard.background !== glass) restore()
            val ownerShown = if (single && cover != null) currentCard.isShown else anchor.isShown
            val canDraw = g != null && ownerShown && currentHeader.isShown &&
                currentHeader.isHardwareAccelerated && currentCard.width > 0 && currentCard.height > 0 && g.cardText()
            val image = if (canDraw) currentImage() else null
            val poster = if (canDraw && image == null) currentPoster() else null
            if (image == null && poster == null) {
                restore()
            } else {
                if (glass == null && currentCard.background != null) {
                    val created = Glass(currentCard.background)
                    glass = created
                    currentCard.background = created
                }
                val currentGlass = glass ?: return true
                if (image != null) {
                    cancelPosterRefresh()
                    currentGlass.update(currentCard, image, backdropColor, currentCard.width, currentHeader.bottom, currentCard.height)
                } else if (poster != null) {
                    inPosterDraw = true
                    val needsSettle = try {
                        currentGlass.updatePoster(currentCard, poster, currentCard.width, currentHeader.bottom, currentCard.height)
                    } finally {
                        inPosterDraw = false
                    }
                    if (needsSettle && posterRefresh == null) {
                        val targetKey = currentGlass.pendingPosterKey
                        val task = Runnable {
                            posterRefresh = null
                            val c = card ?: return@Runnable
                            if (!c.isAttachedToWindow) return@Runnable
                            glass?.markPosterSettled(targetKey)
                            c.invalidate()
                        }
                        posterRefresh = task
                        currentCard.postDelayed(task, 220L)
                    }
                }
            }
        } catch (failure: RuntimeException) {
            restore()
            GlobalGlassSurfaces.instance()?.logIssue("post glass ${failure.javaClass.simpleName}")
        }
        return true
    }

    private class Glass(original: Drawable) : DrawableWrapper(original) {
        val layer: RenderNode? = if (Build.VERSION.SDK_INT >= 31) RenderNode("PulpPostImage") else null
        private val tint = Paint()
        private val clip = Path()
        private val area = RectF()
        private val radii = FloatArray(8)
        private var source: ImageView? = null
        private var posterSource: FrameLayout? = null
        private var image: Drawable? = null
        private var top = 0
        private var width = 0
        private var height = 0
        private var rw = 0
        private var rh = 0
        private var cachedDensity = 0f
        private var cachedBackdrop: Int? = null
        private var cachedContentKey = 0L
        private var settledPosterKey = 0L
        var pendingPosterKey = 0L
            private set
        private var dark = false
        private val scratchBounds = Rect()

        fun markPosterSettled(key: Long) {
            if (key == pendingPosterKey) {
                settledPosterKey = key
                // Force one final resample after async Compose poster render finishes.
                cachedContentKey = 0L
            }
        }

        private fun prepareLayer(view: View, w: Int, h: Int, split: Int, night: Boolean): Pair<Int, Int> {
            val node = layer ?: return 1 to 1
            val density = if (cachedDensity > 0f) cachedDensity else view.resources.displayMetrics.density.also { cachedDensity = it }
            val x = maxOf(1, (w * 0.25f).roundToInt())
            val y = maxOf(1, (h * 0.25f).roundToInt())
            if (rw != x || rh != y) {
                node.setPosition(0, 0, x, y)
                node.setRenderEffect(RenderEffect.createBlurEffect(5.5f * density, 5.5f * density, Shader.TileMode.CLAMP))
            }
            if (top != split || width != w || height != h || dark != night) {
                val r = 8f * density
                area.set(0f, 0f, w.toFloat(), h.toFloat())
                radii[4] = r
                radii[5] = r
                radii[6] = r
                radii[7] = r
                clip.reset()
                clip.addRoundRect(area, radii, Path.Direction.CW)
                tint.shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    if (night) 0xAC1E2026.toInt() else 0x78FFFFFF,
                    if (night) 0xBC1E2026.toInt() else 0x98FFFFFF.toInt(),
                    Shader.TileMode.CLAMP
                )
            }
            return x to y
        }

        fun updatePoster(card: View, poster: FrameLayout, cardWidth: Int, split: Int, bottom: Int): Boolean {
            val node = layer ?: return false
            if (Build.VERSION.SDK_INT < 31) return false
            val w = cardWidth
            val h = bottom - split
            if (w <= 0 || h <= 0 || poster.width <= 0 || poster.height <= 0) return false
            val base = drawable
            val night = if (base is ColorDrawable) Color.red(base.color) < 128 else HostTheme.isNight(poster)
            val key = readPosterKey(poster)
            if (posterSource === poster && cachedContentKey == key &&
                top == split && width == w && height == h && dark == night && node.hasDisplayList()
            ) {
                return settledPosterKey != key
            }
            val (x, y) = prepareLayer(poster, w, h, split, night)
            val c = node.beginRecording(x, y)
            try {
                c.scale(x / poster.width.toFloat(), y / (poster.height * 0.35f))
                c.translate(0f, -poster.height * 0.65f)
                poster.draw(c)
            } finally {
                node.endRecording()
            }
            top = split
            width = w
            height = h
            dark = night
            cachedBackdrop = null
            cachedContentKey = key
            pendingPosterKey = key
            source = null
            image = null
            posterSource = poster
            rw = x
            rh = y
            invalidateSelf()
            card.invalidate()
            return settledPosterKey != key
        }

        fun update(card: View, view: ImageView, backdrop: Int?, cardWidth: Int, split: Int, bottom: Int) {
            val node = layer ?: return
            if (Build.VERSION.SDK_INT < 31) return
            val next = view.drawable ?: return
            val w = cardWidth
            val h = bottom - split
            if (w <= 0 || h <= 0 || view.width <= 0 || view.height <= 0) return
            val base = drawable
            val night = if (base is ColorDrawable) {
                Color.red(base.color) < 128
            } else {
                HostTheme.isNight(view)
            }
            val state = readDrawableState(view, next, scratchBounds)
            if (canReuseCache(
                    sameView = source === view,
                    sameDrawable = image === next,
                    sameContentKey = cachedContentKey == state.key,
                    dirty = view.isDirty,
                    fading = state.fading,
                    boundsEmpty = state.boundsEmpty,
                    sameBackdrop = cachedBackdrop == backdrop,
                    sameGeometry = top == split && width == w && height == h,
                    sameTheme = dark == night,
                    hasDisplayList = node.hasDisplayList()
                )
            ) return
            val density = if (cachedDensity > 0f) cachedDensity else view.resources.displayMetrics.density.also { cachedDensity = it }
            val x = maxOf(1, (w * 0.25f).roundToInt())
            val y = maxOf(1, (h * 0.25f).roundToInt())
            if (rw != x || rh != y) {
                node.setPosition(0, 0, x, y)
                node.setRenderEffect(RenderEffect.createBlurEffect(5.5f * density, 5.5f * density, Shader.TileMode.CLAMP))
            }
            // Record only the lower 35% of this page's image. Never sample a title, avatar or neighboring tile.
            val c = node.beginRecording(x, y)
            try {
                if (backdrop != null) c.drawColor(backdrop)
                c.scale(x / view.width.toFloat(), y / (view.height * 0.35f))
                c.translate(0f, -view.height * 0.65f)
                c.concat(view.imageMatrix)
                next.draw(c)
            } finally {
                node.endRecording()
            }
            if (top != split || width != w || height != h || dark != night) {
                val r = 8f * density
                area.set(0f, 0f, w.toFloat(), h.toFloat())
                radii[4] = r
                radii[5] = r
                radii[6] = r
                radii[7] = r
                clip.reset()
                clip.addRoundRect(area, radii, Path.Direction.CW)
                tint.shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    if (night) 0xAC1E2026.toInt() else 0x78FFFFFF,
                    if (night) 0xBC1E2026.toInt() else 0x98FFFFFF.toInt(),
                    Shader.TileMode.CLAMP
                )
            }
            top = split
            width = w
            height = h
            dark = night
            cachedBackdrop = backdrop
            cachedContentKey = state.key
            source = view
            image = next
            posterSource = null
            settledPosterKey = 0L
            pendingPosterKey = 0L
            rw = x
            rh = y
            invalidateSelf()
            card.invalidate()
        }

        override fun draw(canvas: Canvas) {
            super.draw(canvas)
            val node = layer ?: return
            if (Build.VERSION.SDK_INT < 31 || !canvas.isHardwareAccelerated || !node.hasDisplayList() || width <= 0) return
            val saved = canvas.save()
            try {
                canvas.translate(0f, top.toFloat())
                canvas.clipPath(clip)
                val scaled = canvas.save()
                canvas.scale(width / rw.toFloat(), height / rh.toFloat())
                canvas.drawRenderNode(node)
                canvas.restoreToCount(scaled)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), tint)
            } finally {
                canvas.restoreToCount(saved)
            }
        }
    }

    companion object {
        private const val BOOK_COVER = "com.dragon.read.widget.bookcover.InfiniteBigBookCover"
        private const val SIMPLE_BOOK_COVER = "com.dragon.read.widget.bookcover.SimpleBookCover"
        private const val COVER_TAG = "com.dragon.read.widget.bookcover.StaggeredTagView"
        private const val CONSTRAINT = "androidx.constraintlayout.widget.ConstraintLayout"
        private const val PAGER = "com.dragon.read.social.ui.ec.NonTouchRecyclerView"
        private const val AUTHOR = "com.dragon.read.feed.bookmall.widget.NameWithQualityLayout"
        private const val LIST = "com.dragon.read.widget.nestedrecycler.ChildRecyclerView"
        private const val CARD = "com.bytedance.article.common.impression.ImpressionConstraintLayout"
        private const val COMPOSE_VIEW_HOLDER = "androidx.compose.ui.viewinterop.AndroidViewHolder"
        private const val COMPOSE_OWNER = "androidx.compose.ui.platform.AndroidComposeView"
        private val RECYCLER_CACHE: MutableMap<Class<*>, Boolean> = Collections.synchronizedMap(WeakHashMap())
        private val HOLDER_CACHE: MutableMap<Class<*>, Boolean> = Collections.synchronizedMap(WeakHashMap())
        private val HIERARCHY_GETTER_CACHE: MutableMap<Class<*>, Method?> = Collections.synchronizedMap(WeakHashMap())
        private val MISSING_METHOD: Method = Any::class.java.getMethod("toString")
        private val FORWARDING_CURRENT_CACHE: MutableMap<Class<*>, Method?> = Collections.synchronizedMap(WeakHashMap())
        @Volatile private var composeOwnerName: String? = null
        @Volatile private var frescoFieldsReady = false
        private var actualWrapperField: Field? = null
        private var emptyActualField: Field? = null
        private var fadeField: Field? = null
        private var fadeLayerField: Field? = null
        private var fadeAlphasField: Field? = null
        private var fadeLayerOnField: Field? = null
        private var fadeStateField: Field? = null

        private class DrawableState(val key: Long, val fading: Boolean, val boundsEmpty: Boolean)

        private fun mix(hash: Long, value: Long): Long = (hash * 1099511628211L) xor value

        private fun ensureFrescoFields(hierarchy: Any) {
            if (frescoFieldsReady) return
            synchronized(this) {
                if (frescoFieldsReady) return
                try {
                    val hCls = hierarchy.javaClass
                    actualWrapperField = findField(hCls, "mActualImageWrapper")
                    emptyActualField = findField(hCls, "mEmptyActualImageDrawable")
                    fadeField = findField(hCls, "mFadeDrawable")?.also { ff ->
                        val fCls = ff.type
                        fadeLayerField = findField(fCls, "mActualImageLayer")
                        fadeAlphasField = findField(fCls, "mAlphas")
                        fadeLayerOnField = findField(fCls, "mIsLayerOn")
                        fadeStateField = findField(fCls, "mTransitionState")
                    }
                } catch (_: Throwable) {
                }
                frescoFieldsReady = true
            }
        }

        private fun findField(type: Class<*>, name: String): Field? {
            var cur: Class<*>? = type
            while (cur != null) {
                try {
                    return cur.getDeclaredField(name).apply { isAccessible = true }
                } catch (_: NoSuchFieldException) {
                    cur = cur.superclass
                }
            }
            return null
        }

        private fun hierarchyOf(view: ImageView): Any? {
            val cls = view.javaClass
            val cached = HIERARCHY_GETTER_CACHE[cls]
            val method = if (cached != null) {
                if (cached === MISSING_METHOD) null else cached
            } else {
                val found = try {
                    cls.getMethod("getHierarchy")
                } catch (_: Throwable) {
                    null
                }
                HIERARCHY_GETTER_CACHE[cls] = found ?: MISSING_METHOD
                found
            }
            return try {
                method?.invoke(view)
            } catch (_: Throwable) {
                null
            }
        }

        private fun unwrapLeaf(start: Drawable): Drawable {
            var cur = start
            var depth = 0
            while (depth < 8) {
                val next: Drawable? = when (cur) {
                    is DrawableWrapper -> cur.drawable
                    is LayerDrawable -> if (cur.numberOfLayers > 0) cur.getDrawable(cur.numberOfLayers - 1) else null
                    else -> {
                        val cls = cur.javaClass
                        val cached = FORWARDING_CURRENT_CACHE[cls]
                        val getter = if (cached != null) {
                            if (cached === MISSING_METHOD) null else cached
                        } else {
                            val found = try {
                                if (cls.name.startsWith("com.facebook.drawee.drawable.")) {
                                    cls.getMethod("getCurrent")
                                } else null
                            } catch (_: Throwable) {
                                null
                            }
                            FORWARDING_CURRENT_CACHE[cls] = found ?: MISSING_METHOD
                            found
                        }
                        try {
                            val candidate = getter?.invoke(cur) as? Drawable
                            if (candidate === cur) null else candidate
                        } catch (_: Throwable) {
                            null
                        }
                    }
                }
                if (next == null || next === cur) return cur
                cur = next
                depth++
            }
            return cur
        }

        private fun hashDrawable(hashStart: Long, d: Drawable): Long {
            var h = mix(hashStart, System.identityHashCode(d).toLong())
            h = mix(h, d.alpha.toLong())
            val leaf = unwrapLeaf(d)
            h = mix(h, System.identityHashCode(leaf).toLong())
            h = mix(h, leaf.alpha.toLong())
            if (leaf is BitmapDrawable) {
                val bmp = leaf.bitmap
                h = if (bmp != null && !bmp.isRecycled) {
                    mix(mix(h, System.identityHashCode(bmp).toLong()), bmp.generationId.toLong())
                } else {
                    mix(h, -1L)
                }
            }
            return h
        }

        private fun readDrawableState(view: ImageView, root: Drawable, bounds: Rect): DrawableState {
            root.copyBounds(bounds)
            val boundsEmpty = bounds.width() <= 0 || bounds.height() <= 0
            var h = -3750763034362895579L
            h = mix(h, bounds.left.toLong())
            h = mix(h, bounds.top.toLong())
            h = mix(h, bounds.right.toLong())
            h = mix(h, bounds.bottom.toLong())
            val matrix = view.imageMatrix
            if (matrix != null && !matrix.isIdentity) h = mix(h, matrix.hashCode().toLong())
            h = hashDrawable(h, root)
            var fading = false
            val hierarchy = hierarchyOf(view)
            if (hierarchy != null) {
                ensureFrescoFields(hierarchy)
                try {
                    val empty = emptyActualField?.get(hierarchy) as? Drawable
                    val wrapper = actualWrapperField?.get(hierarchy) as? Drawable
                    if (wrapper != null) {
                        val leaf = unwrapLeaf(wrapper)
                        h = hashDrawable(h, wrapper)
                        h = mix(h, if (leaf === empty) 1L else 2L)
                    }
                    val fade = fadeField?.get(hierarchy)
                    if (fade != null) {
                        val state = (fadeStateField?.get(fade) as? Int) ?: 2
                        if (state == 0 || state == 1) fading = true
                        h = mix(h, state.toLong())
                        val idx = (fadeLayerField?.get(fade) as? Int) ?: -1
                        val alphas = fadeAlphasField?.get(fade) as? IntArray
                        val ons = fadeLayerOnField?.get(fade) as? BooleanArray
                        if (idx >= 0 && alphas != null && idx < alphas.size) {
                            h = mix(h, alphas[idx].toLong())
                        }
                        if (idx >= 0 && ons != null && idx < ons.size) {
                            h = mix(h, if (ons[idx]) 1L else 0L)
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            return DrawableState(h, fading, boundsEmpty)
        }

        @JvmStatic
        fun canReuseCache(
            sameView: Boolean,
            sameDrawable: Boolean,
            sameContentKey: Boolean,
            dirty: Boolean,
            fading: Boolean,
            boundsEmpty: Boolean,
            sameBackdrop: Boolean,
            sameGeometry: Boolean,
            sameTheme: Boolean,
            hasDisplayList: Boolean
        ): Boolean = sameView && sameDrawable && sameContentKey && !dirty && !fading && !boundsEmpty &&
            sameBackdrop && sameGeometry && sameTheme && hasDisplayList

        @JvmStatic
        @Throws(Exception::class)
        fun install(module: XposedModule, loader: ClassLoader?) {
            observe(module, loader, PAGER, false)
        }

        @JvmStatic
        @Throws(Exception::class)
        fun installActivityCards(module: XposedModule, loader: ClassLoader?) {
            observe(module, loader, COVER_TAG, true)
        }

        @JvmStatic
        @Throws(Exception::class)
        fun installBookCards(module: XposedModule, loader: ClassLoader?) {
            observe(module, loader, BOOK_COVER, true)
        }

        @Throws(Exception::class)
        private fun observe(module: XposedModule, loader: ClassLoader?, type: String, single: Boolean) {
            val observed = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<View, Boolean>()))
            for (ctor in HostSymbols.type(type, loader).declaredConstructors) {
                module.hook(ctor).intercept { chain ->
                    val result = chain.proceed()
                    val anchor = chain.thisObject
                    if (anchor is ViewGroup && observed.add(anchor)) {
                        anchor.addOnAttachStateChangeListener(PostCardGlass(anchor, single))
                    }
                    result
                }
            }
        }

        // The official activity tile uses a single cover, not the image-post pager.
        // Match the direct siblings in the feed layout, never the title or a global view id.
        @JvmStatic
        fun activityShape(
            header: String?,
            root: String?,
            image: String?,
            title: String?,
            tags: String?,
            footer: Boolean,
            listItem: Boolean
        ): Boolean = listItem && footer && CONSTRAINT == header && CONSTRAINT == root &&
            image == "com.facebook.drawee.view.SimpleDraweeView" &&
            title == "com.dragon.read.base.basescale.ScaleTextView" &&
            tags == "com.dragon.read.widget.tag.CommonTagLayout"

        @JvmStatic
        fun videoShape(
            header: String?,
            root: String?,
            image: String?,
            title: String?,
            author: String?,
            listItem: Boolean
        ): Boolean = listItem && "android.widget.FrameLayout" == header && CARD == root &&
            image == "com.facebook.drawee.view.SimpleDraweeView" &&
            (title == "com.dragon.read.base.basescale.ScaleTextView" ||
                title == "com.dragon.read.base.basescale.ScaleBDTextView") &&
            AUTHOR == author

        @JvmStatic
        fun bookShape(
            header: String?,
            root: String?,
            title: String?,
            tags: String?,
            listItem: Boolean
        ): Boolean = listItem && CONSTRAINT == header && CARD == root &&
            (title == "com.dragon.read.base.basescale.ScaleTextView" ||
                title == "com.dragon.read.base.basescale.ScaleBDTextView") &&
            (tags == "com.dragon.read.widget.tag.CommonTagLayout" ||
                tags == "com.dragon.read.widget.tag.RecommendTagLayout")

        @JvmStatic
        fun feedHostAllowed(
            exactList: Boolean,
            recycler: Boolean,
            composeHolder: Boolean,
            composeAncestor: Boolean,
            single: Boolean
        ): Boolean = if (single) recycler || (composeHolder && composeAncestor)
        else exactList || (composeHolder && composeAncestor)

        private fun isFeedContainer(view: View, single: Boolean): Boolean {
            val exactList = LIST == view.javaClass.name
            val recycler = single && isRecyclerView(view)
            var composeHolder = isComposeHost(view)
            if (!composeHolder && view.javaClass == FrameLayout::class.java) {
                val wrapper = view.parent
                if (wrapper is View) composeHolder = isComposeHost(wrapper)
            }
            return feedHostAllowed(exactList, recycler, composeHolder, composeHolder, single)
        }

        private fun isRecyclerView(view: View): Boolean {
            val cls = view.javaClass
            RECYCLER_CACHE[cls]?.let { return it }
            var match = false
            var type: Class<*>? = cls
            while (type != null) {
                if (type.name == "androidx.recyclerview.widget.RecyclerView") {
                    match = true
                    break
                }
                type = type.superclass
            }
            RECYCLER_CACHE[cls] = match
            return match
        }

        private fun isAndroidViewHolder(view: View): Boolean {
            val cls = view.javaClass
            HOLDER_CACHE[cls]?.let { return it }
            var match = false
            var type: Class<*>? = cls
            while (type != null) {
                if (COMPOSE_VIEW_HOLDER == type.name) {
                    match = true
                    break
                }
                type = type.superclass
            }
            HOLDER_CACHE[cls] = match
            return match
        }

        private fun hasComposeAncestor(view: View): Boolean {
            val composeName = composeOwnerName ?: HostSymbols.name(COMPOSE_OWNER).also { composeOwnerName = it }
            var parent = view.parent
            var depth = 0
            while (depth < 4 && parent != null) {
                if (parent.javaClass.name == composeName) return true
                parent = parent.parent
                depth++
            }
            return false
        }

        private fun isComposeHost(view: View): Boolean = isAndroidViewHolder(view) && hasComposeAncestor(view)

        @JvmStatic
        fun fits(width: Int, height: Int, top: Int, imageWidth: Int, imageHeight: Int): Boolean =
            width > 0 && imageWidth > 0 && imageHeight > 0 && top > 0 && top < height &&
                abs(imageWidth - width) <= 2 && abs(imageHeight - top) <= 2

        @JvmStatic
        fun stackedCoverFits(width: Int, height: Int, top: Int, imageWidth: Int, imageHeight: Int): Boolean =
            width > 0 && imageWidth > 0 && imageHeight > 0 && top > 0 && top < height &&
                imageWidth >= width * 0.45f && imageHeight >= top * 0.45f

        @JvmStatic
        fun posterChildFits(
            posterWidth: Int,
            posterHeight: Int,
            childWidth: Int,
            childHeight: Int,
            childClass: String?,
            isImage: Boolean
        ): Boolean = posterWidth > 0 && posterHeight > 0 &&
            abs(childWidth - posterWidth) <= 2 && abs(childHeight - posterHeight) <= 2 &&
            (isImage || childClass == "androidx.compose.ui.platform.ComposeView")

        private fun readPosterKey(poster: FrameLayout): Long {
            var h = -3750763034362895579L
            h = mix(h, System.identityHashCode(poster).toLong())
            h = mix(h, poster.width.toLong())
            h = mix(h, poster.height.toLong())
            h = mix(h, poster.childCount.toLong())
            for (i in 0 until poster.childCount) {
                val child = poster.getChildAt(i)
                h = mix(h, System.identityHashCode(child).toLong())
                h = mix(h, child.visibility.toLong())
                h = mix(h, child.width.toLong())
                h = mix(h, child.height.toLong())
                if (child is ViewGroup && child.childCount > 0) {
                    val inner = child.getChildAt(0)
                    h = mix(h, System.identityHashCode(inner).toLong())
                    h = mix(h, inner.width.toLong())
                    h = mix(h, inner.height.toLong())
                }
            }
            return h
        }

        // A neighboring page can be attached before the visible one has left the carousel.
        @JvmStatic
        fun centered(left: Float, width: Int, viewport: Int): Boolean =
            viewport > 0 && width > 0 && abs(width - viewport) <= 2 &&
                left <= viewport * 0.5f && left + width > viewport * 0.5f
    }
}

package io.github.mianxyz.fanqiecustomizer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedModule
import java.lang.ref.Reference
import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * Glass blur for KMP Compose "书荒广场" 3-row book-list cards inside shared AndroidComposeView hosts
 * (e.g. `KmpFanqieMineFragment` on CN 7.5.1.17), where cards do not have the standalone
 * `ComposeView/f5y/e5u` wrapper observed by [SquareGlassHooks].
 *
 * Observed 7.5.1.17 DSL shape:
 * `100[100[1:img,100[2,2]], 100[1:img,100[2,2]], 100[1:img,100[2,2]], 100:bg[2,1:img]]`.
 */
class KmpMineSquareGlass internal constructor(
    private val module: XposedModule,
    private val loader: ClassLoader?
) {
    private val cards = IdentityWeakMap<SquareCard>()
    private val painterSlots = IdentityWeakMap<SlotRef>()
    private val activeSlot = ThreadLocal<SlotRef>()
    private val drawingOwner = ThreadLocal<View>()
    private val standaloneOwners: MutableMap<View, Boolean> = Collections.synchronizedMap(WeakHashMap())

    // Cached reflection handles resolved once during install() to keep draw/capture allocation-free.
    private var cModifier: Class<*>? = null
    private var cDraw: Class<*>? = null
    private var fModCompanion: Field? = null
    private var fDpDrawable: Field? = null
    private var fBpImage: Field? = null
    private var mModThen: Method? = null
    private var mDefaultThen: Method? = null
    private var mF1Invoke: Method? = null
    private var mF2Invoke: Method? = null
    private var mStateGet: Method? = null
    private var mStateSet: Method? = null
    private var mScopeSize: Method? = null
    private var mScopeContext: Method? = null
    private var mContextCanvas: Method? = null
    private var mNativeCanvas: Method? = null
    private var mContent: Method? = null
    private var mDensity: Method? = null
    private var mImgToBitmap: Method? = null
    private var sDrawMethod: String? = null
    private var sDrawablePainterName: String? = null
    private var sBitmapPainterName: String? = null
    private var sStaggeredTagName: String? = null
    private var fNodeType: Field? = null
    private var fNodeBg: Field? = null
    private var fNodeChildren: Field? = null
    private var fNodeImg: Field? = null
    private val sModMethods = arrayOfNulls<String>(MODIFIER_CANONICAL.size)
    @Volatile private var modCompanion: Any? = null

    private fun enabled(): Boolean {
        val g = GlobalGlassSurfaces.instance()
        return Build.VERSION.SDK_INT >= 31 && g != null && g.cardText()
    }

    fun install() {
        if (Build.VERSION.SDK_INT < 31) return
        try {
            if (!HostSymbols.requireCapability(
                    "KmpMineSquareGlass",
                    arrayOf(
                        "androidx.compose.runtime.MutableState",
                        "androidx.compose.runtime.SnapshotMutationPolicy",
                        "androidx.compose.runtime.SnapshotStateKt",
                        "androidx.compose.runtime.State",
                        "androidx.compose.ui.Modifier",
                        "androidx.compose.ui.Modifier$-CC",
                        "androidx.compose.ui.draw.i",
                        "androidx.compose.ui.graphics.c",
                        "androidx.compose.ui.graphics.g0",
                        "androidx.compose.ui.graphics.n0",
                        "androidx.compose.ui.graphics.painter.Painter",
                        "androidx.compose.ui.platform.AndroidComposeView",
                        "com.bytedance.kmp.image.painter.DrawablePainter",
                        "com.dragon.read.kmp.compose.common.uicontext.color.Theme",
                        "com.dragon.read.kmp.dsl.config.d",
                        "com.dragon.read.kmp.dsl.element.DynamicLoadImageKt",
                        "com.dragon.read.kmp.dsl.tool.f",
                        "f0.a\$b", "f0.d", "f0.h",
                        "kotlin.jvm.functions.Function1",
                        "kotlin.jvm.functions.Function2",
                        "uv5.b", "aq6.s"
                    ),
                    arrayOf(
                        "androidx.compose.runtime.MutableState#setValue(Ljava/lang/Object;)V",
                        "androidx.compose.runtime.State#getValue()Ljava/lang/Object;",
                        "androidx.compose.ui.Modifier#then(Landroidx/compose/ui/Modifier;)Landroidx/compose/ui/Modifier;",
                        "androidx.compose.ui.draw.i#s(Lf0/d;)V",
                        "androidx.compose.ui.graphics.c#a(Landroidx/compose/ui/graphics/g0;)Landroid/graphics/Canvas;",
                        "androidx.compose.ui.graphics.painter.Painter#f(Lf0/h;JFLandroidx/compose/ui/graphics/n0;)V",
                        "androidx.compose.ui.platform.AndroidComposeView#dispatchDraw(Landroid/graphics/Canvas;)V",
                        "com.bytedance.kmp.image.painter.DrawablePainter#j(Lf0/h;)V",
                        "com.dragon.read.kmp.dsl.config.d#e(Landroidx/compose/ui/Modifier;Laq6/s;Luv5/b;Lcom/dragon/read/kmp/dsl/tool/f;Lcom/dragon/read/kmp/compose/common/uicontext/color/Theme;Landroidx/compose/runtime/Composer;I)Landroidx/compose/ui/Modifier;",
                        "com.dragon.read.kmp.dsl.element.DynamicLoadImageKt#a(Landroidx/compose/ui/Modifier;Laq6/s;Luv5/b;Lcom/dragon/read/kmp/dsl/tool/f;Landroidx/compose/runtime/Composer;I)V",
                        "f0.a\$b#a()Landroidx/compose/ui/graphics/g0;",
                        "f0.h#U0()Lf0/a\$b;",
                        "f0.h#c()J",
                        "kotlin.jvm.functions.Function1#invoke(Ljava/lang/Object;)Ljava/lang/Object;",
                        "kotlin.jvm.functions.Function2#invoke(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"
                    ),
                    arrayOf(
                        "aq6.s#b:Ljava/lang/Integer;",
                        "aq6.s#c:Laq6/d;",
                        "aq6.s#e:Ljava/util/List;",
                        "aq6.s#f:Laq6/g0;",
                        "com.bytedance.kmp.image.painter.DrawablePainter#f:Landroid/graphics/drawable/Drawable;"
                    ),
                    emptyArray()
                )
            ) return

            val modCls = cls("androidx.compose.ui.Modifier")
            val drawCls = cls("androidx.compose.ui.draw.i")
            cModifier = modCls
            cDraw = drawCls
            val f1 = cls("kotlin.jvm.functions.Function1")
            val f2 = cls("kotlin.jvm.functions.Function2")
            fModCompanion = publicField("androidx.compose.ui.Modifier", "Companion").also {
                modCompanion = it.get(null)
            }
            mModThen = publicMethod("androidx.compose.ui.Modifier", "then", modCls)
            mDefaultThen = method("androidx.compose.ui.Modifier$-CC", "\$default\$then", modCls, modCls)
            mF1Invoke = f1.getMethod(HostSymbols.publicMethodName(f1, "invoke", Any::class.java), Any::class.java)
            mF2Invoke = f2.getMethod(
                HostSymbols.publicMethodName(f2, "invoke", Any::class.java, Any::class.java),
                Any::class.java, Any::class.java
            )
            mStateGet = publicMethod("androidx.compose.runtime.State", "getValue")
            mStateSet = publicMethod("androidx.compose.runtime.MutableState", "setValue", Any::class.java)
            mScopeSize = publicMethod("f0.h", "c")
            mScopeContext = publicMethod("f0.h", "U0")
            mContextCanvas = publicMethod("f0.a\$b", "a")
            mNativeCanvas = publicMethod("androidx.compose.ui.graphics.c", "a", cls("androidx.compose.ui.graphics.g0"))
            mContent = publicMethod("f0.d", "A1")
            try {
                mDensity = method("e1.e", "getDensity")
            } catch (_: Throwable) {
            }
            try {
                val nodeCls = cls("aq6.s")
                fNodeType = nodeCls.getDeclaredField(HostSymbols.fieldName(nodeCls, "b")).apply { isAccessible = true }
                fNodeBg = nodeCls.getDeclaredField(HostSymbols.fieldName(nodeCls, "c")).apply { isAccessible = true }
                fNodeChildren = nodeCls.getDeclaredField(HostSymbols.fieldName(nodeCls, "e")).apply { isAccessible = true }
                fNodeImg = nodeCls.getDeclaredField(HostSymbols.fieldName(nodeCls, "f")).apply { isAccessible = true }
            } catch (_: Throwable) {
            }
            val dpCls = cls("com.bytedance.kmp.image.painter.DrawablePainter")
            fDpDrawable = dpCls.getDeclaredField(HostSymbols.fieldName(dpCls, "f")).apply { isAccessible = true }
            try {
                val bp = cls("androidx.compose.ui.graphics.painter.a")
                fBpImage = bp.getDeclaredField(HostSymbols.fieldName(bp, "f")).apply { isAccessible = true }
                mImgToBitmap = method("androidx.compose.ui.graphics.j", "a", cls("androidx.compose.ui.graphics.g1"))
            } catch (_: Throwable) {
            }
            sDrawMethod = HostSymbols.methodName(drawCls, "s")
            for (i in MODIFIER_CANONICAL.indices) {
                sModMethods[i] = HostSymbols.methodName(modCls, MODIFIER_CANONICAL[i])
            }
            sDrawablePainterName = HostSymbols.name("com.bytedance.kmp.image.painter.DrawablePainter")
            sBitmapPainterName = HostSymbols.name("androidx.compose.ui.graphics.painter.a")
            sStaggeredTagName = HostSymbols.name("com.dragon.read.widget.bookcover.StaggeredTagView")

            val composeView = cls("androidx.compose.ui.platform.AndroidComposeView")
            val dispatch = composeView.getDeclaredMethod(HostSymbols.methodName(composeView, "dispatchDraw"), Canvas::class.java)
            dispatch.isAccessible = true
            module.hook(dispatch).intercept { chain ->
                val v = chain.thisObject as View
                val prev = drawingOwner.get()
                drawingOwner.set(v)
                try {
                    chain.proceed()
                } finally {
                    if (prev == null) drawingOwner.remove() else drawingOwner.set(prev)
                }
            }

            val configD = cls("com.dragon.read.kmp.dsl.config.d")
            val configE = configD.getDeclaredMethod(
                HostSymbols.methodName(configD, "e"),
                modCls, cls("aq6.s"), cls("uv5.b"),
                cls("com.dragon.read.kmp.dsl.tool.f"),
                cls("com.dragon.read.kmp.compose.common.uicontext.color.Theme"),
                cls("androidx.compose.runtime.Composer"), Int::class.javaPrimitiveType
            )
            configE.isAccessible = true
            module.hook(configE).intercept { chain ->
                val result = chain.proceed()
                if (!enabled()) return@intercept result
                val node = chain.getArg(1)
                val data = chain.getArg(2)
                val tool = chain.getArg(3)
                try {
                    val card = bindIfSquare(node, data, tool)
                    if (card != null) {
                        val empty = modCompanion ?: fModCompanion!!.get(null).also { modCompanion = it }
                        val front = appendDraw(empty, card.drawAction)
                        return@intercept mModThen!!.invoke(front, result)
                    }
                } catch (_: Throwable) {
                }
                result
            }

            val loadImg = cls("com.dragon.read.kmp.dsl.element.DynamicLoadImageKt")
            val imgA = loadImg.getDeclaredMethod(
                HostSymbols.methodName(loadImg, "a"),
                modCls, cls("aq6.s"), cls("uv5.b"),
                cls("com.dragon.read.kmp.dsl.tool.f"),
                cls("androidx.compose.runtime.Composer"), Int::class.javaPrimitiveType
            )
            imgA.isAccessible = true
            module.hook(imgA).intercept { chain ->
                if (!enabled()) return@intercept chain.proceed()
                val card = cards.get(cardKey(chain.getArg(2), chain.getArg(3)))
                val slot = card?.slotFor(chain.getArg(1))
                if (slot != null) {
                    val args = chain.args.toTypedArray()
                    try {
                        args[0] = appendDraw(args[0], slot.captureAction)
                        args[5] = ((args[5] as Number).toInt() and 14.inv()) or 4
                    } catch (_: Throwable) {
                    }
                    return@intercept chain.proceed(args)
                }
                chain.proceed()
            }

            val dp = cls("com.bytedance.kmp.image.painter.DrawablePainter")
            val dpJ = dp.getDeclaredMethod(HostSymbols.methodName(dp, "j"), cls("f0.h"))
            dpJ.isAccessible = true
            module.hook(dpJ).intercept { chain ->
                if (!enabled()) return@intercept chain.proceed()
                val pObj = chain.thisObject
                val scoped = activeSlot.get()
                if (scoped != null) painterSlots.put(pObj, scoped)
                val res = chain.proceed()
                val slot = scoped ?: painterSlots.get(pObj)
                if (slot != null) {
                    try {
                        capture(slot, pObj)
                    } catch (_: Throwable) {
                    }
                }
                res
            }

            val painter = cls("androidx.compose.ui.graphics.painter.Painter")
            val pf = painter.getDeclaredMethod(
                HostSymbols.methodName(painter, "f"),
                cls("f0.h"), Long::class.javaPrimitiveType, Float::class.javaPrimitiveType,
                cls("androidx.compose.ui.graphics.n0")
            )
            pf.isAccessible = true
            module.hook(pf).intercept { chain ->
                if (!enabled()) return@intercept chain.proceed()
                val pObj = chain.thisObject
                val scoped = activeSlot.get()
                if (scoped != null) painterSlots.put(pObj, scoped)
                val res = chain.proceed()
                val slot = scoped ?: painterSlots.get(pObj)
                if (slot != null) {
                    try {
                        capture(slot, pObj)
                    } catch (_: Throwable) {
                    }
                }
                res
            }
        } catch (error: Throwable) {
            AsyncLog.log(
                module, Log.INFO, "FanqieCustomizer",
                "KmpMineSquareGlass skipped: ${error.javaClass.simpleName}"
            )
        }
    }

    private fun bindIfSquare(root: Any?, data: Any?, tool: Any?): SquareCard? {
        val rows = matchSquareRows(root) ?: return null
        val key = cardKey(data, tool) ?: return null
        val card = cards.getOrPut(key) { SquareCard(this) }
        for (i in 0 until 3) {
            val rowChildren = list(readNodeField(rows[i], fNodeChildren, "e"))
            val thumb = rowChildren[0]
            if (card.thumbs[i]?.get() !== thumb) {
                card.thumbs[i] = WeakReference(thumb)
            }
            if (card.slots[i] == null) card.slots[i] = SlotRef(card, i, this)
        }
        return card
    }

    private fun matchSquareRows(root: Any?): List<*>? {
        if (root == null || readNodeField(root, fNodeType, "b") != 100 || readNodeField(root, fNodeBg, "c") != null) {
            return null
        }
        val rows = list(readNodeField(root, fNodeChildren, "e"))
        if (rows.size != 4) return null
        for (i in 0 until 3) {
            val row = rows[i]
            if (readNodeField(row, fNodeType, "b") != 100) return null
            val rowChildren = list(readNodeField(row, fNodeChildren, "e"))
            if (rowChildren.size != 2) return null
            val thumb = rowChildren[0]
            val texts = rowChildren[1]
            if (readNodeField(thumb, fNodeType, "b") != 1 || readNodeField(thumb, fNodeImg, "f") == null) return null
            if (readNodeField(texts, fNodeType, "b") != 100) return null
            val textChildren = list(readNodeField(texts, fNodeChildren, "e"))
            if (textChildren.size != 2 || readNodeField(textChildren[0], fNodeType, "b") != 2 ||
                readNodeField(textChildren[1], fNodeType, "b") != 2
            ) {
                return null
            }
        }
        val button = rows[3]
        if (readNodeField(button, fNodeType, "b") != 100 || readNodeField(button, fNodeBg, "c") == null) return null
        val btnChildren = list(readNodeField(button, fNodeChildren, "e"))
        return if (btnChildren.size == 2 && readNodeField(btnChildren[0], fNodeType, "b") == 2 &&
            readNodeField(btnChildren[1], fNodeType, "b") == 1 && readNodeField(btnChildren[1], fNodeImg, "f") != null
        ) rows else null
    }

    private fun readNodeField(o: Any?, cached: Field?, fallbackName: String): Any? {
        if (o == null) return null
        if (cached != null && cached.declaringClass.isInstance(o)) {
            return try {
                cached.get(o)
            } catch (_: Throwable) {
                field(o, fallbackName)
            }
        }
        return field(o, fallbackName)
    }

    private fun isStandaloneSquareOwner(owner: View?): Boolean {
        if (owner == null) return false
        standaloneOwners[owner]?.let { return it }
        val compose = owner.parent as? View ?: return false
        val frame = compose.parent as? View ?: return false
        val impression = frame.parent as? View ?: return false
        var bookTag = false
        if (impression is ViewGroup) {
            val tagName = sStaggeredTagName ?: HostSymbols.name("com.dragon.read.widget.bookcover.StaggeredTagView")
            for (i in 0 until impression.childCount) {
                if (impression.getChildAt(i).javaClass.name == tagName) bookTag = true
            }
        }
        val result = SquareGlassHooks.squareLineage(compose.javaClass.name, idName(frame), idName(impression), bookTag)
        standaloneOwners[owner] = result
        return result
    }

    @Throws(Throwable::class)
    private fun drawCard(card: SquareCard, scope: Any?) {
        if (Build.VERSION.SDK_INT < 31) return
        val owner = drawingOwner.get()
        if (owner != null && card.owner.get() !== owner) card.owner = WeakReference(owner)
        if (isStandaloneSquareOwner(owner)) return // SquareGlassHooks already owns f5y/e5u cards on Store.
        card.drawState?.let { mStateGet!!.invoke(it) }
        if (!enabled() || card.readyCount() < 3) return
        val packed = (mScopeSize!!.invoke(scope) as Number).toLong()
        val w = Float.fromBits((packed ushr 32).toInt())
        val h = Float.fromBits(packed.toInt())
        if (!w.isFinite() || !h.isFinite() || w < 100f || h < 100f) return
        val context = mScopeContext!!.invoke(scope)
        val composeCanvas = mContextCanvas!!.invoke(context)
        val c = mNativeCanvas!!.invoke(null, composeCanvas) as? Canvas ?: return
        if (!c.isHardwareAccelerated) return
        val density = owner?.resources?.displayMetrics?.density
            ?: mDensity?.let { (it.invoke(scope) as Number).toFloat() }
            ?: 2f
        val night = HostTheme.isNight(owner)
        val rw = maxOf(1, (w * 0.25f).roundToInt())
        val rh = maxOf(1, (h * 0.25f).roundToInt())
        var renderNode = card.node
        if (renderNode == null || !renderNode.hasDisplayList() || card.rw != rw || card.rh != rh || card.dirty || card.nodeNight != night) {
            renderNode?.discardDisplayList()
            val node = RenderNode("PulpMineSquareImagesOnly")
            node.setPosition(0, 0, rw, rh)
            val rc = node.beginRecording(rw, rh)
            try {
                rc.drawColor(if (night) 0xff252830.toInt() else 0xfff2eee6.toInt())
                for (i in 0 until 3) {
                    val b = card.images[i]
                    if (b == null || b.isRecycled) continue
                    card.dstRect.set(i * rw / 3f, 0f, (i + 1) * rw / 3f, rh.toFloat())
                    rc.drawBitmap(b, null, card.dstRect, card.filterPaint)
                }
            } finally {
                node.endRecording()
            }
            node.setRenderEffect(RenderEffect.createBlurEffect(5.5f * density, 5.5f * density, Shader.TileMode.CLAMP))
            card.node = node
            renderNode = node
            card.rw = rw
            card.rh = rh
            card.nodeNight = night
            card.dirty = false
        }
        val radius = 8f * density
        val save = c.save()
        try {
            if (card.clipW != w || card.clipH != h || card.clipR != radius) {
                card.clipRect.set(0f, 0f, w, h)
                card.clip.reset()
                card.clip.addRoundRect(card.clipRect, radius, radius, Path.Direction.CW)
                card.clipW = w
                card.clipH = h
                card.clipR = radius
            }
            c.clipPath(card.clip)
            val scale = c.save()
            c.scale(w / rw, h / rh)
            c.drawRenderNode(renderNode)
            c.restoreToCount(scale)
            val p = card.paint
            p.style = Paint.Style.FILL
            p.alpha = 255
            if (card.shader == null || card.gradH != h || card.gradNight != night) {
                card.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    if (night) 0xB020222A.toInt() else 0x82FFFFFF.toInt(),
                    if (night) 0xB0252830.toInt() else 0xB2FFFFFF.toInt(),
                    Shader.TileMode.CLAMP
                )
                card.gradH = h
                card.gradNight = night
            }
            p.shader = card.shader
            c.drawRect(0f, 0f, w, h, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = 0.75f * density
            p.color = if (night) 0x38FFFFFF else 0x88FFFFFF.toInt()
            val inset = 0.375f * density
            card.rimRect.set(inset, inset, w - inset, h - inset)
            val innerR = maxOf(0f, radius - inset)
            c.drawRoundRect(card.rimRect, innerR, innerR, p)
        } finally {
            c.restoreToCount(save)
        }
    }

    @Throws(Throwable::class)
    private fun capture(slot: SlotRef, painter: Any?) {
        if (!enabled()) return
        val card = slot.card.get() ?: return
        if (painter == null) return
        val name = painter.javaClass.name
        var b: Bitmap? = null
        if (name == sDrawablePainterName) {
            val d = fDpDrawable!!.get(painter)
            if (d is BitmapDrawable) {
                b = d.bitmap
            } else if (d is Drawable) {
                b = drawableBitmap(d, Collections.newSetFromMap(IdentityHashMap()), 0)
            }
        } else if (fBpImage != null && mImgToBitmap != null && name == sBitmapPainterName) {
            val img = fBpImage!!.get(painter)
            if (img != null) {
                b = mImgToBitmap!!.invoke(null, img) as? Bitmap
            }
        }
        if (b == null || b.isRecycled || b.width < 32 || b.height < 32) return
        val gen = b.generationId
        if (card.sources[slot.index]?.get() === b && card.generations[slot.index] == gen) return
        if (card.rejectedSources[slot.index]?.get() === b && card.rejectedGenerations[slot.index] == gen) return
        val readable = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b
        if (readable == null) return
        val copy = Bitmap.createBitmap(48, 64, Bitmap.Config.ARGB_8888)
        var kept = false
        try {
            try {
                Canvas(copy).drawBitmap(readable, null, sampleRect, card.filterPaint)
            } finally {
                if (readable !== b) readable.recycle()
            }
            val pixels = samplePixels.get()!!
            copy.getPixels(pixels, 0, 48, 0, 0, 48, 64)
            if (CardGlassHooks.placeholderPixels(pixels)) {
                card.rejectedSources[slot.index] = WeakReference(b)
                card.rejectedGenerations[slot.index] = gen
                return
            }
            var fp = 1469598103934665603L
            for (px in pixels) {
                fp = fp xor px.toLong()
                fp *= 1099511628211L
            }
            val existing = card.images[slot.index]
            if (existing != null && card.fingerprints[slot.index] == fp && existing.sameAs(copy)) {
                card.sources[slot.index] = WeakReference(b)
                card.generations[slot.index] = gen
                return
            }
            card.images[slot.index] = copy
            kept = true
            card.sources[slot.index] = WeakReference(b)
            card.generations[slot.index] = gen
            card.fingerprints[slot.index] = fp
            card.dirty = true
        } finally {
            if (!kept) copy.recycle()
        }
        val state = card.drawState
        if (state != null) {
            try {
                mStateSet!!.invoke(state, ++card.revision)
            } catch (_: Throwable) {
            }
        }
        val owner = card.owner.get()
        if (owner != null && owner.isAttachedToWindow) owner.postInvalidateOnAnimation()
    }

    @Throws(Throwable::class)
    private fun appendDraw(base: Any?, action: DrawAction): Any? {
        var proxy = action.proxy
        if (proxy == null) {
            proxy = Proxy.newProxyInstance(loader, arrayOf(cDraw!!)) { self, m, args ->
                val rawName = m.name
                if (rawName == sDrawMethod) {
                    action.run(args[0])
                    return@newProxyInstance null
                }
                var name = rawName
                for (i in MODIFIER_CANONICAL.indices) {
                    if (rawName == sModMethods[i]) {
                        name = MODIFIER_CANONICAL[i]
                        break
                    }
                }
                when (name) {
                    "foldIn" -> mF2Invoke!!.invoke(args[1], args[0], self)
                    "foldOut" -> mF2Invoke!!.invoke(args[1], self, args[0])
                    "all", "any" -> mF1Invoke!!.invoke(args[0], self)
                    "then" -> mDefaultThen!!.invoke(null, self, args[0])
                    "equals" -> self === args[0]
                    "hashCode" -> System.identityHashCode(self)
                    "toString" -> "PulpMineSquareDrawModifier"
                    else -> throw UnsupportedOperationException(m.toString())
                }
            }
            action.proxy = proxy
        }
        return mModThen!!.invoke(base, proxy)
    }

    @Throws(Throwable::class)
    private fun content(scope: Any?) {
        mContent!!.invoke(scope)
    }

    @Throws(ClassNotFoundException::class)
    private fun cls(n: String): Class<*> = HostSymbols.type(n, loader)

    @Throws(Exception::class)
    private fun publicMethod(owner: String, name: String, vararg p: Class<*>): Method {
        val t = cls(owner)
        return t.getMethod(HostSymbols.publicMethodName(t, name, *p), *p)
    }

    @Throws(Exception::class)
    private fun publicField(owner: String, name: String): Field {
        val t = cls(owner)
        return t.getField(HostSymbols.publicFieldName(t, name))
    }

    @Throws(Exception::class)
    private fun method(c: String, n: String, vararg p: Class<*>): Method {
        val t = cls(c)
        return t.getDeclaredMethod(HostSymbols.methodName(t, n), *p).apply { isAccessible = true }
    }

    fun interface Action {
        @Throws(Throwable::class)
        fun run(scope: Any?)
    }

    private class DrawAction(private val action: Action) {
        @Volatile var proxy: Any? = null

        @Throws(Throwable::class)
        fun run(scope: Any?) {
            action.run(scope)
        }
    }

    private class SlotRef(card: SquareCard, val index: Int, host: KmpMineSquareGlass) {
        val card = WeakReference(card)
        val captureAction: DrawAction

        init {
            captureAction = DrawAction { scope ->
                val owner = host.drawingOwner.get()
                if (owner != null && host.isStandaloneSquareOwner(owner)) {
                    host.content(scope)
                    return@DrawAction
                }
                val prev = host.activeSlot.get()
                host.activeSlot.set(this)
                try {
                    host.content(scope)
                } finally {
                    if (prev == null) host.activeSlot.remove() else host.activeSlot.set(prev)
                }
            }
        }
    }

    private class SquareCard(host: KmpMineSquareGlass) {
        val thumbs = arrayOfNulls<WeakReference<Any?>>(3)
        val slots = arrayOfNulls<SlotRef>(3)
        val images = arrayOfNulls<Bitmap>(3)
        val sources = arrayOfNulls<WeakReference<Bitmap>>(3)
        val generations = IntArray(3)
        val rejectedSources = arrayOfNulls<WeakReference<Bitmap>>(3)
        val rejectedGenerations = IntArray(3)
        val fingerprints = LongArray(3)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val filterPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        val dstRect = RectF()
        val rimRect = RectF()
        val clipRect = RectF()
        val clip = Path()
        var shader: LinearGradient? = null
        var clipW = -1f
        var clipH = -1f
        var clipR = -1f
        var gradH = -1f
        var gradNight = false
        var nodeNight = false
        var dirty = true
        var node: RenderNode? = null
        var rw = 0
        var rh = 0
        var revision = 0
        var drawState: Any? = null
        var owner = WeakReference<View?>(null)
        val drawAction: DrawAction

        init {
            drawState = try {
                ComposeState.initial(host.loader)
            } catch (_: Throwable) {
                null
            }
            drawAction = DrawAction { scope ->
                try {
                    host.drawCard(this, scope)
                } finally {
                    host.content(scope)
                }
            }
        }

        fun slotFor(thumb: Any?): SlotRef? {
            for (i in 0 until 3) {
                if (thumbs[i]?.get() === thumb) return slots[i]
            }
            return null
        }

        fun readyCount(): Int {
            var n = 0
            for (b in images) if (b != null && !b.isRecycled) n++
            return n
        }
    }

    private class IdentityWeakMap<V> {
        private val queue = ReferenceQueue<Any>()
        private val values = HashMap<Any, V>()
        private var lookupOps = 0
        @Volatile private var size = 0

        @Synchronized
        fun get(key: Any?): V? {
            if (key == null || size == 0) return null
            if ((lookupOps++ and 63) == 0) clean()
            val probe = lookupProbe.get()!!
            probe.target = key
            probe.hash = System.identityHashCode(key)
            return try {
                values[probe]
            } finally {
                probe.target = null
            }
        }

        @Synchronized
        fun getOrPut(key: Any, create: () -> V): V {
            clean()
            val probe = lookupProbe.get()!!
            probe.target = key
            probe.hash = System.identityHashCode(key)
            val existing = try {
                values[probe]
            } finally {
                probe.target = null
            }
            if (existing != null) return existing
            val created = create()
            values[Key(key, queue)] = created
            size = values.size
            return created
        }

        @Synchronized
        fun put(key: Any?, value: V) {
            if (key != null) {
                clean()
                values[Key(key, queue)] = value
                size = values.size
            }
        }

        private fun clean() {
            var r: Reference<*>? = queue.poll()
            while (r != null) {
                values.remove(r)
                r = queue.poll()
            }
            size = values.size
        }

        private class ProbeKey {
            var target: Any? = null
            var hash: Int = 0
            override fun hashCode(): Int = hash
            override fun equals(other: Any?): Boolean = when (other) {
                is Key -> target != null && other.get() === target
                is ProbeKey -> target === other.target
                else -> false
            }
        }

        private class Key(o: Any, q: ReferenceQueue<Any>?) : WeakReference<Any>(o, q) {
            private val hash = System.identityHashCode(o)
            override fun hashCode(): Int = hash
            override fun equals(other: Any?): Boolean {
                if (other === this) return true
                return when (other) {
                    is Key -> get() != null && get() === other.get()
                    is ProbeKey -> get() != null && get() === other.target
                    else -> false
                }
            }
        }

        companion object {
            private val lookupProbe = ThreadLocal.withInitial { ProbeKey() }
        }
    }

    private val sampleRect by lazy(LazyThreadSafetyMode.PUBLICATION) { Rect(0, 0, 48, 64) }

    companion object {
        private val MODIFIER_CANONICAL = arrayOf("foldIn", "foldOut", "all", "any", "then")
        private val samplePixels = ThreadLocal.withInitial { IntArray(48 * 64) }

        /** Matches the verified 3-row + pill-button book-list square card DSL shape. */
        @JvmStatic
        fun squareNodeShape(root: Any?): Boolean {
            if (root == null || !isType(root, 100) || field(root, "c") != null) return false
            val rows = list(field(root, "e"))
            if (rows.size != 4) return false
            for (i in 0 until 3) {
                val row = rows[i]
                if (!isType(row, 100)) return false
                val rowChildren = list(field(row, "e"))
                if (rowChildren.size != 2) return false
                val thumb = rowChildren[0]
                val texts = rowChildren[1]
                if (!isType(thumb, 1) || field(thumb, "f") == null) return false
                if (!isType(texts, 100)) return false
                val textChildren = list(field(texts, "e"))
                if (textChildren.size != 2 || !isType(textChildren[0], 2) || !isType(textChildren[1], 2)) {
                    return false
                }
            }
            val button = rows[3]
            if (!isType(button, 100) || field(button, "c") == null) return false
            val btnChildren = list(field(button, "e"))
            return btnChildren.size == 2 && isType(btnChildren[0], 2) &&
                isType(btnChildren[1], 1) && field(btnChildren[1], "f") != null
        }

        private fun isType(node: Any?, expected: Int): Boolean = expected == field(node, "b")

        private fun cardKey(data: Any?, tool: Any?): Any? = data ?: tool

        private val idCache = WeakHashMap<android.content.res.Resources, MutableMap<Int, String>>()

        private fun idName(v: View): String {
            val rid = v.id
            if (rid == View.NO_ID || rid == 0) return ""
            val res = v.resources
            synchronized(idCache) {
                val map = idCache.getOrPut(res) { HashMap() }
                map[rid]?.let { return it }
                val name = try {
                    HostSymbols.canonicalResource(res.getResourceEntryName(rid))
                } catch (_: Throwable) {
                    ""
                }
                if (map.size < 4096) map[rid] = name
                return name
            }
        }

        private fun drawableBitmap(d: Drawable?, visited: MutableSet<Drawable>, depth: Int): Bitmap? {
            if (d == null || depth > 8 || !visited.add(d)) return null
            if (d is BitmapDrawable) return d.bitmap
            val cur = d.current
            if (cur !== d) {
                drawableBitmap(cur, visited, depth + 1)?.let { return it }
            }
            var c: Class<*>? = d.javaClass
            while (c != null && Drawable::class.java.isAssignableFrom(c)) {
                for (f in c.declaredFields) {
                    if (Modifier.isStatic(f.modifiers)) continue
                    try {
                        f.isAccessible = true
                        when (val v = f.get(d)) {
                            is Bitmap -> return v
                            is Drawable -> drawableBitmap(v, visited, depth + 1)?.let { return it }
                            is Array<*> -> {
                                for (child in v) {
                                    if (child is Drawable) {
                                        drawableBitmap(child, visited, depth + 1)?.let { return it }
                                    }
                                }
                            }
                        }
                    } catch (_: Throwable) {
                    }
                }
                c = c.superclass
            }
            return null
        }

        private fun list(o: Any?): List<*> = if (o is List<*>) o else emptyList<Any>()

        private fun field(o: Any?, n: String): Any? {
            if (o == null) return null
            var c: Class<*>? = o.javaClass
            while (c != null) {
                try {
                    val f = c.getDeclaredField(HostSymbols.fieldName(c, n))
                    f.isAccessible = true
                    return f.get(o)
                } catch (_: NoSuchFieldException) {
                } catch (_: ReflectiveOperationException) {
                    return null
                }
                c = c.superclass
            }
            return null
        }
    }
}

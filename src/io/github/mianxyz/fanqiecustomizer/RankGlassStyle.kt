package io.github.mianxyz.fanqiecustomizer

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RecordingCanvas
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.roundToInt

/** Configurable glass styles for the native ranking panel, independent of global panel glass. */
object RankGlassStyle {
    enum class Mode(val index: Int, val label: String) {
        AURORA(0, "aurora"),
        COVER_TINT(1, "cover_tint"),
        CRYSTAL(2, "crystal");

        companion object {
            fun fromIndex(index: Int): Mode = when (index.coerceIn(0, 2)) {
                0 -> AURORA
                2 -> CRYSTAL
                else -> COVER_TINT
            }
        }
    }

    @JvmField @Volatile var activeMode: Mode = Mode.COVER_TINT
    @JvmField @Volatile var radiusDp: Int = 16
    @JvmField @Volatile var mistPct: Int = 55
    @JvmField @Volatile var blurDp: Int = 40
    @JvmField @Volatile var saturationPct: Int = 160
    @JvmField @Volatile var rimPct: Int = 65
    @JvmField @Volatile var sheenPct: Int = 60
    @Volatile private var configVersion: Int = 1

    private const val COVER_SCALE = 0.125f
    private const val MAX_WALK_NODES = 768
    private const val MAX_WALK_DEPTH = 20
    private const val MAX_COVERS = 16
    private const val SCAN_FAST_MS = 220L
    private const val SCAN_SETTLED_MS = 900L

    private val states = WeakHashMap<View, PanelState>()
    private val hierarchyGetters: MutableMap<Class<*>, Method?> = Collections.synchronizedMap(WeakHashMap())
    private val forwardingGetters: MutableMap<Class<*>, Method?> = Collections.synchronizedMap(WeakHashMap())
    private val bitmapGetters: MutableMap<Class<*>, Method?> = Collections.synchronizedMap(WeakHashMap())
    private val missingMethod: Method = Any::class.java.getMethod("toString")
    @Volatile private var frescoReady = false
    private var actualWrapperField: Field? = null
    private var emptyActualField: Field? = null

    @JvmStatic
    fun applyConfig(
        style: Int,
        radiusDp: Int,
        mistPct: Int,
        blurDp: Int,
        saturationPct: Int,
        rimPct: Int,
        sheenPct: Int
    ) {
        val nextMode = Mode.fromIndex(style)
        val nextRadius = radiusDp.coerceIn(0, 32)
        val nextMist = mistPct.coerceIn(0, 95)
        val nextBlur = blurDp.coerceIn(12, 64)
        val nextSat = saturationPct.coerceIn(60, 220)
        val nextRim = rimPct.coerceIn(0, 100)
        val nextSheen = sheenPct.coerceIn(0, 100)
        if (activeMode == nextMode &&
            this.radiusDp == nextRadius &&
            this.mistPct == nextMist &&
            this.blurDp == nextBlur &&
            this.saturationPct == nextSat &&
            this.rimPct == nextRim &&
            this.sheenPct == nextSheen
        ) return
        activeMode = nextMode
        this.radiusDp = nextRadius
        this.mistPct = nextMist
        this.blurDp = nextBlur
        this.saturationPct = nextSat
        this.rimPct = nextRim
        this.sheenPct = nextSheen
        configVersion++
        NativeCoverGlass.settingsChanged()
    }

    private class CoverEntry(
        val bitmap: Bitmap?,
        val drawable: Drawable?,
        val idKey: Long,
        val cx: Float,
        val cy: Float,
        val cw: Float,
        val ch: Float
    )

    private class PanelState {
        val clip = Path()
        val area = RectF()
        val strokeArea = RectF()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val blobMatrix = Matrix()
        val imageMatrix = Matrix()
        val dst = RectF()
        val covers = ArrayList<CoverEntry>(MAX_COVERS)

        var clipW = -1
        var clipH = -1
        var clipRadius = -1f

        var gradW = -1
        var gradH = -1
        var gradNight = false
        var gradVersion = -1
        var baseShader: Shader? = null
        var mistShader: Shader? = null
        var sheenShader: Shader? = null
        var diagShader: Shader? = null
        var bottomBounceShader: Shader? = null
        var rimShader: Shader? = null
        var blobShaders: Array<RadialGradient?>? = null

        var customImage: Bitmap? = null
        var customShader: BitmapShader? = null

        var coverNode: RenderNode? = null
        var coverNodeW = 0
        var coverNodeH = 0
        var coverNodeDensity = 0f
        var coverNodeNight = false
        var coverNodeVersion = -1
        var coverHash = 0L
        var lastScanMs = 0L
        var lastCoverCount = 0
        var filterSat = -1
        var filterNight = false

        fun ensureColorFilter(night: Boolean, satPct: Int) {
            if (coverPaint.colorFilter == null || filterNight != night || filterSat != satPct) {
                filterNight = night
                filterSat = satPct
                val cm = ColorMatrix()
                val sat = satPct / 100f
                cm.setSaturation(if (night) (sat * 0.88f).coerceIn(0.4f, 2.2f) else sat)
                coverPaint.colorFilter = ColorMatrixColorFilter(cm)
                coverPaint.alpha = if (night) 170 else 205
            }
        }

        fun discard() {
            if (Build.VERSION.SDK_INT >= 29) {
                coverNode?.discardDisplayList()
            }
            coverNode = null
            coverHash = 0L
            coverNodeVersion = -1
            gradW = -1
            gradH = -1
            gradVersion = -1
        }
    }

    @JvmStatic
    fun cornerRadius(density: Float): Float {
        val d = if (density > 0f) density else 3f
        return radiusDp.coerceIn(0, 32) * d
    }

    @JvmStatic
    fun discard(view: View?) {
        if (view == null) return
        states[view]?.discard()
    }

    @JvmStatic
    fun release(view: View?) {
        if (view == null) return
        states.remove(view)?.discard()
    }

    @JvmStatic
    fun refreshIfNeeded(view: View?) {
        if (view == null || activeMode != Mode.COVER_TINT) return
        val state = states[view] ?: return
        val now = SystemClock.uptimeMillis()
        val interval = if (state.lastCoverCount < 6) SCAN_FAST_MS else SCAN_SETTLED_MS
        if (now - state.lastScanMs < interval) return
        state.lastScanMs = now
        val nextHash = scanCovers(view, state)
        if (nextHash != state.coverHash) {
            state.coverHash = 0L
            view.invalidate()
        }
    }

    @JvmStatic
    fun drawPanel(
        canvas: Canvas,
        view: View,
        bounds: Rect,
        night: Boolean,
        customImage: Bitmap?,
        density: Float
    ) {
        if (bounds.isEmpty) return
        val d = if (density > 0f) density else 3f
        val mode = activeMode
        val mist = mistPct
        val rim = rimPct
        val sheen = sheenPct
        val blur = blurDp
        val sat = saturationPct
        val ver = configVersion
        val state = states.getOrPut(view) { PanelState() }
        val bw = bounds.width()
        val bh = bounds.height()
        val radius = cornerRadius(d)

        ensureShaders(state, mode, bw, bh, night, d, ver, mist, rim, sheen)

        val save = canvas.save()
        try {
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            state.area.set(0f, 0f, bw.toFloat(), bh.toFloat())
            if (state.clipW != bw || state.clipH != bh || state.clipRadius != radius) {
                state.clipW = bw
                state.clipH = bh
                state.clipRadius = radius
                state.clip.reset()
                state.clip.addRoundRect(state.area, radius, radius, Path.Direction.CW)
            }
            canvas.clipPath(state.clip)

            when (mode) {
                Mode.AURORA -> drawAurora(canvas, state, bw, bh, night)
                Mode.COVER_TINT -> drawCoverTint(canvas, view, state, bw, bh, night, d, ver, blur, sat)
                Mode.CRYSTAL -> drawCrystal(canvas, state, night)
            }

            if (customImage != null && !customImage.isRecycled) {
                drawCustomImage(canvas, state, customImage, mode, night, mist)
            }

            drawSurfaceFinish(canvas, state, mode, bw, bh, radius, night, d, rim, sheen)
        } finally {
            canvas.restoreToCount(save)
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (alpha.coerceIn(0, 255) shl 24) or (color and 0x00FFFFFF)

    private fun scaleAlpha(baseAlpha: Int, factor: Float): Int =
        (baseAlpha * factor).roundToInt().coerceIn(0, 255)

    private fun ensureShaders(
        s: PanelState,
        mode: Mode,
        bw: Int,
        bh: Int,
        night: Boolean,
        d: Float,
        ver: Int,
        mist: Int,
        rim: Int,
        sheen: Int
    ) {
        if (s.gradW == bw && s.gradH == bh && s.gradNight == night && s.gradVersion == ver) return
        s.gradW = bw
        s.gradH = bh
        s.gradNight = night
        s.gradVersion = ver
        val w = bw.toFloat()
        val h = bh.toFloat()
        val sheenFactor = sheen / 60f
        val rimFactor = rim / 65f

        s.baseShader = when (mode) {
            Mode.AURORA -> if (night) {
                LinearGradient(0f, 0f, 0f, h, 0xFF1A1F2B.toInt(), 0xFF131720.toInt(), Shader.TileMode.CLAMP)
            } else {
                LinearGradient(0f, 0f, 0f, h, 0xFFF4F7FD.toInt(), 0xFFECEFF7.toInt(), Shader.TileMode.CLAMP)
            }
            Mode.COVER_TINT -> if (night) {
                LinearGradient(0f, 0f, 0f, h, 0xFF1A1E28.toInt(), 0xFF141820.toInt(), Shader.TileMode.CLAMP)
            } else {
                LinearGradient(0f, 0f, 0f, h, 0xFFF1F4F9.toInt(), 0xFFEAEEF5.toInt(), Shader.TileMode.CLAMP)
            }
            Mode.CRYSTAL -> if (night) {
                LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(0xFF2D3340.toInt(), 0xFF222732.toInt(), 0xFF1A1E27.toInt()),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            } else {
                LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(0xFFFCFDFF.toInt(), 0xFFF3F6FB.toInt(), 0xFFE9EEF5.toInt()),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        }

        s.mistShader = when (mode) {
            Mode.AURORA -> if (night) {
                LinearGradient(
                    0f, 0f, 0f, h,
                    withAlpha(0x202636, (mist * 1.31f).roundToInt()),
                    withAlpha(0x151923, (mist * 1.67f).roundToInt()),
                    Shader.TileMode.CLAMP
                )
            } else {
                LinearGradient(
                    0f, 0f, 0f, h,
                    withAlpha(0xFFFFFF, (mist * 1.78f).roundToInt()),
                    withAlpha(0xF4F7FC, (mist * 1.27f).roundToInt()),
                    Shader.TileMode.CLAMP
                )
            }
            Mode.COVER_TINT -> if (night) {
                LinearGradient(
                    0f, 0f, 0f, h,
                    withAlpha(0x1A1F29, (mist * 3.02f).roundToInt()),
                    withAlpha(0x141822, (mist * 3.35f).roundToInt()),
                    Shader.TileMode.CLAMP
                )
            } else {
                LinearGradient(
                    0f, 0f, 0f, h,
                    withAlpha(0xFFFFFF, (mist * 2.98f).roundToInt()),
                    withAlpha(0xF6F8FC, (mist * 2.65f).roundToInt()),
                    Shader.TileMode.CLAMP
                )
            }
            Mode.CRYSTAL -> if (night) {
                LinearGradient(
                    0f, 0f, 0f, h,
                    withAlpha(0xFFFFFF, (mist * 0.69f).roundToInt()),
                    withAlpha(0x000000, (mist * 0.18f).roundToInt()),
                    Shader.TileMode.CLAMP
                )
            } else {
                LinearGradient(
                    0f, 0f, 0f, h,
                    withAlpha(0xFFFFFF, (mist * 1.49f).roundToInt()),
                    withAlpha(0xEAF0F8, (mist * 0.51f).roundToInt()),
                    Shader.TileMode.CLAMP
                )
            }
        }

        val sheenH = if (mode == Mode.CRYSTAL) minOf(h * 0.22f, 64f * d) else h * 0.28f
        s.sheenShader = if (sheen <= 0) null else when (mode) {
            Mode.CRYSTAL -> LinearGradient(
                0f, 0f, 0f, max(1f, sheenH),
                withAlpha(0xFFFFFF, scaleAlpha(if (night) 0x30 else 0xA8, sheenFactor)),
                0x00FFFFFF,
                Shader.TileMode.CLAMP
            )
            else -> LinearGradient(
                0f, 0f, 0f, max(1f, sheenH),
                withAlpha(0xFFFFFF, scaleAlpha(if (night) 0x22 else 0x76, sheenFactor)),
                0x00FFFFFF,
                Shader.TileMode.CLAMP
            )
        }

        if (mode == Mode.CRYSTAL && sheen > 0) {
            s.diagShader = LinearGradient(
                w * 0.02f, -h * 0.1f, w * 0.85f, h * 1.05f,
                intArrayOf(
                    0x00FFFFFF,
                    withAlpha(0xFFFFFF, scaleAlpha(if (night) 0x1C else 0x96, sheenFactor)),
                    withAlpha(0xFFFFFF, scaleAlpha(if (night) 0x08 else 0x34, sheenFactor)),
                    0x00FFFFFF
                ),
                floatArrayOf(0.18f, 0.40f, 0.56f, 0.78f),
                Shader.TileMode.CLAMP
            )
            val bounceH = max(1f, minOf(h * 0.20f, 52f * d))
            s.bottomBounceShader = LinearGradient(
                0f, h - bounceH, 0f, h,
                0x00FFFFFF,
                withAlpha(if (night) 0x6C89B8 else 0xCEDAE9, scaleAlpha(if (night) 0x22 else 0x42, sheenFactor)),
                Shader.TileMode.CLAMP
            )
        } else {
            s.diagShader = null
            s.bottomBounceShader = null
        }

        s.rimShader = if (rim <= 0) null else when (mode) {
            Mode.CRYSTAL -> if (night) {
                LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(
                        withAlpha(0xFFFFFF, scaleAlpha(0x70, rimFactor)),
                        withAlpha(0xFFFFFF, scaleAlpha(0x18, rimFactor)),
                        withAlpha(0xFFFFFF, scaleAlpha(0x4E, rimFactor))
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            } else {
                LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(
                        withAlpha(0xFFFFFF, scaleAlpha(0xFF, rimFactor)),
                        withAlpha(0xFFFFFF, scaleAlpha(0x52, rimFactor)),
                        withAlpha(0xFFFFFF, scaleAlpha(0xDC, rimFactor))
                    ),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            else -> if (night) {
                LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(
                        withAlpha(0xFFFFFF, scaleAlpha(0x54, rimFactor)),
                        withAlpha(0xFFFFFF, scaleAlpha(0x18, rimFactor)),
                        withAlpha(0xFFFFFF, scaleAlpha(0x38, rimFactor))
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            } else {
                LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(
                        withAlpha(0xFFFFFF, scaleAlpha(0xEC, rimFactor)),
                        withAlpha(0xFFFFFF, scaleAlpha(0x56, rimFactor)),
                        withAlpha(0xFFFFFF, scaleAlpha(0xB4, rimFactor))
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        }

        if (mode == Mode.AURORA) {
            val colors = if (night) {
                intArrayOf(0x563A74E8, 0x467E4CE0, 0x3E20A4A0, 0x34D47A4C)
            } else {
                intArrayOf(0x628AC8FF, 0x52C6AEFF, 0x4A8AE8D4, 0x56FFC89E)
            }
            s.blobShaders = Array(colors.size) { i ->
                RadialGradient(0f, 0f, 1f, colors[i], colors[i] and 0x00FFFFFF, Shader.TileMode.CLAMP)
            }
        } else {
            s.blobShaders = null
        }
    }

    private fun drawAurora(canvas: Canvas, s: PanelState, bw: Int, bh: Int, night: Boolean) {
        val p = s.paint
        p.style = Paint.Style.FILL
        p.alpha = 255
        p.shader = s.baseShader
        canvas.drawRect(s.area, p)

        val blobs = s.blobShaders
        if (blobs != null) {
            val w = bw.toFloat()
            val h = bh.toFloat()
            val centers = floatArrayOf(
                0.15f * w, 0.18f * h, 0.44f * w, 0.62f * h,
                0.56f * w, 0.14f * h, 0.42f * w, 0.58f * h,
                0.24f * w, 0.88f * h, 0.48f * w, 0.60f * h,
                0.86f * w, 0.78f * h, 0.46f * w, 0.64f * h
            )
            for (i in blobs.indices) {
                val shader = blobs[i] ?: continue
                val off = i * 4
                s.blobMatrix.reset()
                s.blobMatrix.setScale(centers[off + 2], centers[off + 3])
                s.blobMatrix.postTranslate(centers[off], centers[off + 1])
                shader.setLocalMatrix(s.blobMatrix)
                p.shader = shader
                canvas.drawRect(s.area, p)
            }
        }
        p.shader = null
        if (night) {
            canvas.drawColor(0x180E121B)
        }
    }

    private fun drawCoverTint(
        canvas: Canvas,
        view: View,
        s: PanelState,
        bw: Int,
        bh: Int,
        night: Boolean,
        d: Float,
        ver: Int,
        blur: Int,
        sat: Int
    ) {
        val p = s.paint
        p.style = Paint.Style.FILL
        p.alpha = 255
        p.shader = s.baseShader
        canvas.drawRect(s.area, p)
        p.shader = null

        if (Build.VERSION.SDK_INT < 31 || !canvas.isHardwareAccelerated) return

        val now = SystemClock.uptimeMillis()
        val interval = if (s.lastCoverCount < 6) SCAN_FAST_MS else SCAN_SETTLED_MS
        val nw = max(1, (bw * COVER_SCALE).roundToInt())
        val nh = max(1, (bh * COVER_SCALE).roundToInt())
        val existing = s.coverNode
        val nodeStale = existing == null || !existing.hasDisplayList() ||
            s.coverNodeW != nw || s.coverNodeH != nh ||
            s.coverNodeDensity != d || s.coverNodeNight != night ||
            s.coverNodeVersion != ver
        if (s.coverHash == 0L || s.covers.isEmpty() || s.coverNodeVersion != ver || now - s.lastScanMs >= interval) {
            s.lastScanMs = now
            val nextHash = scanCovers(view, s)
            if (nodeStale || s.coverHash != nextHash) {
                recordCovers(s, nw, nh, d, night, ver, blur, sat, nextHash)
            }
        } else if (nodeStale) {
            recordCovers(s, nw, nh, d, night, ver, blur, sat, s.coverHash)
        }

        val node = s.coverNode
        if (node != null && node.hasDisplayList() && s.coverNodeW > 0 && s.coverNodeH > 0) {
            val scaled = canvas.save()
            try {
                canvas.scale(bw / s.coverNodeW.toFloat(), bh / s.coverNodeH.toFloat())
                canvas.drawRenderNode(node)
            } finally {
                canvas.restoreToCount(scaled)
            }
        }
    }

    private fun recordCovers(
        s: PanelState,
        nw: Int,
        nh: Int,
        d: Float,
        night: Boolean,
        ver: Int,
        blur: Int,
        sat: Int,
        hash: Long
    ) {
        if (Build.VERSION.SDK_INT < 31) return
        val old = s.coverNode
        if (old != null && (s.coverNodeW != nw || s.coverNodeH != nh || s.coverNodeDensity != d)) {
            old.discardDisplayList()
            s.coverNode = null
        }
        val node = s.coverNode ?: RenderNode("PulpRankCoverTint").also {
            it.setPosition(0, 0, nw, nh)
            it.setClipToBounds(true)
            s.coverNode = it
        }
        val sigma = max(1f, blur.toFloat() * d * COVER_SCALE)
        node.setRenderEffect(RenderEffect.createBlurEffect(sigma, sigma, Shader.TileMode.CLAMP))
        s.ensureColorFilter(night, sat)
        val rc: RecordingCanvas = node.beginRecording(nw, nh)
        try {
            rc.drawColor(if (night) 0xFF1A1E28.toInt() else 0xFFF1F4F9.toInt())
            val layer = rc.saveLayer(0f, 0f, nw.toFloat(), nh.toFloat(), s.coverPaint)
            rc.scale(COVER_SCALE, COVER_SCALE)
            for (i in 0 until s.covers.size) {
                val c = s.covers[i]
                val spreadW = c.cw * 7.4f
                val spreadH = c.ch * 2.85f
                val cx = c.cx + c.cw * 2.15f
                s.dst.set(cx - spreadW * 0.5f, c.cy - spreadH * 0.5f, cx + spreadW * 0.5f, c.cy + spreadH * 0.5f)
                val bmp = c.bitmap
                if (bmp != null && !bmp.isRecycled) {
                    rc.drawBitmap(bmp, null, s.dst, null)
                } else {
                    val dr = c.drawable ?: continue
                    val b = dr.bounds
                    if (b.width() <= 0 || b.height() <= 0) continue
                    val saved = rc.save()
                    try {
                        rc.translate(s.dst.left, s.dst.top)
                        rc.scale(s.dst.width() / b.width().toFloat(), s.dst.height() / b.height().toFloat())
                        dr.draw(rc)
                    } finally {
                        rc.restoreToCount(saved)
                    }
                }
            }
            rc.restoreToCount(layer)
        } finally {
            node.endRecording()
        }
        s.coverNodeW = nw
        s.coverNodeH = nh
        s.coverNodeDensity = d
        s.coverNodeNight = night
        s.coverNodeVersion = ver
        s.coverHash = hash
    }

    private fun drawCrystal(canvas: Canvas, s: PanelState, night: Boolean) {
        val p = s.paint
        p.style = Paint.Style.FILL
        p.alpha = 255
        p.shader = s.baseShader
        canvas.drawRect(s.area, p)

        val diag = s.diagShader
        if (diag != null) {
            p.shader = diag
            canvas.drawRect(s.area, p)
        }
        val bounce = s.bottomBounceShader
        if (bounce != null) {
            p.shader = bounce
            canvas.drawRect(s.area, p)
        }
        p.shader = null
    }

    private fun drawCustomImage(
        canvas: Canvas,
        s: PanelState,
        custom: Bitmap,
        mode: Mode,
        night: Boolean,
        mist: Int
    ) {
        if (s.customImage !== custom) {
            s.customImage = custom
            s.customShader = BitmapShader(custom, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val shader = s.customShader ?: return
        val scale = max(s.area.width() / custom.width, s.area.height() / custom.height)
        s.imageMatrix.setScale(scale, scale)
        s.imageMatrix.postTranslate(
            (s.area.width() - custom.width * scale) * 0.5f,
            (s.area.height() - custom.height * scale) * 0.5f
        )
        shader.setLocalMatrix(s.imageMatrix)
        val p = s.paint
        p.style = Paint.Style.FILL
        p.alpha = 255
        p.shader = shader
        canvas.drawRect(s.area, p)
        p.shader = null
        val veilFactor = mist / 55f
        val veilAlpha = when {
            night -> scaleAlpha(0x6E, veilFactor)
            mode == Mode.CRYSTAL -> scaleAlpha(0x26, veilFactor)
            else -> scaleAlpha(0x34, veilFactor)
        }
        if (veilAlpha > 0) {
            canvas.drawColor(withAlpha(if (night) 0x0F131A else 0xFFFFFF, veilAlpha))
        }
    }

    private fun drawSurfaceFinish(
        canvas: Canvas,
        s: PanelState,
        mode: Mode,
        bw: Int,
        bh: Int,
        radius: Float,
        night: Boolean,
        d: Float,
        rim: Int,
        sheen: Int
    ) {
        val p = s.paint
        p.style = Paint.Style.FILL
        p.color = Color.WHITE
        p.alpha = 255

        p.shader = s.mistShader
        canvas.drawRect(s.area, p)

        if (sheen > 0 && s.sheenShader != null) {
            p.shader = s.sheenShader
            val sheenBottom = if (mode == Mode.CRYSTAL) minOf(bh * 0.22f, 64f * d) else bh * 0.28f
            canvas.drawRect(0f, 0f, bw.toFloat(), sheenBottom, p)
        }
        p.shader = null

        if (rim <= 0) return
        val rimFactor = rim / 65f

        val outerW = if (mode == Mode.CRYSTAL) 1.0f * d else 0.85f * d
        p.style = Paint.Style.STROKE
        p.strokeWidth = outerW
        val outerColor = when {
            night -> withAlpha(0x000000, scaleAlpha(if (mode == Mode.CRYSTAL) 0x52 else 0x3A, rimFactor))
            mode == Mode.CRYSTAL -> withAlpha(0x1E2A3A, scaleAlpha(0x22, rimFactor))
            else -> withAlpha(0x253448, scaleAlpha(0x16, rimFactor))
        }
        p.color = outerColor
        s.strokeArea.set(s.area)
        s.strokeArea.inset(outerW * 0.5f, outerW * 0.5f)
        canvas.drawRoundRect(
            s.strokeArea,
            max(0f, radius - outerW * 0.5f),
            max(0f, radius - outerW * 0.5f),
            p
        )

        val innerW = if (mode == Mode.CRYSTAL) 1.45f * d else 1.15f * d
        val rimShader = s.rimShader
        if (rimShader != null) {
            p.strokeWidth = innerW
            p.color = Color.WHITE
            p.shader = rimShader
            s.strokeArea.set(s.area)
            s.strokeArea.inset(outerW + innerW * 0.5f, outerW + innerW * 0.5f)
            canvas.drawRoundRect(
                s.strokeArea,
                max(0f, radius - outerW - innerW * 0.5f),
                max(0f, radius - outerW - innerW * 0.5f),
                p
            )
            p.shader = null
        }
        p.style = Paint.Style.FILL
    }

    private fun scanCovers(panel: View, s: PanelState): Long {
        s.covers.clear()
        val d = panel.resources.displayMetrics.density.let { if (it > 0f) it else 3f }
        val minW = (24f * d).roundToInt()
        val maxW = (92f * d).roundToInt()
        val minH = (36f * d).roundToInt()
        val maxH = (115f * d).roundToInt()
        val pw = panel.width.toFloat()
        val ph = panel.height.toFloat()
        var hash = -3750763034362895579L
        hash = mix(hash, pw.toInt().toLong())
        hash = mix(hash, ph.toInt().toLong())

        val seenPos = HashSet<Long>(MAX_COVERS)
        val stack = ArrayDeque<Pair<View, Int>>()
        stack.addLast(panel to 0)
        var visited = 0
        while (stack.isNotEmpty() && visited++ < MAX_WALK_NODES && s.covers.size < MAX_COVERS) {
            val (v, depth) = stack.removeFirst()
            if (v !== panel && (v.visibility != View.VISIBLE || v.alpha <= 0.05f)) continue
            if (v is ImageView && v.width in minW..maxW && v.height in minH..maxH) {
                val ratio = v.width.toFloat() / v.height.toFloat()
                if (ratio in 0.50f..0.90f) {
                    val media = extractCoverMedia(v)
                    if (media != null) {
                        val pos = relativeCenter(v, panel)
                        val cx = pos.first
                        val cy = pos.second
                        val slot = ((cx.roundToInt() / 32).toLong() shl 32) or (cy.roundToInt() / 32).toLong()
                        if (cx > -v.width && cx < pw + v.width && cy > -v.height && cy < ph + v.height && seenPos.add(slot)) {
                            s.covers.add(CoverEntry(media.bitmap, media.drawable, media.idKey, cx, cy, v.width.toFloat(), v.height.toFloat()))
                            hash = mix(hash, media.idKey)
                            hash = mix(hash, cx.roundToInt().toLong())
                            hash = mix(hash, cy.roundToInt().toLong())
                        }
                    }
                }
            }
            if (v is ViewGroup && depth < MAX_WALK_DEPTH) {
                for (i in 0 until v.childCount) {
                    stack.addLast(v.getChildAt(i) to (depth + 1))
                }
            }
        }
        s.lastCoverCount = s.covers.size
        return mix(hash, s.covers.size.toLong())
    }

    private fun relativeCenter(view: View, root: View): Pair<Float, Float> {
        var x = view.width * 0.5f
        var y = view.height * 0.5f
        var cur: View? = view
        var guard = 0
        while (cur != null && cur !== root && guard++ < 24) {
            x += cur.left + cur.translationX
            y += cur.top + cur.translationY
            val p = cur.parent
            if (p is View) {
                x -= p.scrollX
                y -= p.scrollY
                cur = p
            } else {
                break
            }
        }
        return x to y
    }

    private class CoverMedia(val bitmap: Bitmap?, val drawable: Drawable?, val idKey: Long)

    private fun extractBitmapFromDrawable(leaf: Drawable): Bitmap? {
        if (leaf is BitmapDrawable) {
            val b = leaf.bitmap
            if (b != null && !b.isRecycled && b.width >= 32 && b.height >= 32) return b
        }
        val cls = leaf.javaClass
        val cached = bitmapGetters[cls]
        val getter = if (cached != null) {
            if (cached === missingMethod) null else cached
        } else {
            val found = try {
                cls.getMethod("getBitmap")
            } catch (_: Throwable) {
                null
            }
            bitmapGetters[cls] = found ?: missingMethod
            found
        }
        return try {
            val b = getter?.invoke(leaf) as? Bitmap
            if (b != null && !b.isRecycled && b.width >= 32 && b.height >= 32) b else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun isFrameOrPlaceholder(d: Drawable): Boolean {
        val name = d.javaClass.name
        return d is android.graphics.drawable.ColorDrawable ||
            d is android.graphics.drawable.GradientDrawable ||
            d is android.graphics.drawable.ShapeDrawable ||
            d is android.graphics.drawable.NinePatchDrawable ||
            name.contains("ColorDrawable") ||
            name.contains("GradientDrawable") ||
            name.contains("ShapeDrawable")
    }

    private fun extractCoverMedia(view: ImageView): CoverMedia? {
        try {
            val hierarchy = hierarchyOf(view)
            if (hierarchy != null) {
                ensureFrescoFields(hierarchy)
                val empty = emptyActualField?.get(hierarchy) as? Drawable
                val wrapper = actualWrapperField?.get(hierarchy) as? Drawable
                if (wrapper != null) {
                    val leaf = unwrapLeaf(wrapper)
                    if (leaf !== empty) {
                        val b = extractBitmapFromDrawable(leaf)
                        if (b != null) {
                            return CoverMedia(b, null, mix(System.identityHashCode(b).toLong(), b.generationId.toLong()))
                        }
                        if (!isFrameOrPlaceholder(leaf) && leaf.bounds.width() > 0 && leaf.bounds.height() > 0) {
                            return CoverMedia(null, leaf, mix(System.identityHashCode(leaf).toLong(), leaf.bounds.hashCode().toLong()))
                        }
                    }
                }
            }
            val top = view.drawable
            if (top != null) {
                val leaf = unwrapLeaf(top)
                val b = extractBitmapFromDrawable(leaf)
                if (b != null) {
                    return CoverMedia(b, null, mix(System.identityHashCode(b).toLong(), b.generationId.toLong()))
                }
                if (hierarchy == null && !isFrameOrPlaceholder(leaf) && leaf.bounds.width() > 0 && leaf.bounds.height() > 0) {
                    return CoverMedia(null, leaf, mix(System.identityHashCode(leaf).toLong(), leaf.bounds.hashCode().toLong()))
                }
            }
        } catch (_: Throwable) {
        }
        return null
    }

    private fun hierarchyOf(view: ImageView): Any? {
        val cls = view.javaClass
        val cached = hierarchyGetters[cls]
        val method = if (cached != null) {
            if (cached === missingMethod) null else cached
        } else {
            val found = try {
                cls.getMethod("getHierarchy")
            } catch (_: Throwable) {
                null
            }
            hierarchyGetters[cls] = found ?: missingMethod
            found
        }
        return try {
            method?.invoke(view)
        } catch (_: Throwable) {
            null
        }
    }

    private fun ensureFrescoFields(hierarchy: Any) {
        if (frescoReady) return
        synchronized(this) {
            if (frescoReady) return
            try {
                val cls = hierarchy.javaClass
                actualWrapperField = findField(cls, "mActualImageWrapper")
                emptyActualField = findField(cls, "mEmptyActualImageDrawable")
            } catch (_: Throwable) {
            }
            frescoReady = true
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

    private fun unwrapLeaf(start: Drawable): Drawable {
        var cur = start
        var depth = 0
        while (depth < 8) {
            val next: Drawable? = when (cur) {
                is DrawableWrapper -> cur.drawable
                is LayerDrawable -> if (cur.numberOfLayers > 0) cur.getDrawable(cur.numberOfLayers - 1) else null
                else -> {
                    val cls = cur.javaClass
                    val cached = forwardingGetters[cls]
                    val getter = if (cached != null) {
                        if (cached === missingMethod) null else cached
                    } else {
                        val found = try {
                            if (cls.name.startsWith("com.facebook.drawee.drawable.")) {
                                cls.getMethod("getCurrent")
                            } else null
                        } catch (_: Throwable) {
                            null
                        }
                        forwardingGetters[cls] = found ?: missingMethod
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

    private fun mix(hash: Long, value: Long): Long = (hash * 1099511628211L) xor value
}

package io.github.mianxyz.fanqiecustomizer.ui.settings

import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mianxyz.fanqiecustomizer.BarInteractionRules
import io.github.mianxyz.fanqiecustomizer.ConfigBridge
import io.github.mianxyz.fanqiecustomizer.LiquidGlassRenderer
import io.github.mianxyz.fanqiecustomizer.Rules
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val HOST_SCALE = 0.5f

@Composable
internal fun PreviewAction(label: String, action: () -> Unit, primary: Boolean = false, enabled: Boolean = true) {
    val colors = MiuixTheme.colorScheme
    Box(Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        .clip(RoundedCornerShape(16.dp)).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null,
            enabled = enabled, role = Role.Button, onClick = action,
        ),
        contentAlignment = Alignment.Center) {
        val textColor = when {
            !enabled -> colors.disabledOnSurface
            primary -> colors.primary
            else -> colors.onSurfaceVariantSummary
        }
        val bgColor = if (primary && enabled) colors.primary.copy(alpha = .11f) else Color.Transparent
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            color = textColor,
            modifier = Modifier.background(bgColor, RoundedCornerShape(16.dp))
                .padding(horizontal = if (primary) 14.dp else 6.dp, vertical = 6.dp))
    }
}

@Composable
internal fun PreviewChipRow(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val colors = MiuixTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontSize = 12.sp, color = colors.onSurfaceVariantSummary, maxLines = 1)
        Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, title ->
                val active = i == selected
                Box(Modifier.defaultMinSize(minHeight = 32.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (active) colors.primary.copy(alpha = .14f) else colors.surfaceContainerHigh,
                        RoundedCornerShape(12.dp))
                    .border(if (active) 1.dp else 0.dp,
                        if (active) colors.primary.copy(alpha = .45f) else Color.Transparent,
                        RoundedCornerShape(12.dp))
                    .selectable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                        selected = active, role = Role.Tab, onClick = { onSelect(i) },
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center) {
                    Text(title, fontSize = 12.sp, maxLines = 1,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) colors.primary else colors.onSurfaceVariantSummary)
                }
            }
        }
    }
}

@Composable
internal fun BarPreviewHeader(
    style: Int, editing: Boolean, changedCount: Int,
    onStart: () -> Unit, onDefaults: () -> Unit, onCancel: () -> Unit, onApply: () -> Unit,
) {
    val palette = MiuixTheme.colorScheme
    val docked = style == 1
    val classic = style == 3
    val liquid = style == 2 && Build.VERSION.SDK_INT >= 33
    val styleName = when {
        docked -> "贴底玻璃"
        classic -> "经典胶囊"
        liquid -> "液态玻璃"
        style == 2 -> "磨砂悬浮（系统限制）"
        else -> "磨砂悬浮"
    }
    Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (editing) "试调中 · $styleName" else "预览 · $styleName", maxLines = 1, fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.weight(1f))
        if (editing) {
            PreviewAction("默认", onDefaults)
            PreviewAction("取消", onCancel)
            PreviewAction(if (changedCount > 0) "应用 ($changedCount)" else "应用",
                onApply, primary = true, enabled = changedCount > 0)
        } else PreviewAction("试调", onStart, primary = true)
    }
}

/**
 * Direct standalone bottom bar using exact measured Fanqie proportions (46dp bar, 3.5dp pill inset)
 * and real-time GPU blur/refraction over the actual scrolling settings list underneath.
 * No fake page scenes or extra Page/Day-Night rows.
 */
@Composable
internal fun LiveBarOverlay(
    bridge: ConfigBridge, style: Int, value: (String) -> Int,
    contentLayer: GraphicsLayer, slotHeight: Dp, pillProto: Int,
    modifier: Modifier = Modifier, legacyIcons: Boolean = false, iconsOnly: Boolean = false, iconSizeDp: Int = 22,
) {
    val palette = MiuixTheme.colorScheme
    val dark = palette.surface.luminance() < .4f
    val compact = LocalWindowInfo.current.containerSize.height < with(LocalDensity.current) { 450.dp.roundToPx() }
    val docked = style == 1
    val classic = style == 3
    val liquid = style == 2 && Build.VERSION.SDK_INT >= 33
    val tabs = Rules.TAB_KEYS.indices.filterNot { bridge.get(Rules.TAB_KEYS[it]) }.ifEmpty { listOf(0) }
    val swipe = bridge.get("glass_bottom_bar_swipe")
    var chosen by rememberSaveable { mutableIntStateOf(ConfigBridge.STARTUP_KEYS.indexOf(bridge.startupTab())) }
    val selected = tabs.indexOf(chosen).coerceAtLeast(0)
    val bounce = if (liquid) value("glass_bar_bounce") / 100f else 0f
    val ink = if (dark) Color.White else if (classic) Color(0xff141822) else Color(0xff102949)
    val blur = value("glass_bar_blur")
    val alpha = value("glass_bar_alpha")
    val margin = if (docked) 0.dp else value("glass_bar_margin").dp
    val bottom = if (docked) 0.dp else value("glass_bar_bottom").dp
    val corner = if (docked) 0.dp else value("glass_bar_corner").dp
    val width = if (docked) 1f else value("glass_bar_width") / 100f
    val shape = RoundedCornerShape(corner)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val layoutDir = LocalLayoutDirection.current

    // Classic 6.0.x capsule & stacked icon mode expand smoothly with iconSizeDp.
    val barHeight = when {
        classic || (legacyIcons && !iconsOnly) -> maxOf(60, iconSizeDp + 36).dp
        iconsOnly -> maxOf(52, iconSizeDp + 24).dp
        compact -> 42.dp
        else -> 46.dp
    }
    val pillInset = if (classic) 4.dp else 3.5.dp
    val maxGap = (slotHeight - barHeight - 4.dp).coerceAtLeast(0.dp)
    val bottomGap = if (docked) 0.dp else (bottom * 0.45f).coerceAtMost(maxGap)
    val topOffset = (slotHeight - barHeight - bottomGap).coerceAtLeast(0.dp)

    val barLiquid = remember { if (Build.VERSION.SDK_INT >= 33) LiquidGlassRenderer(null) else null }
    val pillLiquid = remember { if (Build.VERSION.SDK_INT >= 33) LiquidGlassRenderer(null) else null }
    val panelNode = remember { if (Build.VERSION.SDK_INT >= 31) RenderNode("PulpLiveBar") else null }
    val pillSrcNode = remember { if (Build.VERSION.SDK_INT >= 33) RenderNode("PulpLivePillSrc") else null }
    val pillLensNode = remember { if (Build.VERSION.SDK_INT >= 33) RenderNode("PulpLivePillLens") else null }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            barLiquid?.reset()
            pillLiquid?.reset()
            if (Build.VERSION.SDK_INT >= 31) panelNode?.discardDisplayList()
            if (Build.VERSION.SDK_INT >= 33) {
                pillSrcNode?.discardDisplayList()
                pillLensNode?.discardDisplayList()
            }
        }
    }
    val backdropCache = remember { intArrayOf(-1, -1, -1, -1, -1, -1, -1) } // nw, nh, rawBlur, alpha, flags, corner, densityBits
    val clipPath = remember { Path() }
    val panelDrawScope = remember { CanvasDrawScope() }

    BoxWithConstraints(modifier.fillMaxWidth().height(slotHeight)) {
        val available = (maxWidth - margin * 2).coerceAtLeast(1.dp)
        val barWidth = (available * width).coerceAtLeast(48.dp * tabs.size).coerceAtMost(available)
        val slot = barWidth / tabs.size
        val barW = with(density) { barWidth.toPx() }
        val barH = with(density) { barHeight.toPx() }
        val barX = (with(density) { maxWidth.toPx() } - barW) * .5f
        val barY = with(density) { topOffset.toPx() }
        val surfaceColor = palette.surface

        val drag = remember(tabs, style, barWidth, rtl) { mutableStateOf<Float?>(null) }
        val currentSelection by rememberUpdatedState(selected)
        val gesture = Modifier.pointerInput(drag) {
            var distance = 0f
            val barPx = barWidth.toPx()
            val threshold = 24.dp.toPx()
            detectHorizontalDragGestures(
                onDragStart = { distance = 0f },
                onHorizontalDrag = { event, delta ->
                    distance += if (rtl) -delta else delta
                    val x = if (rtl) size.width - event.position.x else event.position.x
                    drag.value = BarInteractionRules.dragPosition(x, size.width.toFloat(), barPx, tabs.size)
                },
                onDragEnd = {
                    drag.value?.let {
                        chosen = tabs[BarInteractionRules.releaseTab(it, currentSelection, tabs.size, distance, threshold)]
                    }
                    drag.value = null
                },
                onDragCancel = { drag.value = null },
            )
        }

        Box(
            Modifier.fillMaxSize().drawBehind {
                val radius = if (docked) 0f else corner.toPx().coerceAtMost(barH * .5f)
                val rawBlur = blur.coerceIn(0, 2)
                val hostBlurPx = (when {
                    rawBlur == 0 -> 0f
                    classic -> if (rawBlur == 1) 10f else 24f
                    rawBlur == 1 -> 16f
                    else -> 64f
                }) * density.density
                val tintBase = if (classic) (if (dark) Color(0xff1e2026) else Color(0xfffcfcfe))
                    else if (dark) Color(0xff1a1b20) else Color.White
                val tintAlpha = alpha.coerceIn(10, 90) / 100f

                // Whisper-light outer shadow matching real floating Fanqie bar.
                if (!docked) {
                    val shadowLayers = if (classic) 3 else 2
                    for (i in shadowLayers downTo 1) {
                        val expand = i * density.density * (if (classic) 1.6f else 1.1f)
                        drawRoundRect(
                            Color(if (dark) (if (classic) 0x1c000000 else 0x16000000)
                                else (if (classic) 0x0c000000 else 0x09000000)),
                            Offset(barX - expand * .3f, barY + expand * .55f),
                            Size(barW + expand * .6f, barH + expand * .35f),
                            CornerRadius(radius + expand * .3f),
                        )
                    }
                }

                clipPath.reset()
                if (!docked && radius > 0f) clipPath.addRoundRect(RoundRect(Rect(barX, barY, barX + barW, barY + barH), CornerRadius(radius)))
                else clipPath.addRect(Rect(barX, barY, barX + barW, barY + barH))
                val native = drawContext.canvas.nativeCanvas
                val save = native.save()
                try {
                    drawContext.canvas.clipPath(clipPath)
                    val nw = (barW * HOST_SCALE).roundToInt().coerceAtLeast(1)
                    val nh = (barH * HOST_SCALE).roundToInt().coerceAtLeast(1)
                    val flags = (if (dark) 1 else 0) or (if (liquid) 2 else 0) or (if (classic) 4 else 0)
                    val cornerKey = (radius * 10f).roundToInt()
                    val densityBits = java.lang.Float.floatToRawIntBits(density.density)
                    var usedLiquid = false
                    val hasLayer = contentLayer.size.width > 0 && contentLayer.size.height > 0
                    val canHw = Build.VERSION.SDK_INT >= 31 && panelNode != null && native.isHardwareAccelerated && hasLayer

                    if (canHw) {
                        val node = panelNode
                        val changed = backdropCache[0] != nw || backdropCache[1] != nh ||
                            backdropCache[2] != rawBlur || backdropCache[3] != alpha ||
                            backdropCache[4] != flags || backdropCache[5] != cornerKey ||
                            backdropCache[6] != densityBits
                        node.setPosition(0, 0, nw, nh)
                        usedLiquid = liquid && barLiquid != null && barLiquid.apply(
                            node, nw, nh, radius * HOST_SCALE, density.density * HOST_SCALE, rawBlur, alpha, dark, false, false,
                        )
                        if (changed && !usedLiquid) {
                            node.setRenderEffect(
                                if (hostBlurPx == 0f) null
                                else RenderEffect.createBlurEffect(
                                    hostBlurPx * HOST_SCALE, hostBlurPx * HOST_SCALE, Shader.TileMode.CLAMP,
                                ),
                            )
                        }
                        if (changed) {
                            backdropCache[0] = nw; backdropCache[1] = nh; backdropCache[2] = rawBlur
                            backdropCache[3] = alpha; backdropCache[4] = flags; backdropCache[5] = cornerKey
                            backdropCache[6] = densityBits
                        }
                        val rc = node.beginRecording(nw, nh)
                        try {
                            rc.scale(HOST_SCALE, HOST_SCALE)
                            panelDrawScope.draw(
                                density, layoutDir, Canvas(rc),
                                Size(contentLayer.size.width.toFloat(), contentLayer.size.height.toFloat()),
                            ) {
                                drawRect(surfaceColor)
                                translate(-barX, -barY) { drawLayer(contentLayer) }
                            }
                        } finally { node.endRecording() }
                        if (node.hasDisplayList()) {
                            val nodeSave = native.save()
                            try {
                                native.translate(barX, barY)
                                native.scale(1f / HOST_SCALE, 1f / HOST_SCALE)
                                native.drawRenderNode(node)
                            } finally { native.restoreToCount(nodeSave) }
                        }
                    }

                    if (!usedLiquid) {
                        val fallbackAlpha = when {
                            classic && canHw -> tintAlpha.coerceIn(0.68f, 0.94f)
                            classic -> (tintAlpha + .25f).coerceIn(0.82f, 0.95f)
                            canHw -> tintAlpha
                            else -> (tintAlpha + .35f).coerceAtMost(.96f)
                        }
                        drawRect(tintBase.copy(alpha = fallbackAlpha), Offset(barX, barY), Size(barW, barH))
                        if (docked) {
                            val hairline = Math.max(1f, density.density * 0.75f)
                            drawLine(
                                if (dark) Color(0x38FFFFFF) else Color(0x55FFFFFF),
                                Offset(barX, barY + density.density * .5f),
                                Offset(barX + barW, barY + density.density * .5f),
                                strokeWidth = hairline,
                            )
                        } else if (classic) {
                            val inset = 0.6f * density.density
                            val r = (radius - inset).coerceAtLeast(0f)
                            drawRoundRect(
                                if (dark) Color(0x60FFFFFF) else Color(0xA5FFFFFF),
                                Offset(barX + inset, barY + inset),
                                Size(barW - inset * 2f, barH - inset * 2f),
                                CornerRadius(r),
                                style = Stroke(Math.max(1f, density.density)),
                            )
                            if (!dark) {
                                val outer = Math.max(1f, density.density * 0.75f)
                                drawRoundRect(
                                    Color(0x18000000),
                                    Offset(barX + outer * .5f, barY + outer * .5f),
                                    Size(barW - outer, barH - outer),
                                    CornerRadius(radius),
                                    style = Stroke(outer),
                                )
                            }
                        } else {
                            val inset = 1.5f * density.density
                            val outerStroke = Math.max(1f, density.density)
                            val outerR = (radius - inset).coerceAtLeast(0f)
                            if (dark) {
                                drawRoundRect(
                                    Color(0x33FFFFFF), Offset(barX + inset, barY + inset),
                                    Size(barW - inset * 2f, barH - inset * 2f), CornerRadius(outerR),
                                    style = Stroke(outerStroke),
                                )
                            } else {
                                drawRoundRect(
                                    Color(0x22000000), Offset(barX + inset, barY + inset),
                                    Size(barW - inset * 2f, barH - inset * 2f), CornerRadius(outerR),
                                    style = Stroke(outerStroke),
                                )
                                val thin = Math.max(1f, density.density * 0.8f)
                                val innerR = (outerR - thin).coerceAtLeast(0f)
                                drawRoundRect(
                                    Color(0x55FFFFFF), Offset(barX + inset + thin, barY + inset + thin),
                                    Size(barW - (inset + thin) * 2f, barH - (inset + thin) * 2f), CornerRadius(innerR),
                                    style = Stroke(thin),
                                )
                            }
                        }
                    }
                } finally { native.restoreToCount(save) }
            },
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(Modifier.padding(top = topOffset).width(barWidth).height(barHeight).then(gesture).clip(shape)) {
                LivePill(
                    slot = slot, barHeight = barHeight, pillInset = pillInset, selected = selected, count = tabs.size,
                    drag = drag, dark = dark, classic = classic, corner = corner, liquid = liquid, pillLiquid = pillLiquid,
                    srcNode = pillSrcNode, lensNode = pillLensNode, contentLayer = contentLayer,
                    surfaceColor = surfaceColor, barX = barX, barY = barY,
                    alpha = alpha, bounce = bounce, rtl = rtl, swipe = swipe, prototype = pillProto,
                )
                Row(Modifier.fillMaxSize().selectableGroup()) {
                    tabs.forEachIndexed { i, id ->
                        val active = i == selected
                        val labelColor = if (legacyIcons && !active) {
                            if (dark) Color(0x99FFFFFF) else Color(0xFF9AA0AA)
                        } else ink.copy(alpha = if (active) 1f else .72f)
                        Box(Modifier.weight(1f).fillMaxHeight().selectable(
                            interactionSource = remember { MutableInteractionSource() }, indication = null,
                            selected = active, role = Role.Tab, onClick = { chosen = id }),
                            contentAlignment = Alignment.Center) {
                            if (legacyIcons && iconsOnly) {
                                LegacyOfficialIcon(tabId = id, tint = labelColor, modifier = Modifier.size(iconSizeDp.dp))
                            } else if (legacyIcons) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    LegacyOfficialIcon(tabId = id, tint = labelColor, modifier = Modifier.size(iconSizeDp.dp))
                                    Text(Rules.TAB_LABELS[id], fontSize = 10.5.sp, maxLines = 1, lineHeight = 12.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = labelColor)
                                }
                            } else {
                                Text(Rules.TAB_LABELS[id], fontSize = 14.sp, maxLines = 1,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    color = labelColor)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegacyOfficialIcon(tabId: Int, tint: Color, modifier: Modifier = Modifier) {
    val fill = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.FILL
        }
    }
    val hole = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
            style = android.graphics.Paint.Style.FILL
        }
    }
    val p = remember { android.graphics.Path() }
    androidx.compose.foundation.Canvas(modifier) {
        val s = size.minDimension
        val u = s / 24f
        val ox = (size.width - s) * 0.5f
        val oy = (size.height - s) * 0.5f
        val native = drawContext.canvas.nativeCanvas
        val needsCutout = tabId in 0..2
        val layer = if (needsCutout) native.saveLayer(0f, 0f, size.width, size.height, null) else native.save()
        try {
            fill.color = android.graphics.Color.argb(
                (tint.alpha * 255f).roundToInt(),
                (tint.red * 255f).roundToInt(),
                (tint.green * 255f).roundToInt(),
                (tint.blue * 255f).roundToInt(),
            )
            p.reset()
            when (tabId) {
                0 -> { // 书城 — compass circle with needle
                    native.drawCircle(ox + 12f * u, oy + 12f * u, 9.2f * u, fill)
                    p.moveTo(ox + 15.6f * u, oy + 8.4f * u)
                    p.lineTo(ox + 13.2f * u, oy + 13.2f * u)
                    p.lineTo(ox + 8.4f * u, oy + 15.6f * u)
                    p.lineTo(ox + 10.8f * u, oy + 10.8f * u)
                    p.close()
                    native.drawPath(p, hole)
                }
                1 -> { // 短剧 — rounded play card
                    native.drawRoundRect(ox + 2.6f * u, oy + 4.8f * u, ox + 21.4f * u, oy + 19.2f * u, 4.4f * u, 4.4f * u, fill)
                    p.moveTo(ox + 10f * u, oy + 8.5f * u)
                    p.lineTo(ox + 16f * u, oy + 12f * u)
                    p.lineTo(ox + 10f * u, oy + 15.5f * u)
                    p.close()
                    native.drawPath(p, hole)
                }
                2 -> { // 赚钱 — coin with diamond cutout
                    native.drawCircle(ox + 12f * u, oy + 12f * u, 9.2f * u, fill)
                    p.moveTo(ox + 12f * u, oy + 7.5f * u)
                    p.quadTo(ox + 12.8f * u, oy + 11.2f * u, ox + 16.5f * u, oy + 12f * u)
                    p.quadTo(ox + 12.8f * u, oy + 12.8f * u, ox + 12f * u, oy + 16.5f * u)
                    p.quadTo(ox + 11.2f * u, oy + 12.8f * u, ox + 7.5f * u, oy + 12f * u)
                    p.quadTo(ox + 11.2f * u, oy + 11.2f * u, ox + 12f * u, oy + 7.5f * u)
                    p.close()
                    native.drawPath(p, hole)
                }
                3 -> { // 书架 — open book matching 6.0.x curved bottom spine silhouette
                    p.moveTo(ox + 3.2f * u, oy + 5.6f * u)
                    p.quadTo(ox + 3.2f * u, oy + 4.1f * u, ox + 4.7f * u, oy + 4.1f * u)
                    p.lineTo(ox + 9.8f * u, oy + 4.1f * u)
                    p.quadTo(ox + 11.4f * u, oy + 4.1f * u, ox + 11.4f * u, oy + 5.7f * u)
                    p.lineTo(ox + 11.4f * u, oy + 19.8f * u)
                    p.quadTo(ox + 10.0f * u, oy + 18.6f * u, ox + 4.7f * u, oy + 18.6f * u)
                    p.quadTo(ox + 3.2f * u, oy + 18.6f * u, ox + 3.2f * u, oy + 17.1f * u)
                    p.close()
                    p.moveTo(ox + 20.8f * u, oy + 5.6f * u)
                    p.quadTo(ox + 20.8f * u, oy + 4.1f * u, ox + 19.3f * u, oy + 4.1f * u)
                    p.lineTo(ox + 14.2f * u, oy + 4.1f * u)
                    p.quadTo(ox + 12.6f * u, oy + 4.1f * u, ox + 12.6f * u, oy + 5.7f * u)
                    p.lineTo(ox + 12.6f * u, oy + 19.8f * u)
                    p.quadTo(ox + 14.0f * u, oy + 18.6f * u, ox + 19.3f * u, oy + 18.6f * u)
                    p.quadTo(ox + 20.8f * u, oy + 18.6f * u, ox + 20.8f * u, oy + 17.1f * u)
                    p.close()
                    native.drawPath(p, fill)
                }
                else -> { // 我的 — person silhouette
                    native.drawCircle(ox + 12f * u, oy + 8.1f * u, 4.1f * u, fill)
                    native.drawRoundRect(ox + 4.8f * u, oy + 13.8f * u, ox + 19.2f * u, oy + 20.8f * u, 4f * u, 4f * u, fill)
                }
            }
        } finally {
            native.restoreToCount(layer)
        }
    }
}

@Composable
private fun LivePill(
    slot: Dp, barHeight: Dp, pillInset: Dp, selected: Int, count: Int, drag: State<Float?>,
    dark: Boolean, classic: Boolean, corner: Dp, liquid: Boolean, pillLiquid: LiquidGlassRenderer?,
    srcNode: RenderNode?, lensNode: RenderNode?, contentLayer: GraphicsLayer,
    surfaceColor: Color, barX: Float, barY: Float,
    alpha: Int, bounce: Float, rtl: Boolean, swipe: Boolean, prototype: Int,
) {
    val finger = drag.value
    val following = finger != null
    val position = animateFloatAsState(finger ?: selected.toFloat(),
        animationSpec = if (following) snap() else spring(
            dampingRatio = if (liquid) .86f - .52f * bounce else 1f, stiffness = 380f),
        label = "liveTab")
    val stretch = animateFloatAsState(if (liquid && following) 1f else 0f,
        animationSpec = spring(dampingRatio = .84f - .46f * bounce, stiffness = 310f),
        label = "livePress")
    if (!swipe && !liquid && !classic && !following) return
    val density = LocalDensity.current
    val layoutDir = LocalLayoutDirection.current
    val insetPx = with(density) { pillInset.toPx() }
    val slotPx = with(density) { slot.toPx() }
    val barHPx = with(density) { barHeight.toPx() }
    val barWPx = slotPx * count
    val pillW = (slotPx - insetPx * 2f).roundToInt().coerceAtLeast(1)
    val pillH = (barHPx - insetPx * 2f).roundToInt().coerceAtLeast(1)
    val shape = if (classic) RoundedCornerShape((corner - 4.dp).coerceAtLeast(10.dp)) else RoundedCornerShape(50)

    val nonLiquidMod = when {
        liquid -> Modifier
        classic -> Modifier.background(if (dark) Color(0x3AFFFFFF) else Color(0x24141822), shape)
        prototype == 1 -> {
            val brush = remember(dark) {
                val top = if (dark) Color(0x66ffffff) else Color(0xeef7faff)
                val bot = if (dark) Color(0x28ffffff) else Color(0xc8e4ebf4)
                Brush.verticalGradient(listOf(top, bot))
            }
            val rim = if (dark) Color(0x88ffffff) else Color(0x709fb0c4)
            Modifier.background(brush, shape).border(1.dp, rim, shape)
        }
        prototype == 2 -> {
            val fill = if (dark) Color(0x882b6cb0) else Color(0xcc9ec3f5)
            val rim = if (dark) Color(0xb080bfff) else Color(0x993268ad)
            Modifier.background(fill, shape).border(1.2.dp, rim, shape)
        }
        else -> {
            Modifier.background(Color(BarInteractionRules.pillFill(dark)), shape)
                .border(1.dp, Color(BarInteractionRules.pillStroke(dark)), shape)
        }
    }

    val pillDrawScope = remember { CanvasDrawScope() }
    Box(Modifier.width(slot).fillMaxHeight().graphicsLayer {
        val index = (finger ?: position.value).coerceIn(0f, (count - 1).toFloat())
        val press = stretch.value
        scaleX = 1f + (.08f + .10f * bounce) * press
        scaleY = 1f - .12f * press
        val extra = ((scaleX - 1f) * size.width / 2f).coerceAtLeast(0f)
        val limit = (count - 1) * slotPx
        val inset = extra.coerceAtMost(limit / 2f)
        translationX = (slotPx * index).coerceIn(inset, limit - inset) * if (rtl) -1f else 1f
    }.padding(pillInset).then(nonLiquidMod).drawBehind {
        if (!liquid || Build.VERSION.SDK_INT < 33 || srcNode == null || lensNode == null || pillLiquid == null) return@drawBehind
        drawLiquidPillHw(
            srcNode = srcNode, lensNode = lensNode, pillLiquid = pillLiquid, contentLayer = contentLayer,
            surfaceColor = surfaceColor, barX = barX, barY = barY, barWPx = barWPx, barHPx = barHPx,
            insetPx = insetPx, slotPx = slotPx, pillW = pillW, pillH = pillH,
            finger = finger, position = position.value, selected = selected, count = count,
            following = following, alpha = alpha, dark = dark, density = density, layoutDir = layoutDir,
            drawScope = pillDrawScope,
        )
    })
}

@androidx.annotation.RequiresApi(33)
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLiquidPillHw(
    srcNode: RenderNode, lensNode: RenderNode, pillLiquid: LiquidGlassRenderer, contentLayer: GraphicsLayer,
    surfaceColor: Color, barX: Float, barY: Float, barWPx: Float, barHPx: Float,
    insetPx: Float, slotPx: Float, pillW: Int, pillH: Int,
    finger: Float?, position: Float, selected: Int, count: Int,
    following: Boolean, alpha: Int, dark: Boolean,
    density: androidx.compose.ui.unit.Density, layoutDir: LayoutDirection,
    drawScope: CanvasDrawScope,
) {
    val native = drawContext.canvas.nativeCanvas
    val hasLayer = contentLayer.size.width > 0 && contentLayer.size.height > 0
    if (!native.isHardwareAccelerated || !hasLayer) {
        drawRoundRect(Color(BarInteractionRules.pillFill(dark)), cornerRadius = CornerRadius(size.height * .5f))
        return
    }
    val bw = barWPx.roundToInt().coerceAtLeast(1)
    val bh = barHPx.roundToInt().coerceAtLeast(1)
    srcNode.setPosition(0, 0, bw, bh)
    val sc = srcNode.beginRecording(bw, bh)
    try {
        drawScope.draw(
            density, layoutDir, Canvas(sc),
            Size(contentLayer.size.width.toFloat(), contentLayer.size.height.toFloat()),
        ) {
            drawRect(surfaceColor)
            translate(-barX, -barY) { drawLayer(contentLayer) }
        }
    } finally { srcNode.endRecording() }

    val idx = (finger ?: position).coerceIn(0f, (count - 1).toFloat())
    val leftOffset = slotPx * idx + insetPx
    val activity = if (following) 1f else 0.72f
    val dir = if (following) (idx - selected).coerceIn(-1f, 1f) else 0f
    lensNode.setPosition(0, 0, pillW, pillH)
    if (!pillLiquid.apply(lensNode, pillW, pillH, pillH * .5f, density.density, 0, alpha, dark, true, activity, dir)) {
        drawRoundRect(Color(BarInteractionRules.pillFill(dark)), cornerRadius = CornerRadius(size.height * .5f))
        return
    }
    val rc = lensNode.beginRecording(pillW, pillH)
    try {
        rc.translate(-leftOffset, -insetPx)
        rc.drawRenderNode(srcNode)
    } finally { lensNode.endRecording() }
    val r = size.height * .5f
    val shadowColor = if (dark) Color(0x0a000000) else Color(0x07000000)
    for (i in 3 downTo 1) {
        drawRoundRect(shadowColor, cornerRadius = CornerRadius(r), style = Stroke(width = density.density * i))
    }
    if (lensNode.hasDisplayList()) native.drawRenderNode(lensNode)
}

package io.github.mianxyz.fanqiecustomizer.ui.settings

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mianxyz.fanqiecustomizer.ConfigBridge
import io.github.mianxyz.fanqiecustomizer.HostThemeRules
import io.github.mianxyz.fanqiecustomizer.ui.icons.AppIcons
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

private val SWATCH_ROWS: List<List<Int>> = listOf(
    listOf(0xFA6725, 0xD94E3B, 0xD24F7A, 0x9B51B6, 0x6B5CC7, 0x2D6EB5),
    listOf(0x2196A6, 0x2F7D5B, 0x4E8E3E, 0xC6922B, 0x9C5A34, 0x6F5548),
    listOf(0xFFFFFF, 0xF7F1E6, 0xF2F7F3, 0xF3F6FA, 0xFCF4F7, 0xECEEEF),
    listOf(0x3D4450, 0x221E1A, 0x211A2B, 0x162229, 0x10181D, 0x000000),
)

@Composable
internal fun HostThemeSettings(
    category: CategorySpec,
    bridge: ConfigBridge,
    padding: PaddingValues,
    onToggle: (String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val enabled = bridge.get(HostThemeRules.ENABLED_KEY)
    val glassBarOn = bridge.get("glass_bottom_bar_floating") || bridge.get("glass_bottom_bar_docked")
    var modeIndex by rememberSaveable { mutableIntStateOf(0) } // 0 = 日间, 1 = 夜间
    var editingSpec by remember { mutableStateOf<ColorSpec?>(null) }
    val isNight = modeIndex == 1
    val modeColors = remember(category.colors, isNight) {
        category.colors.filter { it.isNight == isNight && !it.key.contains("_square_") }
    }
    val squareColors = remember(category.colors, isNight) {
        category.colors.filter { it.isNight == isNight && it.key.contains("_square_") }
    }
    val presets = if (isNight) HostThemeRules.NIGHT_PRESETS else HostThemeRules.DAY_PRESETS

    val primaryKey = if (isNight) HostThemeRules.NIGHT_PRIMARY else HostThemeRules.DAY_PRIMARY
    val accentKey = if (isNight) HostThemeRules.NIGHT_ACCENT else HostThemeRules.DAY_ACCENT
    val bgKey = if (isNight) HostThemeRules.NIGHT_BG else HostThemeRules.DAY_BG
    val barKey = if (isNight) HostThemeRules.NIGHT_BAR else HostThemeRules.DAY_BAR
    val sqAccentKey = if (isNight) HostThemeRules.NIGHT_SQUARE_ACCENT else HostThemeRules.DAY_SQUARE_ACCENT
    val sqBgKey = if (isNight) HostThemeRules.NIGHT_SQUARE_BG else HostThemeRules.DAY_SQUARE_BG

    val primaryVal = bridge.getInt(primaryKey)
    val accentVal = bridge.getInt(accentKey)
    val bgVal = bridge.getInt(bgKey)
    val barVal = bridge.getInt(barKey)
    val sqAccentVal = bridge.getInt(sqAccentKey)
    val sqBgVal = bridge.getInt(sqBgKey)

    fun saveBatch(map: Map<String, Int>, okMsg: String) {
        val ok = bridge.setInts(map)
        Toast.makeText(context, if (ok) okMsg else "保存失败，请重试", Toast.LENGTH_SHORT).show()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                val toggle = category.toggles.first()
                SwitchPreference(
                    title = toggle.title,
                    summary = toggle.description,
                    checked = enabled,
                    onCheckedChange = { onToggle(toggle.key, it) },
                )
            }
        }
        item {
            TabRowWithContour(
                tabs = listOf("日间配色", "夜间配色"),
                selectedTabIndex = modeIndex,
                onTabSelected = { modeIndex = it },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            HostThemeMiniPreview(
                isNight = isNight,
                primaryRgb = primaryVal,
                accentRgb = accentVal,
                bgRgb = bgVal,
                barRgb = barVal,
                squareAccentRgb = if (sqAccentVal >= 0) sqAccentVal else accentVal,
                squareBgRgb = if (sqBgVal >= 0) sqBgVal else bgVal,
                enabled = enabled,
            )
        }
        item {
            SmallTitle(
                text = if (isNight) "夜间快捷配色" else "日间快捷配色",
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { preset ->
                    val active = primaryVal == preset.primary && accentVal == preset.accent &&
                        bgVal == preset.bg && barVal == preset.bar
                    PresetChipCard(
                        preset = preset,
                        isNight = isNight,
                        selected = active,
                        enabled = enabled,
                        onClick = {
                            saveBatch(
                                mapOf(
                                    primaryKey to preset.primary,
                                    accentKey to preset.accent,
                                    bgKey to preset.bg,
                                    barKey to preset.bar,
                                ),
                                "已应用「${preset.name}」，重启番茄后生效",
                            )
                        },
                    )
                }
            }
        }
        item {
            SmallTitle(
                text = if (isNight) "夜间四色角色（点按调色）" else "日间四色角色（点按调色）",
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
            )
            Card(modifier = Modifier.fillMaxWidth()) {
                modeColors.forEach { spec ->
                    val current = bridge.getInt(spec.key)
                    val isPrimaryRole = spec.key == primaryKey
                    val previewRgb = resolveRoleDefault(spec.key, current)
                    val extraNote = if (spec.key.endsWith("_bar") && glassBarOn) {
                        "（当前已开启玻璃底栏，将保留透明玻璃质感）"
                    } else if (isPrimaryRole && current < 0) {
                        "（当前为透明状态栏，与原版默认一致）"
                    } else ""
                    ColorRoleRow(
                        title = spec.title,
                        summary = spec.description + extraNote,
                        colorRgb = previewRgb,
                        isDefault = current < 0,
                        isTransparent = isPrimaryRole && current < 0,
                        enabled = enabled,
                        onClick = { editingSpec = spec },
                    )
                }
            }
        }
        item {
            SmallTitle(
                text = if (isNight) "夜间书荒广场独立配色（可选）" else "日间书荒广场独立配色（可选）",
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
            )
            Card(modifier = Modifier.fillMaxWidth()) {
                squareColors.forEach { spec ->
                    val current = bridge.getInt(spec.key)
                    val fallback = if (spec.key.endsWith("_accent")) {
                        resolveRoleDefault(accentKey, accentVal)
                    } else {
                        resolveRoleDefault(bgKey, bgVal)
                    }
                    val previewRgb = if (current >= 0) current else fallback
                    ColorRoleRow(
                        title = spec.title,
                        summary = spec.description,
                        colorRgb = previewRgb,
                        isDefault = current < 0,
                        enabled = enabled,
                        onClick = { editingSpec = spec },
                    )
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                ArrowPreference(
                    title = if (isNight) "恢复夜间默认配色" else "恢复日间默认配色",
                    summary = "重置当前模式的全部 6 项颜色，不关闭总开关",
                    enabled = enabled,
                    onClick = {
                        saveBatch(
                            mapOf(
                                primaryKey to HostThemeRules.COLOR_UNSET,
                                accentKey to HostThemeRules.COLOR_UNSET,
                                bgKey to HostThemeRules.COLOR_UNSET,
                                barKey to HostThemeRules.COLOR_UNSET,
                                sqAccentKey to HostThemeRules.COLOR_UNSET,
                                sqBgKey to HostThemeRules.COLOR_UNSET,
                            ),
                            if (isNight) "已恢复夜间默认配色" else "已恢复日间默认配色",
                        )
                    },
                )
            }
        }
        item {
            Text(
                text = "说明：已覆盖番茄原生页面、「我的」页 KMP 组件、「赚钱」页与「书荒广场」独立页；" +
                    "阅读页纸张底色保持不变，开启玻璃底栏时底栏保留透明质感。改动后重启番茄完整生效。",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
    }

    val activeSpec = editingSpec
    if (activeSpec != null) {
        val isPrimaryRole = activeSpec.key == primaryKey
        ColorStudioDialog(
            title = "${if (activeSpec.isNight) "夜间" else "日间"} · ${activeSpec.title}",
            initialValue = bridge.getInt(activeSpec.key),
            fallbackRgb = resolveRoleDefault(activeSpec.key, HostThemeRules.COLOR_UNSET),
            allowTransparent = isPrimaryRole,
            onDismiss = { editingSpec = null },
            onConfirm = { next ->
                val ok = bridge.setInt(activeSpec.key, next)
                if (ok) {
                    editingSpec = null
                    Toast.makeText(context, "颜色已保存，重启番茄后完整生效", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "保存失败，请重试", Toast.LENGTH_SHORT).show()
                }
            },
        )
    }
}

private fun resolveRoleDefault(key: String, stored: Int): Int {
    if (stored >= 0) return stored and HostThemeRules.COLOR_MAX
    return when (key) {
        HostThemeRules.DAY_PRIMARY -> 0xFFFFFF
        HostThemeRules.DAY_ACCENT -> 0xFA6725
        HostThemeRules.DAY_BG -> 0xF6F6F6
        HostThemeRules.DAY_BAR -> 0xFFFFFF
        HostThemeRules.NIGHT_PRIMARY -> 0x161616
        HostThemeRules.NIGHT_ACCENT -> 0xCC561F
        HostThemeRules.NIGHT_BG -> 0x0E0E0E
        HostThemeRules.NIGHT_BAR -> 0x161616
        HostThemeRules.DAY_SQUARE_ACCENT -> 0xFA6725
        HostThemeRules.DAY_SQUARE_BG -> 0xFFFFFF
        HostThemeRules.NIGHT_SQUARE_ACCENT -> 0xCC561F
        HostThemeRules.NIGHT_SQUARE_BG -> 0x0E0E0E
        else -> 0xFFFFFF
    }
}

@Composable
private fun HostThemeMiniPreview(
    isNight: Boolean,
    primaryRgb: Int,
    accentRgb: Int,
    bgRgb: Int,
    barRgb: Int,
    squareAccentRgb: Int,
    squareBgRgb: Int,
    enabled: Boolean,
) {
    val effBgRgb = if (bgRgb >= 0) bgRgb else if (isNight) 0x0E0E0E else 0xF6F6F6
    val effPrimary = if (primaryRgb >= 0) Color(HostThemeRules.toOpaqueArgb(primaryRgb)) else Color.Transparent
    val effAccent = Color(HostThemeRules.toOpaqueArgb(if (accentRgb >= 0) accentRgb else if (isNight) 0xCC561F else 0xFA6725))
    val effSqAccent = Color(HostThemeRules.toOpaqueArgb(if (squareAccentRgb >= 0) squareAccentRgb else if (isNight) 0xCC561F else 0xFA6725))
    val effSqBg = Color(HostThemeRules.toOpaqueArgb(if (squareBgRgb >= 0) squareBgRgb else if (isNight) 0x0E0E0E else 0xFFFFFF))
    val effBg = Color(HostThemeRules.toOpaqueArgb(effBgRgb))
    val effBar = Color(HostThemeRules.toOpaqueArgb(if (barRgb >= 0) barRgb else if (isNight) 0x161616 else 0xFFFFFF))
    val effCard = Color(
        HostThemeRules.toOpaqueArgb(
            HostThemeRules.deriveSurface(effBgRgb, isNight)
        )
    )
    val onPrimary = if (HostThemeRules.isLightColor(if (primaryRgb >= 0) primaryRgb else effBgRgb)) {
        Color(0xFF1D1D1F)
    } else Color(0xFFF5F5F7)
    val onBg = if (HostThemeRules.isLightColor(if (bgRgb >= 0) bgRgb else if (isNight) 0x0E0E0E else 0xF6F6F6)) {
        Color(0xFF202024)
    } else Color(0xFFEAEAF0)
    val onBar = if (HostThemeRules.isLightColor(if (barRgb >= 0) barRgb else if (isNight) 0x161616 else 0xFFFFFF)) {
        Color(0xFF6A6A72)
    } else Color(0xFF9EA0AA)
    val onAccent = if (HostThemeRules.isLightColor(if (accentRgb >= 0) accentRgb else if (isNight) 0xCC561F else 0xFA6725)) {
        Color(0xFF1A1A1D)
    } else Color.White

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(effBg)
                .padding(bottom = 8.dp),
        ) {
            // Top bar strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(effPrimary)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (isNight) "书城 · 夜间预览" else "书城 · 日间预览",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = onPrimary,
                    )
                    if (!enabled) {
                        Text(
                            "未启用",
                            fontSize = 10.sp,
                            color = onPrimary.copy(alpha = 0.65f),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(effAccent)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text("立即阅读", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = onAccent)
                }
            }
            // Body skeleton cards
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                repeat(2) { idx ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (idx == 0) effSqBg else effCard)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 24.dp, height = 32.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(
                                        when {
                                            idx == 0 -> effSqAccent.copy(alpha = 0.82f)
                                            primaryRgb >= 0 -> effPrimary.copy(alpha = 0.9f)
                                            else -> effBg
                                        }
                                    )
                                    .border(0.5.dp, onBg.copy(alpha = 0.1f), RoundedCornerShape(5.dp)),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.85f)
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(onBg.copy(alpha = 0.72f)),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.58f)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(onBg.copy(alpha = 0.28f)),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background((if (idx == 0) effSqAccent else effAccent).copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                if (idx == 0) "书荒广场" else "热门连载",
                                fontSize = 9.sp,
                                color = if (idx == 0) effSqAccent else effAccent,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
            // Bottom bar mockup
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(effBar)
                    .border(0.5.dp, onBar.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf("书城", "短剧", "书架", "我的").forEachIndexed { idx, label ->
                    val selected = idx == 0
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(if (selected) 7.dp else 5.dp)
                                .clip(CircleShape)
                                .background(if (selected) effAccent else onBar.copy(alpha = 0.45f)),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            label,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) effAccent else onBar,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetChipCard(
    preset: HostThemeRules.ThemePreset,
    isNight: Boolean,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val fallbackP = if (isNight) 0x161616 else 0xFFFFFF
    val fallbackA = if (isNight) 0xCC561F else 0xFA6725
    val fallbackB = if (isNight) 0x0E0E0E else 0xF6F6F6
    val fallbackBar = if (isNight) 0x161616 else 0xFFFFFF
    val swatches = listOf(
        if (preset.primary >= 0) preset.primary else -2,
        if (preset.accent >= 0) preset.accent else fallbackA,
        if (preset.bg >= 0) preset.bg else fallbackB,
        if (preset.bar >= 0) preset.bar else fallbackBar,
    )
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) colors.primary.copy(alpha = 0.13f) else colors.surfaceContainer)
            .border(
                width = if (selected) 1.5.dp else 0.75.dp,
                color = if (selected) colors.primary else colors.outline.copy(alpha = 0.25f),
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy((-3).dp)) {
            swatches.forEach { rgb ->
                if (rgb == -2) {
                    TransparentCheckerBox(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .border(1.dp, colors.surface, CircleShape),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(HostThemeRules.toOpaqueArgb(rgb)))
                            .border(1.dp, colors.surface, CircleShape),
                    )
                }
            }
        }
        Text(
            text = preset.name,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = when {
                !enabled -> colors.disabledOnSurface
                selected -> colors.primary
                else -> colors.onSurface
            },
            maxLines = 1,
        )
    }
}

@Composable
private fun TransparentCheckerBox(modifier: Modifier = Modifier, cellDp: Float = 4f) {
    Canvas(modifier = modifier) {
        val cell = (cellDp * density).coerceAtLeast(3f)
        val light = Color(0xFFF2F2F4)
        val gray = Color(0xFFCFCFD6)
        drawRect(light)
        var y = 0f
        var row = 0
        while (y < size.height) {
            var x = if (row % 2 == 0) cell else 0f
            while (x < size.width) {
                drawRect(
                    color = gray,
                    topLeft = Offset(x, y),
                    size = androidx.compose.ui.geometry.Size(
                        minOf(cell, size.width - x),
                        minOf(cell, size.height - y),
                    ),
                )
                x += cell * 2f
            }
            y += cell
            row++
        }
    }
}

@Composable
private fun ColorRoleRow(
    title: String,
    summary: String,
    colorRgb: Int,
    isDefault: Boolean,
    isTransparent: Boolean = false,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    BasicComponent(
        title = title,
        summary = summary,
        enabled = enabled,
        onClick = onClick,
        endActions = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = when {
                        isTransparent -> "透明"
                        isDefault -> "默认"
                        else -> HostThemeRules.formatHex(colorRgb)
                    },
                    fontSize = 12.sp,
                    fontFamily = if (isDefault) FontFamily.Default else FontFamily.Monospace,
                    color = if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSurface,
                )
                if (isTransparent) {
                    TransparentCheckerBox(
                        modifier = Modifier
                            .size(width = 34.dp, height = 26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, colors.outline.copy(alpha = if (enabled) 0.4f else 0.2f), RoundedCornerShape(8.dp)),
                        cellDp = 5f,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(width = 34.dp, height = 26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(HostThemeRules.toOpaqueArgb(colorRgb)).copy(alpha = if (enabled) 1f else 0.45f))
                            .border(1.dp, colors.outline.copy(alpha = 0.35f), RoundedCornerShape(8.dp)),
                    )
                }
            }
        },
    )
}

@Composable
private fun ColorStudioDialog(
    title: String,
    initialValue: Int,
    fallbackRgb: Int,
    allowTransparent: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val startRgb = if (initialValue >= 0) initialValue else fallbackRgb
    val startHsv = remember(startRgb) { HostThemeRules.rgbToHsv(startRgb) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var hue by remember { mutableFloatStateOf(startHsv[0]) }
    var sat by remember { mutableFloatStateOf(startHsv[1]) }
    var value by remember { mutableFloatStateOf(startHsv[2]) }
    var selectedRgb by remember { mutableIntStateOf(startRgb) }
    var hexText by remember { mutableStateOf(HostThemeRules.formatHex(startRgb).removePrefix("#")) }
    var useDefault by remember { mutableStateOf(initialValue < 0) }
    val hexError = remember(hexText, useDefault) {
        !useDefault && hexText.isNotEmpty() && HostThemeRules.parseHex(hexText) == null
    }
    val colors = MiuixTheme.colorScheme

    fun applyRgb(rgb: Int) {
        val clean = rgb and HostThemeRules.COLOR_MAX
        useDefault = false
        selectedRgb = clean
        hexText = HostThemeRules.formatHex(clean).removePrefix("#")
        val hsv = HostThemeRules.rgbToHsv(clean)
        hue = hsv[0]
        sat = hsv[1]
        value = hsv[2]
    }

    WindowDialog(show = true, title = title, onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Live old -> new pill header + hex input
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, colors.outline.copy(alpha = 0.3f), RoundedCornerShape(10.dp)),
                ) {
                    if (allowTransparent && initialValue < 0) {
                        TransparentCheckerBox(Modifier.width(34.dp).fillMaxHeight(), cellDp = 5f)
                    } else {
                        Box(
                            Modifier
                                .width(34.dp)
                                .fillMaxHeight()
                                .background(Color(HostThemeRules.toOpaqueArgb(startRgb))),
                        )
                    }
                    if (allowTransparent && useDefault) {
                        TransparentCheckerBox(Modifier.width(34.dp).fillMaxHeight(), cellDp = 5f)
                    } else {
                        Box(
                            Modifier
                                .width(34.dp)
                                .fillMaxHeight()
                                .background(Color(HostThemeRules.toOpaqueArgb(if (useDefault) fallbackRgb else selectedRgb))),
                        )
                    }
                }
                TextField(
                    value = hexText,
                    onValueChange = { raw ->
                        val filtered = raw.uppercase().filter { it in "0123456789ABCDEF#" }.take(7)
                        hexText = filtered.removePrefix("#").take(6)
                        val parsed = HostThemeRules.parseHex(hexText)
                        if (parsed != null) {
                            useDefault = false
                            selectedRgb = parsed
                            val hsv = HostThemeRules.rgbToHsv(parsed)
                            hue = hsv[0]
                            sat = hsv[1]
                            value = hsv[2]
                        }
                    },
                    label = if (hexError) "格式错误" else "HEX 色值",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.weight(1f),
                )
            }

            TabRowWithContour(
                tabs = listOf("精选色板", "自由调色"),
                selectedTabIndex = tab,
                onTabSelected = { tab = it },
                modifier = Modifier.fillMaxWidth(),
            )

            if (tab == 0) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (allowTransparent) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (useDefault) colors.primary.copy(alpha = 0.13f) else colors.surfaceContainer)
                                .border(
                                    width = if (useDefault) 2.dp else 0.75.dp,
                                    color = if (useDefault) colors.primary else colors.outline.copy(alpha = 0.28f),
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .clickable {
                                    useDefault = true
                                    selectedRgb = fallbackRgb
                                    hexText = HostThemeRules.formatHex(fallbackRgb).removePrefix("#")
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TransparentCheckerBox(
                                modifier = Modifier
                                    .size(width = 34.dp, height = 24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(0.75.dp, colors.outline.copy(alpha = 0.35f), RoundedCornerShape(6.dp)),
                                cellDp = 4.5f,
                            )
                            Text(
                                text = "透明状态栏（与原版默认一致）",
                                fontSize = 13.sp,
                                fontWeight = if (useDefault) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (useDefault) colors.primary else colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            if (useDefault) {
                                Icon(AppIcons.CheckCircle, "已选", tint = colors.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    SWATCH_ROWS.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { rgb ->
                                val active = !useDefault && selectedRgb == rgb
                                val bg = Color(HostThemeRules.toOpaqueArgb(rgb))
                                val checkColor = if (HostThemeRules.isLightColor(rgb)) Color(0xFF1D1D1F) else Color.White
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(bg)
                                        .border(
                                            width = if (active) 2.dp else 0.75.dp,
                                            color = if (active) colors.primary else colors.outline.copy(alpha = 0.28f),
                                            shape = RoundedCornerShape(10.dp),
                                        )
                                        .clickable { applyRgb(rgb) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (active) {
                                        Icon(AppIcons.CheckCircle, "已选", tint = checkColor, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SvPickerPanel(
                        hue = hue,
                        sat = sat,
                        value = value,
                        onPick = { nextS, nextV ->
                            sat = nextS
                            value = nextV
                            useDefault = false
                            selectedRgb = HostThemeRules.hsvToRgb(hue, sat, value)
                            hexText = HostThemeRules.formatHex(selectedRgb).removePrefix("#")
                        },
                    )
                    HueBar(
                        hue = hue,
                        onPick = { nextH ->
                            hue = nextH
                            useDefault = false
                            selectedRgb = HostThemeRules.hsvToRgb(hue, sat, value)
                            hexText = HostThemeRules.formatHex(selectedRgb).removePrefix("#")
                        },
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    text = if (allowTransparent) "透明状态栏" else "恢复默认",
                    onClick = {
                        useDefault = true
                        selectedRgb = fallbackRgb
                        hexText = HostThemeRules.formatHex(fallbackRgb).removePrefix("#")
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton("取消", onDismiss, Modifier.weight(1f))
                TextButton(
                    text = "确定",
                    onClick = { onConfirm(if (useDefault) HostThemeRules.COLOR_UNSET else selectedRgb) },
                    modifier = Modifier.weight(1f),
                    enabled = !hexError,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

@Composable
private fun SvPickerPanel(
    hue: Float,
    sat: Float,
    value: Float,
    onPick: (Float, Float) -> Unit,
) {
    val pureHue = Color(HostThemeRules.toOpaqueArgb(HostThemeRules.hsvToRgb(hue, 1f, 1f)))
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(168.dp)
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    val s = (pos.x / size.width.toFloat()).coerceIn(0f, 1f)
                    val v = (1f - pos.y / size.height.toFloat()).coerceIn(0f, 1f)
                    onPick(s, v)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val s = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    val v = (1f - change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                    onPick(s, v)
                }
            },
    ) {
        drawRoundRect(
            brush = Brush.horizontalGradient(listOf(Color.White, pureHue)),
            cornerRadius = CornerRadius(14.dp.toPx()),
        )
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)),
            cornerRadius = CornerRadius(14.dp.toPx()),
        )
        val cx = sat.coerceIn(0f, 1f) * size.width
        val cy = (1f - value.coerceIn(0f, 1f)) * size.height
        drawCircle(Color.Black.copy(alpha = 0.45f), radius = 10.dp.toPx(), center = Offset(cx, cy), style = Stroke(3.dp.toPx()))
        drawCircle(Color.White, radius = 9.dp.toPx(), center = Offset(cx, cy), style = Stroke(2.dp.toPx()))
    }
}

@Composable
private fun HueBar(
    hue: Float,
    onPick: (Float) -> Unit,
) {
    val spectrum = remember {
        listOf(
            Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
            Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000),
        )
    }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    onPick(((pos.x / size.width.toFloat()).coerceIn(0f, 1f)) * 360f)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    onPick(((change.position.x / size.width.toFloat()).coerceIn(0f, 1f)) * 360f)
                }
            },
    ) {
        drawRoundRect(
            brush = Brush.horizontalGradient(spectrum),
            cornerRadius = CornerRadius(14.dp.toPx()),
        )
        val cx = (hue / 360f).coerceIn(0f, 1f) * size.width
        drawCircle(Color.White, radius = 11.dp.toPx(), center = Offset(cx, size.height / 2f))
        drawCircle(
            Color(HostThemeRules.toOpaqueArgb(HostThemeRules.hsvToRgb(hue, 1f, 1f))),
            radius = 7.dp.toPx(),
            center = Offset(cx, size.height / 2f),
        )
    }
}

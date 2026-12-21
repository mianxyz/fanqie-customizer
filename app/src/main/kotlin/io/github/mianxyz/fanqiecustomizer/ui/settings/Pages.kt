package io.github.mianxyz.fanqiecustomizer.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mianxyz.fanqiecustomizer.ConfigBridge
import io.github.mianxyz.fanqiecustomizer.Rules
import io.github.mianxyz.fanqiecustomizer.ui.icons.AppIcons
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
private fun Section(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    if (title != null) SmallTitle(title, insideMargin = PaddingValues(14.dp, 8.dp))
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        content = content,
    )
}

@Composable
private fun LeadingIcon(icon: ImageVector, color: Color) {
    Icon(icon, null, Modifier.size(34.dp).background(color, RoundedCornerShape(11.dp)).padding(6.dp), tint = Color.White)
}

@Composable
private fun StatusCard(bridge: ConfigBridge, synced: Boolean, onClick: () -> Unit) {
    val enabled = bridge.get("enabled")
    val count = Catalog.customizationKeys.count(bridge::get)
    val colors = when {
        !enabled -> listOf(Color(0xff4b556b), Color(0xff76869d))
        !synced -> listOf(Color(0xffad4d1c), Color(0xfff69551))
        else -> listOf(Color(0xff245bd8), Color(0xff3985fb), Color(0xff55b7fb))
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        onClick = onClick, showIndication = true,
    ) {
        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(colors)).padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (synced) AppIcons.CheckCircle else AppIcons.Sync, null, Modifier.size(24.dp), Color.White)
                Spacer(Modifier.width(9.dp))
                Text(if (synced) "配置已同步" else "配置未同步", color = Color.White,
                    fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Icon(AppIcons.ChevronRight, null, Modifier.size(22.dp), Color.White)
            }
            Spacer(Modifier.height(10.dp))
            Text(if (enabled) "已开启 $count / ${Catalog.customizationKeys.size} 项功能" else "总开关已关闭",
                color = Color.White, style = MiuixTheme.textStyles.body2)
        }
    }
}

fun LazyListScope.DashboardPage(
    spec: PageSpec, bridge: ConfigBridge, synced: Boolean, launcherHidden: Boolean,
    onLauncherHiddenChange: (Boolean) -> Unit, onToggle: (String, Boolean) -> Unit,
    onStartupTab: (String?) -> Unit, onStatusClick: () -> Unit,
    onAppreciate: () -> Unit,
) {
    item {
        StatusCard(bridge, synced, onStatusClick)
        Section {
            SwitchPreference(
                title = "总开关", checked = bridge.get("enabled"),
                summary = "修改后请强行停止并重新打开番茄",
                onCheckedChange = { onToggle("enabled", it) },
                startAction = { LeadingIcon(AppIcons.Power, Color(0xff32b97a)) },
            )
            ArrowPreference(title = "赞赏", onClick = onAppreciate,
                startAction = { LeadingIcon(AppIcons.Payments, Color(0xffff8051)) })
        }
    }
    item {
        Section(spec.groups[1].title) {
            val current = bridge.startupTab()
            (listOf("自动") + Rules.TAB_LABELS).forEachIndexed { index, label ->
                val key = ConfigBridge.STARTUP_KEYS.getOrNull(index - 1)
                val blocked = index > 0 && bridge.get(Rules.TAB_KEYS[index - 1])
                RadioButtonPreference(
                    title = label, selected = current == key, enabled = !blocked,
                    onClick = if (blocked) null else ({ onStartupTab(key) }),
                    radioButtonLocation = RadioButtonLocation.End,
                    endActions = { if (blocked) Text("已隐藏", color = MiuixTheme.colorScheme.disabledOnSurface) },
                )
            }
        }
    }
    item {
        Section(spec.groups[2].title) {
            SwitchPreference(
                title = "隐藏桌面图标", checked = launcherHidden,
                summary = "隐藏后仍可从 LSPosed 打开模块设置",
                onCheckedChange = onLauncherHiddenChange,
            )
        }
    }
}

private val groupColors = listOf(
    Color(0xff4285fa), Color(0xff27b795), Color(0xfffa9545), Color(0xff9271ed), Color(0xffec6383),
)

private fun CategorySpec.match(query: String, bridge: ConfigBridge): String? {
    val q = query.trim()
    if (q.isEmpty() || title.contains(q, true)) return blurb
    when (q) {
        "已开", "已开启", "开启" -> return toggles.firstOrNull { bridge.get(it.key) }?.title
        "已关", "已关闭", "关闭" -> return toggles.firstOrNull { !bridge.get(it.key) }?.title
        "已改", "已改动", "非默认" -> return toggles.firstOrNull { bridge.get(it.key) != Catalog.defaultOn(it.key) }?.title
            ?: sliders.firstOrNull { bridge.getInt(it.key) != Rules.intDefault(it.key) }?.title
        "默认" -> return toggles.firstOrNull { bridge.get(it.key) == Catalog.defaultOn(it.key) }?.title
    }
    if (id == "rank" && "推荐榜底图".contains(q)) return "选择推荐榜底图"
    return toggles.firstOrNull { it.title.contains(q, true) }?.title
        ?: sliders.firstOrNull { it.title.contains(q, true) }?.title
        ?: toggles.firstOrNull { it.description?.contains(q, true) == true }?.title
        ?: blurb.takeIf { it.contains(q, true) }
}

fun LazyListScope.FeaturePage(
    bridge: ConfigBridge, query: String, onQuery: (String) -> Unit, onOpen: (String) -> Unit,
    localPrefs: LocalPrefs? = null,
) {
    item("filter") {
        val focus = LocalFocusManager.current
        var expanded by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            InputField(
                query = query, onQueryChange = onQuery, label = "",
                expanded = expanded, onExpandedChange = { expanded = it },
                onSearch = {
                    expanded = false; focus.clearFocus()
                    localPrefs?.recordQuery(query)
                },
                modifier = Modifier.fillMaxWidth(),
            )
            val recent = localPrefs?.recentQueries.orEmpty()
            if (query.isBlank() && recent.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                PreviewChipRow(
                    label = "最近",
                    options = recent + "清空",
                    selected = -1,
                    onSelect = { idx ->
                        if (idx == recent.size) localPrefs?.clearQueries()
                        else onQuery(recent[idx])
                    },
                )
            }
        }
    }
    if (query.isBlank() && localPrefs != null && localPrefs.pinnedCategories.isNotEmpty()) {
        val pinnedCats = localPrefs.pinnedCategories.mapNotNull(Catalog::category)
        if (pinnedCats.isNotEmpty()) {
            item("pinned_categories") {
                Section("常用分类") {
                    pinnedCats.forEach { cat ->
                        val count = cat.toggles.count { bridge.get(it.key) }
                        ArrowPreference(
                            title = cat.title, summary = cat.blurb,
                            startAction = { LeadingIcon(cat.icon, Color(0xff245bd8)) },
                            endActions = {
                                Text("$count / ${cat.toggles.size}", style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            },
                            onClick = { onOpen(cat.id) },
                        )
                    }
                }
            }
        }
    }
    val cards = if (query.isBlank()) Catalog.featureCards else Catalog.featureCards + Catalog.themeCards
    CategoryCards(cards, bridge, query.trim(), onOpen, localPrefs)
}

private fun LazyListScope.CategoryCards(
    cards: List<CardSpec>, bridge: ConfigBridge, query: String, onOpen: (String) -> Unit,
    localPrefs: LocalPrefs? = null,
) {
    var found = false
    cards.forEachIndexed { index, group ->
        val matches = group.categories.mapNotNull { cat ->
            cat.match(query, bridge)?.let { cat to it }
        }
        if (matches.isNotEmpty()) {
            found = true
            item(group.title) {
                Section(if (query.isNotEmpty() && group in Catalog.themeCards) "主题 · ${group.title}" else group.title) {
                    matches.forEach { (cat, summary) ->
                        val count = cat.toggles.count { bridge.get(it.key) }
                        ArrowPreference(
                            title = cat.title, summary = summary,
                            startAction = { LeadingIcon(cat.icon, groupColors[index % groupColors.size]) },
                            endActions = {
                                Text("$count / ${cat.toggles.size}", style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            },
                            onClick = {
                                if (query.isNotBlank()) localPrefs?.recordQuery(query)
                                onOpen(cat.id)
                            },
                        )
                    }
                }
            }
        }
    }
    if (!found) item {
        BasicComponent(
            title = "没有找到相关功能",
            summary = "试试更短的关键词",
        )
    }
}

@Composable
private fun Setting(
    t: ToggleSpec, bridge: ConfigBridge, onToggle: (String, Boolean) -> Unit,
    glassEnabled: Boolean = false,
) {
    val enabled = when {
        t.enabledWhen == "glass_bar_enabled" -> glassEnabled
        t.key == "hide_reader_live_popup" -> bridge.get("hide_reader_ads")
        else -> t.enabledWhen?.let(bridge::get) ?: true
    }
    SwitchPreference(
        title = t.title, summary = t.description,
        checked = if (t.key == "glass_bottom_bar_floating") glassEnabled else bridge.get(t.key),
        enabled = enabled, onCheckedChange = { onToggle(t.key, it) },
    )
}

private val BULK_EXCLUDED_CATEGORIES = setOf("nav", "channels", "glass_nav")

@Composable
fun FeatureDetailScreen(
    category: CategorySpec, bridge: ConfigBridge, padding: PaddingValues,
    onToggle: (String, Boolean) -> Unit,
    onSetCategoryAll: (String, List<String>, Boolean) -> Unit = { _, _, _ -> },
    localPrefs: LocalPrefs? = null,
) {
    if (category.id == "glass_nav") {
        BarSettings(category, bridge, padding, onToggle)
        return
    }
    if (category.id == "host_theme") {
        HostThemeSettings(category, bridge, padding, onToggle)
        return
    }
    val allowBulk = category.id !in BULK_EXCLUDED_CATEGORIES &&
        category.toggles.size >= 2 &&
        category.toggles.none { it.enabledWhen != null || Catalog.mutexOf(it.key).isNotEmpty() }
    val onCount = category.toggles.count { bridge.get(it.key) }
    val allOn = onCount == category.toggles.size
    val pinned = localPrefs?.isPinned(category.id) == true
    val keys = remember(category.id) { category.toggles.map { it.key } }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
        item { ToggleGroup(category, bridge, onToggle) }
        if (category.sliders.isNotEmpty()) {
            item {
                val context = LocalContext.current
                val slidersEnabled = when (category.id) {
                    "reader" -> bridge.get("reader_custom_layout")
                    "global_glass" -> bridge.get("glass_global_enabled")
                    "rank" -> bridge.get("glass_global_enabled") && bridge.get("glass_global_rank_cover")
                    else -> true
                }
                val rankStyle = if (category.id == "rank") bridge.getInt("glass_rank_style") else -1
                val sliderDefaults = remember(category.id) { category.sliders.associate { it.key to Rules.intDefault(it.key) } }
                val sectionTitle = when (category.id) {
                    "reader" -> "阅读页间距与排版（重启番茄生效）"
                    "global_glass" -> "全局玻璃参数"
                    "rank" -> "外观与调试参数"
                    else -> "参数调节"
                }
                Section(sectionTitle) {
                    category.sliders.forEach { s ->
                        val rowEnabled = slidersEnabled && (
                            (s.key != "glass_rank_blur" && s.key != "glass_rank_saturation") || rankStyle == 1
                            )
                        SliderRow(
                            spec = s,
                            value = bridge.getInt(s.key),
                            onPreview = {},
                            onChange = { next ->
                                bridge.setInt(s.key, next).also {
                                    if (!it) android.widget.Toast.makeText(context, "保存失败，请重试", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            enabled = rowEnabled,
                        )
                    }
                    if (category.id == "reader" || category.id == "global_glass" || category.id == "rank") {
                        val resetTitle = when (category.id) {
                            "reader" -> "恢复默认间距"
                            "global_glass" -> "恢复默认玻璃参数"
                            else -> "恢复默认外观参数"
                        }
                        val resetSummary = when (category.id) {
                            "reader" -> "将页边距、行距与段距重置为默认（不关闭开关）"
                            "global_glass" -> "将组件材质、雾面浓度与模糊强度重置为默认（不关闭开关）"
                            else -> "将风格、圆角、白雾、晕染、饱和度、描边与光泽重置为默认（不关闭开关）"
                        }
                        val resetToast = if (category.id == "reader") "已恢复默认间距，重启番茄后生效" else "已恢复默认参数"
                        ArrowPreference(
                            title = resetTitle,
                            summary = resetSummary,
                            enabled = slidersEnabled,
                            onClick = {
                                val ok = bridge.setInts(sliderDefaults)
                                val msg = if (ok) resetToast else "重置失败，请重试"
                                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                            },
                        )
                    }
                }
            }
        }
        if (category.id == "rank") {
            item {
                Section("自定义底图") {
                    RankImageActions(bridge.get("glass_global_enabled") && bridge.get("glass_global_rank_cover"))
                }
            }
        }
        if (localPrefs != null || allowBulk) {
            item {
                Section {
                    if (localPrefs != null) {
                        ArrowPreference(
                            title = if (pinned) "从「常用分类」取消置顶" else "置顶到「常用分类」",
                            summary = if (pinned) "已在「功能」页顶部置顶显示" else "放到「功能」页顶部，方便日常快速打开",
                            onClick = { localPrefs.togglePinned(category.id) },
                        )
                    }
                    if (allowBulk) {
                        SwitchPreference(
                            title = "本分类全部开关",
                            summary = "当前已开启 $onCount / ${category.toggles.size} 项，切换可一键全开或全关",
                            checked = allOn,
                            onCheckedChange = { enabled -> onSetCategoryAll(category.title, keys, enabled) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleGroup(
    category: CategorySpec, bridge: ConfigBridge, onToggle: (String, Boolean) -> Unit,
    glassEnabled: Boolean = false,
) {
    val count = category.toggles.count { bridge.get(it.key) }
    val changed = category.toggles.count { bridge.get(it.key) != Catalog.defaultOn(it.key) }
    val extra = if (changed > 0) " · 与默认不同 $changed 项" else ""
    Section("${category.blurb}  已开启 $count / ${category.toggles.size}$extra") {
        category.toggles.forEach { t ->
            Setting(t, bridge, onToggle, glassEnabled)
        }
    }
}

private val BAR_PRESETS = listOf(
    "通透" to mapOf("glass_bar_style" to 0, "glass_bar_alpha" to 42, "glass_bar_blur" to 1, "glass_bar_corner" to 28, "glass_bar_width" to 80, "glass_bar_margin" to 12, "glass_bar_bottom" to 16),
    "磨砂" to mapOf("glass_bar_style" to 0, "glass_bar_alpha" to 65, "glass_bar_blur" to 2, "glass_bar_corner" to 24, "glass_bar_width" to 85, "glass_bar_margin" to 12, "glass_bar_bottom" to 14),
    "贴底" to mapOf("glass_bar_style" to 1, "glass_bar_alpha" to 58, "glass_bar_blur" to 1, "glass_bar_corner" to 0, "glass_bar_width" to 100, "glass_bar_margin" to 0, "glass_bar_bottom" to 0),
    "液态" to mapOf("glass_bar_style" to 2, "glass_bar_alpha" to 38, "glass_bar_blur" to 1, "glass_bar_bounce" to 60, "glass_bar_corner" to 32, "glass_bar_width" to 76, "glass_bar_margin" to 16, "glass_bar_bottom" to 16),
    "经典" to mapOf("glass_bar_style" to 3, "glass_bar_alpha" to 82, "glass_bar_blur" to 1, "glass_bar_corner" to 28, "glass_bar_width" to 92, "glass_bar_margin" to 12, "glass_bar_bottom" to 14),
)
private val BAR_PRESET_LABELS = BAR_PRESETS.map { it.first }
private val PILL_PROTO_LABELS = listOf("A 浅蓝灰", "B 雾白立体", "C 冰蓝对比")

@Composable
private fun BarSettings(
    category: CategorySpec, bridge: ConfigBridge, padding: PaddingValues,
    onToggle: (String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val legacyDocked = bridge.get("glass_bottom_bar_docked")
    val glassEnabled = bridge.get("glass_bottom_bar_floating") || legacyDocked
    // A non-null draft is private to this screen. Never publish intermediate values.
    var draft by rememberSaveable { mutableStateOf<Map<String, Int>?>(null) }
    val editing = draft != null
    var dragging by remember(editing) { mutableStateOf<Pair<String, Int>?>(null) }
    fun value(key: String) = draft?.get(key)
        ?: if (key == "glass_bar_style" && legacyDocked) 1 else bridge.getInt(key)
    val style = value("glass_bar_style")
    val floatingStyle = style != 1
    fun message(text: String) = android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
    fun change(key: String, next: Int): Boolean {
        dragging = null
        val current = draft
        if (current != null) {
            draft = current + (key to next)
            return true
        }
        return bridge.setInt(key, next).also { if (!it) message("保存失败，请重试") }
    }
    val activePreset = if (editing) BAR_PRESETS.indexOfFirst { (_, map) -> map.all { (k, v) -> value(k) == v } } else -1
    var pillProto by rememberSaveable { mutableIntStateOf(0) } // 0=A 浅蓝灰 1=B 雾白立体 2=C 冰蓝对比
    val legacyIcons = bridge.get("glass_bar_legacy_icons")
    val iconsOnly = legacyIcons && bridge.get("glass_bar_icons_only")
    val liquidPreview = style == 2 && android.os.Build.VERSION.SDK_INT >= 33
    val changedCount = draft?.count { (k, v) ->
        val saved = if (k == "glass_bar_style" && legacyDocked) 1 else bridge.getInt(k)
        v != saved
    } ?: 0
    val iconSizePreview = dragging?.takeIf { it.first == "glass_bar_icon_size" }?.second ?: value("glass_bar_icon_size")
    val contentLayer = rememberGraphicsLayer()
    val slotHeight = if (style == 3 || (legacyIcons && !iconsOnly)) maxOf(76, iconSizePreview + 54).dp else if (iconsOnly) maxOf(66, iconSizePreview + 42).dp else 62.dp
    Column(Modifier.fillMaxSize().padding(padding)) {
        if (glassEnabled) {
            BarPreviewHeader(
                style = style, editing = editing, changedCount = changedCount,
                onStart = { draft = emptyMap() },
                onDefaults = {
                    dragging = null
                    draft = category.sliders.associate { it.key to Rules.intDefault(it.key) }
                },
                onCancel = { draft = null },
                onApply = {
                    val pending = draft
                    if (pending != null && bridge.setInts(pending)) {
                        draft = null
                        message("底栏参数已保存")
                    } else message("保存失败，试调内容已保留")
                },
            )
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            key(editing) {
                val listModifier = if (glassEnabled) {
                    Modifier.fillMaxSize().drawWithContent {
                        contentLayer.record { this@drawWithContent.drawContent() }
                        drawLayer(contentLayer)
                    }
                } else {
                    Modifier.fillMaxSize()
                }
                LazyColumn(
                    listModifier,
                    contentPadding = PaddingValues(top = if (glassEnabled) slotHeight + 6.dp else 0.dp, bottom = 16.dp),
                ) {
                    if (editing && glassEnabled) {
                        item {
                            PreviewChipRow("预设", BAR_PRESET_LABELS, activePreset) { idx ->
                                dragging = null
                                draft = (draft ?: emptyMap()) + BAR_PRESETS[idx].second
                            }
                            if (!liquidPreview && style != 3) {
                                PreviewChipRow("滑块", PILL_PROTO_LABELS, pillProto) { pillProto = it }
                            }
                        }
                    }
                    if (!editing) item { ToggleGroup(category, bridge, onToggle, glassEnabled) }
                    item {
                        Section(if (editing) "点按或左右拖动上方底栏。点「应用」才会保存，离开本页将放弃修改。" else "底栏参数") {
                            category.sliders.forEach { s ->
                                SliderRow(
                                    spec = s, value = value(s.key),
                                    onPreview = { dragging = s.key to it },
                                    onChange = { change(s.key, it) },
                                    enabled = if (s.key == "glass_bar_icon_size") legacyIcons
                                        else glassEnabled && (s.visibleWhen != "glass_bottom_bar_floating" || floatingStyle) &&
                                            (s.key != "glass_bar_bounce" || style == 2),
                                )
                            }
                        }
                    }
                }
            }
            if (glassEnabled) {
                LiveBarOverlay(
                    bridge = bridge, style = style,
                    value = { key -> dragging?.takeIf { it.first == key }?.second ?: value(key) },
                    contentLayer = contentLayer, slotHeight = slotHeight, pillProto = pillProto,
                    modifier = Modifier.align(Alignment.TopCenter),
                    legacyIcons = legacyIcons, iconsOnly = iconsOnly, iconSizeDp = iconSizePreview,
                )
            }
        }
    }
}

@Composable
private fun SliderRow(
    spec: SliderSpec, value: Int, onPreview: (Int) -> Unit, onChange: (Int) -> Boolean, enabled: Boolean,
) {
    if (spec.options.isNotEmpty()) {
        BasicComponent(title = spec.title, summary = spec.description, enabled = enabled, bottomAction = {
            if (enabled) {
                TabRowWithContour(spec.options, value.coerceIn(spec.options.indices), { onChange(it) })
            } else {
                Text(spec.options[value.coerceIn(spec.options.indices)], color = MiuixTheme.colorScheme.disabledOnSurface)
            }
        })
        return
    }
    // 拖动时只更新显示，松手才写入配置并同步。
    var local by remember(spec.key, value, enabled) { mutableFloatStateOf(value.coerceIn(spec.min, spec.max).toFloat()) }
    SliderPreference(
        title = spec.title, summary = spec.description, valueText = "${local.roundToInt()}${spec.unit}",
        enabled = enabled, value = local, onValueChange = { local = it; onPreview(it.roundToInt()) },
        onValueChangeFinished = { if (!onChange(local.roundToInt())) local = value.toFloat() },
        valueRange = spec.min.toFloat()..spec.max.toFloat(),
        steps = (spec.max - spec.min - 1).coerceAtLeast(0),
    )
}

private fun LazyListScope.groups(
    groups: List<GroupSpec>, bridge: ConfigBridge, onToggle: (String, Boolean) -> Unit,
) {
    groups.forEach { group ->
        item {
            Section(group.title) { group.toggles.forEach { Setting(it, bridge, onToggle) } }
        }
    }
}

fun LazyListScope.ThemePage(bridge: ConfigBridge, onOpen: (String) -> Unit) {
    CategoryCards(Catalog.themeCards, bridge, "", onOpen)
}

fun LazyListScope.AboutPage(
    spec: PageSpec, bridge: ConfigBridge, onToggle: (String, Boolean) -> Unit,
    onOpenTarget: () -> Unit, onLogGuide: () -> Unit, onResetAll: () -> Unit,
    onStatusClick: () -> Unit, onControlCatalog: () -> Unit,
    hostSummary: String = "", onExportBackup: () -> Unit = {}, onImportBackup: () -> Unit = {},
    onViewChanges: () -> Unit = {}, onCopyBackup: () -> Unit = {},
    onHealthCheck: () -> Unit = {},
    localPrefs: LocalPrefs? = null, onThemeMode: () -> Unit = {},
    onOpenGithub: () -> Unit = {},
) {
    item {
        val context = LocalContext.current
        val version = remember(context) {
            try {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                "${info.versionName ?: "未知"} (${info.longVersionCode})"
            } catch (_: Throwable) {
                "未知"
            }
        }
        val summary = if (hostSummary.isNotBlank()) "当前版本 $version\n$hostSummary" else "当前版本 $version"
        Section {
            BasicComponent(title = "Pulp", summary = summary)
            ArrowPreference(title = "配置同步", onClick = onStatusClick)
            ArrowPreference(title = "查看番茄版本与控件清单", onClick = onControlCatalog)
            ArrowPreference(title = "模块健康自检", summary = "检查宿主适配、同步状态、防误关与命中统计", onClick = onHealthCheck)
            ArrowPreference(
                title = "项目 GitHub",
                summary = "github.com/mianxyz/fanqie-customizer",
                onClick = onOpenGithub,
            )
        }
    }
    if (localPrefs != null) {
        item {
            Section("界面偏好") {
                ArrowPreference(
                    title = "模块界面主题",
                    summary = "当前：${LocalPrefs.themeModeLabel(localPrefs.themeMode)}（不影响番茄）",
                    onClick = onThemeMode,
                )
            }
        }
    }
    item {
        val changedCount = bridge.changedTotal()
        Section("配置备份") {
            ArrowPreference(
                title = "查看改动摘要",
                summary = if (changedCount > 0) "当前有 $changedCount 项与默认不同" else "当前全部为默认设置",
                onClick = onViewChanges,
            )
            ArrowPreference(title = "导出配置备份", summary = "保存为 JSON 文件，换机或重装可直接恢复", onClick = onExportBackup)
            ArrowPreference(title = "复制配置备份（JSON）", summary = "一键复制到剪贴板（仅写入，不读取）", onClick = onCopyBackup)
            ArrowPreference(title = "导入配置备份", summary = "校验合法项与数值范围后先预览再写入", onClick = onImportBackup)
        }
    }
    groups(spec.groups, bridge, onToggle)
    item {
        Section("操作") {
            ArrowPreference(title = "打开番茄免费小说", onClick = onOpenTarget)
            ArrowPreference(title = "采集命中日志的步骤", onClick = onLogGuide)
        }
        Section {
            ArrowPreference(title = "关闭全部定制", onClick = onResetAll,
                titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.error))
        }
    }
}

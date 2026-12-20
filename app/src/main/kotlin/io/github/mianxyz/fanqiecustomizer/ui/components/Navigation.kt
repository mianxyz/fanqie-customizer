package io.github.mianxyz.fanqiecustomizer.ui.components

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.mianxyz.fanqiecustomizer.ui.icons.AppIcons
import io.github.mianxyz.fanqiecustomizer.ui.settings.Catalog
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

val SideNavigationWidth = 76.dp

private val icons = listOf(AppIcons.Dashboard, AppIcons.Tune, AppIcons.Palette, AppIcons.Info)

@Composable
fun SideNavigation(selected: Int, onSelect: (Int) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val highlight = colors.copy(
        surfaceContainerHigh = colors.primary.copy(alpha = .17f),
        onSurfaceContainer = colors.primary,
    )
    NavigationRail(
        expanded = false,
        minWidth = SideNavigationWidth,
        showDivider = false,
        color = MiuixTheme.colorScheme.surfaceContainer,
    ) {
        Catalog.pages.forEachIndexed { i, page ->
            val icon = icons.getOrNull(i) ?: AppIcons.Info
            MiuixTheme(colors = if (selected == i) highlight else colors) {
                NavigationRailItem(selected == i, { onSelect(i) }, icon, page.label)
            }
        }
    }
}

@Composable
fun BottomNavigation(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onMotionChanged: (Boolean) -> Unit = {},
) {
    val select by rememberUpdatedState(onSelect)
    val motion by rememberUpdatedState(onMotionChanged)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var preview by remember { mutableIntStateOf(-1) }
    // 只在松手时切页，取消手势时保留原来的选择。
    NavigationBar(
        modifier = modifier.pointerInput(rtl) {
            detectHorizontalDragGestures(
                onDragStart = { motion(true) },
                onHorizontalDrag = { change, _ ->
                    if (size.width <= 0) return@detectHorizontalDragGestures
                    val x = if (rtl) size.width - change.position.x else change.position.x
                    preview = (x * icons.size / size.width).toInt().coerceIn(icons.indices)
                },
                onDragCancel = { preview = -1; motion(false) },
                onDragEnd = {
                    if (preview >= 0) select(preview)
                    preview = -1
                    motion(false)
                },
            )
        },
        defaultWindowInsetsPadding = false,
    ) {
        Catalog.pages.forEachIndexed { i, page ->
            val icon = icons.getOrNull(i) ?: AppIcons.Info
            NavigationBarItem(
                selected = i == (if (preview >= 0) preview else selected),
                onClick = { select(i) },
                icon = icon,
                label = page.label,
            )
        }
    }
}

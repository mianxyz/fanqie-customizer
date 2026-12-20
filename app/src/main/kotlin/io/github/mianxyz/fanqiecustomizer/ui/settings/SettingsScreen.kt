package io.github.mianxyz.fanqiecustomizer.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import io.github.mianxyz.fanqiecustomizer.ConfigBridge
import io.github.mianxyz.fanqiecustomizer.ui.components.*
import io.github.mianxyz.fanqiecustomizer.ui.icons.AppIcons
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun SettingsShell(
    bridge: ConfigBridge,
    synced: Boolean,
    launcherHidden: Boolean,
    onLauncherHiddenChange: (Boolean) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onStartupTab: (String?) -> Unit,
    onStatusClick: () -> Unit,
    onOpenTarget: () -> Unit,
    onLogGuide: () -> Unit,
    onResetAll: () -> Unit,
    onControlCatalog: () -> Unit,
    hostSummary: String = "",
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onSetCategoryAll: (String, List<String>, Boolean) -> Unit = { _, _, _ -> },
    onViewChanges: () -> Unit = {},
    onCopyBackup: () -> Unit = {},
    onHealthCheck: () -> Unit = {},
    localPrefs: LocalPrefs? = null,
    onThemeMode: () -> Unit = {},
    onOpenGithub: () -> Unit = {},
) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var showAppreciation by rememberSaveable { mutableStateOf(false) }
    val tabListStates = listOf(
        rememberLazyListState(), rememberLazyListState(),
        rememberLazyListState(), rememberLazyListState(),
    )
    val bars = Catalog.pages.map { MiuixScrollBehavior() }
    val closeDetail: () -> Unit = { detailId = null }
    val select: (Int) -> Unit = { page = it; closeDetail() }
    BackHandler(page == 1 && query.isNotEmpty()) { query = "" }
    BackHandler(detailId != null, onBack = closeDetail)

    BoxWithConstraints(
        Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val wide = maxWidth >= 600.dp
        val useRail = maxWidth > maxHeight && maxHeight >= 600.dp
        val compact = maxHeight < 480.dp
        val contentWidth = maxWidth - if (useRail) SideNavigationWidth else 0.dp
        val side = maxOf(if (wide) 24.dp else 16.dp, (contentWidth - 864.dp) / 2)
        Row(Modifier.fillMaxSize()) {
            if (useRail) SideNavigation(page, select)
            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                // 让退出页保留自己的栏高，避免返回时列表因为边距变化而跳动。
                AnimatedContent(
                    targetState = page to detailId,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        val direction = if (targetState.second != null) 1 else -1
                        val motion = if (initialState.second != targetState.second)
                            slideInHorizontally(tween(210)) { direction * it / 8 } else EnterTransition.None
                        (fadeIn(tween(175)) + motion).togetherWith(fadeOut(tween(100))).using(null)
                    },
                    label = "settings",
                ) { (index, id) ->
                    val category = id?.let(Catalog::category)
                    val bar = bars[index]
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        topBar = {
                            val title = category?.title ?: Catalog.pages[index].headline
                            if (category != null || compact) {
                                SmallTopAppBar(
                                    title = title,
                                    defaultWindowInsetsPadding = false,
                                    navigationIcon = {
                                        if (category != null) IconButton(onClick = closeDetail) {
                                            Icon(AppIcons.ArrowBack, "返回")
                                        }
                                    },
                                )
                            } else {
                                TopAppBar(
                                    title = title, scrollBehavior = bar, titlePadding = side,
                                    defaultWindowInsetsPadding = false,
                                )
                            }
                        },
                        bottomBar = {
                            if (!useRail && category == null) BottomNavigation(index, select)
                        },
                    ) { insets ->
                        val padding = PaddingValues(
                            side, insets.calculateTopPadding() + 8.dp,
                            side, insets.calculateBottomPadding() + 28.dp,
                        )
                        if (category != null) {
                            FeatureDetailScreen(category, bridge, padding, onToggle, onSetCategoryAll, localPrefs)
                        } else {
                            val spec = Catalog.pages[index]
                            LazyColumn(
                                state = tabListStates[index],
                                contentPadding = padding,
                                modifier = Modifier.fillMaxSize().then(
                                    if (compact) Modifier else Modifier.nestedScroll(bars[index].nestedScrollConnection)
                                ),
                            ) {
                                when (index) {
                                    0 -> DashboardPage(spec, bridge, synced, launcherHidden, onLauncherHiddenChange,
                                        onToggle, onStartupTab, onStatusClick,
                                    ) { showAppreciation = true }
                                    1 -> FeaturePage(bridge, query, { query = it }, { detailId = it }, localPrefs)
                                    2 -> ThemePage(bridge) { detailId = it }
                                    else -> AboutPage(spec, bridge, onToggle, onOpenTarget, onLogGuide,
                                        onResetAll, onStatusClick, onControlCatalog, hostSummary, onExportBackup, onImportBackup,
                                        onViewChanges, onCopyBackup, onHealthCheck, localPrefs, onThemeMode, onOpenGithub)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showAppreciation) AppreciationDialog { showAppreciation = false }
}

package com.qingyou.swpu.ui.news

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingyou.swpu.QingYouApplication
import com.qingyou.swpu.data.model.NewsCategory
import com.qingyou.swpu.data.model.NewsDetail
import com.qingyou.swpu.data.model.NewsItem
import com.qingyou.swpu.ui.ScreenScaffold
import com.qingyou.swpu.ui.glass.GlassTopBar
import com.qingyou.swpu.ui.glass.KyantMiuixBackdrop
import com.qingyou.swpu.ui.glass.LocalPageBackgroundBackdrop
import com.qingyou.swpu.ui.settings.GroupDivider
import com.qingyou.swpu.ui.settings.SettingsCard
import com.qingyou.swpu.ui.settings.SettingsPage
import com.qingyou.swpu.ui.settings.SettingsSectionTitle
import com.qingyou.swpu.ui.theme.appPageBase
import com.qingyou.swpu.ui.wallpaper.Wallpaper
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 西南石油大学教务处通知与新闻页面。
 * 公开内容免登录抓取，详情支持正文阅读与附件跳转下载。
 */
@Composable
fun DeanNewsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = QingYouApplication.deps(ctx)
    val scope = rememberCoroutineScope()

    var category by remember { mutableStateOf(NewsCategory.TZGG) }
    var items by remember { mutableStateOf<List<NewsItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    var activeItem by remember { mutableStateOf<NewsItem?>(null) }
    var detail by remember { mutableStateOf<NewsDetail?>(null) }
    var detailLoading by remember { mutableStateOf(false) }
    var detailError by remember { mutableStateOf<String?>(null) }

    fun loadCategory(cat: NewsCategory, force: Boolean = false) {
        scope.launch {
            error = null
            if (!force) {
                val cached = app.newsClient.loadCached(cat)
                if (cached.isNotEmpty()) {
                    items = cached
                    loading = false
                } else {
                    loading = true
                }
            } else {
                loading = true
            }
            runCatching { app.newsClient.fetchList(cat) }
                .onSuccess { fetched ->
                    if (cat == category) {
                        if (fetched.isNotEmpty()) items = fetched
                        loading = false
                    }
                }
                .onFailure { e ->
                    if (cat == category) {
                        loading = false
                        if (items.isEmpty()) error = e.message ?: "获取教务通知失败"
                    }
                }
        }
    }

    LaunchedEffect(category) {
        items = emptyList()
        loadCategory(category, force = false)
    }

    fun openArticle(item: NewsItem) {
        activeItem = item
        detail = null
        detailError = null
        detailLoading = true
        scope.launch {
            runCatching { app.newsClient.fetchDetail(item) }
                .onSuccess {
                    detail = it
                    detailLoading = false
                }
                .onFailure { e ->
                    detailError = e.message ?: "正文加载失败"
                    detailLoading = false
                }
        }
    }

    fun openExternal(url: String) {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(ctx, "无法打开链接", Toast.LENGTH_SHORT).show()
        }
    }

    if (activeItem != null) {
        BackHandler { activeItem = null }
        DeanArticleDetailScreen(
            item = activeItem!!,
            detail = detail,
            loading = detailLoading,
            error = detailError,
            onBack = { activeItem = null },
            onRetry = { openArticle(activeItem!!) },
            onOpenUrl = { openExternal(it) },
        )
        return
    }

    val scheme = MaterialTheme.colorScheme
    val pageBase = appPageBase()
    val pageBackground = LocalPageBackgroundBackdrop.current
    val fallbackLayer = rememberLayerBackdrop()
    val segBackdrop = remember(pageBackground, fallbackLayer) {
        KyantMiuixBackdrop(pageBackground ?: fallbackLayer)
    }
    val showWp = Wallpaper.shownGlobally
    val barInk = Wallpaper.adaptiveInk(scheme.onSurface)
    val subInk = Wallpaper.adaptiveInk(scheme.onSurfaceVariant, variant = true)
    ScreenScaffold(hideBottomBar = true, opaqueBackdrop = false) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Wallpaper.pageBase(pageBase)),
        ) {
            Column(Modifier.fillMaxSize()) {
                GlassTopBar(
                    title = "教务处通知",
                    backgroundColor = Wallpaper.pageBase(pageBase),
                    contentColor = barInk,
                    leading = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = barInk)
                        }
                    },
                    trailing = {
                        IconButton(onClick = { loadCategory(category, force = true) }) {
                            Icon(Icons.Filled.Refresh, "刷新", tint = barInk)
                        }
                    },
                )

                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    GlassSegmentedTabRow(
                        tabs = NewsCategory.entries.map { it.label },
                        selectedIndex = category.ordinal,
                        onSelect = { idx -> category = NewsCategory.entries[idx] },
                        backdrop = segBackdrop,
                        surfaceAlpha = if (showWp) 0.14f else 0f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    loading && items.isEmpty() -> Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(14.dp))
                        Text("正在加载教务处${category.label}…", color = subInk)
                    }
                    error != null && items.isEmpty() -> Column(
                        Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(44.dp), tint = scheme.error)
                        Spacer(Modifier.height(10.dp))
                        Text(error!!, color = subInk, fontSize = 14.sp)
                        Spacer(Modifier.height(14.dp))
                        FilledTonalButton(onClick = { loadCategory(category, force = true) }) {
                            Text("重试")
                        }
                    }
                    items.isEmpty() -> Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Outlined.Campaign, null, Modifier.size(44.dp), tint = subInk)
                        Spacer(Modifier.height(10.dp))
                        Text("暂无内容", color = subInk)
                    }
                    else -> LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            SettingsCard(transparentForWallpaper = true) {
                                items.forEachIndexed { idx, item ->
                                    if (idx > 0) GroupDivider()
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { openArticle(item) }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                item.title,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Medium,
                                                lineHeight = 21.sp,
                                                color = scheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (item.date.isNotEmpty()) {
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    item.date,
                                                    fontSize = 12.sp,
                                                    color = scheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Icon(
                                            Icons.Outlined.ChevronRight,
                                            null,
                                            Modifier.size(18.dp),
                                            tint = scheme.onSurfaceVariant.copy(alpha = 0.5f),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun DeanArticleDetailScreen(
    item: NewsItem,
    detail: NewsDetail?,
    loading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    ScreenScaffold(hideBottomBar = true, opaqueBackdrop = false) {
        SettingsPage(title = item.category.label, onBack = onBack, allowWallpaper = true) {
            Spacer(Modifier.height(8.dp))
            SettingsCard(transparentForWallpaper = true) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(
                        detail?.title ?: item.title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 25.sp,
                        color = scheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    val meta = listOfNotNull(
                        (detail?.date ?: item.date).takeIf { it.isNotEmpty() },
                        detail?.author?.takeIf { it.isNotEmpty() },
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(meta, fontSize = 12.5.sp, color = scheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(scheme.primary.copy(alpha = 0.1f))
                            .clickable { onOpenUrl(item.url) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.OpenInBrowser, null, Modifier.size(15.dp), tint = scheme.primary)
                        Spacer(Modifier.width(6.dp))
                        Text("在浏览器查看官网原文", fontSize = 12.5.sp, color = scheme.primary)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            when {
                loading -> Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                error != null -> SettingsCard(transparentForWallpaper = true) {
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(error, color = scheme.error, fontSize = 13.5.sp)
                        Spacer(Modifier.height(10.dp))
                        FilledTonalButton(onClick = onRetry) { Text("重试") }
                    }
                }
                detail != null -> {
                    SettingsCard(transparentForWallpaper = true) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                        ) {
                            SelectionContainer {
                                Text(
                                    detail.contentText,
                                    fontSize = 14.5.sp,
                                    lineHeight = 23.sp,
                                    color = scheme.onSurface,
                                )
                            }
                        }
                    }
                    if (detail.attachments.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        SettingsSectionTitle("相关附件（点击下载/打开）", onWallpaper = true)
                        SettingsCard(transparentForWallpaper = true) {
                            detail.attachments.forEachIndexed { idx, att ->
                                if (idx > 0) GroupDivider()
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenUrl(att.url) }
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Filled.AttachFile,
                                        null,
                                        Modifier.size(18.dp),
                                        tint = scheme.primary,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        att.name,
                                        fontSize = 14.sp,
                                        color = scheme.primary,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

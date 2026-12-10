package com.qingyou.swpu.ui.feature

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.qingyou.swpu.QingYouApplication
import com.qingyou.swpu.data.pref.SettingsStore
import com.qingyou.swpu.data.pref.ThemeMode
import com.qingyou.swpu.ui.ScreenScaffold
import com.qingyou.swpu.ui.TabletUi
import com.qingyou.swpu.ui.glass.GlassDialog
import com.qingyou.swpu.ui.glass.Haptics
import com.qingyou.swpu.ui.glass.LiquidGlassSwitch
import com.qingyou.swpu.ui.glass.LiquidSlider
import com.qingyou.swpu.ui.glass.LocalMiuixBackdrop
import com.qingyou.swpu.ui.settings.SettingsCard
import com.qingyou.swpu.ui.settings.SettingsPage
import com.qingyou.swpu.ui.settings.settingsCardBase
import com.qingyou.swpu.ui.settings.SettingsSectionTitle
import androidx.compose.ui.graphics.ImageBitmap
import com.qingyou.swpu.ui.wallpaper.Wallpaper
import com.qingyou.swpu.ui.wallpaper.WallpaperCropOverlay
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.glass.GlassDropdownPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.glassPopupAnchorRow
import top.yukonga.miuix.kmp.glass.glassPopupAnchorValue
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「个性化（Beta）」二级页：自定义壁纸（开关 / 选图 / 压暗强度 / 作用范围 / 移除）。
 * 与设置主页同一 Miuix 设计语言；改动全部经 [Wallpaper] 写穿状态，立即生效不需重启。
 */
@Composable
fun PersonalizeScreen(
    app: QingYouApplication,
    onBack: () -> Unit,
    focusAppIconRequest: Int = 0,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(false) }
    var global by remember { mutableStateOf(true) }
    // 主题模式订阅偏好流：壁纸联动（切换壁纸/移除）会自动改模式，这里要跟着刷新
    val themeMode by app.store.themeModeFlow().collectAsState(initial = app.store.loadThemeMode())
    var showThemeMenu by remember { mutableStateOf(false) }
    var showRemoveConfirm by remember { mutableStateOf(false) }
    val themeAnchor = rememberGlassPopupAnchor()
    var themeRowBounds by remember { mutableStateOf(Rect.Zero) }
    var cropPreview by remember { mutableStateOf<ImageBitmap?>(null) }
    var cropSaving by remember { mutableStateOf(false) }
    var currentIcon by remember { mutableStateOf(AppIconManager.current(ctx)) }
    var pendingIcon by remember { mutableStateOf<AppIconStyle?>(null) }
    val scrollState = rememberScrollState()
    var appIconSectionY by remember { mutableIntStateOf(0) }

    LaunchedEffect(focusAppIconRequest, appIconSectionY) {
        if (focusAppIconRequest > 0 && appIconSectionY > 0) {
            scrollState.animateScrollTo((appIconSectionY - 24).coerceAtLeast(0))
        }
    }

    LaunchedEffect(Unit) {
        enabled = app.store.loadWallpaperEnabled()
        global = app.store.loadWallpaperGlobal()
        loaded = true
    }

    val picture = Wallpaper.bitmap.value
    val hasSource = Wallpaper.hasSource(ctx)
    // 相册选择器（Photo Picker）：只给一次性读授权、不给持久化权限，
    // 选中后把原始文件拷入私有目录，并打开全屏取景裁切页调整位置
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val preview = Wallpaper.saveSourceFromUri(ctx, uri)
                if (preview == null) {
                    Toast.makeText(ctx, "所选图片无法解析或解码失败", Toast.LENGTH_SHORT).show()
                } else {
                    cropPreview = preview
                }
            }
        }
    }
    fun openPicker() = picker.launch(
        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
    )

    // 开关折射所在分组卡片色，避免捕获层自采样；
    // 滑块同理会落在卡片上，折射卡片色而不是它身下的整屏捕获层。
    // rememberUpdatedState：canvas backdrop 的绘制 lambda 会被 remember，
    // 直接捕获卡片色会让它停在外表首次组合的那一档（切深浅色后不跟着变）
    val cardColor by rememberUpdatedState(settingsCardBase())
    val sliderBackdrop = rememberCanvasBackdrop { drawRect(cardColor) }

    ScreenScaffold(
        hideBottomBar = true,
        overlay = {
            GlassDialog(
                visible = showRemoveConfirm,
                onDismissRequest = { showRemoveConfirm = false },
                title = "移除壁纸",
                textString = "将删除本机保存的壁纸图片并关闭该功能，此操作不可撤销。",
                confirmText = "移除",
                onConfirm = {
                    showRemoveConfirm = false
                    scope.launch {
                        Wallpaper.clear(ctx)
                        enabled = false
                    }
                },
                dismissText = "取消",
                onDismiss = { showRemoveConfirm = false },
            )
            // 主题模式下拉：GlassDropdownPopup 挂在主窗口坐标系的 overlay 槽，
            // 锚行与展开面板的当前值通过 anchor 对齐/淡出（同体测页年级下拉）
            Box(Modifier.fillMaxSize()) {
                GlassDropdownPopup(
                    show = showThemeMenu,
                    onDismissRequest = { showThemeMenu = false },
                    anchorBounds = themeRowBounds,
                    backdrop = LocalMiuixBackdrop.current,
                    anchor = themeAnchor,
                ) {
                    ThemeMode.entries.forEach { mode ->
                        GlassPopupItem(
                            text = themeModeLabel(mode),
                            summary = if (mode == ThemeMode.FOLLOW_WALLPAPER) {
                                "仅在有壁纸时生效"
                            } else {
                                null
                            },
                            selected = themeMode == mode,
                            onClick = {
                                showThemeMenu = false
                                scope.launch { app.store.saveThemeMode(mode) }
                            },
                        )
                    }
                }
                // 宿主没有 NavigationEvent 分发器时 Miuix 的返回处理不生效，补普通返回
                if (LocalNavigationEventDispatcherOwner.current == null) {
                    BackHandler(enabled = showThemeMenu) { showThemeMenu = false }
                }
            }
            pendingIcon?.let { target ->
                GlassDialog(
                    visible = true,
                    onDismissRequest = { pendingIcon = null },
                    title = "切换桌面图标为「${target.title}」？",
                    textString = "重要说明：受 Android 系统机制限制，切换桌面图标后应用可能会短暂闪退、退回桌面或重启以刷新桌面图标（通常 1–3 秒生效）；" +
                        "少数手机桌面可能会将新图标放到桌面末页，手动拖回原位即可。\n\n" +
                        "此操作不会影响本机课表、自定义课程、壁纸或登录状态。",
                    confirmText = "确认切换",
                    onConfirm = {
                        AppIconManager.switchTo(ctx, target)
                        currentIcon = target
                        pendingIcon = null
                        Toast.makeText(ctx, "已切换图标，返回桌面稍等几秒生效", Toast.LENGTH_LONG).show()
                    },
                    dismissText = "取消",
                    onDismiss = { pendingIcon = null },
                )
            }
            cropPreview?.let { preview ->
                WallpaperCropOverlay(
                    previewBitmap = preview,
                    saving = cropSaving,
                    onCancel = { if (!cropSaving) cropPreview = null },
                    onConfirm = { l, t, r, b ->
                        cropSaving = true
                        scope.launch {
                            val err = Wallpaper.cropAndSaveFromSource(ctx, l, t, r, b)
                            cropSaving = false
                            if (err != null) {
                                Toast.makeText(ctx, err, Toast.LENGTH_SHORT).show()
                            } else {
                                if (!Wallpaper.enabled.value) {
                                    Wallpaper.setEnabled(ctx, true)
                                    enabled = true
                                }
                                cropPreview = null
                            }
                        }
                    },
                )
            }
        },
    ) {
        SettingsPage(title = "个性化（Beta）", onBack = onBack, scrollState = scrollState) {
            Spacer(Modifier.height(8.dp))
            SettingsSectionTitle("壁纸")
            SettingsCard {
                BasicComponent(
                    title = "自定义壁纸",
                    summary = if (picture == null) {
                        "开启前需要先从相册选一张图片"
                    } else {
                        "已保存到本机 · ${picture.width}×${picture.height}px"
                    },
                    endActions = {
                        if (loaded) {
                            LiquidGlassSwitch(
                                checked = enabled,
                                onCheckedChange = { next ->
                                    enabled = next
                                    if (next && picture == null) {
                                        // 无图可开：先去选图，选成功再由选择器回调翻开关
                                        openPicker()
                                    } else {
                                        Wallpaper.setEnabled(ctx, next)
                                    }
                                },
                                backdropColor = cardColor,
                            )
                        }
                    },
                )
                BasicComponent(
                    title = "选择壁纸",
                    summary = "从相册选一张并自由截选位置，原图高清晰仅存本机",
                    endActions = {
                        Icon(
                            Icons.Outlined.ChevronRight,
                            null,
                            Modifier.size(17.dp),
                            tint = MiuixTheme.colorScheme.onBackgroundVariant,
                        )
                    },
                    onClick = { openPicker() },
                )
                if (hasSource || picture != null) {
                    BasicComponent(
                        title = "调整壁纸位置",
                        summary = "在保留的完整原图中重新拖动与缩放取景区域",
                        endActions = {
                            Icon(
                                Icons.Outlined.ChevronRight,
                                null,
                                Modifier.size(17.dp),
                                tint = MiuixTheme.colorScheme.onBackgroundVariant,
                            )
                        },
                        onClick = {
                            scope.launch {
                                val preview = Wallpaper.loadSourcePreview(ctx)
                                if (preview == null) {
                                    Toast.makeText(ctx, "未找到壁纸原图，请重新选择", Toast.LENGTH_SHORT).show()
                                } else {
                                    cropPreview = preview
                                }
                            }
                        },
                    )
                }
                SliderRow(
                    title = "压暗强度",
                    subtitle = "越高越好读，越低越看得清壁纸",
                    value = { Wallpaper.dim.value },
                    valueRange = 0f..SettingsStore.WALLPAPER_DIM_MAX,
                    backdrop = sliderBackdrop,
                    onChanged = { Wallpaper.setDim(ctx, it) },
                )
                SliderRow(
                    title = "模糊程度",
                    subtitle = "虚化壁纸，减少杂色干扰",
                    value = { Wallpaper.blur.value },
                    valueRange = 0f..SettingsStore.WALLPAPER_BLUR_MAX,
                    backdrop = sliderBackdrop,
                    onChanged = { Wallpaper.setBlur(ctx, it) },
                )
                BasicComponent(
                    title = "在所有页面显示",
                    summary = if (global) "所有页面都以壁纸为背板" else "仅课表页透出壁纸",
                    endActions = {
                        if (loaded) {
                            LiquidGlassSwitch(
                                checked = global,
                                onCheckedChange = { next ->
                                    global = next
                                    Wallpaper.setGlobal(ctx, next)
                                },
                                backdropColor = cardColor,
                            )
                        }
                    },
                )
                if (picture != null) {
                    BasicComponent(
                        title = "移除壁纸",
                        titleColor = BasicComponentDefaults.titleColor(
                            color = MiuixTheme.colorScheme.error,
                        ),
                        onClick = { showRemoveConfirm = true },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Box(Modifier.onGloballyPositioned { appIconSectionY = it.positionInParent().y.toInt() }) {
                SettingsSectionTitle("应用图标")
            }
            SettingsCard {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppIconStyle.entries.forEach { style ->
                        val selected = currentIcon == style
                        val previewImg = remember(style.previewResId) {
                            runCatching {
                                ContextCompat.getDrawable(ctx, style.previewResId)?.toBitmap()?.asImageBitmap()
                            }.getOrNull()
                        }
                        val accent = MaterialTheme.colorScheme.primary
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (selected) accent.copy(alpha = 0.08f)
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f),
                                )
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) accent else Color.Transparent,
                                    shape = RoundedCornerShape(16.dp),
                                )
                                .clickable {
                                    if (!selected) {
                                        Haptics.tap()
                                        pendingIcon = style
                                    }
                                }
                                .padding(vertical = 14.dp, horizontal = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.size(62.dp)) {
                                if (previewImg != null) {
                                    Image(
                                        bitmap = previewImg,
                                        contentDescription = style.title,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(16.dp)),
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = "已选中",
                                        tint = accent,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .size(20.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                style.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onBackground,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                style.subtitle,
                                fontSize = 11.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "说明：受 Android 系统机制限制，切换桌面图标时应用可能会短暂闪退/重启以刷新桌面（1–3 秒生效），极少数系统桌面可能会把图标挪到桌面末尾。",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = 32.dp),
            )

            Spacer(Modifier.height(16.dp))
            SettingsSectionTitle("主题")
            SettingsCard {
                BasicComponent(
                    title = "主题模式",
                    summary = themeModeSummary(themeMode),
                    modifier = Modifier
                        .glassPopupAnchorRow(themeAnchor)
                        .onGloballyPositioned { themeRowBounds = it.boundsInWindow() },
                    endActions = {
                        // 值+箭头整行交给锚点：展开时一起淡出，并作为弹层收拢端点
                        Row(
                            modifier = Modifier.glassPopupAnchorValue(themeAnchor),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                themeModeLabel(themeMode),
                                fontSize = MiuixTheme.textStyles.body2.fontSize,
                                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                            )
                            Spacer(Modifier.width(2.dp))
                            Icon(
                                Icons.Outlined.ChevronRight,
                                null,
                                Modifier.size(17.dp).rotate(if (showThemeMenu) 90f else 0f),
                                tint = MiuixTheme.colorScheme.onBackgroundVariant.copy(alpha = 0.45f),
                            )
                        }
                    },
                    onClick = { showThemeMenu = true },
                    role = Role.DropdownList,
                )
                // 平板端 UI（Beta）开关：只在宽屏（≥600dp）设备显示；手机端不出现。
                // 与主题模式同卡直排、不加行分割线（分组卡内统一无分割线）
                if (LocalConfiguration.current.screenWidthDp >= 600) {
                    BasicComponent(
                        title = "启用平板端 UI（Beta）",
                        summary = if (TabletUi.enabled.value) {
                            "已启用：侧栏导航、设置分屏与平板切页"
                        } else {
                            "关闭时使用手机端界面布局（底栏 + 覆盖式页面）"
                        },
                        endActions = {
                            LiquidGlassSwitch(
                                checked = TabletUi.enabled.value,
                                onCheckedChange = { next -> TabletUi.setEnabled(ctx, next) },
                                backdropColor = cardColor,
                            )
                        },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            SettingsSectionTitle("说明")
            // 提醒单独成段并用错误色：可读性是壁纸功能的头号副作用，不能混在长段落里
            Text(
                "提醒：壁纸会从文字下方透出，画面复杂或偏亮时页面会变难读。" +
                    "若觉得看不清，优先调高「压暗强度」，必要时关闭壁纸。",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 32.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "壁纸铺在整屏背板层，玻璃底栏与顶栏按钮会折射它，课程卡片和文字仍压在实色上。\n" +
                    "压暗是盖一层黑色遮罩（浅深色都只压暗，最高 85%）；模糊需 Android 12 及以上。" +
                    "桌面小部件由系统渲染，不跟随壁纸。",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onBackgroundVariant,
                modifier = Modifier.padding(horizontal = 32.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun themeModeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> "跟随系统"
    ThemeMode.FOLLOW_WALLPAPER -> "跟随壁纸"
    ThemeMode.LIGHT -> "浅色模式"
    ThemeMode.DARK -> "深色模式"
}

private fun themeModeSummary(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> "深浅色跟随系统设置"
    ThemeMode.FOLLOW_WALLPAPER -> "按壁纸明暗自动切换；壁纸未开启时跟随系统"
    ThemeMode.LIGHT -> "始终使用浅色界面"
    ThemeMode.DARK -> "始终使用深色界面"
}

/**
 * 滑杆行：标题 + 说明 + 官方 LiquidSlider（拖动即时预览，写盘在 [Wallpaper] 内防抖）。
 *
 * ★ `value` 必须是**读活状态的 lambda**：`LiquidSlider` 里的 `DampedDragAnimation` 与
 * `snapshotFlow { value() }` 都只认首次组合传入的那个 lambda（remember(animationScope)，
 * 换 key 不了）。传组合期快照 Float 的话，拖动一停就被旧值 `updateValue` 拉回原位，
 * 表现就是「只能点按、拖不动」。
 */
@Composable
private fun SliderRow(
    title: String,
    subtitle: String,
    value: () -> Float,
    valueRange: ClosedFloatingPointRange<Float>,
    backdrop: Backdrop,
    onChanged: (Float) -> Unit,
) {
    val span = valueRange.endInclusive - valueRange.start
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(
            title,
            fontSize = MiuixTheme.textStyles.headline1.fontSize,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            subtitle,
            fontSize = MiuixTheme.textStyles.body2.fontSize,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(12.dp))
        LiquidSlider(
            value = value,
            onValueChange = { v ->
                // 每跨 5% 量程振一次，连续拖动不会每像素都响
                val steps = 20f / span
                if ((value() * steps).roundToInt() != (v * steps).roundToInt()) Haptics.tick()
                onChanged(v.coerceIn(valueRange))
            },
            valueRange = valueRange,
            visibilityThreshold = 0.01f,
            backdrop = backdrop,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
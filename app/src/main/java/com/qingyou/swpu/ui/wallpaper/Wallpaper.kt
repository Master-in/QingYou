package com.qingyou.swpu.ui.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.qingyou.swpu.QingYouApplication
import com.qingyou.swpu.data.pref.SettingsStore
import com.qingyou.swpu.data.pref.ThemeMode
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 自定义壁纸（Beta）运行时通道。
 *
 * 与 [com.qingyou.swpu.ui.glass.Haptics] 同构：启动读一次偏好进状态、设置页写穿，
 * 绘制侧只读状态不查盘——所以壁纸改动立即生效，不需要重启。
 *
 * 图片必须落地成 `filesDir` 下的固定文件：系统相册选择器（Photo Picker）**不给持久化
 * URI 授权**，选完离开进程就失效，只有复制成本地文件才能下次启动继续用。
 */
object Wallpaper {

    /** 裁切输出长边安全上限（4K 级别，兼顾原图清晰度与内存安全）。 */
    private const val MAX_EDGE = 3840
    private const val PREVIEW_MAX_EDGE = 2048
    private const val FILE_NAME = "wallpaper.png"
    private const val LEGACY_FILE_NAME = "wallpaper.jpg"
    private const val SOURCE_FILE_NAME = "wallpaper_source.bin"
    private const val SAVE_DEBOUNCE_MS = 250L

    /** 取色采样边长（逐像素求均值只在 16×16 上做）。 */
    private const val SAMPLE_EDGE = 16

    /** 条带行数：末 4 行 ≈ 壁纸下部 25%，覆盖玻璃底栏所在区域。 */
    private const val BAND_ROWS = 4

    /** 亮背板阈值：亮度高于它走「浅底深墨」，否则「深底亮墨」。 */
    private const val LIGHT_BACKDROP_LUM = 0.5f

    /** 浅底用的深墨 / 深底用的亮墨（[adaptiveInk] 与底部 chrome 共用同一组）。 */
    private val InkOnLight = Color(0xFF161616)
    private val InkOnDark = Color(0xFFF6F6F6)

    val enabled = mutableStateOf(false)

    /** true = 全局背板（所有页面与玻璃件统一折射壁纸）；false = 仅课表页。 */
    val global = mutableStateOf(true)

    /** 黑色压暗遮罩的不透明度 0..[SettingsStore.WALLPAPER_DIM_MAX]（明暗两色下都只压暗）。 */
    val dim = mutableStateOf(SettingsStore.WALLPAPER_DIM_DEFAULT)

    /** 壁纸高斯模糊半径（dp），0 = 不糊。 */
    val blur = mutableStateOf(SettingsStore.WALLPAPER_BLUR_DEFAULT)

    val bitmap = mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)

    /**
     * 展示用壁纸：按 [blur] 预烘的模糊版本（0 时就是原图）。
     * 页面与所有程序化背板共用这一张，模糊口径完全一致；
     * 预烘后绘制不再走 Modifier.blur（每帧模糊会把滚动帧率拖垮，实测 p90 27ms → 13ms）。
     */
    val displayBitmap = mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)

    /** 壁纸平均色（解码/导入时算一次）：驱动直接画在背板上的文字自适应取色。 */
    val avgColor = mutableStateOf(Color.Unspecified)

    /**
     * 壁纸**屏幕下缘条带**均色（与 [avgColor] 同一次采样算出）：驱动玻璃底栏的深浅样式。
     * 整图均色会把顶部天空、亮部一起平均掉，判不出底栏背后到底是亮是暗。
     */
    val bottomColor = mutableStateOf(Color.Unspecified)

    /** 壁纸是否真的在画：开关开 + 位图解码成功（缺一个都不能让页面把底色让出来）。 */
    val shown: Boolean get() = enabled.value && bitmap.value != null

    /** 是否作为全局背板——true 时各页面根底与顶栏底色让位给壁纸。 */
    val shownGlobally: Boolean get() = shown && global.value

    fun file(ctx: Context): File = File(ctx.filesDir, FILE_NAME)

    fun sourceFile(ctx: Context): File = File(ctx.filesDir, SOURCE_FILE_NAME)

    fun hasSource(ctx: Context): Boolean =
        sourceFile(ctx).exists() || file(ctx).exists() || File(ctx.filesDir, LEGACY_FILE_NAME).exists()

    private fun existingDisplayFile(ctx: Context): File? = when {
        file(ctx).exists() -> file(ctx)
        File(ctx.filesDir, LEGACY_FILE_NAME).exists() -> File(ctx.filesDir, LEGACY_FILE_NAME)
        else -> null
    }

    private fun existingSourceFile(ctx: Context): File? = when {
        sourceFile(ctx).exists() -> sourceFile(ctx)
        else -> existingDisplayFile(ctx)
    }

    /**
     * 整屏铺底（页面根 / 顶栏底色）在全局壁纸期间让位给背板壁纸，其余情况原样返回。
     * 只用于「整屏铺底」：磨砂 tint、分组卡片底色必须继续用实色，否则盖不住滚动内容。
     */
    fun pageBase(base: Color): Color = if (shownGlobally) Color.Transparent else base

    /**
     * 仅深色模式让位给壁纸：浅色保持不透明 [base]，深色才透明露出背板。
     * 设置/工具族页面用——浅色下若让位，压暗后的深色壁纸会从近白卡片/磨砂间透出，
     * 既与浅色观感冲突又破坏文字对比；深色下让位则与暗色主题一致。
     */
    @Composable
    fun pageBaseDarkYield(base: Color): Color =
        if (isSystemInDarkTheme()) pageBase(base) else base

    /**
     * 壁纸有效背板色：均色被黑色压暗遮罩（[dim]）压暗后的等效色，即
     * `lerp(均色, 黑, dim)`（与捕获层「壁纸×(1-dim) + 黑×dim」一致）。
     * 无壁纸时返回 [fallback]。用于磨砂 tint 等需要「与壁纸融合」的实色场景。
     */
    @Composable
    fun effectiveBackdropColor(fallback: Color): Color {
        val a = avgColor.value
        if (!shown || a == Color.Unspecified) return fallback
        return lerp(a, Color.Black, dim.value)
    }

    /**
     * 位图取色：缩到 16×16 再逐像素求均值（O(256)，解码/导入时各算一次），
     * 一次同时产出整图均色 [avgColor] 与下缘条带均色 [bottomColor]（末 [BAND_ROWS] 行）。
     * 不直接用原图逐像素——大图解码后逐点 getPixel 会卡 IO 线程。
     */
    private fun sampleAverages(bmp: Bitmap) {
        val small = runCatching {
            Bitmap.createScaledBitmap(bmp, SAMPLE_EDGE, SAMPLE_EDGE, true)
        }.getOrNull()
        if (small == null) {
            avgColor.value = Color.Unspecified
            bottomColor.value = Color.Unspecified
            return
        }
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        var br = 0L; var bg = 0L; var bb = 0L; var bn = 0
        val bandStart = small.height - BAND_ROWS
        for (y in 0 until small.height) {
            val inBand = y >= bandStart
            for (x in 0 until small.width) {
                val p = small.getPixel(x, y)
                val pr = (p shr 16) and 0xFF
                val pg = (p shr 8) and 0xFF
                val pb = p and 0xFF
                r += pr; g += pg; b += pb; n++
                if (inBand) {
                    br += pr; bg += pg; bb += pb; bn++
                }
            }
        }
        if (small !== bmp) small.recycle()
        avgColor.value = if (n == 0) {
            Color.Unspecified
        } else {
            Color(r.toFloat() / n / 255f, g.toFloat() / n / 255f, b.toFloat() / n / 255f)
        }
        bottomColor.value = if (bn == 0) {
            Color.Unspecified
        } else {
            Color(br.toFloat() / bn / 255f, bg.toFloat() / bn / 255f, bb.toFloat() / bn / 255f)
        }
    }

    /**
     * 有效背板相对亮度 0..1：壁纸均色被黑色压暗遮罩（[dim]）压暗后的亮度。
     * 捕获层叠放为「壁纸像素 ×(1-dim) + 黑 ×dim」，故亮度按 (1-dim) 线性衰减。
     * 无壁纸（未显示或均色缺失）返回 -1，调用方据此回落到主题色。
     */
    fun backdropLuminance(): Float {
        val a = avgColor.value
        if (!shown || a == Color.Unspecified) return -1f
        return a.luminance() * (1f - dim.value)
    }

    /**
     * 屏幕下缘条带的有效亮度（算法同 [backdropLuminance]，只是换成 [bottomColor]）。
     * 无壁纸/条带缺失返回 -1。
     */
    fun bottomLuminance(): Float {
        val a = bottomColor.value
        if (!shown || a == Color.Unspecified) return -1f
        return a.luminance() * (1f - dim.value)
    }

    /**
     * 直接画在页面背板（壁纸）上的前景自适应取色：背板亮 → 深墨、背板暗 → 亮墨。
     * 无壁纸时原样返回 [fallback]（主题色），不改变既有色板。
     * 仅用于「文字/图标直接落在让位给壁纸的页面底」处——卡片、课程块等有自己的不透明底，
     * 不该走这里。[variant] 为次要文字：在自适应墨色上再降一档不透明度。
     */
    @Composable
    fun adaptiveInk(fallback: Color, variant: Boolean = false): Color {
        val lum = backdropLuminance()
        if (lum < 0f) return fallback
        val base = if (lum > LIGHT_BACKDROP_LUM) InkOnLight else InkOnDark
        return if (variant) base.copy(alpha = 0.78f) else base
    }

    /**
     * 屏幕下缘的浮层 chrome（玻璃标签栏）该走深色还是浅色样式。
     *
     * 这两处玻璃折射的是【壁纸下部】，跟整图均色常常相反（天空亮、地面暗），
     * 所以判定只能用 [bottomLuminance]；否则浅色主题在暗地面壁纸上会画出
     * 「近白底 + 深墨」，控件边缘和图标一起糊掉——用户反馈的「辨识度差」。
     * [backdropIsWallpaper] 必须如实传：底栏背后画的是页面实底时（未开全局背板且不在
     * 课表页）壁纸不参与，一切照系统主题。
     */
    @Composable
    fun prefersDarkChrome(backdropIsWallpaper: Boolean = shown): Boolean {
        val lum = if (backdropIsWallpaper) bottomLuminance() else -1f
        return if (lum < 0f) isSystemInDarkTheme() else lum <= LIGHT_BACKDROP_LUM
    }

    /**
     * 底栏 chrome 的前景墨色：壁纸决定时给不透明实色（亮墨/深墨），
     * 否则原样返回 [fallback]（主题色）。与 [prefersDarkChrome] 同源，两者不会打架。
     */
    @Composable
    fun chromeInk(fallback: Color, backdropIsWallpaper: Boolean = shown): Color {
        if (bottomLuminance() < 0f || !backdropIsWallpaper) return fallback
        return if (prefersDarkChrome(true)) InkOnDark else InkOnLight
    }

    /** 启动挂载（Application.onCreate）：偏好同步读，位图解码丢给 IO 协程。 */
    fun attach(ctx: Context) {
        val store = QingYouApplication.deps(ctx).store
        enabled.value = store.loadWallpaperEnabled()
        global.value = store.loadWallpaperGlobal()
        dim.value = store.loadWallpaperDim()
        blur.value = store.loadWallpaperBlur()
        if (!enabled.value) {
            // 无壁纸：清掉失效的「跟随壁纸」模式（回落跟随系统）
            fallbackThemeIfFollowingWallpaper(ctx)
            return
        }
        // 启动不改主题模式：自动「跟随壁纸」只发生在启用/更换壁纸那一刻，
        // 之后用户手动选择的模式重启后保持
        fireAndForgetDecode(ctx)
    }

    /** 主题模式联动（异步写盘；与当前值相同则跳过）。 */
    private fun applyThemeModeAsync(ctx: Context, mode: ThemeMode) {
        saveScope.launch {
            val store = QingYouApplication.deps(ctx).store
            if (store.loadThemeMode() != mode) store.saveThemeMode(mode)
        }
    }

    /** 壁纸不存在/被移除时，若主题还停在「跟随壁纸」则回落跟随系统。 */
    private fun fallbackThemeIfFollowingWallpaper(ctx: Context) {
        saveScope.launch {
            val store = QingYouApplication.deps(ctx).store
            if (store.loadThemeMode() == ThemeMode.FOLLOW_WALLPAPER) {
                store.saveThemeMode(ThemeMode.SYSTEM)
            }
        }
    }

    private fun fireAndForgetDecode(ctx: Context) {
        // 与 MainActivity 冷启动预热同一手法：没有应用级 scope，解码失败只是这次不显示壁纸
        CoroutineScope(Dispatchers.IO).launch { decodeInPlace(ctx) }
    }

    private suspend fun decodeInPlace(ctx: Context) = withContext(Dispatchers.IO) {
        val f = existingDisplayFile(ctx)
        if (f == null) {
            // 文件被清理（如「清除数据」外的手动删档）：开关跟着落回，避免设置页显示开着却无图
            enabled.value = false
            bitmap.value = null
            displayBitmap.value = null
            avgColor.value = Color.Unspecified
            bottomColor.value = Color.Unspecified
            fallbackThemeIfFollowingWallpaper(ctx)
            return@withContext
        }
        val bmp = decodeOrientedBitmap(f, MAX_EDGE)
        if (bmp == null) {
            enabled.value = false
            bitmap.value = null
            displayBitmap.value = null
            avgColor.value = Color.Unspecified
            bottomColor.value = Color.Unspecified
            fallbackThemeIfFollowingWallpaper(ctx)
        } else {
            sampleAverages(bmp)
            val image = bmp.asImageBitmap()
            bitmap.value = image
            displayBitmap.value = image
            scheduleDisplayRebuild(ctx, immediate = true)
        }
    }

    /** 读取本地图片文件（自动纠正 EXIF 旋转，按 [maxEdge] 安全限制长边）。 */
    private fun decodeOrientedBitmap(f: File, maxEdge: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(f.absolutePath, bounds) }
        val longEdge = max(bounds.outWidth, bounds.outHeight)
        if (longEdge <= 0) return null

        var sample = 1
        while (longEdge / (sample * 2) >= maxEdge) sample *= 2
        val raw = runCatching {
            BitmapFactory.decodeFile(
                f.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample },
            )
        }.getOrNull() ?: return null

        val orientation = runCatching {
            ExifInterface(f.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix().apply {
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    postRotate(90f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    postRotate(270f)
                    postScale(-1f, 1f)
                }
            }
        }
        val oriented = if (!matrix.isIdentity) {
            runCatching {
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
                    .also { if (it !== raw) raw.recycle() }
            }.getOrDefault(raw)
        } else {
            raw
        }

        return if (max(oriented.width, oriented.height) > maxEdge) {
            val k = maxEdge.toFloat() / max(oriented.width, oriented.height)
            Bitmap.createScaledBitmap(
                oriented,
                (oriented.width * k).roundToInt().coerceAtLeast(1),
                (oriented.height * k).roundToInt().coerceAtLeast(1),
                true,
            ).also { if (it !== oriented) oriented.recycle() }
        } else {
            oriented
        }
    }

    /**
     * 把相册选中的原始图片文件无损拷入私有目录，并解码一份预览图供裁切/取景使用。
     * 失败返回 null。
     */
    suspend fun saveSourceFromUri(ctx: Context, uri: Uri): ImageBitmap? = withContext(Dispatchers.IO) {
        val tmp = File(ctx.filesDir, "$SOURCE_FILE_NAME.tmp")
        val copied = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { out -> input.copyTo(out) }
                true
            } ?: false
        }.getOrDefault(false)
        if (!copied) {
            tmp.delete()
            return@withContext null
        }
        val preview = decodeOrientedBitmap(tmp, PREVIEW_MAX_EDGE)
        if (preview == null) {
            tmp.delete()
            return@withContext null
        }
        val dst = sourceFile(ctx)
        dst.delete()
        if (!tmp.renameTo(dst)) {
            tmp.delete()
            preview.recycle()
            return@withContext null
        }
        preview.asImageBitmap()
    }

    /** 从本机保存的原图（或已裁切壁纸）加载预览位图以重新调整位置。 */
    suspend fun loadSourcePreview(ctx: Context): ImageBitmap? = withContext(Dispatchers.IO) {
        val f = existingSourceFile(ctx) ?: return@withContext null
        decodeOrientedBitmap(f, PREVIEW_MAX_EDGE)?.asImageBitmap()
    }

    /**
     * 按归一化取景范围 `(left..right, top..bottom)` 从原图无损裁切并保存为 PNG。
     * 返回 null 表示成功，否则是错误信息。
     */
    suspend fun cropAndSaveFromSource(
        ctx: Context,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ): String? = withContext(Dispatchers.IO) {
        val srcFile = existingSourceFile(ctx) ?: return@withContext "未找到壁纸原图"
        val src = decodeOrientedBitmap(srcFile, MAX_EDGE) ?: return@withContext "壁纸原图解码失败"

        val l = left.coerceIn(0f, 1f)
        val t = top.coerceIn(0f, 1f)
        val r = right.coerceIn(0f, 1f)
        val b = bottom.coerceIn(0f, 1f)
        val x = (l * src.width).roundToInt().coerceIn(0, (src.width - 1).coerceAtLeast(0))
        val y = (t * src.height).roundToInt().coerceIn(0, (src.height - 1).coerceAtLeast(0))
        val cropW = ((r * src.width).roundToInt() - x).coerceIn(1, (src.width - x).coerceAtLeast(1))
        val cropH = ((b * src.height).roundToInt() - y).coerceIn(1, (src.height - y).coerceAtLeast(1))

        val cropped = runCatching {
            Bitmap.createBitmap(src, x, y, cropW, cropH)
        }.getOrElse {
            src.recycle()
            return@withContext "壁纸裁切失败"
        }
        if (cropped !== src) src.recycle()

        val sized = if (max(cropped.width, cropped.height) > MAX_EDGE) {
            val k = MAX_EDGE.toFloat() / max(cropped.width, cropped.height)
            Bitmap.createScaledBitmap(
                cropped,
                (cropped.width * k).roundToInt().coerceAtLeast(1),
                (cropped.height * k).roundToInt().coerceAtLeast(1),
                true,
            ).also { if (it !== cropped) cropped.recycle() }
        } else {
            cropped
        }

        val tmp = File(ctx.filesDir, "$FILE_NAME.tmp")
        val saved = runCatching {
            tmp.outputStream().use { sized.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }.getOrDefault(false)
        if (!saved) {
            tmp.delete()
            return@withContext "壁纸保存失败"
        }
        file(ctx).delete()
        File(ctx.filesDir, LEGACY_FILE_NAME).delete()
        if (!tmp.renameTo(file(ctx))) {
            tmp.delete()
            return@withContext "壁纸保存失败"
        }
        sampleAverages(sized)
        val image = sized.asImageBitmap()
        bitmap.value = image
        displayBitmap.value = image
        scheduleDisplayRebuild(ctx, immediate = true)
        applyThemeModeAsync(ctx, ThemeMode.FOLLOW_WALLPAPER)
        null
    }

    /**
     * 兼容旧入口：把选中的图片整张保留原图并按屏幕等效比例直接保存。
     */
    suspend fun import(ctx: Context, uri: Uri): String? {
        if (saveSourceFromUri(ctx, uri) == null) return "所选图片无法解析或解码失败"
        return cropAndSaveFromSource(ctx, 0f, 0f, 1f, 1f)
    }

    /** 开关/强度/范围写穿：设置页调用，UI 侧立即重组。 */
    fun setEnabled(ctx: Context, value: Boolean) {
        QingYouApplication.deps(ctx).store.saveWallpaperEnabled(value)
        enabled.value = value
        if (value) {
            // 启用壁纸：自动切到「跟随壁纸」
            applyThemeModeAsync(ctx, ThemeMode.FOLLOW_WALLPAPER)
            if (bitmap.value == null) fireAndForgetDecode(ctx)
        } else {
            // 关闭/移除壁纸：自动切回「跟随系统」
            applyThemeModeAsync(ctx, ThemeMode.SYSTEM)
        }
    }

    fun setGlobal(ctx: Context, value: Boolean) {
        QingYouApplication.deps(ctx).store.saveWallpaperGlobal(value)
        global.value = value
    }

    private val saveScope = CoroutineScope(Dispatchers.IO)
    private var dimSaveJob: Job? = null
    private var blurSaveJob: Job? = null

    fun setDim(ctx: Context, value: Float) {
        val v = value.coerceIn(0f, SettingsStore.WALLPAPER_DIM_MAX)
        dim.value = v
        val store = QingYouApplication.deps(ctx).store
        dimSaveJob = debouncedSave(dimSaveJob) { store.saveWallpaperDim(v) }
    }

    fun setBlur(ctx: Context, value: Float) {
        val v = value.coerceIn(0f, SettingsStore.WALLPAPER_BLUR_MAX)
        blur.value = v
        val store = QingYouApplication.deps(ctx).store
        blurSaveJob = debouncedSave(blurSaveJob) { store.saveWallpaperBlur(v) }
        // 模糊立即作用到展示位图（防抖 120ms）：拖动过程按段刷新，松手一次定稿
        scheduleDisplayRebuild(ctx, immediate = false)
    }

    private val displayScope = CoroutineScope(Dispatchers.Default)
    private var displayJob: Job? = null

    /**
     * 预烘「展示用壁纸」：按当前 [blur] 做高斯近似模糊。
     *
     * 做法：缩小 1/n → 3 轮盒式模糊 → 绘制时双线性放大。n 与半径挂钩，
     * 观感与原先 Modifier.blur 大半径效果对齐；缩略图只有几百像素宽，
     * 烘一次几十毫秒，之后每帧绘制只是一次普通位图拉伸。
     */
    private fun scheduleDisplayRebuild(ctx: Context, immediate: Boolean) {
        displayJob?.cancel()
        displayJob = displayScope.launch {
            if (!immediate) delay(120)
            val src = bitmap.value ?: return@launch
            val radiusDp = blur.value
            displayBitmap.value = if (radiusDp <= 0.5f) {
                src
            } else {
                val density = ctx.resources.displayMetrics.density
                soften(src, radiusDp * density) ?: src
            }
        }
    }

    private fun soften(src: androidx.compose.ui.graphics.ImageBitmap, radiusPx: Float): androidx.compose.ui.graphics.ImageBitmap? =
        runCatching {
            val bmp = src.asAndroidBitmap()
            val n = (radiusPx / 4f).roundToInt().coerceIn(2, 64)
            val w = (bmp.width / n).coerceAtLeast(8)
            val h = (bmp.height / n).coerceAtLeast(8)
            val small = Bitmap.createScaledBitmap(bmp, w, h, true)
            val blurred = boxBlur(small, ((radiusPx / n) / 2f).roundToInt().coerceIn(1, 8))
            if (blurred !== small) small.recycle()
            blurred.asImageBitmap()
        }.getOrNull()

    /** 3 轮横纵盒式模糊 ≈ 高斯；只在小图上做，代价可忽略。 */
    private fun boxBlur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
        val tmp = IntArray(w * h)
        repeat(3) {
            boxBlurPass(pixels, tmp, w, h, radius, horizontal = true)
            boxBlurPass(tmp, pixels, w, h, radius, horizontal = false)
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            it.setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    private fun boxBlurPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val outer = if (horizontal) h else w
        val len = if (horizontal) w else h
        val stride = if (horizontal) 1 else w
        val win = 2 * r + 1
        for (o in 0 until outer) {
            val base = if (horizontal) o * w else o
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val p = src[base + i.coerceIn(0, len - 1) * stride]
                sa += p ushr 24
                sr += (p shr 16) and 0xFF
                sg += (p shr 8) and 0xFF
                sb += p and 0xFF
            }
            for (i in 0 until len) {
                dst[base + i * stride] = ((sa / win) shl 24) or
                    ((sr / win) shl 16) or ((sg / win) shl 8) or (sb / win)
                val pOut = src[base + (i - r).coerceIn(0, len - 1) * stride]
                val pIn = src[base + (i + r + 1).coerceIn(0, len - 1) * stride]
                sa += (pIn ushr 24) - (pOut ushr 24)
                sr += ((pIn shr 16) and 0xFF) - ((pOut shr 16) and 0xFF)
                sg += ((pIn shr 8) and 0xFF) - ((pOut shr 8) and 0xFF)
                sb += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }
    }

    /**
     * 滑杆每帧回调：状态先改让背板立即跟手，写盘防抖 250ms
     * ——SettingsStore 是 runBlocking 同步写，逐帧落盘会拖垮拖动。
     */
    private fun debouncedSave(previous: Job?, persist: () -> Unit): Job {
        previous?.cancel()
        return saveScope.launch {
            delay(SAVE_DEBOUNCE_MS)
            persist()
        }
    }

    /** 移除壁纸文件并关掉开关（设置页「移除壁纸」）。 */
    suspend fun clear(ctx: Context) = withContext(Dispatchers.IO) {
        dimSaveJob?.cancel()
        blurSaveJob?.cancel()
        runCatching { file(ctx).delete() }
        runCatching { sourceFile(ctx).delete() }
        runCatching { File(ctx.filesDir, LEGACY_FILE_NAME).delete() }
        bitmap.value = null
        displayBitmap.value = null
        avgColor.value = Color.Unspecified
        bottomColor.value = Color.Unspecified
        setEnabled(ctx, false)
    }
}

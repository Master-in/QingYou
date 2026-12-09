package com.qingyou.swpu.ui.exams

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrowseGallery
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.Grade
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingyou.swpu.QingYouApplication
import com.qingyou.swpu.data.color.courseColorsForIndex
import com.qingyou.swpu.data.color.kCoursePalette
import com.qingyou.swpu.data.model.ExamRecord
import com.qingyou.swpu.data.model.GradeRecord
import com.qingyou.swpu.data.model.GradeStats
import com.qingyou.swpu.data.model.Semester
import com.qingyou.swpu.data.model.computeGradeStats
import com.qingyou.swpu.data.model.examCountdownText
import com.qingyou.swpu.data.model.formatExamDisplayTime
import com.qingyou.swpu.data.model.parseExamEnd
import com.qingyou.swpu.data.model.parseExamStart
import com.qingyou.swpu.data.net.EduException
import com.qingyou.swpu.ui.schedule.SchedulePageCache
import com.qingyou.swpu.ui.sync.DailySync
import com.qingyou.swpu.ui.ScreenScaffold
import com.qingyou.swpu.ui.LocalHostSuppressed
import com.qingyou.swpu.ui.LocalNavRailTitleAlpha
import com.qingyou.swpu.ui.glass.GlassDialog
import com.qingyou.swpu.ui.glass.GlassPopupSelectableItem
import com.qingyou.swpu.ui.glass.Haptics
import com.qingyou.swpu.ui.glass.PageGlassCard
import com.qingyou.swpu.ui.glass.KyantMiuixBackdrop
import com.qingyou.swpu.ui.glass.LayeredBackdrop
import com.qingyou.swpu.ui.glass.LocalMiuixBackdrop
import com.qingyou.swpu.ui.glass.LocalPageBackgroundBackdrop
import com.qingyou.swpu.ui.glass.PageBackgroundBackdrop

import com.qingyou.swpu.ui.wallpaper.Wallpaper
import com.qingyou.swpu.ui.theme.appCardBase
import com.qingyou.swpu.ui.theme.appPageBase
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.glass.GlassIconButton as MiuixGlassIconButton
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 考试页：左右滑动切换「考试时间 / 成绩」Tab，含倒计时、学期回退、缓存、主动刷新。
 * 对齐 Flutter ExamsPage。
 */
/**
 * 考试页跨切页状态缓存（同 SchedulePageCache：AnimatedContent 切走销毁、
 * 返回时恢复上次数据，避免重新网络加载闪 loading）。
 *
 * 数据字段一律用 snapshot state：每日同步（DailySync）跑在应用级作用域，
 * 用户停在考试页时它才刚取回新数据，普通 var 写入不会触发重组、页面会一直显示旧的。
 */
internal object ExamPageCache {
    val semestersState = mutableStateOf<List<Semester>>(emptyList())
    val pickedState = mutableStateOf<Semester?>(null)
    val examSemesterState = mutableStateOf<Semester?>(null)
    val examFallbackState = mutableStateOf<Semester?>(null)
    val examsState = mutableStateOf<List<ExamRecord>>(emptyList())
    val gradeSemesterState = mutableStateOf<Semester?>(null)
    val gradeFallbackState = mutableStateOf<Semester?>(null)
    val gradesState = mutableStateOf<List<GradeRecord>>(emptyList())
    val gradeStatsState = mutableStateOf(GradeStats(0.0, 0.0))

    /** 数据就绪过一次：回切时 loading 初值据此置 false（只在组合初读一次，不必是状态） */
    var loaded: Boolean = false

    /**
     * 首轮加载已结算（成功或空结果都算，错误不算）：回切/重进页面不再重跑 initLoad。
     * 旧实现只看「有没有数据」，本学期本来就没有考试时 loaded 永远为 false，
     * 每次重开软件都会把整条回退链再请求一遍。
     */
    var initDone: Boolean = false
    var gradeSettled: Boolean = false

    /** 登出时清空 */
    fun reset() {
        semestersState.value = emptyList()
        pickedState.value = null
        examSemesterState.value = null
        examFallbackState.value = null
        examsState.value = emptyList()
        gradeSemesterState.value = null
        gradeFallbackState.value = null
        gradesState.value = emptyList()
        gradeStatsState.value = GradeStats(0.0, 0.0)
        loaded = false
        initDone = false
        gradeSettled = false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamsScreen(
    onLogout: () -> Unit,
    onNavigate: (Int) -> Unit = {},
) {
    val ctx = LocalContext.current
    val app = QingYouApplication.deps(ctx)
    val scope = rememberCoroutineScope()

    // 数据状态直接委托页面缓存：每日同步写入后，停在本页也能立刻看到新数据
    var semesters by ExamPageCache.semestersState
    var picked by ExamPageCache.pickedState

    // 考试 tab
    var examSemester by ExamPageCache.examSemesterState
    var examFallback by ExamPageCache.examFallbackState
    var exams by ExamPageCache.examsState
    var examLoading by remember { mutableStateOf(!ExamPageCache.loaded) }
    var examError by remember { mutableStateOf<String?>(null) }

    // 成绩 tab
    var gradeSemester by ExamPageCache.gradeSemesterState
    var gradeFallback by ExamPageCache.gradeFallbackState
    var grades by ExamPageCache.gradesState
    var gradeStats by ExamPageCache.gradeStatsState
    // 回切时若缓存已有数据则不再转圈（initLoad 缓存短路不会触碰此状态）
    var gradeLoading by remember { mutableStateOf(!ExamPageCache.gradeSettled) }
    var gradeError by remember { mutableStateOf<String?>(null) }

    var showCountdown by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        app.store.displayPrefsFlow().collect { showCountdown = it.showExamCountdown }
    }
    var tab by remember { mutableIntStateOf(0) }
    // 顶栏「选择学期」= Miuix 玻璃弹层：点学期即切换
    var semMenuOpen by remember { mutableStateOf(false) }
    val semAnchor = rememberGlassPopupAnchor()
    var showRefreshConfirm by remember { mutableStateOf(false) }
    // 降级说明对话框（"回顾"按钮点击弹出）
    var showFallbackInfo by remember { mutableStateOf(false) }

    val pagerState = rememberPagerState(pageCount = { 2 })
    // 两个 tab 的列表状态：顶栏玻璃带/按钮悬浮态跟随激活页的真实滚动
    val examListState = rememberLazyListState()
    val gradeListState = rememberLazyListState()
    // 滑动 Pager 时同步 tab 状态（顶栏学期标题、按钮高亮跟随激活页）
    LaunchedEffect(pagerState) {
        androidx.compose.runtime.snapshotFlow { pagerState.currentPage }.collect { tab = it }
    }
    // 大标题折叠与背景带进度（与文档示例同款滚动行为）
    val scrollBehavior = MiuixScrollBehavior()
    // 折叠阶段 contentOffset 仍为 0；开始为负 = 内容真正滚到分段 Tab 下方，此时玻璃才上场
    val tabsMaterialShown by remember {
        derivedStateOf {
            // 有壁纸时标签条常驻滑动后的玻璃材质（模糊 + 阴影）：页面本身就是图，静止态
            // 也给通透/投影；无壁纸仍按滚动状态显隐
            Wallpaper.shownGlobally || scrollBehavior.state.contentOffset < -1f
        }
    }
    // 激活页的降级信息（"回顾"按钮显隐 + 对话框文案）
    val activeFallback = if (pagerState.currentPage == 0) examFallback else gradeFallback
    val activeFallbackLabel = if (pagerState.currentPage == 0) "考试安排" else "成绩"
    val activeCurrentLabel =
        if (pagerState.currentPage == 0) examSemester?.label else gradeSemester?.label

    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    // ---- 后台静默刷新（跨天 stale 缓存命中后） ----
    suspend fun refreshExamsInBackground(sem: Semester) {
        if (DailySync.isQuietHours()) return
        runCatching {
            val items = app.client.fetchExams(sem)
            app.cache.saveExams(sem, items)
            exams = items
        }
    }

    suspend fun refreshGradesInBackground(sem: Semester) {
        if (DailySync.isQuietHours()) return
        runCatching {
            val g = app.client.fetchGrades(sem)
            app.cache.saveGrades(sem, g)
            grades = g
            gradeStats = computeGradeStats(g)
        }
    }

    suspend fun loadExams(force: Boolean = false, showLoading: Boolean = true) {
        val initial = picked ?: return
        if (!force && DailySync.isQuietHours()) {
            val cached = app.cache.loadExams(initial)
            if (cached != null && cached.items.isNotEmpty()) {
                examSemester = initial
                exams = cached.items
                examFallback = null
                examLoading = false
                ExamPageCache.loaded = true
                return
            }
            val start = semesters.indexOf(initial).coerceAtLeast(0)
            for (i in start + 1 until semesters.size) {
                val older = app.cache.loadExams(semesters[i]) ?: continue
                if (older.items.isNotEmpty()) {
                    examSemester = semesters[i]
                    exams = older.items
                    examFallback = initial
                    examLoading = false
                    ExamPageCache.loaded = true
                    return
                }
            }
            examSemester = initial
            examFallback = null
            examLoading = false
            return
        }
        if (showLoading || exams.isEmpty()) examLoading = true
        examError = null
        examFallback = null
        try {
            val r = app.cache.fetchWithFallback(
                semesters = semesters,
                initial = initial,
                fetch = { app.client.fetchExams(it) },
                loadCache = { app.cache.loadExams(it) },
                saveCache = { s, items -> app.cache.saveExams(s, items) },
                forceRefresh = force,
                // 本学期没有考试时只从磁盘回退更早学期，避免每次冷启动逐学期联网探测
                probeOlderOnEmpty = false,
            )
            examSemester = r.semester
            exams = r.items
            examFallback = r.fallbackFrom
            examLoading = false
            if (exams.isNotEmpty() || grades.isNotEmpty()) ExamPageCache.loaded = true
            // 跨天旧缓存才需要后台刷新；每日同步正在跑时让给它，别重复打服务器
            if (r.stale && !DailySync.isRunning) {
                scope.launch { refreshExamsInBackground(r.semester) }
            }
        } catch (e: EduException) {
            examLoading = false
            if (force && DailySync.isQuietHours() && exams.isNotEmpty()) {
                toast(DailySync.QUIET_HOURS_HINT)
            } else {
                examError = if (DailySync.isQuietHours()) DailySync.QUIET_HOURS_HINT else e.message
            }
        } catch (e: Exception) {
            examLoading = false
            if (force && DailySync.isQuietHours() && exams.isNotEmpty()) {
                toast(DailySync.QUIET_HOURS_HINT)
            } else {
                examError = if (DailySync.isQuietHours()) DailySync.QUIET_HOURS_HINT else "网络错误：$e"
            }
        }
    }

    suspend fun loadGrades(force: Boolean = false, showLoading: Boolean = true) {
        val initial = picked ?: return
        if (!force && DailySync.isQuietHours()) {
            val cached = app.cache.loadGrades(initial)
            if (cached != null && cached.items.isNotEmpty()) {
                gradeSemester = initial
                grades = cached.items
                gradeStats = computeGradeStats(cached.items)
                gradeFallback = null
                gradeLoading = false
                ExamPageCache.loaded = true
                ExamPageCache.gradeSettled = true
                return
            }
            val start = semesters.indexOf(initial).coerceAtLeast(0)
            for (i in start + 1 until semesters.size) {
                val older = app.cache.loadGrades(semesters[i]) ?: continue
                if (older.items.isNotEmpty()) {
                    gradeSemester = semesters[i]
                    grades = older.items
                    gradeStats = computeGradeStats(older.items)
                    gradeFallback = initial
                    gradeLoading = false
                    ExamPageCache.loaded = true
                    ExamPageCache.gradeSettled = true
                    return
                }
            }
            gradeSemester = initial
            gradeFallback = null
            gradeLoading = false
            ExamPageCache.gradeSettled = true
            return
        }
        if (showLoading || grades.isEmpty()) gradeLoading = true
        gradeError = null
        gradeFallback = null
        try {
            val r = app.cache.fetchWithFallback(
                semesters = semesters,
                initial = initial,
                fetch = { app.client.fetchGrades(it) },
                loadCache = { app.cache.loadGrades(it) },
                saveCache = { s, items -> app.cache.saveGrades(s, items) },
                forceRefresh = force,
                probeOlderOnEmpty = false,
            )
            gradeSemester = r.semester
            grades = r.items
            gradeStats = computeGradeStats(r.items)
            gradeFallback = r.fallbackFrom
            gradeLoading = false
            if (exams.isNotEmpty() || grades.isNotEmpty()) ExamPageCache.loaded = true
            ExamPageCache.gradeSettled = true
            if (r.stale && !DailySync.isRunning) {
                scope.launch { refreshGradesInBackground(r.semester) }
            }
        } catch (e: EduException) {
            gradeLoading = false
            if (force && DailySync.isQuietHours() && grades.isNotEmpty()) {
                toast(DailySync.QUIET_HOURS_HINT)
            } else {
                gradeError = if (DailySync.isQuietHours()) DailySync.QUIET_HOURS_HINT else e.message
            }
        } catch (e: Exception) {
            gradeLoading = false
            if (force && DailySync.isQuietHours() && grades.isNotEmpty()) {
                toast(DailySync.QUIET_HOURS_HINT)
            } else {
                gradeError = if (DailySync.isQuietHours()) DailySync.QUIET_HOURS_HINT else "网络错误：$e"
            }
        }
    }

    suspend fun loadAll(force: Boolean = false, showLoading: Boolean = true) {
        loadExams(force, showLoading)
        loadGrades(force, showLoading)
    }

    /**
     * 冷启动只读盘：先把缓存摆出来（当前学期没有就回退更早学期的非空缓存），
     * 每日同步再慢都不该让整页转圈。全屏 loading 只留给「磁盘上确实没有任何数据」。
     * 不碰 [ExamPageCache.loaded] / [ExamPageCache.gradeSettled]：同步写页面数据
     * 的门控仍按原逻辑走，避免挡住后面新取到的当前学期数据。
     */
    suspend fun hydrateCachedExamData() {
        val sems = semesters.ifEmpty {
            app.cache.loadCachedSemestersWithData()
                .ifEmpty { app.cache.loadCachedSemesters() }
        }
        if (sems.isEmpty()) return
        semesters = sems
        if (picked == null) picked = Semester.pickPreferred(sems) ?: sems.first()
        val initial = picked ?: return
        val start = sems.indexOf(initial).let { if (it < 0) 0 else it }
        val today = LocalDate.now()

        if (exams.isEmpty()) {
            val cached = app.cache.loadExams(initial)
            if (cached != null && cached.items.isNotEmpty()) {
                examSemester = initial
                exams = cached.items
                examFallback = null
                examLoading = false
            } else {
                for (i in start + 1 until sems.size) {
                    val c = app.cache.loadExams(sems[i]) ?: continue
                    if (c.items.isNotEmpty()) {
                        examSemester = sems[i]
                        exams = c.items
                        examFallback = initial
                        examLoading = false
                        break
                    }
                }
                // 今天已确认过当前学期没有考试：空态也是有效结果，别一直转圈
                if (exams.isEmpty() && examLoading && cached != null && cached.fetchedAt == today) {
                    examSemester = initial
                    examFallback = null
                    examLoading = false
                }
            }
        }

        if (grades.isEmpty()) {
            val cached = app.cache.loadGrades(initial)
            if (cached != null && cached.items.isNotEmpty()) {
                gradeSemester = initial
                grades = cached.items
                gradeStats = computeGradeStats(cached.items)
                gradeFallback = null
                gradeLoading = false
            } else {
                for (i in start + 1 until sems.size) {
                    val c = app.cache.loadGrades(sems[i]) ?: continue
                    if (c.items.isNotEmpty()) {
                        gradeSemester = sems[i]
                        grades = c.items
                        gradeStats = computeGradeStats(c.items)
                        gradeFallback = initial
                        gradeLoading = false
                        break
                    }
                }
                if (grades.isEmpty() && gradeLoading && cached != null && cached.fetchedAt == today) {
                    gradeSemester = initial
                    gradeFallback = null
                    gradeLoading = false
                }
            }
        }
    }

    suspend fun initLoad() {
        // 切页返回：首轮已结算，数据从页面缓存恢复，跳过重复网络加载
        if (ExamPageCache.initDone) {
            examLoading = false
            gradeLoading = false
            examError = null
            gradeError = null
            return
        }
        // 冷启动先读盘再等同步：学期列表缓存 3 天过期后，整趟同步可能十几秒，
        // 不能让有缓存的考试/成绩页陪着全屏转圈（2026-11-04 用户反馈）
        if (!ExamPageCache.loaded) hydrateCachedExamData()
        // 冷启动可能直接恢复到考试页：AppRoot 的每日同步此时未必已被调度。
        // 本进程还没启动过同步才补一次 start，避免本页和每日同步对同一学期各取一份
        // 考试/成绩（用户反馈的「重开软件考试页重复触发拉取」）；
        // 已跑完时不再 start，否则会多等一轮「今天已完成」的短作业。
        if (!DailySync.hasStarted) DailySync.start(app)
        if (DailySync.isRunning) DailySync.awaitRunning()
        if (ExamPageCache.initDone) {
            examLoading = false
            gradeLoading = false
            examError = null
            gradeError = null
            return
        }
        // 学期列表：优先用每日同步已拿到的，其次磁盘缓存学期，最后才联网
        val sems = semesters
            .ifEmpty {
                app.cache.loadCachedSemestersWithData()
                    .ifEmpty { app.cache.loadCachedSemesters() }
            }
            .ifEmpty { runCatching { app.client.fetchSemesters() }.getOrDefault(emptyList()) }
        if (sems.isEmpty()) {
            examLoading = false
            gradeLoading = false
            examError = "未获取到学期信息"
            gradeError = examError
            return
        }
        semesters = sems
        // 每日同步可能已写入数据但还没设 picked；选中项必须补齐，否则刷新/切学期没有基准
        if (picked == null) picked = Semester.pickPreferred(sems) ?: sems.first()
        // 每日同步刚把当前学期的考试+成绩送进页面缓存：直接采用，别再落盘重读闪一帧 loading
        if (ExamPageCache.loaded && ExamPageCache.gradeSettled) {
            examLoading = false
            gradeLoading = false
            examError = null
            gradeError = null
            ExamPageCache.initDone = true
            return
        }
        // fetchWithFallback 命中当天缓存时不联网；空结果也算结算，不因「没数据」反复重取。
        // 已经读过盘并展示时不再翻回全屏 loading（同步刚结束，这轮通常只是读缓存）
        loadAll(showLoading = false)
        if (examError == null && gradeError == null) ExamPageCache.initDone = true
    }

    LaunchedEffect(Unit) { initLoad() }

    // ---- 当前显示学期标题：跟随激活 tab ----
    val currentSemester = if (tab == 0) examSemester else gradeSemester

    fun doRefresh(force: Boolean) {
        scope.launch {
            if (tab == 0) loadExams(force = true) else loadGrades(force = true)
        }
    }

    // 页面底色与课表页一致：主题 surface（壁纸全局显示时由 Wallpaper.pageBase 让位）
    val pageBase = appPageBase()

    

    ScreenScaffold(
        // 玻璃对话框挂主窗口 overlay 槽
        overlay = {
            GlassDialog(
                visible = showRefreshConfirm,
                onDismissRequest = { showRefreshConfirm = false },
                title = "确认刷新？",
                textString = "刷新会重新访问教务系统获取最新数据。请勿频繁刷新，以免被服务器判定为异常行为。",
                confirmText = "确认刷新",
                onConfirm = {
                    showRefreshConfirm = false
                    doRefresh(true)
                },
                dismissText = "取消",
                onDismiss = { showRefreshConfirm = false },
            )
            GlassDialog(
                visible = showFallbackInfo,
                onDismissRequest = { showFallbackInfo = false },
                title = "提示",
                textString = "暂无本学期的$activeFallbackLabel，现在为你展示 ${activeCurrentLabel ?: ""} 的$activeFallbackLabel",
                // 提示型对话框：只需确认，不再给"取消"分流
                confirmText = "好的",
                onConfirm = { showFallbackInfo = false },
            )
            // 选择学期：Miuix 玻璃弹层，从顶栏日历按钮展开
            Box(Modifier.fillMaxSize()) {
                GlassTransformPopup(
                    show = semMenuOpen,
                    onDismissRequest = { semMenuOpen = false },
                    anchor = semAnchor,
                    backdrop = LocalMiuixBackdrop.current,
                    anchorContent = {
                        Icon(
                            Icons.Outlined.CalendarMonth,
                            null,
                            Modifier.size(24.dp),
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    },
                    sizing = GlassPopupSizing(minWidth = 200.dp, maxWidth = 240.dp),
                ) {
                    semesters.forEach { sem ->
                        GlassPopupSelectableItem(
                            text = sem.label,
                            selected = sem == picked,
                            onClick = {
                                semMenuOpen = false
                                if (sem != picked) {
                                    picked = sem
                                    scope.launch { loadAll() }
                                }
                            },
                        )
                    }
                }
            }
            // 宿主没有导航分发器时 Miuix 的预测性返回不生效，补一个普通返回；
            // 页面被切走（常驻组合但抑制注册）时不抢返回键
            if (LocalNavigationEventDispatcherOwner.current == null) {
                BackHandler(enabled = semMenuOpen && !LocalHostSuppressed.current) {
                    semMenuOpen = false
                }
            }
        },
    ) {
            var headerPx by remember { mutableIntStateOf(0) }
            val headerTopPad = with(LocalDensity.current) { headerPx.toDp() }
            // 顶栏背板 = 程序化背景（底色/壁纸/压暗，与页面底同构）+ 列表内容捕获：
            // 壁纸画在页面外层，页面内捕获不到壁纸，用 PageBackgroundBackdrop 补齐背景后，
            // 顶栏玻璃在有/无壁纸时都能折射滚动内容。
            val contentBackdrop = rememberLayerBackdrop()
            val bgBaseColor = rememberUpdatedState(pageBase)
            val bgWallpaper = rememberUpdatedState(
                if (Wallpaper.shownGlobally) {
                    // 展示用壁纸（预烘模糊）：顶栏/标签条玻璃里的壁纸与页面同一张
                    Wallpaper.displayBitmap.value ?: Wallpaper.bitmap.value
                } else {
                    null
                },
            )
            val windowSizePx = LocalWindowInfo.current.containerSize
            val pageBackground = remember(windowSizePx) {
                PageBackgroundBackdrop(
                    windowSizePx = windowSizePx,
                    baseColor = { bgBaseColor.value },
                    wallpaper = { bgWallpaper.value },
                    dim = { Wallpaper.dim.value },
                )
            }
            val barBackdrop = remember(pageBackground, contentBackdrop) {
                KyantMiuixBackdrop(LayeredBackdrop(pageBackground, contentBackdrop))
            }
            // 背景带跟随页面背景：无壁纸时 = 页面底色（带与页面融为一体）；
            // 有壁纸时 = 壁纸均色经压暗（与旧磨砂观感一致，避免白条/黑条）
            val bandColor = Wallpaper.effectiveBackdropColor(pageBase)
            // 颜色只留薄薄一层，模糊交给下面的渐进模糊带（对齐 Nexio 设置页的顶栏效果）
            val bandBrush = remember(bandColor) {
                GlassTopAppBarDefaults.bandBrush(bandColor.copy(alpha = 0.30f))
            }
            // 顶栏渐进模糊带：状态栏 + 折叠栏 + 分段 Tab（40 + 8）+ 10dp 出血，
            // 半径沿高度从 12dp 收到 0；tint 用页面背景色，不写死 surface（避开白条/黑条）。
            val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val blurBandHeight = statusBarTop + TopAppBarDefaults.CollapsedHeight + 48.dp + 10.dp
            val blurGradient = remember(blurBandHeight) {
                ProgressiveBlur.Top.copy(curve = 0.6f)
            }
            // 色洗改为「纵向渐变遮罩」：均匀 SrcOver 会在模糊带底缘切出一条硬分界线，
            // 标签条玻璃正好压在它上面。这里让 tint 随带高淡出，带底与页面无缝。
            val bandTint = remember(bandColor) {
                Brush.verticalGradient(
                    0f to bandColor.copy(alpha = 0.20f),
                    0.72f to bandColor.copy(alpha = 0.10f),
                    1f to Color.Transparent,
                )
            }
            Box(Modifier.fillMaxSize().background(Wallpaper.pageBase(pageBase))) {
                // 列表铺满整屏（含顶栏下方），顶部留白 = 实测顶栏高度，卡片可滚入顶栏下方
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize().layerBackdrop(contentBackdrop),
                ) { page ->
                    if (page == 0) {
                        ExamTabContent(
                            loading = examLoading,
                            error = examError,
                            exams = exams,
                            showCountdown = showCountdown,
                            topPadding = headerTopPad,
                            listState = examListState,
                            nestedScrollConnection = scrollBehavior.nestedScrollConnection,
                            onRetry = { scope.launch { loadExams() } },
                        )
                    } else {
                        GradeTabContent(
                            loading = gradeLoading,
                            error = gradeError,
                            grades = grades,
                            stats = gradeStats,
                            topPadding = headerTopPad,
                            listState = gradeListState,
                            nestedScrollConnection = scrollBehavior.nestedScrollConnection,
                            onRetry = { scope.launch { loadGrades() } },
                        )
                    }
                }
                // 只采样内容、不含顶栏自身；画在顶栏之下、列表之上
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(blurBandHeight)
                        .progressiveTextureBlur(
                            backdrop = barBackdrop,
                            shape = RectangleShape,
                            blurRadius = 12f,
                            gradient = blurGradient,
                        ),
                )
                // 顶栏色洗：渐变淡出，避免在标签条下方出现一条直边
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(blurBandHeight)
                        .background(bandTint),
                )
                Column(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .onSizeChanged { headerPx = it.height },
                ) {
                    // Miuix 玻璃顶栏（文档 demo 形态）：大标题随滚动折叠，颜色带只做淡着色
                    GlassTopAppBar(
                        title = currentSemester?.label ?: "考试",
                        largeTitle = currentSemester?.label ?: "考试",
                        backdrop = barBackdrop,
                        scrollBehavior = scrollBehavior,
                        bandBrush = bandBrush,
                        // 宽屏侧栏折叠胶囊覆盖顶栏中央：标题按 rail 进度淡出（绘制阶段读取）
                        titleAlpha = LocalNavRailTitleAlpha.current,
                        actions = {
                            // 降级提醒：回退展示旧学期时出现，点击弹说明
                            if (activeFallback != null) {
                                MiuixGlassIconButton(
                                    onClick = { showFallbackInfo = true },
                                    inheritTopBarMaterial = false,
                                    backdrop = barBackdrop,
                                ) {
                                    Icon(
                                        Icons.Filled.BrowseGallery,
                                        "回顾中，点按查看说明",
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                            }
                            MiuixGlassIconButton(
                                onClick = {
                                    Haptics.tap()
                                    showRefreshConfirm = true
                                },
                                inheritTopBarMaterial = false,
                                backdrop = barBackdrop,
                            ) {
                                Icon(
                                    Icons.Filled.Refresh,
                                    "刷新",
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            MiuixGlassIconButton(
                                onClick = {
                                    Haptics.tap()
                                    if (semesters.isNotEmpty()) semMenuOpen = true
                                },
                                modifier = Modifier.glassPopupAnchor(semAnchor, cornerRadius = 22.dp),
                                inheritTopBarMaterial = false,
                                backdrop = barBackdrop,
                            ) {
                                Icon(
                                    Icons.Outlined.CalendarMonth,
                                    "选择学期",
                                    Modifier
                                        .size(24.dp)
                                        .glassPopupAnchorContent(semAnchor),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        },
                    )
                    // 放在 GlassTopAppBar 之外（不在 GlassHeaderContext 内），不套 actionBar 遮罩，
                    // 玻璃才真正通透、能透出模糊内容；内容进入下方时从静止轨道淡入玻璃（对齐 Nexio）。
                    // 页面底改为中性灰后白轨边界自然可辨，投影交回组件随材质出现，不再常驻托底。
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    ) {
                        GlassSegmentedTabRow(
                            tabs = listOf("考试时间", "成绩"),
                            selectedIndex = pagerState.currentPage,
                            onSelect = { scope.launch { pagerState.animateScrollToPage(it) } },
                            backdrop = barBackdrop,
                            surfaceAlpha = if (tabsMaterialShown) 1f else 0f,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

}

/** 供 Row 使用的点击 modifier 扩展（避免重复写 clickable）。 */

// ---- 考试 Tab ----

@Composable
private fun ExamTabContent(
    loading: Boolean,
    error: String?,
    exams: List<ExamRecord>,
    showCountdown: Boolean,
    topPadding: androidx.compose.ui.unit.Dp = 0.dp,
    listState: LazyListState,
    nestedScrollConnection: NestedScrollConnection,
    onRetry: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            when {
                loading -> CenterBox(topPadding) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "正在获取考试安排，首次可能需检测可用学期...",
                            // 加载态直接落在页面根上：全局壁纸时这里就是壁纸，跟着背板取色
                            color = Wallpaper.adaptiveInk(scheme.onSurface),
                        )
                    }
                }
                error != null -> ErrorView(error!!, onRetry, topPadding)
                exams.isEmpty() -> CenterBox(topPadding) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.EventNote, null, Modifier.size(48.dp),
                            tint = scheme.outline)
                        Spacer(Modifier.height(12.dp))
                        Text("暂无考试安排")
                    }
                }
                else -> {
                    var now by remember {
                        mutableStateOf(LocalDateTime.now(ZoneId.systemDefault()))
                    }
                    LaunchedEffect(Unit) {
                        while (true) {
                            now = LocalDateTime.now(ZoneId.systemDefault())
                            delay(60_000L)
                        }
                    }
                    val upcoming = remember(exams, now) {
                        exams
                            .filter { e ->
                                val endOrStart = parseExamEnd(e.kssj) ?: parseExamStart(e.kssj)
                                endOrStart == null || !endOrStart.isBefore(now)
                            }
                            .sortedBy { parseExamStart(it.kssj) ?: LocalDateTime.MAX }
                    }
                    val finished = remember(exams, now) {
                        exams
                            .filter { e ->
                                val endOrStart = parseExamEnd(e.kssj) ?: parseExamStart(e.kssj)
                                endOrStart != null && endOrStart.isBefore(now)
                            }
                            .sortedByDescending { parseExamStart(it.kssj) }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(nestedScrollConnection)
                            .padding(start = 16.dp, end = 16.dp),
                        contentPadding = PaddingValues(top = topPadding + 16.dp, bottom = 100.dp),
                    ) {
                        if (upcoming.isNotEmpty()) {
                            item {
                                Text(
                                    "待考科目（${upcoming.size}）",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
                                )
                                ExamCardSurface {
                                    upcoming.forEach { e ->
                                        ExamRow(e, showCountdown, finished = false)
                                    }
                                }
                                Spacer(Modifier.height(16.dp))
                            }
                        }
                        if (finished.isNotEmpty()) {
                            item {
                                Text(
                                    "已考科目（${finished.size}）",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
                                )
                                ExamCardSurface {
                                    finished.forEach { e ->
                                        ExamRow(e, showCountdown = false, finished = true)
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 一门考试一行：未考科目亮色高亮 + 倒计时胶囊，已考科目整体弱化置灰。 */
@Composable
private fun ExamRow(
    e: ExamRecord,
    showCountdown: Boolean,
    finished: Boolean = false,
) {
    val miuix = MiuixTheme.colorScheme
    val name = if (e.kcmc.isEmpty()) "未知课程" else e.kcmc
    val colorIndex = SchedulePageCache.courseColorIndexState.value
    val index = colorIndex?.get(name) ?: (abs(name.hashCode()) % kCoursePalette.size)
    val accent = if (finished) {
        miuix.onSurfaceVariantSummary.copy(alpha = 0.32f)
    } else {
        courseColorsForIndex(index, isSystemInDarkTheme()).second
    }
    val textAlpha = if (finished) 0.52f else 1f
    val start = parseExamStart(e.kssj)
    val room = listOf(e.xqmc, e.jxlmc, e.cdmc).filter { it.isNotEmpty() }.joinToString(" ")
    val timeLine = buildString {
        append(formatExamDisplayTime(e.kssj))
        if (room.isNotEmpty()) append(" · ").append(room)
        if (e.zwh.isNotEmpty()) append(" · 座位 ").append(e.zwh)
    }
    val metaLine = listOf(e.ksmc, e.kkxy).filter { it.isNotEmpty() }.joinToString(" · ")
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier
                    .width(if (finished) 3.dp else 4.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name,
                        modifier = Modifier.weight(1f),
                        style = MiuixTheme.textStyles.headline2,
                        fontWeight = if (finished) FontWeight.Normal else FontWeight.SemiBold,
                        color = miuix.onSurfaceContainer.copy(alpha = textAlpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (finished) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "已结束",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = miuix.onSurfaceVariantSummary.copy(alpha = 0.65f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(miuix.onSurfaceContainer.copy(alpha = 0.06f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    } else if (showCountdown && start != null) {
                        examCountdownText(start)?.let { text ->
                            Spacer(Modifier.width(8.dp))
                            val badgeColor = countdownColor(start)
                            Text(
                                text,
                                style = MiuixTheme.textStyles.footnote2,
                                fontWeight = FontWeight.W700,
                                color = badgeColor,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(badgeColor.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    timeLine,
                    style = MiuixTheme.textStyles.body2,
                    color = miuix.onSurfaceVariantSummary.copy(alpha = textAlpha),
                )
            }
        }
        if (metaLine.isNotEmpty()) {
            Spacer(Modifier.height(3.dp))
            Text(
                metaLine,
                style = MiuixTheme.textStyles.footnote1,
                lineHeight = 19.sp,
                color = miuix.onSurfaceVariantSummary.copy(alpha = if (finished) 0.45f else 0.8f),
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}

/**
 * 考试/成绩列表卡（Nexio「关于应用」配方）：卡面透明，对「只有背景」的采样源
 * （[LocalPageBackgroundBackdrop]：页面底色 + 壁纸 + 压暗，不含任何卡片/列表内容）
 * 做磨砂 —— 圆角内重度模糊 + 颜色混合层。流动/复杂的壁纸被平均成低对比度
 * 柔光底板（保留色彩 = 通透），白/暗混合把局部对比度拉回（文字始终可读）。
 * 采样源只有背景，不存在列表自采样；着色器不可用时退回不透明实色卡。
 *
 * 不用 [top.yukonga.miuix.kmp.blur.textureBlur]：它默认要求离屏合成，元素高度超过
 * Miuix 的 4096px 纹理上限后表面会按 4096px 分块回放，成绩长卡的接缝在卡内是
 * 一条可见横线。[CardGlassPipeline] 以同一套效果改为单遍直绘（内容全为
 * SrcOver 文字、无 drawFront，直绘安全），分段与接缝随之消失。
 */
@Composable
private fun ExamCardSurface(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    PageGlassCard(modifier = modifier, content = content)
}



/**
 * 倒计时中性墨色：不借用主题蓝/警示橙，只按远近调整墨色档位——
 * 平常与时间地点行同档（弱墨），一周内升为主墨色（与课程名同级，靠加粗强调）。
 * 已开考的考试不出倒计时文本（[examCountdownText] 返回 null），无需弱灰档。
 */
@Composable
private fun countdownColor(start: LocalDateTime): Color {
    val days = java.time.Duration.between(LocalDateTime.now(), start).toDays()
    return if (days <= 7) {
        if (isSystemInDarkTheme()) Color(0xFFFF8C5A) else Color(0xFFE65100)
    } else {
        MiuixTheme.colorScheme.primary
    }
}

// ---- 成绩 Tab ----

@Composable
private fun GradeTabContent(
    loading: Boolean,
    error: String?,
    grades: List<GradeRecord>,
    stats: GradeStats,
    topPadding: androidx.compose.ui.unit.Dp = 0.dp,
    listState: LazyListState,
    nestedScrollConnection: NestedScrollConnection,
    onRetry: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            when {
                loading -> CenterBox(topPadding) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "正在获取成绩，请稍候...",
                            color = Wallpaper.adaptiveInk(scheme.onSurface),
                        )
                    }
                }
                error != null -> ErrorView(error!!, onRetry, topPadding)
                grades.isEmpty() -> CenterBox(topPadding) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Grade, null, Modifier.size(48.dp),
                            tint = scheme.outline)
                        Spacer(Modifier.height(12.dp))
                        Text("暂无成绩记录")
                    }
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(nestedScrollConnection)
                        .padding(start = 16.dp, end = 16.dp),
                    contentPadding = PaddingValues(top = topPadding + 16.dp, bottom = 100.dp),
                ) {
                    item {
                        ExamCardSurface {
                            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                                StatItem("本学期学分", "%.1f".format(stats.totalCredits), scheme, Modifier.weight(1f))
                                StatItem("本学期绩点", "%.2f".format(stats.avgGpa), scheme, Modifier.weight(1f))
                            }
                            grades.forEach { g ->
                                GradeRow(g, scheme)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "绩点计算方法：单科绩点 = (分数 - 60) / 10 + 1（60 分以下绩点为 0）；\n" +
                                "本学期绩点 = Σ(单科绩点 × 学分) / Σ本学期学分（不含挂科课程）。",
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                            color = Wallpaper.adaptiveInk(scheme.onSurfaceVariant, variant = true),
                            modifier = Modifier.padding(horizontal = 10.dp),
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}

/** 一门成绩一行：左课程色条 + 课程名（右侧成绩）+ 学分绩点性质 + 课程号/考试/备注，排版对齐搜索页。 */
@Composable
private fun GradeRow(
    g: GradeRecord,
    scheme: androidx.compose.material3.ColorScheme,
) {
    val miuix = MiuixTheme.colorScheme
    val name = if (g.kcmc.isEmpty()) "未知课程" else g.kcmc
    val colorIndex = SchedulePageCache.courseColorIndexState.value
    val index = colorIndex?.get(name) ?: (abs(name.hashCode()) % kCoursePalette.size)
    val accent = courseColorsForIndex(index, isSystemInDarkTheme()).second
    val gpaText = g.computedGpaText
    val statLine = buildString {
        append("学分 ").append("%.1f".format(g.xf))
        if (gpaText.isNotEmpty()) append(" · 绩点 ").append(gpaText)
        if (g.kcxzmc.isNotEmpty()) append(" · ").append(g.kcxzmc)
    }
    val metaLine = listOf(g.kch, g.ksxz, g.cjbz).filter { it.isNotEmpty() }.joinToString(" · ")
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name,
                        modifier = Modifier.weight(1f),
                        style = MiuixTheme.textStyles.headline2,
                        fontWeight = FontWeight.Medium,
                        color = miuix.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (g.cj.isEmpty()) "-" else g.cj,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.W700,
                        color = cjColor(g.cj),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    statLine,
                    style = MiuixTheme.textStyles.body2,
                    color = miuix.onSurfaceVariantSummary,
                )
            }
        }
        if (metaLine.isNotEmpty()) {
            Spacer(Modifier.height(3.dp))
            Text(
                metaLine,
                style = MiuixTheme.textStyles.footnote1,
                lineHeight = 19.sp,
                color = miuix.onSurfaceVariantSummary.copy(alpha = 0.8f),
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}

/** 成绩数值：常规用中性墨色压在磨砂底上；不及格才保留警示橙。 */
@Composable
private fun gradeWarn(): Color =
    if (isSystemInDarkTheme()) Color(0xFFFFB26B) else Color(0xFFEF6C00)

@Composable
private fun cjColor(cj: String): Color {
    val s = cj.trim()
    if (s == "不及格" || s == "不合格") return gradeWarn()
    val v = s.toDoubleOrNull()
    return if (v != null && v < 60) gradeWarn() else MiuixTheme.colorScheme.onSurfaceContainer
}

// ---- 公共小组件 ----

@Composable
private fun CenterBox(topPadding: androidx.compose.ui.unit.Dp = 0.dp, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(top = topPadding),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun ErrorView(message: String, onRetry: () -> Unit, topPadding: androidx.compose.ui.unit.Dp = 0.dp) {
    CenterBox(topPadding) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(12.dp))
            Text(message, textAlign = TextAlign.Center, fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 32.dp))
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onClick = onRetry) { Text("重试") }
        }
    }
}

@Composable
private fun StatItem(label: String, value: String, scheme: androidx.compose.material3.ColorScheme, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.W700,
            color = MiuixTheme.colorScheme.onSurfaceContainer)
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 12.sp, color = scheme.onSurfaceVariant)
    }
}


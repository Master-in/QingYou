package com.qingyou.swpu.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingyou.swpu.QingYouApplication
import com.qingyou.swpu.data.color.courseColorsForIndex
import com.qingyou.swpu.data.color.kCoursePalette
import com.qingyou.swpu.data.model.Course
import com.qingyou.swpu.data.model.ExamRecord
import com.qingyou.swpu.data.model.HolidayAdjustCalendar
import com.qingyou.swpu.data.model.MakeupDay
import com.qingyou.swpu.data.model.WeekDates
import com.qingyou.swpu.data.model.examCountdownText
import com.qingyou.swpu.data.model.formatExamDate
import com.qingyou.swpu.data.model.formatExamDisplayTime
import com.qingyou.swpu.data.model.kDefaultSectionTimes
import com.qingyou.swpu.data.model.parseExamStart
import com.qingyou.swpu.ui.ScreenScaffold
import com.qingyou.swpu.ui.exams.ExamPageCache
import com.qingyou.swpu.ui.schedule.SchedulePageCache
import com.qingyou.swpu.ui.settings.GroupDivider
import com.qingyou.swpu.ui.settings.SettingsCard
import com.qingyou.swpu.ui.settings.SettingsPage
import com.qingyou.swpu.ui.settings.SettingsSectionTitle
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

private val HolidayGreen = Color(0xFF34B87A)
private val MakeupRed = Color(0xFFFC3C57)
private val ExamOrange = Color(0xFFF59E0B)
private val WeekdayHeaders = listOf("一", "二", "三", "四", "五", "六", "日")

private data class DayScheduleSummary(
    val date: LocalDate,
    val weekNumber: Int?,
    val holidayName: String?,
    val makeup: MakeupDay?,
    val effectiveCourses: List<Course>,
    val exams: List<ExamRecord>,
)

/**
 * 月视图小日历：把国务院官方节假日/调休安排、本机课表与考试日期联动展示。
 */
@Composable
fun MiniCalendarScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = QingYouApplication.deps(ctx)
    val today = remember { LocalDate.now() }
    var currentMonth by remember { mutableStateOf(YearMonth.from(today)) }
    var selectedDate by remember { mutableStateOf(today) }

    val courses by SchedulePageCache.coursesState
    val weekDates by SchedulePageCache.weekDatesState
    val colorIndex by SchedulePageCache.courseColorIndexState
    val examsInCache by ExamPageCache.examsState
    var diskExams by remember { mutableStateOf<List<ExamRecord>>(emptyList()) }

    LaunchedEffect(Unit) {
        if (examsInCache.isEmpty()) {
            val sem = SchedulePageCache.selectedState.value
                ?: app.cache.loadCachedSemesters().firstOrNull()
            if (sem != null) {
                diskExams = app.cache.loadExams(sem)?.items.orEmpty()
            }
        }
    }

    val allExams = examsInCache.ifEmpty { diskExams }
    val examsByDate = remember(allExams) {
        allExams.groupBy { formatExamDate(it.kssj) }
    }

    val selectedSummary = remember(selectedDate, courses, weekDates, examsByDate) {
        computeDaySummary(selectedDate, courses, weekDates, examsByDate)
    }

    val scheme = MaterialTheme.colorScheme
    val isDark = isSystemInDarkTheme()

    ScreenScaffold(hideBottomBar = true, opaqueBackdrop = false) {
        SettingsPage(title = "月历与日程", onBack = onBack, allowWallpaper = true) {
            Spacer(Modifier.height(8.dp))
            SettingsCard(transparentForWallpaper = true) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)) {
                    // 月份切换栏
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { currentMonth = currentMonth.minusMonths(1) }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "上个月")
                        }
                        Text(
                            "${currentMonth.year} 年 ${currentMonth.monthValue} 月",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                        )
                        if (currentMonth != YearMonth.from(today) || selectedDate != today) {
                            TextButton(onClick = {
                                currentMonth = YearMonth.from(today)
                                selectedDate = today
                            }) {
                                Text("今天", fontSize = 13.sp)
                            }
                        }
                        IconButton(onClick = { currentMonth = currentMonth.plusMonths(1) }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "下个月")
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth()) {
                        WeekdayHeaders.forEach { w ->
                            Text(
                                w,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    val firstOfMonth = currentMonth.atDay(1)
                    val leadingEmpty = firstOfMonth.dayOfWeek.value - 1
                    val daysInMonth = currentMonth.lengthOfMonth()
                    val totalCells = ((leadingEmpty + daysInMonth + 6) / 7) * 7

                    for (rowStart in 0 until totalCells step 7) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            for (offset in 0 until 7) {
                                val cellIndex = rowStart + offset
                                val dayNum = cellIndex - leadingEmpty + 1
                                if (dayNum in 1..daysInMonth) {
                                    val date = currentMonth.atDay(dayNum)
                                    val summary = remember(date, courses, weekDates, examsByDate) {
                                        computeDaySummary(date, courses, weekDates, examsByDate)
                                    }
                                    CalendarDayCell(
                                        summary = summary,
                                        isToday = date == today,
                                        isSelected = date == selectedDate,
                                        onClick = { selectedDate = date },
                                        modifier = Modifier.weight(1f),
                                    )
                                } else {
                                    Spacer(Modifier.weight(1f).aspectRatio(1f))
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        LegendDot("休 法定放假", HolidayGreen)
                        LegendDot("班 调休补班", MakeupRed)
                        LegendDot("考 考试安排", ExamOrange)
                        LegendDot("有课", scheme.primary)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            val weekdayName = WeekdayHeaders[selectedDate.dayOfWeek.value - 1]
            val weekSuffix = selectedSummary.weekNumber?.let { " · 第 $it 周" } ?: ""
            SettingsSectionTitle(
                "${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 星期$weekdayName$weekSuffix",
                onWallpaper = true,
            )

            // 节假日/调休状态提示
            if (selectedSummary.holidayName != null || selectedSummary.makeup != null) {
                SettingsCard(transparentForWallpaper = true) {
                    val bannerTitle = when {
                        selectedSummary.holidayName != null ->
                            "${selectedSummary.holidayName}放假"
                        selectedSummary.makeup != null -> {
                            val src = selectedSummary.makeup.replaysDate
                            val srcWeekName = WeekdayHeaders[src.dayOfWeek.value - 1]
                            "${selectedSummary.makeup.holidayName}调休补班 · 补 ${src.monthValue}月${src.dayOfMonth}日（周$srcWeekName）课程"
                        }
                        else -> ""
                    }
                    val bannerColor = if (selectedSummary.holidayName != null) HolidayGreen else MakeupRed
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(bannerColor),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            bannerTitle,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = bannerColor,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // 当日考试
            if (selectedSummary.exams.isNotEmpty()) {
                SettingsCard(transparentForWallpaper = true) {
                    selectedSummary.exams.forEachIndexed { idx, exam ->
                        if (idx > 0) GroupDivider()
                        val start = parseExamStart(exam.kssj)
                        val countdown = start?.let { examCountdownText(it) }
                        val room = listOf(exam.xqmc, exam.cdmc).filter { it.isNotEmpty() }.joinToString(" ")
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .height(IntrinsicSize.Min),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .width(4.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(ExamOrange),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "考试 · ${exam.kcmc}",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (countdown != null) {
                                        Text(
                                            countdown,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = ExamOrange,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                val info = buildString {
                                    append(formatExamDisplayTime(exam.kssj))
                                    if (room.isNotEmpty()) append(" · ").append(room)
                                    if (exam.zwh.isNotEmpty()) append(" · 座位 ").append(exam.zwh)
                                }
                                Text(info, fontSize = 12.5.sp, color = scheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // 当日课程
            SettingsCard(transparentForWallpaper = true) {
                if (selectedSummary.effectiveCourses.isEmpty()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            Icons.Outlined.EventAvailable,
                            null,
                            Modifier.size(20.dp),
                            tint = scheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (selectedSummary.holidayName != null) "法定假日，无课程安排"
                            else "当天暂无课程安排",
                            fontSize = 14.sp,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                } else {
                    selectedSummary.effectiveCourses.forEachIndexed { idx, c ->
                        if (idx > 0) GroupDivider()
                        val cIdx = colorIndex?.get(c.name) ?: (abs(c.name.hashCode()) % kCoursePalette.size)
                        val accent = courseColorsForIndex(cIdx, isDark).second
                        val firstSec = c.sections.firstOrNull()
                        val lastSec = c.sections.lastOrNull()
                        val startStr = kDefaultSectionTimes.find { it.section == firstSec }?.start
                        val endStr = kDefaultSectionTimes.find { it.section == lastSec }?.end
                        val timeRange = if (startStr != null && endStr != null) "$startStr-$endStr" else c.rawTime
                        val place = listOf(c.campus, c.location).filter { it.isNotEmpty() }.joinToString(" ")

                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .height(IntrinsicSize.Min),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .width(4.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(accent),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    c.name,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(3.dp))
                                val sub = listOfNotNull(
                                    c.rawTime.takeIf { it.isNotEmpty() },
                                    timeRange.takeIf { it.isNotEmpty() && it != c.rawTime },
                                    place.takeIf { it.isNotEmpty() },
                                    c.teacher.takeIf { it.isNotEmpty() },
                                ).joinToString(" · ")
                                Text(sub, fontSize = 12.5.sp, color = scheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun CalendarDayCell(
    summary: DayScheduleSummary,
    isToday: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val tagText = when {
        summary.exams.isNotEmpty() -> "考"
        summary.holidayName != null -> "休"
        summary.makeup != null -> "班"
        else -> null
    }
    val tagColor = when {
        summary.exams.isNotEmpty() -> ExamOrange
        summary.holidayName != null -> HolidayGreen
        summary.makeup != null -> MakeupRed
        else -> Color.Transparent
    }
    val cellShape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .aspectRatio(1f)
            .padding(2.dp)
            .clip(cellShape)
            .background(
                when {
                    isSelected -> scheme.primary.copy(alpha = 0.16f)
                    isToday -> scheme.primary.copy(alpha = 0.06f)
                    else -> Color.Transparent
                },
            )
            .then(
                if (isSelected) Modifier.border(1.2.dp, scheme.primary, cellShape)
                else if (isToday) Modifier.border(1.dp, scheme.primary.copy(alpha = 0.45f), cellShape)
                else Modifier,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (tagText != null) {
            Text(
                tagText,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = tagColor,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 3.dp, end = 4.dp),
            )
        }
        Text(
            summary.date.dayOfMonth.toString(),
            fontSize = 14.sp,
            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
            color = when {
                isSelected || isToday -> scheme.primary
                summary.holidayName != null -> HolidayGreen
                else -> scheme.onSurface
            },
        )
        if (summary.effectiveCourses.isNotEmpty()) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .size(4.5.dp)
                    .clip(CircleShape)
                    .background(scheme.primary),
            )
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun computeDaySummary(
    date: LocalDate,
    courses: List<Course>,
    weekDates: WeekDates?,
    examsByDate: Map<String, List<ExamRecord>>,
): DayScheduleSummary {
    val holidayName = HolidayAdjustCalendar.holidayName(date)
    val makeup = HolidayAdjustCalendar.makeupOf(date)
    val weekNum = weekDates?.let { wd ->
        val diff = ChronoUnit.DAYS.between(wd.week1Monday, date)
        if (diff >= 0) {
            val w = (diff / 7).toInt() + 1
            if (w in 1..wd.weekCount) w else null
        } else {
            null
        }
    }

    val effectiveCourses = when {
        holidayName != null -> emptyList()
        makeup != null -> {
            val src = makeup.replaysDate
            val srcWeek = weekDates?.let { wd ->
                val diff = ChronoUnit.DAYS.between(wd.week1Monday, src)
                if (diff >= 0) {
                    val w = (diff / 7).toInt() + 1
                    if (w in 1..wd.weekCount) w else null
                } else {
                    null
                }
            }
            if (srcWeek == null) emptyList()
            else courses.filter { it.inWeek(srcWeek) && it.dayOfWeek == src.dayOfWeek.value }
                .sortedBy { it.sections.firstOrNull() ?: 99 }
        }
        weekNum != null -> {
            courses.filter { it.inWeek(weekNum) && it.dayOfWeek == date.dayOfWeek.value }
                .sortedBy { it.sections.firstOrNull() ?: 99 }
        }
        else -> emptyList()
    }

    val exams = examsByDate[date.toString()].orEmpty()
    return DayScheduleSummary(
        date = date,
        weekNumber = weekNum,
        holidayName = holidayName,
        makeup = makeup,
        effectiveCourses = effectiveCourses,
        exams = exams,
    )
}

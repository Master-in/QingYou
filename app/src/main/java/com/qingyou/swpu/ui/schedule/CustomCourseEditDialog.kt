package com.qingyou.swpu.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingyou.swpu.data.model.Course
import com.qingyou.swpu.data.model.formatWeeksText
import com.qingyou.swpu.ui.glass.GlassDialog
import androidx.compose.foundation.layout.Row

private val WeekDayTitles = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

/**
 * 编辑手动添加的自定义课程弹窗（如实验课）：
 * 支持修改课程名称、教室/实验室、教师、多选上课周次，或直接删除该自定义方块。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomCourseEditDialog(
    course: Course,
    weekCount: Int,
    currentWeek: Int?,
    onDismiss: () -> Unit,
    onSave: (Course) -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var name by remember(course.customId) {
        mutableStateOf(if (course.name == "新自定义课程") "" else course.name)
    }
    var location by remember(course.customId) { mutableStateOf(course.location) }
    var teacher by remember(course.customId) { mutableStateOf(course.teacher) }
    var selectedWeeks by remember(course.customId) {
        val init = course.weeks.ifEmpty {
            if (currentWeek != null && currentWeek in 1..weekCount) listOf(currentWeek)
            else (1..weekCount).toList()
        }
        mutableStateOf(init.toSet())
    }

    val dayTitle = WeekDayTitles.getOrElse(course.dayOfWeek - 1) { "周${course.dayOfWeek}" }

    GlassDialog(
        visible = true,
        onDismissRequest = onDismiss,
        title = "编辑自定义课程",
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "$dayTitle · ${course.rawTime}",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.primary,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("课程名称", fontSize = 12.sp) },
                    placeholder = { Text("如：大学物理实验", fontSize = 13.sp) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    singleLine = true,
                    label = { Text("教室 / 实验室", fontSize = 12.sp) },
                    placeholder = { Text("如：明理楼B302", fontSize = 13.sp) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = teacher,
                    onValueChange = { teacher = it },
                    singleLine = true,
                    label = { Text("教师（选填）", fontSize = 12.sp) },
                    placeholder = { Text("如：张老师", fontSize = 13.sp) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    "上课周次（不选则默认每周）",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurfaceVariant,
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (currentWeek != null && currentWeek in 1..weekCount) {
                        QuickWeekChip("仅本周", selectedWeeks == setOf(currentWeek)) {
                            selectedWeeks = setOf(currentWeek)
                        }
                    }
                    QuickWeekChip("全选", selectedWeeks.size == weekCount) {
                        selectedWeeks = (1..weekCount).toSet()
                    }
                    val oddWeeks = (1..weekCount step 2).toSet()
                    QuickWeekChip("单周", selectedWeeks == oddWeeks) {
                        selectedWeeks = oddWeeks
                    }
                    val evenWeeks = (2..weekCount step 2).toSet()
                    QuickWeekChip("双周", selectedWeeks == evenWeeks) {
                        selectedWeeks = evenWeeks
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (w in 1..weekCount) {
                        val chosen = w in selectedWeeks
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (chosen) scheme.primary
                                    else scheme.onSurface.copy(alpha = 0.08f),
                                )
                                .clickable {
                                    selectedWeeks = if (chosen) selectedWeeks - w else selectedWeeks + w
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "$w",
                                fontSize = 11.5.sp,
                                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (chosen) Color.White else scheme.onSurface,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
        },
        neutralText = "删除",
        neutralColor = Color(0xFFFC3C57),
        onNeutral = onDelete,
        confirmText = "保存",
        onConfirm = {
            val cleanWeeks = selectedWeeks.filter { it in 1..weekCount }.sorted()
            val finalWeeks = cleanWeeks.ifEmpty { (1..weekCount).toList() }
            onSave(
                course.copy(
                    name = name.trim().ifEmpty { "自定义课程" },
                    location = location.trim(),
                    teacher = teacher.trim(),
                    weeks = finalWeeks,
                    weeksText = formatWeeksText(finalWeeks),
                ),
            )
        },
        dismissText = "取消",
        onDismiss = onDismiss,
    )
}

@Composable
private fun QuickWeekChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .clip(shape)
            .background(
                if (selected) scheme.primary.copy(alpha = 0.14f)
                else scheme.onSurface.copy(alpha = 0.06f),
            )
            .border(
                width = 1.dp,
                color = if (selected) scheme.primary else Color.Transparent,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) scheme.primary else scheme.onSurface,
        )
    }
}

package com.qingyou.swpu.data.model

import java.time.LocalDate

/** 校区选项（如 `02` -> 成都校区，`01` -> 南充校区）。 */
data class CampusOption(
    val id: String,
    val name: String,
)

/** 教学楼选项。 */
data class BuildingOption(
    val id: String,
    val name: String,
    val campusId: String = "",
)

/** 空闲教室查询条件。 */
data class EmptyClassroomQuery(
    val campusId: String,
    val buildingId: String? = null,
    val date: LocalDate,
    val startSection: Int,
    val endSection: Int,
)

/** 空闲教室结果条目。 */
data class EmptyClassroom(
    val name: String,
    val building: String,
    val campus: String,
    val type: String,
    val seats: Int,
    val examSeats: Int,
    val floor: String,
    val freeSections: String,
    val freeTime: String,
)

/**
 * 从教室名称或楼层字段推断楼层标签：
 * - 四位数字编号 `abcd`（如 `第二教学楼2101`、`第四教学楼4305`）：`a` 为楼栋号，`b` 为楼层，`cd` 为房间号 → `b层`（如 `2101` → `1层`）；
 * - 三位数字编号 `bcd`（如 `明辨楼C103`、`明辨楼C202`）：首位 `b` 为楼层 → `b层`；
 * - 无 3/4 位编号时再回退读取教务返回的 `LC` 字段。
 */
fun inferFloorFromRoom(explicitFloor: String, roomName: String): String {
    val digits = Regex("""[A-Za-z]?(\d{3,4})\b""").findAll(roomName).lastOrNull()?.groupValues?.get(1)
    if (digits != null) {
        val floorNum = when (digits.length) {
            4 -> digits[1].digitToIntOrNull()
            3 -> digits[0].digitToIntOrNull()
            else -> null
        }
        if (floorNum != null && floorNum > 0) return "${floorNum}层"
    }

    val clean = explicitFloor.trim()
    val expNum = clean.toIntOrNull()
    if (expNum != null && expNum in 1..20) return "${expNum}层"
    if (clean.isNotEmpty() && !clean.equals("null", ignoreCase = true)) return clean
    return "其他"
}

/** 用于楼层分组排序的数值键（数字层在前，其余排后）。 */
fun floorSortKey(floorLabel: String): Int =
    Regex("""\d+""").find(floorLabel)?.value?.toIntOrNull() ?: Int.MAX_VALUE

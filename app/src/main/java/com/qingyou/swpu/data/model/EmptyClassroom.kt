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
 * 从教室名称或楼层字段推断楼层标签（如 `明辨楼C103` -> `1层`，`第一实验楼1107` -> `11层`）。
 */
fun inferFloorFromRoom(explicitFloor: String, roomName: String): String {
    val clean = explicitFloor.trim()
    val expNum = clean.toIntOrNull()
    if (expNum != null && expNum > 0) return "${expNum}层"
    if (clean.isNotEmpty() && !clean.equals("null", ignoreCase = true)) return clean

    val digits = Regex("""[A-Za-z]?(\d{3,4})\b""").findAll(roomName).lastOrNull()?.groupValues?.get(1)
        ?: return "其他"
    val floorNum = when (digits.length) {
        3 -> digits.substring(0, 1).toIntOrNull()
        4 -> digits.substring(0, 2).toIntOrNull()
        else -> null
    }
    return if (floorNum != null && floorNum > 0) "${floorNum}层" else "其他"
}

/** 用于楼层分组排序的数值键（数字层在前，其余排后）。 */
fun floorSortKey(floorLabel: String): Int =
    Regex("""\d+""").find(floorLabel)?.value?.toIntOrNull() ?: Int.MAX_VALUE

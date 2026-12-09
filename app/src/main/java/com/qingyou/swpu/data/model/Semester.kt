package com.qingyou.swpu.data.model

import java.time.LocalDate

/**
 * 学年学期。
 * - `xnm`: 起始学年，如 `"2026"`（表示 2026-2027 学年）
 * - `xqm`: 内部标准编码，`"3"`=秋季学期，`"12"`=春季学期，`"16"`=夏季短学期
 * - [wiseduCode]: 转换为金智教务系统的 `XNXQDM` 参数，如 `"2026-2027-1"`
 */
data class Semester(val xnm: String, val xqm: String) {

    /** 学期编码 → 名称：3=秋季学期，12=春季学期，16=夏季学期。 */
    val xqmc: String
        get() = XQM_NAMES[xqm] ?: "学期$xqm"

    val yearRange: String
        get() {
            val start = xnm.toIntOrNull() ?: 0
            return "$xnm-${start + 1}"
        }

    val label: String
        get() = "$yearRange $xqmc"

    /** 金智教务系统学期编码，如 `"2026-2027-1"`。 */
    val wiseduCode: String
        get() {
            val termIndex = when (xqm) {
                "12" -> "2"
                "16" -> "3"
                else -> "1"
            }
            return "$yearRange-$termIndex"
        }

    /** 仅第1/2学期。第3学期（16）是教务预留的短学期，不进入课表、考试与成绩主列表。 */
    val isStandard: Boolean
        get() = xqm == "3" || xqm == "12"

    /** 学期时间序号（越大越新）：第 1 学期=0，第 2 学期=1，短学期=2。 */
    val rank: Int
        get() {
            val y = xnm.toIntOrNull() ?: 0
            val q = when (xqm) {
                "12" -> 1
                "16" -> 2
                else -> 0
            }
            return y * 10 + q
        }

    companion object {
        val XQM_NAMES = mapOf("3" to "秋季学期", "12" to "春季学期", "16" to "夏季学期")

        /**
         * 根据设备本地日期推算西南石油大学当前所属学期：
         * - 8 月–次年 1 月：秋季学期（`"3"`，8–12 月属当年学年，1 月属上一年学年）
         * - 2 月–7 月：春季学期（`"12"`，属上一年学年）
         */
        fun currentForDate(date: LocalDate = LocalDate.now()): Semester = when (date.monthValue) {
            in 8..12 -> Semester(date.year.toString(), "3")
            1 -> Semester((date.year - 1).toString(), "3")
            else -> Semester((date.year - 1).toString(), "12")
        }

        /**
         * 从可选学期列表选出当前最匹配的默认学期：
         * 1. 精确命中 [currentForDate]；
         * 2. 否则取不晚于当前日期推算学期的最新学期；
         * 3. 再退回列表首项。
         */
        fun pickPreferred(available: List<Semester>, date: LocalDate = LocalDate.now()): Semester? {
            if (available.isEmpty()) return null
            val target = currentForDate(date)
            available.firstOrNull { it == target }?.let { return it }
            available.filter { it.rank <= target.rank }.maxByOrNull { it.rank }?.let { return it }
            return available.first()
        }

        /** 解析金智教务学期编码（如 `"2026-2027-1"` → `Semester("2026", "3")`）。 */
        fun fromWiseduCode(code: String): Semester? {
            val m = Regex("""^(\d{4})-\d{4}-([123])$""").matchEntire(code.trim()) ?: return null
            val xnm = m.groupValues[1]
            val xqm = when (m.groupValues[2]) {
                "2" -> "12"
                "3" -> "16"
                else -> "3"
            }
            return Semester(xnm = xnm, xqm = xqm)
        }
    }
}

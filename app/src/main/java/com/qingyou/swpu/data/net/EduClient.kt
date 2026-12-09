package com.qingyou.swpu.data.net

import com.qingyou.swpu.data.model.BuildingOption
import com.qingyou.swpu.data.model.CampusOption
import com.qingyou.swpu.data.model.EmptyClassroom
import com.qingyou.swpu.data.model.EmptyClassroomQuery
import com.qingyou.swpu.data.model.ExamRecord
import com.qingyou.swpu.data.model.GradeRecord
import com.qingyou.swpu.data.model.OfficialGpa
import com.qingyou.swpu.data.model.ScheduleResult
import com.qingyou.swpu.data.model.Semester
import com.qingyou.swpu.data.model.WeekDates
import java.io.IOException

/** 教务系统接口异常。 */
class EduException(
    message: String,
    val authFailed: Boolean = false,
    val sessionExpired: Boolean = false,
) : Exception(message)

/** 判断是否为网络层错误（离线/超时），业务错误不算。 */
fun isNetworkError(error: Throwable): Boolean {
    if (error is EduException) return false
    return error is IOException
}

/** 有效学期缓存接口。 */
interface SemesterCache {
    /** 读取有效学期缓存；无缓存或已过期返回 null。 */
    suspend fun loadValidSemesters(): List<Semester>?

    /** 保存有效学期缓存。 */
    suspend fun saveValidSemesters(semesters: List<Semester>)
}

/**
 * 教务客户端抽象接口（方案 C）。
 *
 * UI、每日同步（DailySync）与本地缓存仅依赖此接口，与具体登录/抓取实现解耦：
 * - 当前实现：[WiseduSwpuClient]（内嵌 WebView 登录后复用本地加密会话 Cookie 拉取金智 JSON）。
 * - 未来扩展：若需切换为纯原生 HTTP 模拟登录，只需新增一个 [EduClient] 实现类替换即可。
 */
interface EduClient {

    /** 教务服务基地址（HTTPS）。 */
    val baseUrl: String

    /** 是否处于降级备用通道（金智直连一般为 false）。 */
    val isScheduleFallbackActive: Boolean get() = false

    /** 校验当前本地会话是否仍然有效。 */
    suspend fun checkSession(): Boolean

    /** 校验当前本地会话并返回诊断信息；返回 null 表示验证通过。 */
    suspend fun verifySession(): String? =
        if (checkSession()) null else "会话校验失败"

    /** 获取可选学期列表（已按时间倒序排列）。 */
    suspend fun fetchSemesters(): List<Semester>

    /** 获取教务系统当前默认学期。 */
    suspend fun fetchCurrentSemester(): Semester?

    /** 拉取指定学期的课表。 */
    suspend fun fetchSchedule(semester: Semester): ScheduleResult

    /** 拉取指定学期的周次与开学第一周周一日期。 */
    suspend fun fetchWeekDates(semester: Semester): WeekDates?

    /** 拉取指定学期的考试安排。 */
    suspend fun fetchExams(semester: Semester): List<ExamRecord>

    /** 拉取成绩列表；[semester] 为 null 时拉取全部有效成绩。 */
    suspend fun fetchGrades(semester: Semester? = null): List<GradeRecord>

    /** 拉取教务系统统计的官方 GPA（失败返回 null，不阻塞成绩展示）。 */
    suspend fun fetchOfficialGpa(semesterCode: String = "*"): OfficialGpa?

    /** 获取校区列表（用于空闲教室查询）。 */
    suspend fun fetchCampuses(): List<CampusOption> = emptyList()

    /** 获取指定校区的教学楼列表。 */
    suspend fun fetchBuildings(campusId: String): List<BuildingOption> = emptyList()

    /** 按日期与连续节次查询空闲教室。 */
    suspend fun fetchEmptyClassrooms(query: EmptyClassroomQuery): List<EmptyClassroom> = emptyList()

    /** 按时间倒序整理学期列表。 */
    fun sortSemesters(semesters: List<Semester>): List<Semester> =
        semesters.distinct().sortedByDescending { it.rank }

    /** 通知教务退出登录并清理本机会话 Cookie。 */
    suspend fun logout()
}

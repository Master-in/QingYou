package com.qingyou.swpu.data.cache

import com.qingyou.swpu.data.model.BuildingOption
import com.qingyou.swpu.data.model.CampusOption
import com.qingyou.swpu.data.model.EmptyClassroom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/**
 * 空闲教室本地缓存：
 * - 校区与教学楼字典写入 `cacheDir/empty_classroom_meta.json`，有效期 7 天；
 * - 同条件查询结果缓存在内存中，有效期 5 分钟，降低对学校教务数据库的访问频率。
 */
object EmptyClassroomCache {

    private const val META_FILE = "empty_classroom_meta.json"
    private const val META_TTL_MS = 7L * 24 * 3600 * 1000
    private const val RESULT_TTL_MS = 5L * 60 * 1000

    data class QueryCacheKey(
        val campusId: String,
        val buildingId: String?,
        val date: LocalDate,
        val sections: List<Int>,
    )

    private data class TimedResult(
        val savedAtMs: Long,
        val items: List<EmptyClassroom>,
    )

    private val resultMemory = ConcurrentHashMap<QueryCacheKey, TimedResult>()

    private fun metaFile(cacheDir: File): File = File(cacheDir, META_FILE)

    suspend fun loadCampuses(cacheDir: File): List<CampusOption>? = withContext(Dispatchers.IO) {
        runCatching {
            val f = metaFile(cacheDir)
            if (!f.exists()) return@withContext null
            val root = JSONObject(f.readText())
            val obj = root.optJSONObject("campuses") ?: return@withContext null
            if (System.currentTimeMillis() - obj.optLong("fetchedAt", 0L) > META_TTL_MS) {
                return@withContext null
            }
            val arr = obj.optJSONArray("items") ?: return@withContext null
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "")
                    val name = o.optString("name", "")
                    if (id.isNotEmpty() && name.isNotEmpty()) add(CampusOption(id, name))
                }
            }.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    suspend fun saveCampuses(cacheDir: File, list: List<CampusOption>) = withContext(Dispatchers.IO) {
        if (list.isEmpty()) return@withContext
        runCatching {
            val f = metaFile(cacheDir)
            val root = if (f.exists()) runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject()) else JSONObject()
            val arr = JSONArray().apply {
                list.forEach { c ->
                    put(JSONObject().apply {
                        put("id", c.id)
                        put("name", c.name)
                    })
                }
            }
            root.put("campuses", JSONObject().apply {
                put("fetchedAt", System.currentTimeMillis())
                put("items", arr)
            })
            f.writeText(root.toString())
        }
    }

    suspend fun loadBuildings(cacheDir: File, campusId: String): List<BuildingOption>? = withContext(Dispatchers.IO) {
        runCatching {
            val f = metaFile(cacheDir)
            if (!f.exists()) return@withContext null
            val root = JSONObject(f.readText())
            val buildings = root.optJSONObject("buildings") ?: return@withContext null
            val obj = buildings.optJSONObject(campusId) ?: return@withContext null
            if (System.currentTimeMillis() - obj.optLong("fetchedAt", 0L) > META_TTL_MS) {
                return@withContext null
            }
            val arr = obj.optJSONArray("items") ?: return@withContext null
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "")
                    val name = o.optString("name", "")
                    val cid = o.optString("campusId", campusId)
                    if (id.isNotEmpty() && name.isNotEmpty()) add(BuildingOption(id, name, cid))
                }
            }.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    suspend fun saveBuildings(cacheDir: File, campusId: String, list: List<BuildingOption>) = withContext(Dispatchers.IO) {
        if (list.isEmpty()) return@withContext
        runCatching {
            val f = metaFile(cacheDir)
            val root = if (f.exists()) runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject()) else JSONObject()
            val buildings = root.optJSONObject("buildings") ?: JSONObject()
            val arr = JSONArray().apply {
                list.forEach { b ->
                    put(JSONObject().apply {
                        put("id", b.id)
                        put("name", b.name)
                        put("campusId", b.campusId)
                    })
                }
            }
            buildings.put(campusId, JSONObject().apply {
                put("fetchedAt", System.currentTimeMillis())
                put("items", arr)
            })
            root.put("buildings", buildings)
            f.writeText(root.toString())
        }
    }

    fun getCachedResult(key: QueryCacheKey): List<EmptyClassroom>? {
        val entry = resultMemory[key] ?: return null
        if (System.currentTimeMillis() - entry.savedAtMs > RESULT_TTL_MS) {
            resultMemory.remove(key)
            return null
        }
        return entry.items
    }

    fun putCachedResult(key: QueryCacheKey, items: List<EmptyClassroom>) {
        resultMemory[key] = TimedResult(System.currentTimeMillis(), items)
    }

    fun clear(cacheDir: File) {
        resultMemory.clear()
        runCatching { metaFile(cacheDir).delete() }
    }
}

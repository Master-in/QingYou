package com.qingyou.swpu.data.net

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.AtomicFile
import android.util.Base64
import com.qingyou.swpu.data.model.ElectricityBill
import com.qingyou.swpu.data.model.ElectricityBuilding
import com.qingyou.swpu.data.model.ElectricityCampus
import com.qingyou.swpu.data.model.ElectricityCampusInfo
import com.qingyou.swpu.data.model.ElectricityCaptcha
import com.qingyou.swpu.data.model.ElectricityException
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 宿舍电费客户端（中国农业银行缴费中心 enjoy.abchina.com）。
 *
 * 关键点：`getPayInfo` / `epayType/getTypeName` 等接口不是明文 JSON，走 TJMO 加密包装：
 * 请求体 { data: SM4(json, key), cipher: SM2(key) }，响应 status=encrypt 时用同一 key SM4 解密；
 * 首次查询还会要求先过图形滑块校验（slider/getImage + slider/verify），否则返回
 * `{"status":"fail","result":{"errMsg":"请通过图形验证码校验"}}`。
 *
 * 隐私边界：接口免登录、不涉及学生身份；楼栋字典仅缓存 `cacheDir/electricity_meta.json`。
 */
class ElectricityClient(private val cacheDir: File) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val cacheLock = Any()
    private val metaFile = AtomicFile(File(cacheDir, "electricity_meta.json"))
    private var cacheGeneration = 0L

    /** 一次查询与对应的手动校验共用密钥和 Cookie。下一次查询重新建立会话。 */
    class QuerySession internal constructor(http: OkHttpClient) {
        internal val key = GmCrypto.newKey()
        private val createdAt = SystemClock.elapsedRealtime()
        private val cookies = mutableListOf<Cookie>()
        private val cookieLock = Any()
        internal val http = http.newBuilder().cookieJar(object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                synchronized(cookieLock) {
                    for (cookie in cookies) {
                        this@QuerySession.cookies.removeAll {
                            it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path
                        }
                        if (cookie.expiresAt > System.currentTimeMillis()) {
                            this@QuerySession.cookies.add(cookie)
                        }
                    }
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(cookieLock) {
                cookies.removeAll { it.expiresAt <= System.currentTimeMillis() }
                cookies.filter { it.matches(url) }
            }
        }).build()

        internal fun checkActive() {
            if (SystemClock.elapsedRealtime() - createdAt >= QUERY_TTL_MS) {
                throw ElectricityException("电费查询会话已过期，请重新查询")
            }
        }
    }

    fun newQuerySession(): QuerySession = QuerySession(http)

    /** 单次表单请求同时获取楼栋和缴费提示。 */
    suspend fun fetchCampusInfo(
        campus: ElectricityCampus,
        refresh: Boolean = false,
    ): ElectricityCampusInfo = withContext(Dispatchers.IO) {
        val generation = synchronized(cacheLock) {
            if (!refresh) loadCachedInfo(campus)?.let { return@withContext it }
            cacheGeneration
        }
        val form = fetchForm(campus)
        val info = ElectricityCampusInfo(parseBuildings(form), parseNotice(form))
        if (info.buildings.isEmpty()) throw ElectricityException("未获取到楼栋列表")
        synchronized(cacheLock) {
            ensureActive()
            if (generation == cacheGeneration) saveCachedInfo(campus, info)
        }
        info
    }

    private fun parseNotice(form: JSONObject): String {
        val remark = form.optString("remark", "").trim()
        if (remark.isNotEmpty()) return remark
        val start = form.optString("timeStart", "")
        val end = form.optString("timeEnd", "")
        if (start == "000000" && end == "240000") return ""
        val startTime = formatHm(start) ?: return ""
        val endTime = formatHm(end) ?: return ""
        return "请于${startTime}至${endTime}期间进行缴费"
    }

    /**
     * 查询账单（加密接口）。若服务端要求验证码，抛出 [ElectricityException.needVerify]，
     * 调用方应先 [fetchCaptcha] + [verifyCaptcha] 再重试。
     */
    suspend fun queryBill(
        campus: ElectricityCampus,
        buildingLabel: String,
        room: String,
        session: QuerySession,
    ): ElectricityBill = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("codEpay", campus.codEpay)
            put("userInput", JSONObject().apply {
                put("input1", buildingLabel)
                put("input2", room)
            })
        }
        val json = postEncrypted("/transPay/getPayInfo", payload, campus, session)
        when (json.optString("status", "")) {
            "success" -> parseBill(buildingLabel, room, json)
            "FL" -> throw ElectricityException("需要完成安全校验后才能查询", needVerify = true)
            else -> {
                val result = json.opt("result")
                val msg = if (result is JSONObject) {
                    result.optString("errMsg", "").ifEmpty { result.optString("errorMessage", "") }
                } else {
                    result?.toString().orEmpty()
                }
                throw ElectricityException(
                    msg.ifEmpty { "账单查询失败" },
                    needVerify = msg.contains("图形验证码"),
                )
            }
        }
    }

    /** 获取滑块验证图片（明文 GET，走加密包装以保持会话）。 */
    suspend fun fetchCaptcha(campus: ElectricityCampus, session: QuerySession): ElectricityCaptcha =
        withContext(Dispatchers.IO) {
            session.checkActive()
            val request = baseRequest("/slider/getImage", campus).get().build()
            val json = executeJson(request, session.http)
            if (json.optString("status", "") != "success") {
                throw ElectricityException("获取图形验证码失败，请稍后重试")
            }
            val result = json.optJSONObject("result")
                ?: throw ElectricityException("验证码数据为空")
            val bg = decodeDataUrl(result.optString("editOriImage", ""))
            val piece = decodeDataUrl(result.optString("newImage", ""))
            if (bg == null || piece == null || piece.width >= bg.width || piece.height != bg.height) {
                throw ElectricityException("验证码图片解析失败")
            }
            ElectricityCaptcha(bg, makePaddingTransparent(piece))
        }

    /** 提交用户在验证码弹窗中选定的位置。 */
    suspend fun verifyCaptcha(
        xPosition: Int,
        campus: ElectricityCampus,
        session: QuerySession,
    ): Boolean = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("xPosition", xPosition.toString())
            put("position", "queryInput")
        }
        val json = postEncrypted("/slider/verify", payload, campus, session)
        json.optString("status", "") == "success"
    }

    /** 清空楼栋字典缓存。 */
    suspend fun clearCache() = withContext(Dispatchers.IO) {
        synchronized(cacheLock) {
            cacheGeneration++
            metaFile.delete()
        }
    }

    // ---- 内部实现 ----

    private suspend fun fetchForm(campus: ElectricityCampus): JSONObject {
        val json = postPlain("/epayItem/getItemsByEpayCode", JSONObject().put("codEpay", campus.codEpay), campus)
        if (json.optString("status", "") != "success") {
            throw ElectricityException("缴费项目信息加载失败")
        }
        return json.optJSONObject("result") ?: throw ElectricityException("缴费项目信息为空")
    }

    private suspend fun postPlain(path: String, payload: JSONObject, campus: ElectricityCampus): JSONObject {
        val body = payload.toString().toRequestBody(JSON_MEDIA)
        val req = baseRequest(path, campus).post(body).build()
        return executeJson(req)
    }

    /** 加密请求：请求体为 {data, cipher}，响应 encrypt 时解密。 */
    private suspend fun postEncrypted(
        path: String,
        payload: JSONObject,
        campus: ElectricityCampus,
        session: QuerySession,
    ): JSONObject {
        session.checkActive()
        val key = session.key
        val data = GmCrypto.sm4Encrypt(payload.toString(), key)
        val cipher = GmCrypto.sm2Encrypt(key)
        val body = JSONObject().apply {
            put("data", data)
            put("cipher", cipher)
        }.toString().toRequestBody(JSON_MEDIA)
        val req = baseRequest(path, campus).post(body).build()
        return decryptIfNeeded(executeJson(req, session.http), key)
    }

    private fun decryptIfNeeded(json: JSONObject, key: String): JSONObject {
        if (json.optString("status", "") != "encrypt") return json
        val cipherText = json.optString("result", "")
        if (cipherText.isEmpty()) return json
        val plain = runCatching { GmCrypto.sm4Decrypt(cipherText, key) }
            .getOrElse { throw ElectricityException("响应解密失败") }
        return runCatching { JSONObject(plain) }
            .getOrElse { throw ElectricityException("响应内容无法解析") }
    }

    private fun baseRequest(
        path: String,
        campus: ElectricityCampus = ElectricityCampus.Nanchong,
    ): Request.Builder = Request.Builder()
        .url(BASE_URL + path)
        .header("User-Agent", UA)
        .header("Origin", "https://enjoy.abchina.com")
        .header("Referer", "https://enjoy.abchina.com/jf-open/payment/queryInput/${campus.codEpay}")
        .header("Accept", "application/json, text/plain, */*")

    private suspend fun executeJson(req: Request, client: OkHttpClient = http): JSONObject =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(req)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            if (it.code in listOf(401, 419, 440)) {
                                throw ElectricityException("电费查询会话已过期，请重新查询")
                            }
                            if (!it.isSuccessful) {
                                throw ElectricityException("电费服务返回错误（HTTP ${it.code}）")
                            }
                            val body = it.body.string()
                            runCatching { JSONObject(body) }
                                .getOrElse { throw ElectricityException("电费服务返回内容无法解析") }
                        }
                    }
                    continuation.resumeWith(result)
                }
            })
        }

    /** 只处理滑块图本身的填充色，原样保留它的宽度和纵向位置。 */
    private fun makePaddingTransparent(piece: Bitmap): Bitmap {
        val pixels = IntArray(piece.width * piece.height)
        piece.getPixels(pixels, 0, piece.width, 0, 0, piece.width, piece.height)
        for (index in pixels.indices) {
            val pixel = pixels[index]
            if ((pixel ushr 24) < 8 ||
                ((pixel shr 16) and 255) < 12 && ((pixel shr 8) and 255) < 12 && (pixel and 255) < 12
            ) {
                pixels[index] = 0
            }
        }
        return Bitmap.createBitmap(pixels, piece.width, piece.height, Bitmap.Config.ARGB_8888)
    }

    private fun decodeDataUrl(dataUrl: String): Bitmap? {
        if (!dataUrl.contains(",")) return null
        val raw = dataUrl.substringAfter(",")
        val bytes = runCatching { Base64.decode(raw, Base64.DEFAULT) }.getOrNull() ?: return null
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
    }

    private fun parseBuildings(form: JSONObject): List<ElectricityBuilding> {
        val raw = form.optString("vluInput1", "")
        if (raw.isEmpty()) return emptyList()
        return raw.split("||")
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.endsWith("：") && !it.endsWith(":") }
            .distinct()
            .map { ElectricityBuilding(it) }
    }

    private fun parseBill(
        buildingLabel: String,
        room: String,
        json: JSONObject,
    ): ElectricityBill {
        val result = json.optJSONObject("result") ?: throw ElectricityException("账单信息为空")
        val remark = result.optString("remark", "")
        val details = mutableListOf<Pair<String, String>>()
        // 剩余度数在 feeDetails 的账单备注里，原文形如：
        // 「南充宿舍1栋0101，当前剩余度数：0.45, 缴清时间：2026-12-11 13:32:09」
        // 页面只展示数字，所以这里先用正则抽出来，抽不到才回退整段备注。
        val feeDetails = result.optJSONArray("feeDetails")
        if (feeDetails != null) {
            for (i in 0 until feeDetails.length()) {
                val o = feeDetails.optJSONObject(i) ?: continue
                val name = o.optString("sCpt", "")
                if (name.isNotEmpty()) details.add(name to o.optString("sVal", ""))
            }
        }
        val rawRemark = details.firstOrNull { it.first.contains("备注") }?.second?.ifEmpty { null }
            ?: remark
        return ElectricityBill(
            buildingLabel = buildingLabel,
            room = room,
            remaining = extractRemain(rawRemark),
            remark = rawRemark,
        )
    }

    private fun loadCachedInfo(campus: ElectricityCampus): ElectricityCampusInfo? =
        runCatching {
            val entry = readCache().optJSONObject(campus.name) ?: return@runCatching null
            if (!entry.has("notice") ||
                System.currentTimeMillis() - entry.optLong("fetchedAt", 0L) !in 0..META_TTL_MS
            ) return@runCatching null
            val items = entry.getJSONArray("items")
            val buildings = List(items.length()) { ElectricityBuilding(items.getString(it)) }
            if (buildings.isEmpty()) return@runCatching null
            ElectricityCampusInfo(buildings, entry.getString("notice"))
        }.getOrNull()

    private fun readCache(): JSONObject =
        runCatching { JSONObject(metaFile.readFully().decodeToString()) }.getOrDefault(JSONObject())

    private fun saveCachedInfo(campus: ElectricityCampus, info: ElectricityCampusInfo) {
        val entry = JSONObject().apply {
            put("fetchedAt", System.currentTimeMillis())
            put("items", JSONArray().apply { info.buildings.forEach { put(it.label) } })
            put("notice", info.notice)
        }
        val bytes = readCache().put(campus.name, entry).toString().encodeToByteArray()
        runCatching {
            val output = metaFile.startWrite()
            try {
                output.write(bytes)
                metaFile.finishWrite(output)
            } catch (e: IOException) {
                metaFile.failWrite(output)
                throw e
            }
        }
    }

    /** 从「当前剩余度数：0.45」这类文案里抽出纯数字。 */
    private fun extractRemain(text: String): String? {
        if (text.isEmpty()) return null
        val labeled = Regex("""(?:剩余|可用)(?:度数|电量|余额)?\s*[:：]?\s*(-?\d+(?:\.\d+)?)""")
            .find(text)?.groupValues?.getOrNull(1)
        if (!labeled.isNullOrEmpty()) return labeled
        // 兜底：取「度数」后第一个小数/整数
        val anyNumber = Regex("""度数[^\d-]*(-?\d+(?:\.\d+)?)""")
            .find(text)?.groupValues?.getOrNull(1)
        return anyNumber
    }

    private fun formatHm(value: String): String? {
        if (!value.matches(Regex("[0-9]{6}"))) return null
        val hh = value.substring(0, 2).trimStart('0').ifEmpty { "0" }
        return "$hh:${value.substring(2, 4)}"
    }

    private companion object {
        const val BASE_URL = "https://enjoy.abchina.com/jf-openweb"
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"
        const val META_TTL_MS = 7L * 24 * 3600 * 1000
        const val QUERY_TTL_MS = 10L * 60 * 1000
        val JSON_MEDIA = "application/json;charset=UTF-8".toMediaType()
    }
}

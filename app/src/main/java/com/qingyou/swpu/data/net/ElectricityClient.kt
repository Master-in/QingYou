package com.qingyou.swpu.data.net

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.qingyou.swpu.data.model.ElectricityBill
import com.qingyou.swpu.data.model.ElectricityBuilding
import com.qingyou.swpu.data.model.ElectricityCampus
import com.qingyou.swpu.data.model.ElectricityCaptcha
import com.qingyou.swpu.data.model.ElectricityException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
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

    private val cookieStore = mutableListOf<Cookie>()

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .cookieJar(object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                for (c in cookies) {
                    cookieStore.removeAll { it.name == c.name && it.domain == c.domain }
                    cookieStore.add(c)
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> =
                cookieStore.filter { it.matches(url) }
        })
        .build()

    private fun metaFile(): File = File(cacheDir, "electricity_meta.json")

    /** 页面级 SM4 会话 key：网页在加载时生成一次并全程复用，验证码状态也绑定在它上面。 */
    @Volatile
    private var sessionKey: String = GmCrypto.newKey()

    /** 拉取楼栋列表（明文接口，无需加密）；按 codEpay 缓存 7 天。 */
    suspend fun fetchBuildings(campus: ElectricityCampus): List<ElectricityBuilding> =
        withContext(Dispatchers.IO) {
            val cached = loadCachedBuildings(campus)
            if (cached != null && cached.isNotEmpty()) return@withContext cached
            val form = fetchForm(campus)
            val buildings = parseBuildings(form)
            if (buildings.isNotEmpty()) saveCachedBuildings(campus, buildings)
            buildings
        }

    /** 缴费提示：优先用 remark，其次用可缴费时段。 */
    suspend fun fetchNotice(campus: ElectricityCampus): String = withContext(Dispatchers.IO) {
        runCatching {
            val form = fetchForm(campus)
            val remark = form.optString("remark", "")
            if (remark.isNotEmpty()) return@runCatching remark
            val start = form.optString("timeStart", "")
            val end = form.optString("timeEnd", "")
            if (start == "000000" && end == "240000") return@runCatching ""
            "请于${formatHm(start)}至${formatHm(end)}期间进行缴费"
        }.getOrDefault("")
    }

    /**
     * 查询账单（加密接口）。若服务端要求验证码，抛出 [ElectricityException.needVerify]，
     * 调用方应先 [fetchCaptcha] + [verifyCaptcha] 再重试。
     */
    suspend fun queryBill(
        campus: ElectricityCampus,
        buildingLabel: String,
        room: String,
    ): ElectricityBill = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("codEpay", campus.codEpay)
            put("userInput", JSONObject().apply {
                put("input1", buildingLabel)
                put("input2", room)
            })
        }
        val json = postEncrypted("/transPay/getPayInfo", payload, campus)
        when (json.optString("status", "")) {
            "success" -> parseBill(campus, buildingLabel, room, json)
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
                    needVerify = msg.contains("图形验证码") || msg.contains("校验"),
                )
            }
        }
    }

    /** 获取滑块验证图片（明文 GET，走加密包装以保持会话）。 */
    suspend fun fetchCaptcha(campus: ElectricityCampus = ElectricityCampus.Nanchong): ElectricityCaptcha =
        withContext(Dispatchers.IO) {
            val json = getEncryptedPath("/slider/getImage", campus)
            if (json.optString("status", "") != "success") {
                throw ElectricityException("获取图形验证码失败，请稍后重试")
            }
            val result = json.optJSONObject("result")
                ?: throw ElectricityException("验证码数据为空")
            val bg = decodeDataUrl(result.optString("editOriImage", ""))
            val piece = decodeDataUrl(result.optString("newImage", ""))
            if (bg == null || piece == null) throw ElectricityException("验证码图片解析失败")
            ElectricityCaptcha(bg, piece)
        }

    /** 提交滑块结果（xPosition 为缺口在背景图中的 x 坐标）。 */
    /**
     * 提交滑块结果。[position] 必须是「接下来要调用的接口名」（queryInput / payMethod 等），
     * 服务端按 position 记录已校验状态；网页里固定传 confirm 是因为它紧接着会重查页面。
     */
    suspend fun verifyCaptcha(
        xPosition: Int,
        position: String = "queryInput",
        campus: ElectricityCampus = ElectricityCampus.Nanchong,
    ): Boolean = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("xPosition", xPosition.toString())
            put("position", position)
        }
        val json = postEncrypted("/slider/verify", payload, campus)
        json.optString("status", "") == "success"
    }

    /** 换取支付跳转链接。 */
    suspend fun createPayUrl(
        bill: ElectricityBill,
        amount: String,
        payType: String = "wap",
        campus: ElectricityCampus = ElectricityCampus.Nanchong,
    ): String =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("orderAmount", amount)
                put("numEpayBill", bill.numEpayBill)
                // 网页传的是当前选中的支付方式；农行手机端收银台对应 "wap"，
            // 传空字符串会直接返回「支付方式不能为空」。
            put("payType", payType)
                put("billCacheKey", bill.billCacheKey)
                put("userInput", JSONObject().apply {
                    put("inputAmt", "")
                    put("inputUnit", "")
                })
            }
            var json = postEncrypted("/transPay/createMerchantOrder", payload, campus)
            if (json.optString("status", "") != "success" && payType == "wechat") {
                // 微信渠道要求 openid（只有微信内置浏览器才有），App 内通常拿不到；
                // 失败时自动回退到浏览器收银台，避免用户卡在“下单失败”。
                payload.put("payType", "wap")
                json = postEncrypted("/transPay/createMerchantOrder", payload, campus)
            }
            if (json.optString("status", "") != "success") {
                val result = json.opt("result")
                val msg = if (result is JSONObject) result.optString("errorMessage", "") else ""
                throw ElectricityException(msg.ifEmpty { "下单失败，请稍后重试" })
            }
            json.optJSONObject("result")?.optString("paymentUrl", "").orEmpty()
                .ifEmpty { throw ElectricityException("支付链接为空") }
        }

    /** 清空楼栋字典缓存。 */
    suspend fun clearCache() = withContext(Dispatchers.IO) {
        runCatching { metaFile().delete() }
        Unit
    }

    // ---- 内部实现 ----

    private fun fetchForm(campus: ElectricityCampus): JSONObject {
        val json = postPlain("/epayItem/getItemsByEpayCode", JSONObject().put("codEpay", campus.codEpay))
        if (json.optString("status", "") != "success") {
            throw ElectricityException("缴费项目信息加载失败")
        }
        return json.optJSONObject("result") ?: throw ElectricityException("缴费项目信息为空")
    }

    private fun postPlain(path: String, payload: JSONObject): JSONObject {
        val body = payload.toString().toRequestBody(JSON_MEDIA)
        val req = baseRequest(path).post(body).build()
        return executeJson(req)
    }

    /** 加密请求：请求体为 {data, cipher}，响应 encrypt 时解密。 */
    private fun postEncrypted(
        path: String,
        payload: JSONObject,
        campus: ElectricityCampus,
    ): JSONObject {
        val key = sessionKey
        val data = GmCrypto.sm4Encrypt(payload.toString(), key)
        val cipher = GmCrypto.sm2Encrypt(key)
        val body = JSONObject().apply {
            put("data", data)
            put("cipher", cipher)
        }.toString().toRequestBody(JSON_MEDIA)
        val req = baseRequest(path, campus).post(body).build()
        return decryptIfNeeded(executeJson(req), key)
    }

    private fun getEncryptedPath(path: String, campus: ElectricityCampus): JSONObject {
        val req = baseRequest(path, campus).get().build()
        return executeJson(req)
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

    private fun executeJson(req: Request): JSONObject {
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw ElectricityException("电费服务返回错误（HTTP ${resp.code}）")
            val text = resp.body.string()
            return runCatching { JSONObject(text) }
                .getOrElse { throw ElectricityException("电费服务返回内容无法解析") }
        }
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
        campus: ElectricityCampus,
        buildingLabel: String,
        room: String,
        json: JSONObject,
    ): ElectricityBill {
        val result = json.optJSONObject("result") ?: throw ElectricityException("账单信息为空")
        val billName = result.optString("namEpayBill", "")
        val remark = result.optString("remark", "")
        val amount = result.optString("totalAmt", "").ifEmpty {
            result.optJSONObject("epayItem")?.optString("totalAmt", "").orEmpty()
        }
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
        val remarkText = extractRemain(rawRemark) ?: rawRemark
        val payAmount = result.optString("payAmt", "").ifEmpty { amount }
        return ElectricityBill(
            codEpay = campus.codEpay,
            buildingLabel = buildingLabel,
            room = room,
            billName = billName,
            remark = remarkText,
            amount = payAmount,
            details = details,
            billCacheKey = result.optString("billCacheKey", ""),
            numEpayBill = result.optString("numEpayBill", ""),
            amountRange = buildAmountRange(result),
        )
    }

    private fun loadCachedBuildings(campus: ElectricityCampus): List<ElectricityBuilding>? =
        runCatching {
            val f = metaFile()
            if (!f.exists()) return@runCatching null
            val root = JSONObject(f.readText())
            val entry = root.optJSONObject(campus.name) ?: return@runCatching null
            if (System.currentTimeMillis() - entry.optLong("fetchedAt", 0L) > META_TTL_MS) {
                return@runCatching null
            }
            val arr = entry.optJSONArray("items") ?: return@runCatching null
            val list = mutableListOf<ElectricityBuilding>()
            for (i in 0 until arr.length()) {
                val label = arr.optString(i, "")
                if (label.isNotEmpty()) list.add(ElectricityBuilding(label))
            }
            list
        }.getOrNull()

    private fun saveCachedBuildings(campus: ElectricityCampus, buildings: List<ElectricityBuilding>) {
        runCatching {
            val f = metaFile()
            val root = if (f.exists()) {
                runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject())
            } else {
                JSONObject()
            }
            root.put(
                campus.name,
                JSONObject().apply {
                    put("fetchedAt", System.currentTimeMillis())
                    put("items", JSONArray().apply { buildings.forEach { put(it.label) } })
                },
            )
            f.writeText(root.toString())
        }
    }

    /** 充值区间文案：「0.00-200.00」；缺值时回退为「不限」。 */
    private fun buildAmountRange(result: JSONObject): String {
        val min = result.optString("minAmt", "").trim()
        val max = result.optString("maxAmt", "").trim()
        return when {
            min.isNotEmpty() && max.isNotEmpty() -> "$min-$max"
            min.isNotEmpty() -> "$min 起"
            max.isNotEmpty() -> "不高于 $max"
            else -> "不限"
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

    private fun formatHm(value: String): String {
        if (value.length < 4) return value
        val hh = value.substring(0, 2).trimStart('0').ifEmpty { "0" }
        return "$hh:${value.substring(2, 4)}"
    }

    private companion object {
        const val BASE_URL = "https://enjoy.abchina.com/jf-openweb"
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"
        const val META_TTL_MS = 7L * 24 * 3600 * 1000
        val JSON_MEDIA = "application/json;charset=UTF-8".toMediaType()
    }
}

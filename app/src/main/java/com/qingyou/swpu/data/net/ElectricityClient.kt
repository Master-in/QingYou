package com.qingyou.swpu.data.net

import com.qingyou.swpu.data.model.ElectricityBill
import com.qingyou.swpu.data.model.ElectricityBuilding
import com.qingyou.swpu.data.model.ElectricityCampus
import com.qingyou.swpu.data.model.ElectricityException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 宿舍电费客户端（中国农业银行缴费中心 `enjoy.abchina.com/jf-openweb`）。
 *
 * 网页是 SPA，真正的接口挂在 `/jf-openweb` 前缀下（页面路径里的 `/jf-open` 只是前端路由）：
 * - `POST /epayItem/getItemsByEpayCode` {codEpay} → 缴费项目定义（楼栋下拉列表 vluInput1、字段名 namInputN）
 * - `POST /transPay/getPayInfo` {codEpay, userInput:{input1:楼栋, input2:房间}} → 账单（remark 即剩余度数）
 * - `POST /transPay/payMethod` {billCacheKey, numEpayBill, orderAmount} → 可用支付方式
 * - `POST /transPay/createMerchantOrder` → 换取 paymentUrl（真正跳转到支付）
 *
 * 隐私边界：接口公开免登录，客户端不携带任何学生身份信息，也不在本机保存房间号；
 * 楼栋字典仅缓存 `cacheDir/electricity_meta.json`（公共数据，可在设置里清空）。
 */
class ElectricityClient(private val cacheDir: File) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private fun metaFile(): File = File(cacheDir, "electricity_meta.json")

    /** 拉取缴费项目定义（楼栋列表 + 字段名）。结果按 codEpay 缓存 7 天。 */
    suspend fun fetchBuildings(campus: ElectricityCampus): List<ElectricityBuilding> =
        withContext(Dispatchers.IO) {
            val cached = loadCachedBuildings(campus)
            if (cached != null && cached.isNotEmpty()) return@withContext cached
            val json = postJson("/epayItem/getItemsByEpayCode", JSONObject().put("codEpay", campus.codEpay))
            val form = json.optJSONObject("result") ?: throw ElectricityException("缴费项目信息为空")
            val buildings = parseBuildings(form)
            if (buildings.isNotEmpty()) saveCachedBuildings(campus, buildings)
            buildings
        }

    /** 缴费时段提示（账单未生成时的说明文字）。 */
    suspend fun fetchNotice(campus: ElectricityCampus): String = withContext(Dispatchers.IO) {
        runCatching {
            val json = postJson("/epayItem/getItemsByEpayCode", JSONObject().put("codEpay", campus.codEpay))
            val form = json.optJSONObject("result") ?: return@runCatching ""
            val remark = form.optString("remark", "")
            if (remark.isNotEmpty()) {
                remark
            } else {
                val start = form.optString("timeStart", "")
                val end = form.optString("timeEnd", "")
                // 000000–240000 表示全天可缴，网页此时不显示时段提示
                if (start == "000000" && end == "240000") ""
                else if (start.isEmpty() || end.isEmpty()) ""
                else "请于${formatHm(start)}至${formatHm(end)}期间进行缴费"
            }
        }.getOrDefault("")
    }

    /** 查询账单：楼栋 + 房间号 → 剩余度数（remark）与应缴金额。 */
    suspend fun queryBill(
        campus: ElectricityCampus,
        buildingLabel: String,
        room: String,
    ): ElectricityBill = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("codEpay", campus.codEpay)
            put(
                "userInput",
                JSONObject().apply {
                    put("input1", buildingLabel)
                    put("input2", room)
                },
            )
        }
        val json = postJson("/transPay/getPayInfo", payload)
        when (json.optString("status", "")) {
            "success" -> parseBill(campus, buildingLabel, room, json)
            "FL" -> throw ElectricityException("需要完成安全校验后才能查询，请稍后重试或改用网页", needVerify = true)
            else -> {
                val result = json.opt("result")
                val msg = if (result is JSONObject) {
                    result.optString("errMsg", "").ifEmpty { result.optString("errorMessage", "") }
                } else {
                    result?.toString().orEmpty()
                }
                throw ElectricityException(msg.ifEmpty { "账单查询失败" })
            }
        }
    }

    /** 换取支付跳转链接（阿里的收银台页面）。 */
    suspend fun createPayUrl(
        bill: ElectricityBill,
        amount: String,
        payType: String = "",
    ): String = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("orderAmount", amount)
            put("numEpayBill", bill.numEpayBill)
            put("payType", payType)
            put("billCacheKey", bill.billCacheKey)
            put(
                "userInput",
                JSONObject().apply {
                    put("inputAmt", "")
                    put("inputUnit", "")
                },
            )
        }
        val json = postJson("/transPay/createMerchantOrder", payload)
        if (json.optString("status", "") != "success") {
            val result = json.opt("result")
            val msg = if (result is JSONObject) {
                result.optString("errorMessage", "")
            } else {
                result?.toString().orEmpty()
            }
            throw ElectricityException(msg.ifEmpty { "下单失败，请稍后重试" })
        }
        val url = json.optJSONObject("result")?.optString("paymentUrl", "").orEmpty()
        if (url.isEmpty()) throw ElectricityException("支付链接为空，请改用网页支付")
        url
    }

    /** 判断服务端是否给出了可用的支付方式列表。 */
    suspend fun fetchPayMethods(bill: ElectricityBill, amount: String): List<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().apply {
                    put("billCacheKey", bill.billCacheKey)
                    put("numEpayBill", bill.numEpayBill)
                    put("orderAmount", amount)
                    put("channel", "")
                }
                val json = postJson("/transPay/payMethod", payload)
                if (json.optString("status", "") != "success") return@runCatching emptyList()
                val result = json.opt("result")
                when (result) {
                    is JSONArray -> buildList {
                        for (i in 0 until result.length()) {
                            val o = result.optJSONObject(i) ?: continue
                            val name = o.optString("payType", "").ifEmpty { o.optString("name", "") }
                            if (name.isNotEmpty()) add(name)
                        }
                    }
                    is JSONObject -> {
                        val methods = result.opt("methods")
                        if (methods is JSONArray) buildList {
                            for (i in 0 until methods.length()) {
                                val o = methods.optJSONObject(i) ?: continue
                                val name = o.optString("payType", "").ifEmpty { o.optString("name", "") }
                                if (name.isNotEmpty()) add(name)
                            }
                        } else emptyList()
                    }
                    else -> emptyList()
                }
            }.getOrDefault(emptyList())
        }

    // ---- 内部实现 ----

    private fun postJson(path: String, payload: JSONObject): JSONObject {
        val body = payload.toString().toRequestBody("application/json;charset=UTF-8".toMediaType())
        val req = Request.Builder()
            .url(BASE_URL + path)
            .header("User-Agent", UA)
            .header("Origin", "https://enjoy.abchina.com")
            .header("Referer", "https://enjoy.abchina.com/jf-open/payment/queryInput/${payload.optString("codEpay", "")}")
            .post(body)
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw ElectricityException("电费服务返回错误（HTTP ${resp.code}）")
            }
            val text = resp.body.string()
            return runCatching { JSONObject(text) }.getOrElse {
                throw ElectricityException("电费服务返回内容无法解析")
            }
        }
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
        // 部分项目把真正的账单放在 data 字段（SM4 加密字符串）里，明文接口下通常为空，
        // 存在时原样保留给上层展示，不做解密。
        val dataText = result.optString("data", "")
        val epayItem = runCatching { JSONObject(dataText) }.getOrNull()
        val billName = epayItem?.optString("namEpayBill", "").orEmpty()
            .ifEmpty { result.optString("namEpayBill", "") }
        val remark = epayItem?.optString("remark", "").orEmpty()
            .ifEmpty { result.optString("remark", "") }
        val amount = epayItem?.optString("totalAmt", "").orEmpty()
            .ifEmpty { result.optString("totalAmt", "") }
        val details = mutableListOf<Pair<String, String>>()
        val feeDetails = epayItem?.optJSONArray("feeDetails") ?: result.optJSONArray("feeDetails")
        if (feeDetails != null) {
            for (i in 0 until feeDetails.length()) {
                val o = feeDetails.optJSONObject(i) ?: continue
                val name = o.optString("sCpt", "")
                val value = o.optString("sVal", "")
                if (name.isNotEmpty()) details.add(name to value)
            }
        }
        return ElectricityBill(
            codEpay = campus.codEpay,
            buildingLabel = buildingLabel,
            room = room,
            billName = billName,
            remark = remark,
            amount = amount,
            details = details,
            billCacheKey = result.optString("billCacheKey", ""),
            numEpayBill = result.optString("numEpayBill", ""),
            rawData = dataText,
        )
    }

    private fun loadCachedBuildings(campus: ElectricityCampus): List<ElectricityBuilding>? {
        return runCatching {
            val f = metaFile()
            if (!f.exists()) return@runCatching null
            val root = JSONObject(f.readText())
            val entry = root.optJSONObject(campus.name) ?: return@runCatching null
            if (System.currentTimeMillis() - entry.optLong("fetchedAt", 0L) > META_TTL_MS) return@runCatching null
            val arr = entry.optJSONArray("items") ?: return@runCatching null
            val list = mutableListOf<ElectricityBuilding>()
            for (i in 0 until arr.length()) {
                val label = arr.optString(i, "")
                if (label.isNotEmpty()) list.add(ElectricityBuilding(label))
            }
            list
        }.getOrNull()
    }

    private fun saveCachedBuildings(campus: ElectricityCampus, buildings: List<ElectricityBuilding>) {
        runCatching {
            val f = metaFile()
            val root = if (f.exists()) runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject()) else JSONObject()
            root.put(
                campus.name,
                JSONObject().apply {
                    put("fetchedAt", System.currentTimeMillis())
                    put("items", JSONArray().apply {
                        buildings.forEach { put(it.label) }
                    })
                },
            )
            f.writeText(root.toString())
        }
    }

    /** 清空楼栋字典缓存。 */
    suspend fun clearCache() = withContext(Dispatchers.IO) {
        runCatching { metaFile().delete() }
        Unit
    }

    private fun formatHm(value: String): String {
        if (value.length < 4) return value
        val hh = value.substring(0, 2).trimStart('0').ifEmpty { "0" }
        val mm = value.substring(2, 4)
        return "$hh:$mm"
    }


    private companion object {
        const val BASE_URL = "https://enjoy.abchina.com/jf-openweb"
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"
        const val META_TTL_MS = 7L * 24 * 3600 * 1000
    }
}

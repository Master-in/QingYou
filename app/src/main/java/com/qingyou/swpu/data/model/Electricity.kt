package com.qingyou.swpu.data.model

/**
 * 宿舍电费（中国农业银行缴费中心 enjoy.abchina.com）用到的数据模型。
 *
 * 两个校区的缴费项目编码不同：
 * - 成都校区：JF-EPAY2018071139429（楼栋列表含银杏雅苑/弘毅居/致远居等）
 * - 南充校区：JF-EPAY2024061913483（楼栋列表为南充宿舍 N 栋）
 *
 * 接口返回的 vluInput1 形如 "||南充宿舍1栋||南充宿舍2栋" 或
 * "请下拉选择：||银杏雅苑1栋（原1栋）"，首项为占位符，解析时要丢掉。
 */
enum class ElectricityCampus(
    val label: String,
    val codEpay: String,
) {
    Chengdu("成都校区", "JF-EPAY2018071139429"),
    Nanchong("南充校区", "JF-EPAY2024061913483"),
}

/** 楼栋下拉项：label 就是提交给接口的 input1 值。 */
data class ElectricityBuilding(
    val label: String,
)

/**
 * 账单查询结果：remark 即缴费页「账单备注」，剩余度数就写在里面；
 * amount 为应缴金额（元），details 是费用明细（项目名 → 值）。
 */
data class ElectricityBill(
    val codEpay: String,
    val buildingLabel: String,
    val room: String,
    val billName: String = "",
    val remark: String = "",
    val amount: String = "",
    val details: List<Pair<String, String>> = emptyList(),
    val billCacheKey: String = "",
    val numEpayBill: String = "",
    val payMethods: List<String> = emptyList(),
    /** 可充值区间，如 "0.00-200.00"（来自账单 minAmt / maxAmt）。 */
    val amountRange: String = "",
    val rawData: String = "",
)

/**
 * 滑块验证码：bg 为带缺口的背景图，piece 为待拖动的小图（服务端返回竖向长条，
 * 其中非黑色区域的 y 区间就是缺口所在行，[CaptchaGeometry] 负责定位）。
 */
data class ElectricityCaptcha(
    val bg: android.graphics.Bitmap,
    val piece: android.graphics.Bitmap,
)

/** 电费接口异常：needVerify 表示服务端要求人机校验（网页会弹滑块）。 */
class ElectricityException(
    message: String,
    val needVerify: Boolean = false,
) : Exception(message)

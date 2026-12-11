package com.qingyou.swpu.ui.tools

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingyou.swpu.QingYouApplication
import com.qingyou.swpu.data.model.ElectricityBill
import com.qingyou.swpu.data.model.ElectricityBuilding
import com.qingyou.swpu.data.model.ElectricityCampus
import com.qingyou.swpu.data.model.ElectricityException
import com.qingyou.swpu.data.net.CaptchaGeometry
import com.qingyou.swpu.ui.ScreenScaffold
import com.qingyou.swpu.ui.settings.SettingsAccents
import com.qingyou.swpu.ui.settings.SettingsCard
import com.qingyou.swpu.ui.settings.SettingsPage
import com.qingyou.swpu.ui.settings.SettingsSectionTitle
import kotlinx.coroutines.launch

/**
 * 宿舍电费页面（工具箱 → 宿舍电费）。
 *
 * 顶部切换成都 / 南充校区，中部选楼栋（列表来自缴费中心接口）+ 填房间号，
 * 查询后在卡片里展示剩余度数（从账单备注里抽出的数字）与应缴金额，确认后跳转支付。
 * 只用到项目已有的 Compose / Miuix 组件，不引入任何新依赖。
 */
/**
 * 支付渠道。
 *
 * 微信没有「外部 App 直接唤起微信内置浏览器打开任意 URL」的公开 scheme，
 * `weixin://dl/business` 只能打开已认证的小程序，与本项目无关。
 * 因此微信渠道的实现是：用系统分享（ACTION_SEND）把收银台链接发到微信，
 * 用户在微信里点开后即处于微信内置浏览器，可直接用微信支付。
 */
enum class PayChannel(val label: String, val apiValue: String) {
    WeChat("微信", "wap"),
    Browser("浏览器", "wap"),
}

@Composable
fun ElectricityScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = QingYouApplication.deps(ctx)
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val isDark = isSystemInDarkTheme()

    var campus by remember { mutableStateOf(ElectricityCampus.Chengdu) }
    var buildings by remember { mutableStateOf<List<ElectricityBuilding>>(emptyList()) }
    var buildingsLoading by remember { mutableStateOf(false) }
    var buildingPickerOpen by remember { mutableStateOf(false) }
    var selectedBuilding by remember { mutableStateOf<String?>(null) }
    var room by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }

    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var bill by remember { mutableStateOf<ElectricityBill?>(null) }

    var amountText by remember { mutableStateOf("") }
    var rangeHint by remember { mutableStateOf("0.00-200.00") }
    var payChannel by remember { mutableStateOf(PayChannel.Browser) }
    var paying by remember { mutableStateOf(false) }

    val client = remember { app.electricityClient }

    fun loadCampus(target: ElectricityCampus) {
        buildings = emptyList()
        selectedBuilding = null
        buildingPickerOpen = false
        bill = null
        error = null
        amountText = ""
        notice = ""
        buildingsLoading = true
        scope.launch {
            runCatching { client.fetchBuildings(target) }
                .onSuccess { list ->
                    buildings = list
                    selectedBuilding = list.firstOrNull()?.label
                }
                .onFailure { e ->
                    error = e.message ?: "楼栋列表加载失败，请检查网络"
                }
            notice = runCatching { client.fetchNotice(target) }.getOrDefault("")
            buildingsLoading = false
        }
    }

    LaunchedEffect(Unit) { loadCampus(campus) }

    fun performQuery(building: String, roomNo: String, captchaAttempt: Int = 0) {
        loading = true
        error = null
        scope.launch {
            runCatching { client.queryBill(campus, building, roomNo) }
                .onSuccess { result ->
                    bill = result
                    amountText = result.amount
                    rangeHint = result.amountRange
                    loading = false
                }
                .onFailure { e ->
                    val needVerify = e is ElectricityException && e.needVerify
                    if (needVerify && captchaAttempt < 2) {
                        // 自动过滑块：拉图 → 定位缺口 → 提交 → 重试（网页同样要求先校验）
                        runCatching {
                            val captcha = client.fetchCaptcha(campus)
                            val x = CaptchaGeometry.solve(captcha)
                                ?: throw ElectricityException("无法识别滑块位置")
                            client.verifyCaptcha(x, position = "queryInput", campus = campus)
                        }.onFailure { verifyError ->
                            loading = false
                            error = verifyError.message ?: "图形校验失败，请稍后重试"
                        }.onSuccess { passed ->
                            if (passed) {
                                performQuery(building, roomNo, captchaAttempt + 1)
                            } else {
                                loading = false
                                error = "图形校验未通过，请稍后重试"
                            }
                        }
                    } else {
                        loading = false
                        error = when (e) {
                            is ElectricityException -> e.message ?: "账单查询失败"
                            else -> "网络请求异常，请检查网络后重试"
                        }
                    }
                }
        }
    }

    fun doQuery() {
        val building = selectedBuilding
        val roomNo = room.trim()
        if (building.isNullOrEmpty()) {
            Toast.makeText(ctx, "请先选择楼栋", Toast.LENGTH_SHORT).show()
            return
        }
        if (roomNo.isEmpty()) {
            Toast.makeText(ctx, "请输入房间号", Toast.LENGTH_SHORT).show()
            return
        }
        bill = null
        performQuery(building, roomNo)
    }

    /** 系统分享到微信：用户点开后收银台即在微信内置浏览器中打开。 */
    fun shareToWeChat(url: String) {
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_SUBJECT, "宿舍电费充值")
            putExtra(android.content.Intent.EXTRA_TEXT, "轻柚电费充值收银台：$url")
        }
        // 先尝试直接拉起微信（分享面板里会命中微信），失败再退到通用分享面板
        val direct = android.content.Intent(send).apply {
            setPackage("com.tencent.mm")
        }
        val ok = runCatching { ctx.startActivity(direct) }.isSuccess ||
            runCatching {
                ctx.startActivity(android.content.Intent.createChooser(send, "选择微信打开收银台"))
            }.isSuccess
        if (ok) {
            Toast.makeText(ctx, "请在微信中点开这条链接完成支付", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(ctx, "无法唤起微信，请手动复制链接到微信中打开", Toast.LENGTH_LONG).show()
        }
    }

    fun doPay() {
        val current = bill ?: return
        val amount = amountText.trim()
        if (amount.isEmpty() || amount.toDoubleOrNull() == null) {
            Toast.makeText(ctx, "请输入正确的充值金额", Toast.LENGTH_SHORT).show()
            return
        }
        paying = true
        scope.launch {
            runCatching { client.createPayUrl(current, amount, payType = payChannel.apiValue, campus = campus) }
                .onSuccess { url ->
                    if (payChannel == PayChannel.WeChat) {
                        shareToWeChat(url)
                    } else {
                        val opened = runCatching {
                            ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                        }.isSuccess
                        if (!opened) Toast.makeText(ctx, "无法打开支付页面", Toast.LENGTH_SHORT).show()
                    }
                }
                .onFailure { e ->
                    Toast.makeText(ctx, e.message ?: "下单失败，请稍后重试", Toast.LENGTH_SHORT).show()
                }
            paying = false
        }
    }

    ScreenScaffold(hideBottomBar = true, opaqueBackdrop = false) {
        SettingsPage(title = "宿舍电费", onBack = onBack, allowWallpaper = true) {
            Spacer(Modifier.height(8.dp))
            SettingsSectionTitle("校区与房间", onWallpaper = true)
            SettingsCard(transparentForWallpaper = true) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 校区切换：左成都、右南充
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ElectricityCampus.entries.forEach { item ->
                            CampusPill(
                                label = item.label,
                                selected = campus == item,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (campus != item) {
                                        campus = item
                                        loadCampus(item)
                                    }
                                },
                            )
                        }
                    }

                    // 楼栋号：只允许从接口返回的列表里选
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "楼栋号",
                                fontSize = 12.5.sp,
                                color = scheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                            )
                            if (buildingsLoading) {
                                Spacer(Modifier.width(8.dp))
                                CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.6.dp)
                            }
                        }
                        BuildingSelector(
                            buildings = buildings,
                            selected = selectedBuilding,
                            expanded = buildingPickerOpen,
                            isDark = isDark,
                            onToggle = {
                                if (buildings.isEmpty()) {
                                    Toast.makeText(ctx, "楼栋列表为空，请点右上角重试", Toast.LENGTH_SHORT).show()
                                } else {
                                    buildingPickerOpen = !buildingPickerOpen
                                }
                            },
                            onSelect = { label ->
                                selectedBuilding = label
                                buildingPickerOpen = false
                            },
                        )
                    }

                    // 房间号：手动输入
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "房间号",
                            fontSize = 12.5.sp,
                            color = scheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium,
                        )
                        OutlinedTextField(
                            value = room,
                            onValueChange = { input ->
                                room = input.filter { it.isLetterOrDigit() }.take(6)
                            },
                            singleLine = true,
                            placeholder = { Text("如 0101", fontSize = 13.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Button(
                        onClick = { doQuery() },
                        enabled = !loading,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SettingsAccents.Orange,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (loading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("正在查询账单…", fontSize = 14.sp)
                        } else {
                            Icon(Icons.Filled.Refresh, null, Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("查询剩余度数", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    if (notice.isNotEmpty()) {
                        Text(notice, fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    }
                }
            }

            if (error != null) {
                Spacer(Modifier.height(14.dp))
                SettingsCard(transparentForWallpaper = true) {
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            Icons.Outlined.ErrorOutline,
                            null,
                            Modifier.size(34.dp),
                            tint = SettingsAccents.Orange,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            error ?: "",
                            fontSize = 13.sp,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            bill?.let { b ->
                Spacer(Modifier.height(14.dp))
                SettingsSectionTitle("账单信息", onWallpaper = true)
                SettingsCard(transparentForWallpaper = true) {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.Bolt,
                                null,
                                Modifier.size(18.dp),
                                tint = SettingsAccents.Orange,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "${b.buildingLabel} · ${b.room}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
                            )
                        }

                        // 只展示剩余度数本身，账单备注原文/缴清时间等不展示
                        BillRow(
                            label = "剩余度数",
                            value = if (b.remark.isEmpty()) "未获取" else "${b.remark} 度",
                            highlight = true,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                SettingsSectionTitle("充值", onWallpaper = true)
                SettingsCard(transparentForWallpaper = true) {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            "充值金额（元）",
                            fontSize = 12.5.sp,
                            color = scheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium,
                        )
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { input ->
                                amountText = input.filter { it.isDigit() || it == '.' }.take(10)
                            },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    "金额范围:" + rangeHint,
                                    fontSize = 13.sp,
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "支付渠道",
                            fontSize = 12.5.sp,
                            color = scheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PayChannel.entries.forEach { channel ->
                                CampusPill(
                                    label = channel.label,
                                    selected = payChannel == channel,
                                    modifier = Modifier.weight(1f),
                                    onClick = { payChannel = channel },
                                )
                            }
                        }
                        if (payChannel == PayChannel.WeChat) {
                            Text(
                                "会先把收银台链接分享到微信，点开后即在微信内置浏览器中完成支付。",
                                fontSize = 11.5.sp,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = { doPay() },
                            enabled = !paying && b.billCacheKey.isNotEmpty(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SettingsAccents.Blue,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (paying) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("正在创建订单…", fontSize = 14.sp)
                            } else {
                                Text(
                    if (payChannel == PayChannel.WeChat) "确认充值并分享到微信" else "确认充值并打开支付",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                            }
                        }
                        Text(
                            "将跳转到银行收银台完成付款；本应用不保存任何支付凭据。",
                            fontSize = 11.5.sp,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(100.dp))
        }
    }
}

@Composable
private fun CampusPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .clip(shape)
            .background(
                if (selected) SettingsAccents.Orange.copy(alpha = 0.14f)
                else scheme.onSurface.copy(alpha = 0.05f),
            )
            .border(
                width = 1.dp,
                color = if (selected) SettingsAccents.Orange else Color.Transparent,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) SettingsAccents.Orange else scheme.onSurface,
        )
    }
}

@Composable
private fun BuildingSelector(
    buildings: List<ElectricityBuilding>,
    selected: String?,
    expanded: Boolean,
    isDark: Boolean,
    onToggle: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(scheme.onSurface.copy(alpha = if (isDark) 0.10f else 0.06f))
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                selected ?: "请选择楼栋",
                fontSize = 14.sp,
                color = if (selected == null) scheme.onSurfaceVariant else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                if (expanded) "收起列表" else "展开列表",
                Modifier.size(20.dp),
                tint = scheme.onSurfaceVariant,
            )
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.onSurface.copy(alpha = if (isDark) 0.06f else 0.03f))
                    .padding(vertical = 4.dp),
            ) {
                val listScroll = rememberScrollState()
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .verticalScroll(listScroll),
                ) {
                    buildings.forEach { b ->
                        val chosen = b.label == selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(b.label) }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                b.label,
                                fontSize = 13.5.sp,
                                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (chosen) SettingsAccents.Orange else scheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            if (chosen) {
                                Text("已选", fontSize = 11.5.sp, color = SettingsAccents.Orange)
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun BillRow(
    label: String,
    value: String,
    highlight: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            fontSize = if (highlight) 13.5.sp else 12.5.sp,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            fontSize = if (highlight) 15.sp else 13.sp,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
            color = if (highlight) SettingsAccents.Orange else scheme.onSurface,
        )
    }
}

package com.qingyou.swpu.ui

import androidx.compose.runtime.mutableStateOf

/**
 * 全局会话失效事件桥：任意页面（课表/考试/成绩/空闲教室/每日同步）检测到教务会话被挤下线或过期时，
 * 触发统一弹窗向用户解释单设备登录机制并引导重新登录。
 */
object SessionGuard {
    val expiredPrompt = mutableStateOf(false)

    fun notifyExpired() {
        expiredPrompt.value = true
    }

    fun clear() {
        expiredPrompt.value = false
    }
}

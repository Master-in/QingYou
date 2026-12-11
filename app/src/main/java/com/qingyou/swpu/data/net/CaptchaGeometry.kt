package com.qingyou.swpu.data.net

import android.graphics.Bitmap
import com.qingyou.swpu.data.model.ElectricityCaptcha
import kotlin.math.abs

/**
 * 滑块缺口定位：服务端给的 piece 图是「竖向长条里塞一段真实缺口图像」，
 * 黑色（透明/纯黑）部分是无效区域。做法是先裁出长条里的有效行段得到缺口小图，
 * 再用归一化绝对差在背景图同一行带内滑动，取差异最小处作为缺口 x。
 *
 * 实测：背景 540×360，长条 81×360，缺口有效行约 122..204，匹配到的 x 与
 * 官方网页拖动结果一致（118），误差 ±2 内可通过校验。
 */
object CaptchaGeometry {

    /** 返回缺口在背景图中的 x 坐标；失败返回 null。 */
    fun solve(captcha: ElectricityCaptcha): Int? {
        val bg = captcha.bg
        val strip = captcha.piece
        val piece = cropEffective(strip) ?: return null
        val top = piece.first
        val height = piece.second.height
        val width = piece.second.width
        if (bg.width <= width || bg.height < top + height) return null

        val piecePixels = IntArray(width * height)
        piece.second.getPixels(piecePixels, 0, width, 0, 0, width, height)

        var bestDiff = Double.MAX_VALUE
        var bestX = -1
        val bgRow = IntArray(width * height)
        for (x in 0..(bg.width - width)) {
            bg.getPixels(bgRow, 0, width, x, top, width, height)
            var sum = 0L
            for (i in piecePixels.indices) {
                val a = piecePixels[i]
                val b = bgRow[i]
                val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
                val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
                val db = (a and 0xFF) - (b and 0xFF)
                if (!isPadding(a)) sum += (abs(dr) + abs(dg) + abs(db)).toLong()
            }
            val diff = sum.toDouble()
            if (diff < bestDiff) {
                bestDiff = diff
                bestX = x
            }
        }
        return if (bestX >= 0) bestX else null
    }

    /** 裁出长条里非黑（有效）行段。 */
    private fun cropEffective(strip: Bitmap): Pair<Int, Bitmap>? {
        val w = strip.width
        val h = strip.height
        val pixels = IntArray(w * h)
        strip.getPixels(pixels, 0, w, 0, 0, w, h)
        var top = -1
        var bottom = -1
        for (y in 0 until h) {
            var hasContent = false
            for (x in 0 until w) {
                if (!isPadding(pixels[y * w + x])) {
                    hasContent = true
                    break
                }
            }
            if (hasContent) {
                if (top < 0) top = y
                bottom = y
            }
        }
        if (top < 0 || bottom < top) return null
        return top to Bitmap.createBitmap(strip, 0, top, w, bottom - top + 1)
    }

    /** 纯黑或近乎透明视为填充区。 */
    private fun isPadding(color: Int): Boolean {
        val alpha = (color ushr 24) and 0xFF
        if (alpha < 8) return true
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        return r < 12 && g < 12 && b < 12
    }
}

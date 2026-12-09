package com.qingyou.swpu.ui.wallpaper

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 全屏壁纸取景/裁切浮层：
 * 按当前屏幕真实比例实时预览，支持单指拖动与双指缩放调整显示区域，
 * 确认后输出归一化 `[left, top, right, bottom]` 供原图高清晰无损裁切。
 */
@Composable
fun WallpaperCropOverlay(
    previewBitmap: ImageBitmap,
    saving: Boolean,
    onCancel: () -> Unit,
    onConfirm: (left: Float, top: Float, right: Float, bottom: Float) -> Unit,
) {
    BackHandler(enabled = !saving) { onCancel() }

    var zoom by remember(previewBitmap) { mutableFloatStateOf(1f) }
    var offset by remember(previewBitmap) { mutableStateOf(Offset.Zero) }
    var interacting by remember { mutableStateOf(false) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .zIndex(20f)
            .background(Color.Black),
    ) {
        val viewW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val viewH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val imgW = previewBitmap.width.toFloat().coerceAtLeast(1f)
        val imgH = previewBitmap.height.toFloat().coerceAtLeast(1f)
        val baseScale = max(viewW / imgW, viewH / imgH)

        fun clampOffset(raw: Offset, targetZoom: Float): Offset {
            val scale = baseScale * targetZoom
            val scaledW = imgW * scale
            val scaledH = imgH * scale
            val maxDx = ((scaledW - viewW) / 2f).coerceAtLeast(0f)
            val maxDy = ((scaledH - viewH) / 2f).coerceAtLeast(0f)
            return Offset(
                raw.x.coerceIn(-maxDx, maxDx),
                raw.y.coerceIn(-maxDy, maxDy),
            )
        }

        val scale = baseScale * zoom
        val scaledW = imgW * scale
        val scaledH = imgH * scale
        val imgLeft = (viewW - scaledW) / 2f + offset.x
        val imgTop = (viewH - scaledH) / 2f + offset.y

        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(previewBitmap, viewW, viewH) {
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        interacting = true
                        val nextZoom = (zoom * zoomChange).coerceIn(1f, 4f)
                        val zoomFactor = nextZoom / zoom
                        val nextOffset = clampOffset(offset * zoomFactor + pan, nextZoom)
                        zoom = nextZoom
                        offset = nextOffset
                    }
                },
        ) {
            drawImage(
                image = previewBitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(previewBitmap.width, previewBitmap.height),
                dstOffset = IntOffset(imgLeft.roundToInt(), imgTop.roundToInt()),
                dstSize = IntSize(scaledW.roundToInt().coerceAtLeast(1), scaledH.roundToInt().coerceAtLeast(1)),
                filterQuality = FilterQuality.High,
            )

            // 取景九宫格参考线：保持半透明细腻线条，方便对齐人物/主体位置
            val gridColor = Color.White.copy(alpha = if (interacting) 0.34f else 0.16f)
            val stroke = 1.dp.toPx()
            for (i in 1..2) {
                val x = size.width * i / 3f
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = stroke)
                val y = size.height * i / 3f
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = stroke)
            }
        }

        // 顶部提示胶囊
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 14.dp)
                .background(Color.Black.copy(alpha = 0.56f), RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                "拖动或双指缩放以调整壁纸显示位置",
                color = Color.White,
                fontSize = 13.sp,
            )
        }

        // 底部操作栏
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.62f))
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onCancel,
                enabled = !saving,
            ) {
                Text("取消", color = Color.White.copy(alpha = 0.88f), fontSize = 15.sp)
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = {
                        zoom = 1f
                        offset = Offset.Zero
                    },
                    enabled = !saving && (zoom != 1f || offset != Offset.Zero),
                ) {
                    Text(
                        "重置",
                        color = Color.White.copy(alpha = if (zoom != 1f || offset != Offset.Zero) 0.88f else 0.4f),
                        fontSize = 15.sp,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val normLeft = ((0f - imgLeft) / scaledW).coerceIn(0f, 1f)
                        val normTop = ((0f - imgTop) / scaledH).coerceIn(0f, 1f)
                        val normRight = ((viewW - imgLeft) / scaledW).coerceIn(0f, 1f)
                        val normBottom = ((viewH - imgTop) / scaledH).coerceIn(0f, 1f)
                        onConfirm(normLeft, normTop, normRight, normBottom)
                    },
                    enabled = !saving,
                    shape = RoundedCornerShape(22.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF3482FF),
                        contentColor = Color.White,
                    ),
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.width(18.dp).padding(end = 6.dp),
                        )
                    }
                    Text(
                        if (saving) "处理中…" else "确认使用",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

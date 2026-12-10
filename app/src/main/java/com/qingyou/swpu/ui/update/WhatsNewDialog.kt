package com.qingyou.swpu.ui.update

import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.qingyou.swpu.R
import com.qingyou.swpu.ui.glass.GlassDialog

/**
 * v0.3.0 版本首次打开主界面时的更新一览弹窗：
 * 展示手动添加课程与新图标功能说明，内嵌演示视频，并提供直达「个性化 -> 应用图标」入口。
 */
@Composable
fun WhatsNewDialog(
    visible: Boolean,
    onTryNewIcon: () -> Unit,
    onDismiss: () -> Unit,
) {
    GlassDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = "轻柚 v0.3.0 更新一览",
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "• 手动添加课程（实验课）：在课表空白格长按并拖动框选节次，松手即可创建自定义课程，点击方块可编辑名称、教室、教师与周次。",
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "• 新增桌面图标切换：可在「设置 → 个性化」中自由切换「经典轻柚」与「小挽昼」新图标。",
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "操作演示（点击画面暂停 / 继续）",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                )
                Spacer(Modifier.height(6.dp))
                RawLoopVideoPlayer(
                    resId = R.raw.demo_custom_course,
                    defaultAspectRatio = 874f / 1646f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmText = "试试新图标",
        onConfirm = onTryNewIcon,
        dismissText = "取消",
        onDismiss = onDismiss,
        verticalButtons = true,
        textMaxHeight = 460.dp,
    )
}

/**
 * 基于 [TextureView] + [MediaPlayer] 的内嵌静音循环播放器，支持圆角裁剪与弹窗缩放/淡入动画。
 */
@Composable
private fun RawLoopVideoPlayer(
    @RawRes resId: Int,
    defaultAspectRatio: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var paused by remember { mutableStateOf(false) }
    var videoAspect by remember { mutableFloatStateOf(defaultAspectRatio) }
    var playerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var surfaceRef by remember { mutableStateOf<Surface?>(null) }

    fun releasePlayer() {
        runCatching { playerRef?.stop() }
        runCatching { playerRef?.release() }
        playerRef = null
        runCatching { surfaceRef?.release() }
        surfaceRef = null
    }

    DisposableEffect(Unit) {
        onDispose { releasePlayer() }
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .height(300.dp)
                .aspectRatio(videoAspect)
                .clip(RoundedCornerShape(16.dp))
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(16.dp),
                )
                .clickable {
                    val mp = playerRef ?: return@clickable
                    runCatching {
                        if (mp.isPlaying) {
                            mp.pause()
                            paused = true
                        } else {
                            mp.start()
                            paused = false
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        isOpaque = false
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(
                                surfaceTexture: SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) {
                                releasePlayer()
                                runCatching {
                                    val surface = Surface(surfaceTexture)
                                    val mp = MediaPlayer().apply {
                                        setSurface(surface)
                                        context.resources.openRawResourceFd(resId).use { afd ->
                                            setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                                        }
                                        isLooping = true
                                        setVolume(0f, 0f)
                                        setOnVideoSizeChangedListener { _, w, h ->
                                            if (w > 0 && h > 0) {
                                                videoAspect = w.toFloat() / h.toFloat()
                                            }
                                        }
                                        setOnPreparedListener { ready ->
                                            if (!paused) ready.start()
                                        }
                                        prepareAsync()
                                    }
                                    surfaceRef = surface
                                    playerRef = mp
                                }
                            }

                            override fun onSurfaceTextureSizeChanged(
                                surfaceTexture: SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) = Unit

                            override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                                releasePlayer()
                                return true
                            }

                            override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            if (paused) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "继续播放",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
    }
}

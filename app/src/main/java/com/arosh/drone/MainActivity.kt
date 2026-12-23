package com.arosh.drone

import android.os.Bundle
import android.view.ViewGroup
import android.util.Log
import android.view.TextureView
import android.os.SystemClock
import android.graphics.Paint
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.ui.PlayerView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.media3.common.VideoSize
import kotlinx.coroutines.delay
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Back = Color(0xFF07111C)
private val Panel = Color(0xFF101F2D)
private val Cyan = Color(0xFF36D8F2)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { AroshApp() } }
}

@Composable private fun AroshApp() {
    var playing by remember { mutableStateOf(false) }; var status by remember { mutableStateOf("Not connected") }; var retries by remember { mutableIntStateOf(0) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val player = remember { ExoPlayer.Builder(context).build().apply { setMediaSource(RtspMediaSource.Factory().createMediaSource(MediaItem.fromUri("rtsp://192.168.1.1:7070/webcam"))); playWhenReady = false } }
    var texture by remember { mutableStateOf<TextureView?>(null) }
    var boxes by remember { mutableStateOf(emptyList<DetectionBox>()) }
    var frameSize by remember { mutableStateOf(IntSize(0, 0)) }
    var videoSize by remember { mutableStateOf(IntSize(0, 0)) }
    var rotation by remember { mutableIntStateOf(0) }
    val detector = remember { MlKitObjectDetector() }
    val coordinator = remember { DetectionCoordinator(500) { bitmap, done, failed -> detector.process(bitmap, rotation, done, failed) } }
    DisposableEffect(player, lifecycle) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { status = when (state) { Player.STATE_BUFFERING -> "Connecting / buffering…"; Player.STATE_READY -> "Live stream ready"; Player.STATE_ENDED -> "Stream ended"; else -> "Idle" }; playing = state == Player.STATE_READY }
            override fun onVideoSizeChanged(videoSize: VideoSize) { rotation = videoSize.unappliedRotationDegrees; this@AroshApp.videoSize = IntSize(videoSize.width, videoSize.height); Log.i("AroshVision", "Valid video dimensions: ${videoSize.width}x${videoSize.height}, rotation=${videoSize.unappliedRotationDegrees}") }
            override fun onPlayerError(error: PlaybackException) { playing = false; status = "Playback error: ${error.errorCodeName}"; if (retries < 3) { retries++; player.stop(); player.prepare(); player.playWhenReady = true } }
        }
        player.addListener(listener)
        val observer = LifecycleEventObserver { _, event -> when (event) { Lifecycle.Event.ON_START -> if (player.mediaItemCount > 0) player.playWhenReady = true; Lifecycle.Event.ON_STOP -> player.pause(); else -> Unit } }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { coordinator.close(); detector.close(); texture = null; lifecycle.lifecycle.removeObserver(observer); player.removeListener(listener); player.release() }
    }
    LaunchedEffect(playing, texture, videoSize) {
        val view = texture ?: return@LaunchedEffect
        boxes = emptyList()
        while (playing && view.isAttachedToWindow && view.isAvailable && videoSize.width > 0 && videoSize.height > 0 && view.width > 0 && view.height > 0) {
            val bitmap = runCatching { view.getBitmap(480, 270) }.getOrNull()
            if (bitmap != null) Log.d("AroshVision", "TextureView bitmap captured: ${bitmap.width}x${bitmap.height}")
            if (bitmap != null) {
                frameSize = IntSize(bitmap.width, bitmap.height)
                if (!coordinator.submit(bitmap, SystemClock.elapsedRealtime(), { boxes = it }, { status = "AI detection error: ${it.message ?: "unknown"}" })) bitmap.recycle() else Log.d("AroshVision", "Captured TextureView bitmap submitted to ML Kit")
            }
            delay(500)
        }
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Back, surface = Panel)) {
        Column(Modifier.fillMaxSize().background(Back).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("AROSH  /  AI DRONE", color = Cyan, fontSize = 22.sp)
            Text("SKY-06  •  FIELD DASHBOARD", color = Color.LightGray, fontSize = 12.sp)
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) { Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text("AIRCRAFT LINK", color = Cyan); Text(status); Text("192.168.1.1  ·  RTSP :7070/webcam", color = Color.Gray, fontSize = 12.sp) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onClick = { retries = 0; status = "Connecting…"; player.stop(); player.prepare(); player.playWhenReady = true }) { Text("CONNECT / RETRY") }; OutlinedButton(onClick = { player.pause(); status = "Paused" }) { Text("STOP") } }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Info("VIDEO", if (playing) "Playing" else "Not playing"); Info("SIGNAL", "Unavailable"); Info("BATTERY", "Unavailable") }
            Card(Modifier.fillMaxWidth().weight(1f), colors = CardDefaults.cardColors(containerColor = Color.Black), shape = RoundedCornerShape(18.dp)) {
                Box(Modifier.fillMaxSize()) {
                    AndroidView(factory = { ctx -> (android.view.LayoutInflater.from(ctx).inflate(com.arosh.drone.R.layout.view_drone_player, null, false) as PlayerView).apply { player = player; Log.i("AroshVision", "PlayerView initialized from texture_view layout"); val surface = videoSurfaceView; texture = surface as? TextureView; Log.i("AroshVision", "TextureView successfully detected=${texture != null}"); layoutParams = ViewGroup.LayoutParams(-1, -1) } }, modifier = Modifier.fillMaxSize(), update = { v -> v.player = player; v.post { texture = v.videoSurfaceView as? TextureView } })
                    Canvas(Modifier.fillMaxSize()) {
                        if (frameSize.width <= 0 || frameSize.height <= 0 || videoSize.width <= 0 || videoSize.height <= 0) return@Canvas
                        val rotated = rotation == 90 || rotation == 270
                        val srcW = if (rotated) videoSize.height.toFloat() else videoSize.width.toFloat()
                        val srcH = if (rotated) videoSize.width.toFloat() else videoSize.height.toFloat()
                        val scale = minOf(size.width / srcW, size.height / srcH)
                        val shownW = srcW * scale; val shownH = srcH * scale
                        val dx = (size.width - shownW) / 2f; val dy = (size.height - shownH) / 2f
                        val sx = shownW / frameSize.width.toFloat(); val sy = shownH / frameSize.height.toFloat()
                        boxes.forEach { b -> val r = b.rect; drawRect(Cyan, Offset(dx + r.left * sx, dy + r.top * sy), Size(r.width() * sx, r.height() * sy), style = Stroke(2.dp.toPx())); drawContext.canvas.nativeCanvas.drawText(b.label, dx + r.left * sx, (dy + r.top * sy - 8).coerceAtLeast(18f), Paint().apply { color = android.graphics.Color.CYAN; textSize = 32f }) }
                    }
                }
            }
            Text("$status  ·  RTSP over UDP/TCP transport as negotiated by Media3", color = Color.LightGray, fontSize = 12.sp)
            Text("ML Kit detection · 500 ms sampling · ${boxes.size} objects", color = Color.Gray, fontSize = 12.sp)
            Text("Flight controls unavailable: SKY-06 command protocol is undocumented.", color = Color(0xFFFFC56B), fontSize = 12.sp)
        }
    }
}
@Composable private fun Info(title: String, value: String) { Card(Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = Panel)) { Column(Modifier.padding(10.dp)) { Text(title, color = Cyan, fontSize = 10.sp); Text(value, fontSize = 11.sp) } } }

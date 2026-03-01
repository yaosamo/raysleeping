package com.yaosamo.noise

import android.Manifest
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.yaosamo.noise.audio.NoiseController
import com.yaosamo.noise.audio.NoiseService
import com.yaosamo.noise.ui.theme.NoiseTheme
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        volumeControlStream = AudioManager.STREAM_MUSIC
        requestNotificationPermissionIfNeeded()

        setContent {
            NoiseTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    NoiseScreen(onToggle = ::togglePlayback)
                }
            }
        }
    }

    private fun togglePlayback() {
        val action = if (NoiseController.isPlaying.value) {
            NoiseService.ACTION_STOP
        } else {
            NoiseService.ACTION_START
        }

        val intent = Intent(this, NoiseService::class.java).setAction(action)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

@Composable
private fun NoiseScreen(onToggle: () -> Unit) {
    val isPlaying by NoiseController.isPlaying.collectAsState()
    val morphBlend by NoiseController.currentBlend.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f),
            contentAlignment = Alignment.Center
        ) {
            AmbientPixelArt(
                blend = morphBlend,
                isPlaying = isPlaying,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Clean rain and ocean drift into each other\n every 30 minutes.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Button(
                onClick = onToggle,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isPlaying) "Stop" else "Ready to see dreams")
            }
        }
    }
}

@Composable
private fun AmbientPixelArt(
    blend: Float,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val rainStrength = (1f - blend).coerceIn(0f, 1f)
    val oceanStrength = blend.coerceIn(0f, 1f)
    var phaseSeconds by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val targetPixelSize = with(density) { 11.dp.toPx() }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            return@LaunchedEffect
        }

        var lastFrameNanos = 0L
        androidx.compose.runtime.withFrameNanos { frameTimeNanos ->
            lastFrameNanos = frameTimeNanos
        }

        while (true) {
            androidx.compose.runtime.withFrameNanos { frameTimeNanos ->
                val deltaSeconds = (frameTimeNanos - lastFrameNanos) / 1_000_000_000f
                phaseSeconds += deltaSeconds
                lastFrameNanos = frameTimeNanos
            }
        }
    }

    val rainColor = Color(0xFFB4BAC0).copy(alpha = 0.35f + (rainStrength * 0.35f))
    val rainMistColor = Color(0xFF6F7880).copy(alpha = 0.16f + (rainStrength * 0.18f))
    val oceanColor = Color(0xFF355255).copy(alpha = 0.22f + (oceanStrength * 0.4f))
    val oceanFoamColor = Color(0xFF6D8384).copy(alpha = 0.14f + (oceanStrength * 0.26f))

    Canvas(modifier = modifier) {
        val columns = (size.width / targetPixelSize).toInt().coerceIn(20, 34)
        val rows = (size.height / targetPixelSize).toInt().coerceIn(16, 26)
        val pixel = min(size.width / columns.toFloat(), size.height / rows.toFloat())
        val artWidth = pixel * columns
        val artHeight = pixel * rows
        val originX = (size.width - artWidth) / 2f
        val originY = (size.height - artHeight) / 2f
        val gutter = pixel * 0.12f

        fun drawPixel(x: Int, y: Int, color: Color) {
            if (x !in 0 until columns || y !in 0 until rows || color.alpha <= 0f) {
                return
            }

            drawRect(
                color = color,
                topLeft = Offset(
                    x = originX + (x * pixel),
                    y = originY + (y * pixel)
                ),
                size = Size(
                    width = pixel - gutter,
                    height = pixel - gutter
                )
            )
        }

        fun drawPixelBlend(x: Int, y: Float, color: Color) {
            if (x !in 0 until columns || color.alpha <= 0f) {
                return
            }

            val lowerY = floor(y).toInt()
            val upperY = lowerY + 1
            val mix = y - lowerY

            drawPixel(x, lowerY, color.copy(alpha = color.alpha * (1f - mix)))
            drawPixel(x, upperY, color.copy(alpha = color.alpha * mix))
        }

        val rainTop = 0f
        val oceanTopBase = rows * 0.72f
        val waveCenter = rows * 0.79f
        val waveAmplitude = (rows * (0.018f + (oceanStrength * 0.045f))).coerceAtLeast(0.45f)
        val waveMinimum = oceanTopBase.coerceAtLeast(10f)
        val waveMaximum = (rows * 0.9f).coerceAtLeast(waveMinimum + 2f)
        val rainBottom = (waveMinimum - 0.5f).coerceAtLeast(8f)
        for (x in 0 until columns) {
            val wave = waveCenter + sin(((x / columns.toFloat()) * PI * 1.8f) + (phaseSeconds * PI * 2f * 0.1f)).toFloat() *
                waveAmplitude
            val waveTop = wave.coerceIn(waveMinimum, waveMaximum)
            val waveFillStart = floor(waveTop).toInt().coerceIn(waveMinimum.toInt(), waveMaximum.toInt())

            for (y in waveFillStart until rows) {
                drawPixel(x, y, oceanColor)
            }

            if (oceanStrength > 0.08f && x % 2 == 0) {
                drawPixelBlend(
                    x,
                    waveTop,
                    oceanFoamColor
                )
            }
        }

        val rainLaneCount = (columns / 2).coerceAtLeast(6)
        val rainTravel = (rainBottom - rainTop) + 5f
        for (lane in 0 until rainLaneCount) {
            val laneX = pseudoRandomUnit(lane, seed = 0.19f)
            val x = (1 + (laneX * (columns - 2))).toInt().coerceIn(1, columns - 1)
            val laneActivation = lane / rainLaneCount.toFloat()
            if (laneActivation > rainStrength + 0.18f) {
                continue
            }

            val laneSpeed = 0.38f + (pseudoRandomUnit(lane, seed = 1.73f) * 0.7f)
            val laneOffset = pseudoRandomUnit(lane, seed = 2.41f) * rainTravel
            val dropHead = rainTop + ((((phaseSeconds * laneSpeed) + laneOffset) % rainTravel) - 4f)
            val fadeDistance = (rainBottom - dropHead).coerceAtLeast(0f)
            val fadeWindow = 3.2f
            val fadeStrength = (fadeDistance / fadeWindow).coerceIn(0f, 1f)
            val headAlpha = rainColor.alpha * fadeStrength
            val midAlpha = rainColor.alpha * fadeStrength * 0.78f
            val tailAlpha = rainColor.alpha * fadeStrength * 0.52f

            drawPixelBlend(x, dropHead, rainColor.copy(alpha = headAlpha))
            drawPixelBlend(x, dropHead + 1f, rainColor.copy(alpha = midAlpha))
            drawPixelBlend(x, dropHead + 2f, rainColor.copy(alpha = tailAlpha))

            if (rainStrength > 0.45f && x + 1 < columns && dropHead > rainTop) {
                drawPixelBlend(
                    x + 1,
                    dropHead + 0.2f,
                    rainMistColor.copy(alpha = rainMistColor.alpha * fadeStrength * 0.7f)
                )
            }

            if (dropHead >= rainBottom - 1.8f) {
                drawPixelBlend(
                    x,
                    rainBottom,
                    rainColor.copy(alpha = rainColor.alpha * fadeStrength * 0.35f)
                )
            }
        }

        if (rainStrength > 0.2f) {
            val cloudStart = (columns * 0.2f).toInt()
            val cloudEnd = (columns * 0.8f).toInt()
            val cloudY = (rows * 0.1f).toInt().coerceAtLeast(1)
            val cloudStep = (columns / 8).coerceAtLeast(2)
            for (x in cloudStart until cloudEnd step cloudStep) {
                drawPixel(x, cloudY, rainMistColor)
            }
        }
    }
}

private fun pseudoRandomUnit(index: Int, seed: Float): Float {
    val hashed = sin((index * 12.9898f) + (seed * 78.233f)) * 43_758.547f
    return hashed - floor(hashed)
}

package com.yaosamo.noise.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import com.yaosamo.noise.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class NoiseEngine(context: Context) {
    private data class LoopWindow(
        val startMs: Int,
        val endTrimMs: Int
    )

    private val sampleRate = 44_100
    private val twoHourProgressSeconds = 2 * 60 * 60f
    private val scheduledStartBlend = 0.2f
    private val scheduledEndBlend = 0.8f
    private val holdPhaseSeconds = 30f * 60f
    private val transitionSeconds = 5f * 60f
    private val normalizedRainTrim = 0.42f
    private val normalizedOceanTrim = 1.0f
    private val normalizedOutputBoost = 1.0f
    private val sharedSamplePreampMb = 1200
    private val normalizedRainPreampMb = 700
    private val normalizedOceanPreampMb = 1400
    private val rainLoopWindow = LoopWindow(
        startMs = 1_500,
        endTrimMs = 8_000
    )
    private val oceanLoopWindow = LoopWindow(
        startMs = 1_500,
        endTrimMs = 8_000
    )
    private val bufferSize = AudioTrack.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(4096)

    private val rainPlayer = MediaPlayer.create(context, R.raw.rain)?.apply {
        isLooping = false
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        setVolume(0f, 0f)
    }
    private val rainEnhancer = rainPlayer?.audioSessionId
        ?.takeIf { it != AudioManager.ERROR }
        ?.let { sessionId ->
            LoudnessEnhancer(sessionId).apply {
                // Rain source is hotter than ocean, so keep its normalization trim and add the same global preamp boost.
                setTargetGain(normalizedRainPreampMb + sharedSamplePreampMb)
                enabled = true
            }
        }

    private val oceanPlayer = MediaPlayer.create(context, R.raw.ocean)?.apply {
        isLooping = false
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        setVolume(0f, 0f)
    }
    private val oceanEnhancer = oceanPlayer?.audioSessionId
        ?.takeIf { it != AudioManager.ERROR }
        ?.let { sessionId ->
            LoudnessEnhancer(sessionId).apply {
                // Ocean keeps a stronger base preamp, plus the same global boost as rain.
                setTargetGain(normalizedOceanPreampMb + sharedSamplePreampMb)
                enabled = true
            }
        }

    private val avalancheTrack = AudioTrack(
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build(),
        AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build(),
        bufferSize,
        AudioTrack.MODE_STREAM,
        AudioManager.AUDIO_SESSION_ID_GENERATE
    )

    private var startedAtMs = 0L
    private var updateJob: Job? = null
    private var avalancheJob: Job? = null

    private var avalancheBedState = 0.0
    private var avalancheDustState = 0.0
    private var avalancheRollState = 0.0
    private var avalancheBurst = 0.0
    private var avalanchePhase = 0.0
    private var avalancheWidthPhase = 0.0

    suspend fun start(scope: CoroutineScope) {
        if (updateJob != null) {
            return
        }

        startedAtMs = System.currentTimeMillis()
        seekPlayerToLoopStart(rainPlayer, rainLoopWindow)
        seekPlayerToLoopStart(oceanPlayer, oceanLoopWindow)
        rainPlayer?.start()
        oceanPlayer?.start()
        avalancheTrack.setVolume(1f)
        avalancheTrack.play()

        updateJob = scope.launch(Dispatchers.Main.immediate) {
            while (isActive) {
                val elapsedSeconds = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L) / 1000f
                val blend = scheduledBlendFor(elapsedSeconds)
                NoiseController.setPlaybackElapsedSeconds(elapsedSeconds)
                maintainLoopWindow(rainPlayer, rainLoopWindow)
                maintainLoopWindow(oceanPlayer, oceanLoopWindow)
                NoiseController.setCurrentBlend(blend)
                applySampleVolumes(NoiseController.profile.value, blend)
                delay(250)
            }
        }

        avalancheJob = scope.launch(Dispatchers.Default) {
            val data = ShortArray(bufferSize / 2)

            while (isActive) {
                val profile = NoiseController.profile.value

                for (index in data.indices) {
                    val sample = generateAvalancheSample(profile)
                    data[index] = (sample * Short.MAX_VALUE)
                        .toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                }

                avalancheTrack.write(data, 0, data.size)
            }
        }
    }

    suspend fun rewind() {
        seekToProgress(0f)
    }

    suspend fun seekToProgress(progress: Float) {
        val clampedProgress = progress.coerceIn(0f, 1f)
        val elapsedSeconds = twoHourProgressSeconds * clampedProgress
        startedAtMs = System.currentTimeMillis() - (elapsedSeconds * 1000f).toLong()
        withContext(Dispatchers.Main.immediate) {
            seekPlayerToElapsedPosition(rainPlayer, rainLoopWindow, elapsedSeconds)
            seekPlayerToElapsedPosition(oceanPlayer, oceanLoopWindow, elapsedSeconds)
        }
        NoiseController.setCurrentBlend(scheduledBlendFor(elapsedSeconds))
        NoiseController.setPlaybackElapsedSeconds(elapsedSeconds)
    }

    fun stop() = runBlocking {
        updateJob?.cancelAndJoin()
        updateJob = null

        avalancheJob?.cancelAndJoin()
        avalancheJob = null

        withContext(Dispatchers.Main.immediate) {
            rainPlayer?.pause()
            rainPlayer?.seekTo(0)
            rainPlayer?.setVolume(0f, 0f)

            oceanPlayer?.pause()
            oceanPlayer?.seekTo(0)
            oceanPlayer?.setVolume(0f, 0f)
        }

        withContext(Dispatchers.Default) {
            avalancheTrack.pause()
            avalancheTrack.flush()
        }

        resetAvalancheState()
        NoiseController.setCurrentBlend(scheduledStartBlend)
        NoiseController.setPlaybackElapsedSeconds(0f)
    }

    fun release() {
        stop()
        rainEnhancer?.release()
        oceanEnhancer?.release()
        rainPlayer?.release()
        oceanPlayer?.release()
        avalancheTrack.release()
    }
    private fun applySampleVolumes(profile: NoiseProfile, blend: Float) {
        val elapsedSeconds = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L) / 1000.0
        val crossfadeAngle = blend.coerceIn(0f, 1f) * (PI / 2.0)
        val rainWeight = cos(crossfadeAngle).toFloat()
        val oceanWeight = sin(crossfadeAngle).toFloat()

        val rainGain = (0.2f +
            (profile.rainDepth * 0.55f) +
            (profile.rainDensity * 0.15f) +
            ((1f - profile.rainTexture) * 0.1f))
            .coerceIn(0f, 1f)
        val boostedRainGain = (rainGain * 2f).coerceIn(0f, 1f)

        val swellRateHz = 0.01 + (profile.oceanSwell * 0.08)
        val swellOscillator = ((sin(2.0 * PI * elapsedSeconds * swellRateHz) + 1.0) * 0.5).toFloat()
        val oceanBaseGain = 0.08f + (profile.oceanDepth * 0.92f)
        val oceanSwellFloor = 0.35f + (profile.oceanDepth * 0.45f)
        val oceanSwellRange = profile.oceanSwell * 0.85f
        val oceanMotion = oceanSwellFloor + (swellOscillator * oceanSwellRange)
        val oceanGain = (oceanBaseGain * oceanMotion).coerceIn(0f, 1.35f)

        val targetEnergy = 0.92f * normalizedOutputBoost
        val rainLevel = (rainWeight * boostedRainGain * normalizedRainTrim * targetEnergy).coerceIn(0f, 1f)
        val oceanLevel = (oceanWeight * oceanGain * normalizedOceanTrim * targetEnergy).coerceIn(0f, 1f)

        rainPlayer?.setVolume(rainLevel, rainLevel)
        oceanPlayer?.setVolume(oceanLevel, oceanLevel)
    }

    private fun seekPlayerToLoopStart(player: MediaPlayer?, loopWindow: LoopWindow) {
        val duration = player?.duration ?: return
        if (duration <= loopWindow.startMs) {
            return
        }

        player.seekTo(loopWindow.startMs)
    }

    private fun maintainLoopWindow(player: MediaPlayer?, loopWindow: LoopWindow) {
        val mediaPlayer = player ?: return
        val duration = mediaPlayer.duration
        if (duration <= 0) {
            return
        }

        val loopEndMs = (duration - loopWindow.endTrimMs).coerceAtLeast(loopWindow.startMs + 250)
        if (mediaPlayer.currentPosition >= loopEndMs) {
            mediaPlayer.seekTo(loopWindow.startMs)
        }
    }

    private fun seekPlayerToElapsedPosition(
        player: MediaPlayer?,
        loopWindow: LoopWindow,
        elapsedSeconds: Float
    ) {
        val mediaPlayer = player ?: return
        val duration = mediaPlayer.duration
        if (duration <= 0) {
            return
        }

        val loopEndMs = (duration - loopWindow.endTrimMs).coerceAtLeast(loopWindow.startMs + 250)
        val loopSpanMs = (loopEndMs - loopWindow.startMs).coerceAtLeast(250)
        val elapsedMsInLoop = ((elapsedSeconds * 1000f).toLong() % loopSpanMs.toLong()).toInt()
        mediaPlayer.seekTo(loopWindow.startMs + elapsedMsInLoop)
    }

    private fun scheduledBlendFor(elapsedSeconds: Float): Float {
        val cycleSeconds = (holdPhaseSeconds * 2f) + (transitionSeconds * 2f)
        val cyclePosition = elapsedSeconds
            .coerceAtLeast(0f)
            .mod(cycleSeconds)

        return when {
            cyclePosition < holdPhaseSeconds -> scheduledStartBlend
            cyclePosition < holdPhaseSeconds + transitionSeconds -> {
                val transitionProgress = (cyclePosition - holdPhaseSeconds) / transitionSeconds
                scheduledStartBlend + ((scheduledEndBlend - scheduledStartBlend) * transitionProgress)
            }
            cyclePosition < (holdPhaseSeconds * 2f) + transitionSeconds -> scheduledEndBlend
            else -> {
                val transitionStart = (holdPhaseSeconds * 2f) + transitionSeconds
                val transitionProgress = (cyclePosition - transitionStart) / transitionSeconds
                scheduledEndBlend + ((scheduledStartBlend - scheduledEndBlend) * transitionProgress)
            }
        }
    }

    private fun generateAvalancheSample(profile: NoiseProfile): Float {
        if (profile.avalanchePresence <= 0.001f) {
            return 0f
        }

        val white = Random.nextDouble(-1.0, 1.0)
        val avalancheBedRate = 0.00008 + (profile.avalancheRumble * 0.0012)
        avalancheBedState += (white - avalancheBedState) * avalancheBedRate

        val avalancheDustRate = 0.012 + (profile.avalancheDensity * 0.04)
        avalancheDustState += (white - avalancheDustState) * avalancheDustRate

        val avalancheRollRate = 0.002 + (profile.avalancheDensity * 0.012)
        avalancheRollState += ((white - avalancheDustState) - avalancheRollState) * avalancheRollRate

        val avalancheBurstChance = 0.00018 + (profile.avalancheRollSpeed * 0.0012)
        if (Random.nextDouble() < avalancheBurstChance) {
            avalancheBurst = 0.45 + Random.nextDouble() * (0.45 + profile.avalancheDensity * 0.4)
        }
        avalancheBurst *= 0.9985 - (profile.avalancheRollSpeed * 0.003)

        val avalancheRollFrequency = 0.018 + (profile.avalancheRollSpeed * 0.11)
        avalanchePhase += (2.0 * PI * avalancheRollFrequency) / sampleRate
        if (avalanchePhase > 2.0 * PI) {
            avalanchePhase -= 2.0 * PI
        }

        avalancheWidthPhase += (2.0 * PI * (0.07 + profile.avalancheWidth * 0.3)) / sampleRate
        if (avalancheWidthPhase > 2.0 * PI) {
            avalancheWidthPhase -= 2.0 * PI
        }

        val avalancheRoll = 0.35 + ((sin(avalanchePhase) + 1.0) * 0.5) * (0.8 + profile.avalancheRollSpeed * 1.4)
        val widthMotion = 0.7 + ((sin(avalancheWidthPhase) + 1.0) * 0.5) * (0.3 + profile.avalancheWidth * 1.1)
        val avalancheRumble = avalancheBedState * (0.9 + profile.avalancheRumble * 2.6)
        val avalancheBody = avalancheRollState * (0.3 + profile.avalancheDensity * 1.1)
        val avalancheSnow = avalancheDustState * (0.18 + profile.avalancheDensity * 0.52)
        val avalancheLayer = (
            (avalancheRumble * avalancheRoll) +
                avalancheBody +
                (avalancheSnow * widthMotion) +
                (avalancheBurst * avalancheRollState * (0.6 + profile.avalancheDensity * 0.8))
            ) * profile.avalanchePresence

        return (avalancheLayer * 1.8).toFloat().coerceIn(-0.98f, 0.98f)
    }

    private fun resetAvalancheState() {
        avalancheBedState = 0.0
        avalancheDustState = 0.0
        avalancheRollState = 0.0
        avalancheBurst = 0.0
        avalanchePhase = 0.0
        avalancheWidthPhase = 0.0
    }
}

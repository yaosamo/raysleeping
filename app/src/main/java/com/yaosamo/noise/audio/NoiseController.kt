package com.yaosamo.noise.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NoiseProfile(
    val rainOceanMix: Float = 0.2f,
    val rainTexture: Float = 0.72f,
    val rainDepth: Float = 0.62f,
    val rainDensity: Float = 0.38f,
    val oceanDepth: Float = 0.68f,
    val oceanSwell: Float = 0.58f,
    val avalanchePresence: Float = 0f,
    val avalancheRumble: Float = 0.72f,
    val avalancheDensity: Float = 0.64f,
    val avalancheRollSpeed: Float = 0.42f,
    val avalancheWidth: Float = 0.66f
)

object NoiseController {
    private const val twoHourProgressSeconds = 2 * 60 * 60f

    private val defaultProfile = NoiseProfile()

    private val _isPlaying = MutableStateFlow(false)
    private val _profile = MutableStateFlow(defaultProfile)
    private val _currentBlend = MutableStateFlow(0.2f)
    private val _playbackProgress = MutableStateFlow(0f)

    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()
    val profile: StateFlow<NoiseProfile> = _profile.asStateFlow()
    val currentBlend: StateFlow<Float> = _currentBlend.asStateFlow()
    val playbackProgress: StateFlow<Float> = _playbackProgress.asStateFlow()

    fun setPlaying(value: Boolean) {
        _isPlaying.value = value
        if (!value) {
            _currentBlend.value = 0.2f
            _playbackProgress.value = 0f
        }
    }

    fun setRainTexture(value: Float) {
        _profile.value = _profile.value.copy(rainTexture = value.coerceIn(0f, 1f))
    }

    fun setRainOceanMix(value: Float) {
        _profile.value = _profile.value.copy(rainOceanMix = value.coerceIn(0f, 1f))
        _currentBlend.value = value.coerceIn(0f, 1f)
    }

    fun setRainDepth(value: Float) {
        _profile.value = _profile.value.copy(rainDepth = value.coerceIn(0f, 1f))
    }

    fun setRainDensity(value: Float) {
        _profile.value = _profile.value.copy(rainDensity = value.coerceIn(0f, 1f))
    }

    fun setOceanDepth(value: Float) {
        _profile.value = _profile.value.copy(oceanDepth = value.coerceIn(0f, 1f))
    }

    fun setOceanSwell(value: Float) {
        _profile.value = _profile.value.copy(oceanSwell = value.coerceIn(0f, 1f))
    }

    fun setAvalanchePresence(value: Float) {
        _profile.value = _profile.value.copy(avalanchePresence = value.coerceIn(0f, 1f))
    }

    fun setAvalancheRumble(value: Float) {
        _profile.value = _profile.value.copy(avalancheRumble = value.coerceIn(0f, 1f))
    }

    fun setAvalancheDensity(value: Float) {
        _profile.value = _profile.value.copy(avalancheDensity = value.coerceIn(0f, 1f))
    }

    fun setAvalancheRollSpeed(value: Float) {
        _profile.value = _profile.value.copy(avalancheRollSpeed = value.coerceIn(0f, 1f))
    }

    fun setAvalancheWidth(value: Float) {
        _profile.value = _profile.value.copy(avalancheWidth = value.coerceIn(0f, 1f))
    }

    fun resetProfile() {
        _profile.value = defaultProfile
    }

    fun setCurrentBlend(value: Float) {
        _currentBlend.value = value.coerceIn(0f, 1f)
    }

    fun setPlaybackElapsedSeconds(value: Float) {
        _playbackProgress.value = (value / twoHourProgressSeconds).coerceIn(0f, 1f)
    }
}

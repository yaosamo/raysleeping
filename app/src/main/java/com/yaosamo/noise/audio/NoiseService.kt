package com.yaosamo.noise.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import com.yaosamo.noise.MainActivity
import com.yaosamo.noise.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NoiseService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var noiseEngine: NoiseEngine

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        noiseEngine = NoiseEngine(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopPlayback()
            ACTION_REWIND -> rewindPlayback()
            ACTION_SEEK -> seekPlayback(intent.getFloatExtra(EXTRA_PROGRESS, 0f))
            else -> startPlayback()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        noiseEngine.release()
        NoiseController.setPlaying(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startPlayback() {
        startForeground(NOTIFICATION_ID, buildNotification())
        serviceScope.launch {
            noiseEngine.start(serviceScope)
            NoiseController.setPlaying(true)
        }
    }

    private fun stopPlayback() {
        noiseEngine.stop()
        NoiseController.setPlaying(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun rewindPlayback() {
        if (!NoiseController.isPlaying.value) {
            return
        }

        serviceScope.launch {
            noiseEngine.rewind()
        }
    }

    private fun seekPlayback(progress: Float) {
        if (!NoiseController.isPlaying.value) {
            return
        }

        serviceScope.launch {
            noiseEngine.seekToProgress(progress)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, NoiseService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val rewindIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, NoiseService::class.java).setAction(ACTION_REWIND),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_noise_status)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_body))
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(0, getString(R.string.rewind_action), rewindIntent)
            .addAction(0, getString(R.string.stop_action), stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        val manager = getSystemService<NotificationManager>() ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_START = "com.yaosamo.noise.action.START"
        const val ACTION_STOP = "com.yaosamo.noise.action.STOP"
        const val ACTION_REWIND = "com.yaosamo.noise.action.REWIND"
        const val ACTION_SEEK = "com.yaosamo.noise.action.SEEK"
        const val EXTRA_PROGRESS = "com.yaosamo.noise.extra.PROGRESS"

        private const val CHANNEL_ID = "noise_playback"
        private const val NOTIFICATION_ID = 1001
    }
}

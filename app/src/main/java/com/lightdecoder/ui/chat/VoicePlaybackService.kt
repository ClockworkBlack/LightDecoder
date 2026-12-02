package com.lightdecoder.ui.chat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.lightdecoder.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps a voice message playing while the user is in another app or the phone is locked, as music
 * apps do: a media notice with Pause/Play and Stop (and the lock screen's and a headset's buttons,
 * through a media session). It plays what [VoicePlayer.shared] has loaded; it ends when that is
 * stopped or played to its end. It pauses when another app's sound takes over (a call) or the
 * headphones come out.
 */
class VoicePlaybackService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var session: MediaSession? = null
    private var focus: AudioFocusRequest? = null
    private var foreground = false
    private var noisyRegistered = false

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) VoicePlayer.shared.pause()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        session = MediaSession(this, "voice-message").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = VoicePlayer.shared.resume()
                override fun onPause() = VoicePlayer.shared.pause()
                override fun onStop() = VoicePlayer.shared.release()
            })
            isActive = true
        }
        scope.launch {
            VoicePlayer.shared.state.collect { render(it) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> VoicePlayer.shared.pause()
            ACTION_PLAY -> VoicePlayer.shared.resume()
            ACTION_STOP -> VoicePlayer.shared.release()
        }
        // Started as a foreground service: it must say so at once, whatever it plays.
        render(VoicePlayer.shared.state.value, starting = true)
        return START_NOT_STICKY
    }

    private fun render(state: VoicePlayer.State, starting: Boolean = false) {
        if (state.key == null) {
            finish()
            return
        }
        session?.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP)
                .setState(if (state.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, state.positionMs.toLong(), 1f)
                .build(),
        )
        if (state.playing) takeFocus() else dropFocus()
        val notice = notice(state.playing)
        if (state.playing || starting) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTICE_ID, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                } else {
                    startForeground(NOTICE_ID, notice)
                }
                foreground = true
            } catch (e: RuntimeException) {
                // Android refused (started from the background): it plays on as long as the app is seen.
            }
        } else {
            // Paused: the notice stays to play on, but the service no longer has to run.
            if (foreground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_DETACH)
            foreground = false
            runCatching { getSystemService(NotificationManager::class.java)?.notify(NOTICE_ID, notice) }
        }
    }

    private fun notice(playing: Boolean): Notification {
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val toggle = action(if (playing) ACTION_PAUSE else ACTION_PLAY, 1)
        val stop = action(ACTION_STOP, 2)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        builder
            .setSmallIcon(R.drawable.ic_ft_audio)
            .setContentTitle(title ?: getString(R.string.voice_playback_title))
            .setContentText(getString(if (playing) R.string.voice_playback_playing else R.string.voice_playback_paused))
            .setContentIntent(open)
            .setDeleteIntent(stop)
            .setOngoing(playing)
            .setShowWhen(false)
            .addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(this, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
                    getString(if (playing) R.string.voice_playback_pause else R.string.voice_playback_play), toggle,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    getString(R.string.voice_playback_stop), stop,
                ).build(),
            )
            .setStyle(Notification.MediaStyle().setMediaSession(session?.sessionToken).setShowActionsInCompactView(0, 1))
        return builder.build()
    }

    private fun action(what: String, code: Int): PendingIntent =
        PendingIntent.getService(this, code, Intent(this, VoicePlaybackService::class.java).setAction(what), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Another app's sound (a call, a video) takes over: the voice message pauses. */
    private fun takeFocus() {
        if (!noisyRegistered) {
            ContextCompat.registerReceiver(this, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
            noisyRegistered = true
        }
        if (focus != null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) VoicePlayer.shared.pause()
            }
            .build()
        runCatching { getSystemService(AudioManager::class.java)?.requestAudioFocus(request) }
        focus = request
    }

    private fun dropFocus() {
        val request = focus ?: return
        focus = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) runCatching { getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(request) }
    }

    private fun finish() {
        dropFocus()
        if (noisyRegistered) {
            runCatching { unregisterReceiver(noisy) }
            noisyRegistered = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
        runCatching { getSystemService(NotificationManager::class.java)?.cancel(NOTICE_ID) }
        foreground = false
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        dropFocus()
        if (noisyRegistered) runCatching { unregisterReceiver(noisy) }
        session?.release()
        session = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "voice_playback"
        private const val NOTICE_ID = 0x564f4943
        private const val ACTION_PAUSE = "com.lightdecoder.voice.PAUSE"
        private const val ACTION_PLAY = "com.lightdecoder.voice.PLAY"
        private const val ACTION_STOP = "com.lightdecoder.voice.STOP"

        /** What the notice says is playing ("Voice message from Sam"). */
        @Volatile
        var title: String? = null

        /** Called when a voice message starts playing: the notice and its controls, from now until it ends. */
        fun start(context: Context, title: String) {
            this.title = title
            runCatching { ContextCompat.startForegroundService(context, Intent(context, VoicePlaybackService::class.java)) }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) != null) return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.voice_playback_channel), NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                },
            )
        }
    }
}

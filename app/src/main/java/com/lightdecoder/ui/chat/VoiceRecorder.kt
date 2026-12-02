package com.lightdecoder.ui.chat

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * Records a voice message into a file: AAC in an MPEG-4 container (.m4a,
 * sent as audio/mp4), mono, speech quality, what Google Messages and iPhones
 * both play. A minute is about 240 KB, so even an MMS takes a few minutes.
 */
interface VoiceRecorder {
    /** Starts recording into [file]. False if the microphone could not be used (busy, no permission). */
    fun start(file: File, maxDurationMs: Int): Boolean

    /** Stops and keeps the recording. False if nothing usable was recorded (the file is then deleted). */
    fun stop(): Boolean

    /** Stops and throws the recording away. */
    fun cancel()

    /** Called once if the recording stops by itself at the maximum length. */
    var onMaxDuration: (() -> Unit)?

    /**
     * Called (on any thread) when Android starts or stops giving this recording silence, as it
     * does while another app's call has the microphone ([com.lightdecoder.media.CallMic]).
     */
    var onSilenced: ((Boolean) -> Unit)?
        get() = null
        set(@Suppress("UNUSED_PARAMETER") value) {}

    companion object {
        /** How it is made; tests replace it. */
        @Volatile
        var factory: (Context) -> VoiceRecorder = { MediaVoiceRecorder(it.applicationContext) }

        const val MIME = "audio/mp4"
        const val EXTENSION = "m4a"
    }
}

/** [VoiceRecorder] on Android's MediaRecorder. */
internal class MediaVoiceRecorder(private val context: Context) : VoiceRecorder {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    override var onMaxDuration: (() -> Unit)? = null
    override var onSilenced: ((Boolean) -> Unit)? = null
    private var silenceWatch: Any? = null

    // What the problem report says of this recording (media/VoiceLog): how loud it got, and when.
    private val loudness = android.os.Handler(android.os.Looper.getMainLooper())
    private var peak = 0
    private var checks = 0
    private var heard = 0
    private var startedAt = 0L
    private val sample = object : Runnable {
        override fun run() {
            val r = recorder ?: return
            val level = try { r.maxAmplitude } catch (e: RuntimeException) { 0 }
            checks++
            if (level > HEARD_LEVEL) heard++
            if (level > peak) peak = level
            loudness.postDelayed(this, SAMPLE_MS)
        }
    }

    override fun start(file: File, maxDurationMs: Int): Boolean {
        cancel()
        file.parentFile?.mkdirs()
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        val source = com.lightdecoder.media.CallMic.source(context)
        com.lightdecoder.media.VoiceLog.add(
            context,
            "Recording started from the ${if (source == MediaRecorder.AudioSource.VOICE_RECOGNITION) "voice input (during a call)" else "microphone"}; " +
                com.lightdecoder.media.VoiceLog.situation(context),
        )
        return try {
            // During another app's call: the voice recognition input, the only one Android lets
            // LightDecoder record from then (with its accessibility service on). Only the microphone.
            r.setAudioSource(source)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(SAMPLE_RATE)
            r.setAudioEncodingBitRate(BIT_RATE)
            r.setMaxDuration(maxDurationMs)
            r.setOutputFile(file.path)
            r.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) onMaxDuration?.invoke()
            }
            r.prepare()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) watchSilence(r)
            r.start()
            recorder = r
            this.file = file
            peak = 0
            checks = 0
            heard = 0
            startedAt = android.os.SystemClock.elapsedRealtime()
            loudness.postDelayed(sample, SAMPLE_MS)
            true
        } catch (e: Exception) {
            // IllegalStateException, IOException, or RuntimeException("start failed") when the mic is busy.
            com.lightdecoder.media.VoiceLog.add(context, "Recording could not start: ${e.javaClass.simpleName}")
            r.release()
            file.delete()
            false
        }
    }

    override fun stop(): Boolean {
        val r = recorder ?: return false
        val f = file
        logEnd("stopped")
        recorder = null
        file = null
        unwatch(r)
        val ok = try {
            r.stop()
            true
        } catch (e: RuntimeException) {
            // Stopped before any audio arrived: MediaRecorder throws and the file is unusable.
            false
        } finally {
            r.release()
        }
        if (!ok || f == null || !f.isFile || f.length() == 0L) {
            f?.delete()
            return false
        }
        return true
    }

    override fun cancel() {
        val r = recorder ?: return
        val f = file
        logEnd("thrown away")
        recorder = null
        file = null
        unwatch(r)
        try {
            r.stop()
        } catch (e: RuntimeException) {
            // Nothing recorded yet: nothing to keep anyway.
        } finally {
            r.release()
        }
        f?.delete()
    }

    /** Tells [onSilenced] when Android silences this recording (another app's call has the microphone), or stops. */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun watchSilence(r: MediaRecorder) {
        val callback = object : android.media.AudioManager.AudioRecordingCallback() {
            private var silenced: Boolean? = null
            override fun onRecordingConfigChanged(configs: MutableList<android.media.AudioRecordingConfiguration>?) {
                val mine = r.activeRecordingConfiguration ?: return
                val now = mine.isClientSilenced
                if (now != silenced) {
                    silenced = now
                    val at = (android.os.SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0) / 1000
                    com.lightdecoder.media.VoiceLog.add(
                        context,
                        "Android ${if (now) "SILENCED" else "gave sound to"} the recording at ${at}s, from " +
                            (mine.audioDevice?.let { com.lightdecoder.media.VoiceLog.deviceName(it.type) } ?: "an unknown input") +
                            "; " + com.lightdecoder.media.VoiceLog.situation(context),
                    )
                    onSilenced?.invoke(now)
                }
            }
        }
        try {
            r.registerAudioRecordingCallback(java.util.concurrent.Executors.newSingleThreadExecutor(), callback)
            silenceWatch = callback
        } catch (e: RuntimeException) {
            // Not told then; the recording itself is not affected.
        }
    }

    /** The recording's last line in the log: how long, how loud, and whether it is kept. */
    private fun logEnd(kept: String) {
        loudness.removeCallbacks(sample)
        val seconds = (android.os.SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0) / 1000
        val share = if (checks == 0) 0 else heard * 100 / checks
        com.lightdecoder.media.VoiceLog.add(
            context,
            "Recording $kept after ${seconds}s: loudest $peak of 32767, sound heard in $share% of checks" +
                if (checks > 0 && peak == 0) " (ALL SILENCE: the phone did not give LightDecoder the microphone)" else "",
        )
    }

    private fun unwatch(r: MediaRecorder) {
        val callback = silenceWatch ?: return
        silenceWatch = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { r.unregisterAudioRecordingCallback(callback as android.media.AudioManager.AudioRecordingCallback) }
        }
    }

    private companion object {
        const val SAMPLE_RATE = 44_100

        /** How often the loudness is looked at, and from what level a look counts as hearing something. */
        const val SAMPLE_MS = 250L
        const val HEARD_LEVEL = 300
        const val BIT_RATE = 32_000
    }
}

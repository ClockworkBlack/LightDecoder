package com.lightdecoder.media

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/**
 * A short, on-device record of each voice message recording, for the problem report: whether a
 * call had the audio, whether "record voice messages during calls" was on, which input was used,
 * whether Android silenced the recording and from which microphone it came, and how loud it got
 * (silence reads 0). That tells whether a phone (a Samsung, say) gives LightDecoder the microphone
 * during another app's call. Kinds and numbers only: nothing that was said, no names.
 */
object VoiceLog {
    private val log = com.lightdecoder.relay.ActivityLog("voice-log.txt", maxLines = 80)

    fun add(context: Context, line: String) = log.add(context, line)

    /** Newest first. */
    fun read(context: Context): List<String> = log.read(context)

    fun modeName(mode: Int): String = when (mode) {
        AudioManager.MODE_NORMAL -> "normal"
        AudioManager.MODE_RINGTONE -> "ringing"
        AudioManager.MODE_IN_CALL -> "in a phone call"
        AudioManager.MODE_IN_COMMUNICATION -> "in an app's call"
        else -> "mode $mode"
    }

    fun deviceName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "the phone's microphone"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "a Bluetooth headset"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "a wired headset"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "a USB microphone"
        AudioDeviceInfo.TYPE_TELEPHONY -> "the call"
        else -> "input type $type"
    }

    /** How the phone stands now, as one line: the audio mode, the switch, other recordings going on. */
    fun situation(context: Context): String {
        val audio = context.getSystemService(AudioManager::class.java)
        val others = runCatching { audio?.activeRecordingConfigurations?.size ?: 0 }.getOrDefault(-1)
        return "audio ${modeName(audio?.mode ?: -1)}; during-calls switch ${if (CallMic.accessOn(context)) "on" else "off"}; " +
            "recordings going on: ${if (others < 0) "?" else others}"
    }
}

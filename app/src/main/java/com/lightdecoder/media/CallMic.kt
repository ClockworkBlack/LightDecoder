package com.lightdecoder.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings

/**
 * Recording a voice message while another app is in a call (Teams, WhatsApp, a phone call).
 *
 * Android gives the microphone to the call then: an ordinary app that records gets silence
 * (muting the call does not change that). Android lets an app with an accessibility service that
 * the user turned on record while its own screen is on top, from the voice recognition input: the
 * microphone alone, as it hears the user, never the call's sound. [MicAccessService] is that
 * service; it does nothing else (it asks for no events, reads no screens). With it on, a voice
 * message recorded during a call is recorded from that input ([source]).
 */
object CallMic {

    /** Whether a call (phone, or an app's voice or video call) has the audio now. */
    fun inCall(context: Context): Boolean {
        val mode = context.getSystemService(AudioManager::class.java)?.mode ?: return false
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    }

    /** Whether the user turned on "Record voice messages during calls" ([MicAccessService]) in Android's accessibility settings. */
    fun accessOn(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        val mine = ComponentName(context, MicAccessService::class.java)
        return enabled.split(':').any { entry ->
            ComponentName.unflattenFromString(entry.trim())?.let { it == mine } == true
        }
    }

    /** Android's accessibility settings, where the user turns it on. */
    fun settingsIntent(): Intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** The input a voice message is recorded from: the voice recognition input during a call (see above), else the microphone as before. */
    fun source(context: Context): Int =
        if (inCall(context)) android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION else android.media.MediaRecorder.AudioSource.MIC
}

/**
 * The accessibility service that lets LightDecoder record a voice message while another app is in
 * a call ([CallMic]). It listens to nothing and does nothing: Android only needs it turned on.
 */
class MicAccessService : android.accessibilityservice.AccessibilityService() {
    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
}

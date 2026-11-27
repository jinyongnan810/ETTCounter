package com.ettcounter.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.ettcounter.app.model.Wing
import java.util.Locale
import java.util.UUID

class FeedbackEngine(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var toneGenerator: ToneGenerator? = null
    private var activeFocusRequest: AudioFocusRequest? = null

    private val speechAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                tts?.setAudioAttributes(speechAttributes)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) = releaseFocus()
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = releaseFocus()
                    override fun onError(utteranceId: String?, errorCode: Int) = releaseFocus()
                })
                ttsReady = true
            }
        }
        toneGenerator = runCatching {
            ToneGenerator(AudioManager.STREAM_MUSIC, 45)
        }.getOrNull()
    }

    fun announceMilestone(totalShots: Int, forehandCount: Int, backhandCount: Int) {
        val text = "$totalShots shots. $forehandCount forehand, $backhandCount backhand."
        speak(text)
    }

    fun playTestAnnouncement() {
        speak("ETT Counter audio ready.")
    }

    fun playShotChime(wing: Wing) {
        val tone = when (wing) {
            Wing.FOREHAND -> ToneGenerator.TONE_PROP_ACK
            Wing.BACKHAND -> ToneGenerator.TONE_PROP_BEEP
            Wing.MIDDLE -> ToneGenerator.TONE_PROP_BEEP2
        }
        toneGenerator?.startTone(tone, 65)
    }

    private fun speak(text: String) {
        if (!ttsReady) return
        requestTransientDuckFocus()
        val utteranceId = UUID.randomUUID().toString()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    private fun requestTransientDuckFocus() {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(speechAttributes)
            .setOnAudioFocusChangeListener { }
            .build()
        activeFocusRequest = req
        audioManager.requestAudioFocus(req)
    }

    private fun releaseFocus() {
        activeFocusRequest?.let { req ->
            audioManager.abandonAudioFocusRequest(req)
            activeFocusRequest = null
        }
    }

    fun release() {
        releaseFocus()
        tts?.stop()
        tts?.shutdown()
        tts = null
        toneGenerator?.release()
        toneGenerator = null
    }
}

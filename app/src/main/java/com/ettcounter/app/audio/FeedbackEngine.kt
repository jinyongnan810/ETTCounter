package com.ettcounter.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.ettcounter.app.R
import com.ettcounter.app.model.Wing
import java.util.Locale
import java.util.UUID

// Audio feedback engine managing Text-to-Speech milestone callouts and shot chime tones.
class FeedbackEngine(context: Context) {
    // Application context retained to load string resources and obtain system services.
    private val appContext = context.applicationContext
    // System audio manager used to request and release transient audio focus.
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    // Android TextToSpeech engine instance for spoken milestone announcements.
    private var tts: TextToSpeech? = null
    // Tracks whether the TextToSpeech engine has completed initialization.
    private var ttsReady = false
    // Tone generator used to emit brief chime beeps for live shots.
    private var toneGenerator: ToneGenerator? = null
    // Currently held transient ducking audio focus request, if any.
    private var activeFocusRequest: AudioFocusRequest? = null

    // Audio attributes configuring TTS playback for accessibility/speech ducking.
    private val speechAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                applyPreferredLanguage()
                tts?.setAudioAttributes(speechAttributes)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    // Invoked when a TTS utterance begins playback.
                    override fun onStart(utteranceId: String?) {}
                    // Releases audio focus when a TTS utterance finishes normally.
                    override fun onDone(utteranceId: String?) = releaseFocus()
                    // Releases audio focus on legacy TTS error callback.
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = releaseFocus()
                    // Releases audio focus when a TTS utterance fails with an error code.
                    override fun onError(utteranceId: String?, errorCode: Int) = releaseFocus()
                })
                ttsReady = true
            }
        }
        toneGenerator = runCatching {
            ToneGenerator(AudioManager.STREAM_MUSIC, 45)
        }.getOrNull()
    }

    // Configures the TTS engine to use the device locale if available, falling back to US English.
    private fun applyPreferredLanguage() {
        val engine = tts ?: return
        val preferred = Locale.getDefault()
        val availability = engine.isLanguageAvailable(preferred)
        engine.language = if (availability >= TextToSpeech.LANG_AVAILABLE) {
            preferred
        } else {
            Locale.US
        }
    }

    // Speaks a milestone summary containing total, forehand, and backhand shot counts.
    fun announceMilestone(totalShots: Int, forehandCount: Int, backhandCount: Int) {
        val text = appContext.getString(
            R.string.tts_milestone_announcement,
            totalShots,
            forehandCount,
            backhandCount
        )
        speak(text)
    }

    // Speaks a sample announcement so the user can test audio output from settings.
    fun playTestAnnouncement() {
        speak(appContext.getString(R.string.tts_test_announcement))
    }

    // Plays a short wing-distinctive chime tone when a live shot is detected.
    fun playShotChime(wing: Wing) {
        val tone = when (wing) {
            Wing.FOREHAND -> ToneGenerator.TONE_PROP_ACK
            Wing.BACKHAND -> ToneGenerator.TONE_PROP_BEEP
            Wing.MIDDLE -> ToneGenerator.TONE_PROP_BEEP2
        }
        toneGenerator?.startTone(tone, 65)
    }

    // Requests transient ducking audio focus and speaks the given text via TTS.
    private fun speak(text: String) {
        if (!ttsReady) return
        applyPreferredLanguage()
        requestTransientDuckFocus()
        val utteranceId = UUID.randomUUID().toString()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    // Requests temporary audio focus that ducks background game/music audio during speech.
    private fun requestTransientDuckFocus() {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(speechAttributes)
            .setOnAudioFocusChangeListener { }
            .build()
        activeFocusRequest = req
        audioManager.requestAudioFocus(req)
    }

    // Abandons any active transient audio focus request.
    private fun releaseFocus() {
        activeFocusRequest?.let { req ->
            audioManager.abandonAudioFocusRequest(req)
            activeFocusRequest = null
        }
    }

    // Stops playback and frees TextToSpeech, ToneGenerator, and audio focus resources.
    fun release() {
        releaseFocus()
        tts?.stop()
        tts?.shutdown()
        tts = null
        toneGenerator?.release()
        toneGenerator = null
    }
}

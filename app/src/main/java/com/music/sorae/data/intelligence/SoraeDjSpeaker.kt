package com.music.sorae.data.intelligence

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Explicit foreground-only spoken introduction using an installed offline voice. */
class SoraeDjSpeaker(
    context: Context,
    private val locale: Locale,
    private val onState: (State) -> Unit,
) : AutoCloseable {
    enum class State { LOADING, READY, SPEAKING, UNAVAILABLE }
    private val handler = Handler(Looper.getMainLooper())
    private val audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private var engine: TextToSpeech? = null
    private var state = State.LOADING
    private var closed = false
    private var nextId = 0L
    private var activeId: String? = null
    private var onFinished: ((Boolean) -> Unit)? = null
    private var timeout: Runnable? = null
    private var focus: AudioFocusRequest? = null

    init {
        engine = TextToSpeech(context.applicationContext) { status ->
            handler.post { if (!closed) initialize(status) }
        }
    }
    private fun publish(value: State) {
        state = value
        if (!closed) onState(value)
    }
    private fun initialize(status: Int) {
        val tts = engine
        if (status != TextToSpeech.SUCCESS || tts == null) {
            publish(State.UNAVAILABLE); return
        }
        val voice = runCatching {
            tts.voices.orEmpty().filter {
                !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty() &&
                    it.locale.language == locale.language
            }.sortedWith(compareByDescending<android.speech.tts.Voice> { it.locale.country == locale.country }
                .thenByDescending { it.quality }.thenBy { it.name }).firstOrNull()
        }.getOrNull()
        if (voice == null || runCatching { tts.setVoice(voice) }.getOrDefault(TextToSpeech.ERROR) != TextToSpeech.SUCCESS) {
            publish(State.UNAVAILABLE); return
        }
        tts.setAudioAttributes(attributes)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) { handler.post { finish(utteranceId, true) } }
            @Deprecated("Platform legacy callback")
            override fun onError(utteranceId: String?) { handler.post { finish(utteranceId, false) } }
            override fun onError(utteranceId: String?, errorCode: Int) { handler.post { finish(utteranceId, false) } }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { handler.post { finish(utteranceId, false) } }
        })
        publish(State.READY)
    }

    fun speak(text: String, completion: (Boolean) -> Unit): Boolean {
        if (closed || state != State.READY || text.isBlank()) return false
        val tts = engine ?: return false
        if (runCatching { tts.voice?.isNetworkConnectionRequired != false }.getOrDefault(true)) {
            publish(State.UNAVAILABLE); return false
        }
        val id = "sorae-dj-" + (++nextId)
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener({ change ->
                if (change < 0) handler.post { finish(id, false) }
            }, handler).build()
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        focus = request
        activeId = id
        onFinished = completion
        publish(State.SPEAKING)
        val result = runCatching {
            tts.speak(text.take(500), TextToSpeech.QUEUE_FLUSH, null, id)
        }.getOrDefault(TextToSpeech.ERROR)
        if (result != TextToSpeech.SUCCESS) { finish(id, false); return true }
        timeout = Runnable { finish(id, false) }.also { handler.postDelayed(it, 25000L) }
        return true
    }
    private fun finish(id: String?, success: Boolean) {
        if (id == null || id != activeId) return
        activeId = null
        timeout?.let(handler::removeCallbacks)
        timeout = null
        val completion = onFinished
        onFinished = null
        if (!success) engine?.stop()
        focus?.let { audio.abandonAudioFocusRequest(it) }
        focus = null
        publish(State.READY)
        if (!closed) completion?.invoke(success)
    }
    /** Cancellation never triggers playback. */
    fun cancel() {
        val id = activeId ?: return
        onFinished = null
        finish(id, false)
    }
    override fun close() {
        if (closed) return
        closed = true
        cancel()
        engine?.shutdown()
        engine = null
    }
}

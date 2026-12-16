package com.custom.jarvis

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.io.File
import java.util.*

object VoiceManager {

    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var isInitialized = false
    private val handler = Handler(Looper.getMainLooper())

    fun init(context: Context) {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isInitialized = true
                applyVoiceSettings(context)
            }
        }
    }

    fun applyVoiceSettings(context: Context) {
        if (!isInitialized) return
        val prefs = context.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        val preset = prefs.getInt("voice_preset", 0) // 0 = Джарвис, 1 = Инженер, 2 = Стандарт
        val customPitch = prefs.getFloat("voice_pitch", 0.78f)
        val customRate = prefs.getFloat("voice_rate", 1.02f)

        tts?.language = Locale("ru", "RU")
        when (preset) {
            0 -> {
                tts?.setPitch(customPitch)
                tts?.setSpeechRate(customRate)
            }
            1 -> {
                tts?.setPitch(0.95f)
                tts?.setSpeechRate(1.08f)
            }
            else -> {
                tts?.setPitch(1.0f)
                tts?.setSpeechRate(1.0f)
            }
        }
    }

    fun speak(context: Context, text: String, soundSampleName: String? = null) {
        val prefs = context.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("voice_enabled", true)) return

        init(context)
        applyVoiceSettings(context)

        // Если в папке /sdcard/JarvisVoice есть подходящий аудиофайл из фильма — проигрываем его
        if (soundSampleName != null && tryPlayCustomSample(soundSampleName)) {
            return
        }

        val clean = text.replace("*", "").replace("#", "").replace("`", "")
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "jarvis_utterance")
    }

    private fun tryPlayCustomSample(sampleBaseName: String): Boolean {
        return try {
            val dir = File(Environment.getExternalStorageDirectory(), "JarvisVoice")
            if (!dir.exists()) return false
            val candidate = listOf("mp3", "wav", "ogg", "m4a")
                .map { File(dir, "$sampleBaseName.$it") }
                .firstOrNull { it.exists() } ?: return false

            mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setDataSource(candidate.absolutePath)
                prepare()
                start()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun stop() {
        tts?.stop()
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
    }

    // Подавляем системное пиканье Android при перезапуске распознавания речи
    fun muteSystemBeepTemporarily(context: Context, durationMs: Long = 350L) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_MUTE, 0)
            am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_MUTE, 0)
            handler.postDelayed({
                try {
                    am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_UNMUTE, 0)
                    am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_UNMUTE, 0)
                } catch (_: Exception) {
                }
            }, durationMs)
        } catch (_: Exception) {
        }
    }
}

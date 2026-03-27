package com.example.demo_ai_even.speech

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.demo_ai_even.bluetooth.BleChannelHelper
import java.io.IOException
import java.lang.ref.WeakReference

object SpeechStreamRecognizer : RecognitionListener {

    private const val LOG_TAG = "SpeechStreamRecognizer"
    private const val REQUEST_RECORD_AUDIO = 1002
    private const val SAMPLE_RATE = 16000
    private const val CHANNEL_COUNT = 1
    private const val STOP_FALLBACK_MS = 2500L

    private val languageMap = mapOf(
        "CN" to "zh-CN",
        "EN" to "en-US",
        "RU" to "ru-RU",
        "KR" to "ko-KR",
        "JP" to "ja-JP",
        "ES" to "es-ES",
        "FR" to "fr-FR",
        "DE" to "de-DE",
        "NL" to "nl-NL",
        "NB" to "nb-NO",
        "DA" to "da-DK",
        "SV" to "sv-SE",
        "FI" to "fi-FI",
        "IT" to "it-IT",
    )

    private var weakActivity: WeakReference<Activity>? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var speechRecognizer: SpeechRecognizer? = null
    private var audioInput: ParcelFileDescriptor? = null
    private var audioOutput: ParcelFileDescriptor.AutoCloseOutputStream? = null
    private var isRunning = false
    private var lastRecognizedText = ""

    fun init(activity: Activity) {
        weakActivity = WeakReference(activity)
    }

    fun startRecognition(identifier: String = "EN") {
        val activity = weakActivity?.get() ?: return
        activity.runOnUiThread {
            resetSession(destroyRecognizer = true)

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                Log.w(LOG_TAG, "Injected speech audio requires Android 13 or newer")
                return@runOnUiThread
            }

            if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
                Log.w(LOG_TAG, "Speech recognition is not available on this device")
                return@runOnUiThread
            }

            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_RECORD_AUDIO)
                Log.w(LOG_TAG, "RECORD_AUDIO permission not granted yet")
                return@runOnUiThread
            }

            val locale = languageMap[identifier] ?: "en-US"
            val recognizer = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(activity)) {
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(activity)
                } else {
                    SpeechRecognizer.createSpeechRecognizer(activity)
                }
            } catch (error: UnsupportedOperationException) {
                Log.w(LOG_TAG, "On-device recognizer not available, falling back", error)
                SpeechRecognizer.createSpeechRecognizer(activity)
            }

            val pipe = ParcelFileDescriptor.createPipe()
            audioInput = pipe[0]
            audioOutput = ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])

            speechRecognizer = recognizer
            speechRecognizer?.setRecognitionListener(this)
            lastRecognizedText = ""
            isRunning = true

            speechRecognizer?.startListening(buildRecognizerIntent(locale))
            Log.i(LOG_TAG, "Speech recognition session started for $locale")
        }
    }

    fun appendPCMData(pcmData: ByteArray) {
        if (!isRunning || pcmData.isEmpty()) {
            return
        }

        synchronized(this) {
            try {
                audioOutput?.write(pcmData)
                audioOutput?.flush()
            } catch (error: IOException) {
                Log.e(LOG_TAG, "Failed to write PCM audio to recognizer", error)
            }
        }
    }

    fun stopRecognition() {
        val activity = weakActivity?.get() ?: return
        activity.runOnUiThread {
            if (!isRunning) {
                return@runOnUiThread
            }

            closeAudioPipe()
            mainHandler.removeCallbacksAndMessages(null)
            mainHandler.postDelayed({
                completeSession()
            }, STOP_FALLBACK_MS)
            Log.i(LOG_TAG, "Speech recognition stop requested")
        }
    }

    fun destroy() {
        resetSession(destroyRecognizer = true)
    }

    private fun buildRecognizerIntent(locale: String): Intent {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, audioInput)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, CHANNEL_COUNT)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SAMPLE_RATE)
            putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        }
        return intent
    }

    private fun updateRecognition(bundle: Bundle?) {
        val recognized = bundle
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()

        if (recognized.isBlank()) {
            return
        }

        lastRecognizedText = recognized
        BleChannelHelper.bleSpeechRecognize(mapOf("script" to recognized))
    }

    private fun closeAudioPipe() {
        synchronized(this) {
            try {
                audioOutput?.close()
            } catch (_: IOException) {
            }
            audioOutput = null
        }
    }

    private fun completeSession() {
        if (!isRunning) {
            return
        }

        if (lastRecognizedText.isNotBlank()) {
            BleChannelHelper.bleSpeechRecognize(mapOf("script" to lastRecognizedText))
        }
        resetSession(destroyRecognizer = true)
    }

    private fun resetSession(destroyRecognizer: Boolean) {
        mainHandler.removeCallbacksAndMessages(null)
        isRunning = false
        closeAudioPipe()
        try {
            audioInput?.close()
        } catch (_: IOException) {
        }
        audioInput = null
        if (destroyRecognizer) {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
            speechRecognizer = null
        }
        lastRecognizedText = ""
    }

    private fun logError(errorCode: Int) {
        Log.w(LOG_TAG, "Speech recognition error: $errorCode")
    }

    override fun onReadyForSpeech(params: Bundle?) {
        Log.d(LOG_TAG, "Recognizer ready for speech")
    }

    override fun onBeginningOfSpeech() {
        Log.d(LOG_TAG, "Recognizer detected speech")
    }

    override fun onRmsChanged(rmsdB: Float) = Unit

    override fun onBufferReceived(buffer: ByteArray?) = Unit

    override fun onEndOfSpeech() {
        Log.d(LOG_TAG, "Recognizer end of speech")
    }

    override fun onError(error: Int) {
        logError(error)
        completeSession()
    }

    override fun onResults(results: Bundle?) {
        updateRecognition(results)
        completeSession()
    }

    override fun onPartialResults(partialResults: Bundle?) {
        updateRecognition(partialResults)
    }

    override fun onSegmentResults(segmentResults: Bundle) {
        updateRecognition(segmentResults)
    }

    override fun onEndOfSegmentedSession() {
        completeSession()
    }

    override fun onEvent(eventType: Int, params: Bundle?) = Unit
}
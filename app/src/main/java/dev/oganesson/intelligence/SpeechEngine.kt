package dev.oganesson.intelligence

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.provider.Settings
import java.util.Locale

object SpeechEngine {
    fun localAvailable(context: Context) = runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
    // Do not delegate to our own service: that would recurse. Prefer a platform-configured external service.
    fun recognizer(context: Context, localOnly: Boolean): SpeechRecognizer? {
        if(localAvailable(context)) runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull()?.let { return it }
        if(localOnly) return null
        val preferred = runCatching { Settings.Secure.getString(context.contentResolver,"voice_recognition_service") }.getOrNull()?.let { ComponentName.unflattenFromString(it) }
        val candidates = context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE),0).filter {
            it.serviceInfo.packageName != context.packageName && it.serviceInfo.exported && (it.serviceInfo.applicationInfo.flags and (android.content.pm.ApplicationInfo.FLAG_SYSTEM or android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
        }
        val components = candidates.map { ComponentName(it.serviceInfo.packageName,it.serviceInfo.name) }
        val component = if(preferred != null && preferred in components) preferred else components.firstOrNull()
        return component?.let { runCatching { SpeechRecognizer.createSpeechRecognizer(context,it) }.getOrNull() }
    }
    fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    }
    fun hasPermission(context: Context) = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    fun text(bundle: Bundle?) = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
}

// Service metadata is required by many assistant implementations. This bridge forwards real
// recognition callbacks from Android's on-device provider; it does not fabricate speech results.
class OgRecognitionService : RecognitionService() {
    private var recognizer: SpeechRecognizer? = null
    private fun close() { recognizer?.destroy(); recognizer = null }
    override fun onStartListening(recognizerIntent: Intent, listener: Callback) {
        close()
        if(!SpeechEngine.hasPermission(this)) { runCatching { listener.error(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) }; return }
        val r = SpeechEngine.recognizer(this, true)
        if(r == null) { runCatching { listener.error(SpeechRecognizer.ERROR_CLIENT) }; return }
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { runCatching { listener.readyForSpeech(params ?: Bundle()) } }
            override fun onBeginningOfSpeech() { runCatching { listener.beginningOfSpeech() } }
            override fun onRmsChanged(rmsdB: Float) { runCatching { listener.rmsChanged(rmsdB) } }
            override fun onBufferReceived(buffer: ByteArray?) { if(buffer!=null) runCatching { listener.bufferReceived(buffer) } }
            override fun onEndOfSpeech() { runCatching { listener.endOfSpeech() } }
            override fun onError(error: Int) { runCatching { listener.error(error) }; close() }
            override fun onResults(results: Bundle?) { runCatching { listener.results(results ?: Bundle()) }; close() }
            override fun onPartialResults(partialResults: Bundle?) { runCatching { listener.partialResults(partialResults ?: Bundle()) } }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        runCatching { r.startListening(recognizerIntent) }.onFailure { runCatching { listener.error(SpeechRecognizer.ERROR_CLIENT) }; close() }
    }
    override fun onStopListening(listener: Callback) { recognizer?.stopListening() }
    override fun onCancel(listener: Callback) { recognizer?.cancel(); close() }
    override fun onDestroy() { close(); super.onDestroy() }
}

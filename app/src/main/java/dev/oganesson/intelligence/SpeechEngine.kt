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
    fun createLocal(context: Context):SpeechRecognizer? =
        if(localAvailable(context))runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull() else null

    // A provider being installed is not proof that its language model is installed.
    fun language():String {
        val locale=Locale.getDefault()
        return if(locale.language=="ja")"ja-JP" else locale.toLanguageTag().takeUnless{it=="und"||it.isBlank()}?:"ja-JP"
    }
    fun sameLanguage(a:String,b:String):Boolean {
        val x=Locale.forLanguageTag(a.replace('_','-')).language
        val y=Locale.forLanguageTag(b.replace('_','-')).language
        return x.isNotBlank()&&x==y
    }
    fun installedLanguage(languages:List<String>,requested:String):String? =
        languages.firstOrNull{it.equals(requested,true)}?:languages.firstOrNull{sameLanguage(it,requested)}

    // Never recurse into our RecognitionService. Prefer the configured provider, then
    // an installed system provider. A network-capable provider is selected only after consent.
    fun external(context: Context): SpeechRecognizer? {
        val preferred=runCatching { Settings.Secure.getString(context.contentResolver,"voice_recognition_service") }.getOrNull()?.let { ComponentName.unflattenFromString(it) }
        val candidates=context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE),0).filter {
            it.serviceInfo.packageName!=context.packageName && it.serviceInfo.exported
        }
        val system=candidates.filter {
            (it.serviceInfo.applicationInfo.flags and (android.content.pm.ApplicationInfo.FLAG_SYSTEM or android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0
        }.map { ComponentName(it.serviceInfo.packageName,it.serviceInfo.name) }
        val configured=candidates.map{ComponentName(it.serviceInfo.packageName,it.serviceInfo.name)}.firstOrNull{it==preferred}
        val choices=(listOfNotNull(configured)+system.sortedByDescending{it.packageName=="com.google.android.googlequicksearchbox"}).distinct()
        for(component in choices)runCatching { SpeechRecognizer.createSpeechRecognizer(context,component) }.getOrNull()?.let{return it}
        return null
    }
    fun recognizer(context:Context,localOnly:Boolean):SpeechRecognizer?=createLocal(context)?:if(localOnly)null else external(context)
    fun intent(language:String=language(),local:Boolean=true)=Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE,language)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,local)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1)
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

package dev.oganesson.intelligence

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.log10
import kotlin.math.sqrt

/** Local, bounded RMS measurement. No audio is stored, transcribed or transmitted. */
class MicrophoneLevelMonitor(private val context:Context) {
    private val main=Handler(Looper.getMainLooper())
    private val running=AtomicBoolean(false)
    @Volatile private var recorder:AudioRecord?=null
    @Volatile private var worker:Thread?=null

    @SuppressLint("MissingPermission")
    fun start(onLevel:(Float)->Unit,onError:(String)->Unit):Boolean {
        if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)return false
        if(worker?.isAlive==true||!running.compareAndSet(false,true))return false
        val rate=16000
        worker=Thread({
            var failure:String?=null
            var capture:AudioRecord?=null
            try {
                if(context.getSystemService(AudioManager::class.java)?.isMicrophoneMute==true)
                    throw IllegalStateException("端末のマイクがミュートされています。")
                val minimum=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
                if(minimum<=0)throw IllegalStateException("マイクの入力形式を初期化できません。")
                for(source in intArrayOf(MediaRecorder.AudioSource.VOICE_RECOGNITION,MediaRecorder.AudioSource.MIC)){
                    if(!running.get())break
                    val candidate=runCatching {
                        AudioRecord(source,rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,maxOf(minimum,3200)*2)
                    }.getOrNull()?:continue
                    if(candidate.state!=AudioRecord.STATE_INITIALIZED){candidate.release();continue}
                    recorder=candidate
                    val started=running.get()&&runCatching { candidate.startRecording();candidate.recordingState==AudioRecord.RECORDSTATE_RECORDING }.getOrDefault(false)
                    if(started){capture=candidate;break}
                    recorder=null;runCatching{candidate.release()}
                }
                if(!running.get())return@Thread
                val active=capture?:throw IllegalStateException("マイクを開始できません。画面録画や他の音声アプリを終了して再試行してください。")
                val buffer=ShortArray(640)
                while(running.get()){
                    val count=active.read(buffer,0,buffer.size,AudioRecord.READ_BLOCKING)
                    if(!running.get())break
                    if(count<0)throw IllegalStateException("マイク読み取りエラー ($count)")
                    if(count==0)continue
                    if(active.activeRecordingConfiguration?.isClientSilenced==true)
                        throw IllegalStateException("Androidがマイク入力を消音しています。他の録音アプリやマイクアクセス設定を確認してください。")
                    var squares=0.0
                    for(i in 0 until count){val x=buffer[i]/32768.0;squares+=x*x}
                    val rms=sqrt(squares/count)
                    val db=20.0*log10(maxOf(rms,1e-6))
                    val level=((db+58.0)/48.0).toFloat().coerceIn(0f,1f)
                    main.post{if(running.get())onLevel(level)}
                }
                buffer.fill(0)
            }catch(t:Exception){if(running.get())failure=t.message?:"マイク入力を開始できません。"}
            finally{
                capture?.let { runCatching{it.stop()};runCatching{it.release()} }
                recorder=null
                val notify=running.getAndSet(false)
                if(notify&&failure!=null){val message=failure!!;main.post{onError(message)}}
            }
        },"Og-Mic-RMS").apply{start()}
        return true
    }
    fun stop(){
        running.set(false)
        recorder?.let{runCatching{it.stop()}}
        main.removeCallbacksAndMessages(null)
    }
}

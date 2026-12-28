package dev.oganesson.intelligence

import android.content.Context
import android.content.Intent
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import androidx.compose.ui.graphics.toArgb
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Typeface
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.sin
import kotlin.math.abs
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.WindowInsets
import android.view.ViewTreeObserver
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.SeekBar
import kotlin.math.max
import kotlin.math.min

/** Used by both the real VoiceInteractionSession and the local preview. No WebView. */
class AssistantSurface(context: Context, private val lab: Boolean = false, private val systemFloating: Boolean = false, private val close: () -> Unit) : FrameLayout(context) {
    val motion = MotionView(context)
    private val glassHost=GlassPanelHost(context)
    private val opticalTestChart=if(lab)OpticalTestChart(context)else null
    private val cameraCover=CameraCoverView(context)
    private val scrollView=ScrollView(context).apply { isFillViewport=false;clipToPadding=false;isVerticalScrollBarEnabled=false }
    private val settingsStore = MotionPreferences(context)
    private val handler = Handler(Looper.getMainLooper())
    private val panel = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(16),dp(12),dp(16),dp(12)); isClickable = true; clipToPadding = false }
    private val heading = text("Og",22,true).apply { if(systemFloating) visibility=GONE }
    private val status = text("どうしましたか？",15,false).apply { setTextColor(OgPalette.Label.toArgb()); gravity=Gravity.START; maxLines=5 }
    private val response = text("",17,false).apply { setTextIsSelectable(true); visibility = GONE; maxLines=6 }
    private val editor = EditText(context).apply {
        textSize=17f; setTextColor(Color.WHITE); setHintTextColor(OgPalette.Secondary.toArgb()); hint="Og に入力"; inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE; maxLines=3
        setPadding(dp(16),dp(10),dp(16),dp(10)); background=thinFill(22,0x992C2C2E.toInt()); visibility=GONE; setSingleLine(false)
    }
    private val buttons = LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER }
    private val waveform = SpeechWaveform(context).apply { visibility=GONE }
    private val header = LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
    private val timer = text("Og",12,true).apply { setTextColor(OgPalette.Secondary.toArgb()) }
    private val orbControl = View(context).apply { contentDescription="Og。タップで音声入力、長押しで文字入力"; isClickable=true; isFocusable=true; importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_YES; setOnClickListener { beginSpeech() }; setOnLongClickListener { showKeyboard(); true } }
    private var speechStart = 0L
    private var lastPanelMode = false
    var onPanelModeChanged: ((Boolean)->Unit)? = null
    private val mic = control("マイク") { beginSpeech() }
    private val keyboard = control("入力") { showKeyboard() }
    private val speechSetup=control("音声モデル設定") { openSpeechSetup() }.apply{visibility=GONE}
    private val systemSpeech=control("システム認識（通信可）") { startSystemSpeech() }.apply{visibility=GONE}
    private val speak = control("読上げ") { speakText() }.apply { visibility=GONE }
    private val send = control("送信") { acceptText() }.apply { visibility=GONE }
    private val expand = control("展開") { expanded = !expanded; applyExpanded() }.apply { if(systemFloating) visibility=GONE }
    private val end = control("×") { dismiss() }.apply { contentDescription="Og を閉じる"; textSize=21f; background=thinFill(22,0x992C2C2E.toInt()) }
    private var expanded = false
    private var alive = false
    private var pendingAutoListen = false
    private var listening = false
    private var recognizer: SpeechRecognizer? = null
    private var meter:MicrophoneLevelMonitor?=null
    private var speechGeneration=0
    private var isExternalSpeech=false
    private var modelCheckPending=false
    private var lastLevelUpdate=0L
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var current = OgState.IDLE
    private var safe = Rect()
    private var imeBottom = 0
    private var lastResponse = ""
    private var activeSettings = settingsStore.load()
    private val diagnostic = text("描画計測中",12,false).apply { setTextColor(OgPalette.Secondary.toArgb()) }
    private var labPanel: LinearLayout? = null
    private val cameraLayoutObserver=ViewTreeObserver.OnPreDrawListener {
        if(motion.refreshGeometry())updateLayout()
        true
    }
    init {
        setBackgroundColor(Color.TRANSPARENT)
        clipChildren=false
        opticalTestChart?.let { addView(it,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT)) }
        addView(motion, LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        addView(glassHost,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        addView(cameraCover,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        motion.glassSource={glassHost.sourceDescription()}
        motion.onGlassFrame={frame->
            // Compact glass already contains the dark sensor cap. Fade in ONLY a
            // horizontal pill as the surface expands away; never a connector.
            val pillAlpha=frame?.let { it.visibility*((it.morph-.22f)/.42f).coerceIn(0f,1f) }?:0f
            cameraCover.present(frame?.cameraCover,pillAlpha)
            if(frame!=null&&!isCompact()){
                val t=((frame.morph-.24f)/.54f).coerceIn(0f,1f)
                panel.alpha=t*t*(3f-2f*t)*frame.visibility
            }
            if(frame!=null&&opticalTestChart!=null){
                val chart=opticalTestChart.source(frame.screenWidth,frame.screenHeight)
                glassHost.setTestImage(chart)
            }
            if(frame!=null&&systemFloating){
                val rejected=glassHost.rejectIncompatibleImage(frame)
                if(rejected)AssistBackdropDiagnostics.set(context,AssistBackdropStatus.INCOMPATIBLE)
            }
            glassHost.present(frame)
        }
        val scroll=scrollView
        header.addView(timer,LinearLayout.LayoutParams(0,-2,1f))
        header.addView(end,LinearLayout.LayoutParams(dp(44),dp(44)))
        panel.addView(header,LinearLayout.LayoutParams(-1,-2))
        heading.visibility=GONE
        panel.addView(status,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
        panel.addView(response,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
        panel.addView(editor,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
        panel.addView(waveform,LinearLayout.LayoutParams(-1,dp(30)))
        listOf(mic,keyboard,send,speak,expand).forEach { buttons.addView(it,LinearLayout.LayoutParams(0,dp(44),1f).apply { marginStart=dp(2); marginEnd=dp(2) }) }
        panel.addView(buttons,LinearLayout.LayoutParams(-1,-2))
        panel.addView(speechSetup,LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(6)})
        panel.addView(systemSpeech,LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(6)})
        scroll.addView(panel,FrameLayout.LayoutParams(-1,-2))
        addView(scroll,LayoutParams(-1,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { leftMargin=dp(12); rightMargin=dp(12) })
        scroll.addOnLayoutChangeListener { v,_,_,_,_,_,_,_,_ ->
            motion.panelBounds(RectF(v.left.toFloat(),v.top.toFloat(),v.right.toFloat(),v.bottom.toFloat()))
        }
        panel.background=null // One live glass motion surface; controls are content.
        addView(orbControl,LayoutParams(1,1,Gravity.TOP or Gravity.LEFT))
        if(lab) setupLab()
        setOnApplyWindowInsetsListener { _,insets ->
            val bars=insets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            safe=Rect(bars.left,bars.top,bars.right,bars.bottom); imeBottom=insets.getInsets(WindowInsets.Type.ime()).bottom
            motion.geometry(insets); updateLayout(); insets
        }
        addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> motion.refreshGeometry();updateLayout() }
    }
    private fun dp(value: Int) = (value*resources.displayMetrics.density+.5f).toInt()
    private fun text(value: String, size: Int, bold:Boolean) = TextView(context).apply { text=value; textSize=size.toFloat(); setTextColor(Color.WHITE); if(bold) typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL); includeFontPadding=false }
    private fun thinFill(radius:Int,color:Int)=GradientDrawable().apply { cornerRadius=dp(radius).toFloat();setColor(color) }
    private fun glass(radius: Int, color: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(color,Color.argb(Color.alpha(color),0,0,0))).apply { cornerRadius=dp(radius).toFloat(); setStroke(dp(1),0x3fffffff) }
    private fun control(label: String, action: () -> Unit) = text(label,12,true).apply { gravity=Gravity.CENTER; isClickable=true; isFocusable=true; background=thinFill(20,0x992C2C2E.toInt()); setOnClickListener { if(activeSettings.haptics) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); action() } }
    private fun isCompact() = current in setOf(OgState.IDLE,OgState.INVOKING,OgState.LISTENING,OgState.MINIMIZING,OgState.DISMISSING,OgState.CANCELLED)
    private fun updateLayout() {
        if(width<=0)return
        val scroll=scrollView
        val compact=isCompact()
        val orb=motion.compactBounds(width)
        val orbLp=orbControl.layoutParams as LayoutParams
        val ow=orb.width().toInt().coerceAtLeast(1);val oh=orb.height().toInt().coerceAtLeast(1)
        val ox=orb.left.toInt();val oy=orb.top.toInt()
        if(orbLp.width!=ow||orbLp.height!=oh||orbLp.leftMargin!=ox||orbLp.topMargin!=oy){orbLp.width=ow;orbLp.height=oh;orbLp.leftMargin=ox;orbLp.topMargin=oy;orbControl.layoutParams=orbLp}
        orbControl.visibility=if(compact&&alive)VISIBLE else GONE
        scroll.visibility=if(compact)INVISIBLE else VISIBLE
        val lp=scroll.layoutParams as LayoutParams
        // Keep the separate horizontal camera pill above the safe content area.
        val top=safe.top+dp(4)
        val widthLimit=min(dp(560),max(1,width-safe.left-safe.right-dp(20)))
        val hLimit=max(dp(88),height-top-max(safe.bottom,imeBottom)-dp(if(lab) 212 else 14))
        val h=if(height>0&&(expanded||panel.measuredHeight>hLimit))hLimit else -2
        if(lp.topMargin!=top||lp.width!=widthLimit||lp.height!=h){lp.topMargin=top;lp.width=widthLimit;lp.height=h;scroll.layoutParams=lp}
        waveform.visibility=if(current==OgState.RECORDING)VISIBLE else GONE
        if(!compact&&scroll.width>0&&scroll.height>0)motion.panelBounds(RectF(scroll.left.toFloat(),scroll.top.toFloat(),scroll.right.toFloat(),scroll.bottom.toFloat()))
        if(lastPanelMode==compact){lastPanelMode=!compact;onPanelModeChanged?.invoke(!compact&&alive)}
        labPanel?.let { v->val q=v.layoutParams as LayoutParams;if(q.bottomMargin!=safe.bottom+dp(10)){q.bottomMargin=safe.bottom+dp(10);v.layoutParams=q}}
    }
    fun touchableRegion(): Region {
        val r=Region()
        val v=if(isCompact())orbControl else scrollView
        if(alive&&v.visibility==VISIBLE&&v.width>0)r.union(Rect(v.left,v.top,v.right,v.bottom))
        return r
    }
    /** Only called by our own launcher after PixelCopy of its own content. */
    fun setLauncherBackground(bitmap:Bitmap?){
        glassHost.setLauncherImage(if(alive&&current!=OgState.DISMISSING)bitmap else null)
    }
    fun setGlassSnapshot(bitmap:Bitmap?):Boolean {
        val allowed=alive&&current!=OgState.DISMISSING&&activeSettings.assistGlassSnapshot
        val accepted=if(allowed)bitmap?.takeUnless{it.isRecycled||it.width<=0||it.height<=0} else null
        glassHost.setSnapshot(accepted)
        return accepted!=null
    }
    fun open(autoListen: Boolean = false) {
        if(alive && current!=OgState.DISMISSING) return
        handler.removeCallbacksAndMessages(null)
        activeSettings=settingsStore.load(); motion.settings=activeSettings;glassHost.configure(activeSettings);glassHost.setSnapshot(null);glassHost.setLauncherImage(null)
        pendingAutoListen=systemFloating && autoListen && activeSettings.autoListenOnInvoke && SpeechEngine.hasPermission(context)
        waveform.setLevel(0f);timer.text="Og";lastPanelMode=false
        alive=true; visibility=VISIBLE; panel.visibility=VISIBLE; panel.alpha=0f; panel.translationY=0f
        response.visibility=GONE; editor.visibility=GONE; editor.text.clear(); send.visibility=GONE; speak.visibility=GONE; keyboard.visibility=VISIBLE; expand.text="展開"; expand.visibility=GONE; lastResponse=""; expanded=false;speechSetup.visibility=GONE;systemSpeech.visibility=GONE
        status.text=if(lab) "Motion Lab / 明示的なテストモード" else "音声またはテキストで入力"
        state(OgState.INVOKING)
        handler.postDelayed({ if(alive && current==OgState.INVOKING) { state(OgState.LISTENING); maybeStartAutoListen() } },if(activeSettings.reduceMotion)0L else 380L)
        requestApplyInsets()
    }
    private fun state(next: OgState) {
        val wasCompact=isCompact();current=next;motion.state(next);updateLayout()
        if(wasCompact&&!isCompact()&&alive){panel.animate().cancel();panel.alpha=0f;panel.translationY=0f}
        if(next!=OgState.RECORDING)waveform.setLevel(0f)
    }
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if(hasWindowFocus) maybeStartAutoListen()
    }
    private fun maybeStartAutoListen() {
        if(pendingAutoListen && alive && hasWindowFocus() && current==OgState.LISTENING) {
            pendingAutoListen=false; beginSpeech()
        }
    }
    private fun showKeyboard() {
        if(!alive) return
        pendingAutoListen=false
        stopSpeech(); speechSetup.visibility=GONE;systemSpeech.visibility=GONE;editor.visibility=VISIBLE; send.visibility=VISIBLE; keyboard.visibility=GONE
        timer.text="Og";state(OgState.TYPING); status.text="メッセージを入力"
        editor.requestFocus(); editor.post { if(alive) (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(editor,InputMethodManager.SHOW_IMPLICIT) }
    }
    private fun hideKeyboard() { (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(editor.windowToken,0); editor.clearFocus() }
    private fun acceptText() {
        val value=editor.text.toString().trim(); if(value.isEmpty()) return
        hideKeyboard(); editor.visibility=GONE; send.visibility=GONE; keyboard.visibility=VISIBLE
        showResult(value,"テキスト入力を受信しました")
    }
    private fun showResult(value:String,label:String) {
        if(!alive) return
        speechSetup.visibility=GONE;systemSpeech.visibility=GONE;timer.text="認識結果";lastResponse=value; response.text=value; response.visibility=VISIBLE; speak.visibility=VISIBLE; expand.visibility=VISIBLE; status.text="$label\nPhase 01：AIによる回答ではありません"; state(OgState.FOLLOW_UP)
    }
    private fun applyExpanded() { expand.text=if(expanded)"縮小" else "展開"; state(if(expanded)OgState.EXPANDING else OgState.FOLLOW_UP); updateLayout() }
    private fun openSpeechSetup(){
        stopSpeech()
        val launch=Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("speech_setup",true)
        runCatching{context.startActivity(launch)}.onSuccess{dismiss()}.onFailure{error("Oganessonの設定を開き、マイク権限と音声モデルを確認してください。")}
    }
    private fun startSystemSpeech(){
        if(!alive)return
        // This button explicitly opts in to network-capable recognition for this utterance only.
        stopSpeech()
        if(!SpeechEngine.hasPermission(context)){permissionError();return}
        prepareSpeech()
        startRecognizer(external=true,allowExternal=true)
    }
    private fun permissionError(){
        error("マイク権限がありません。音声モデル設定からマイクを許可してください。")
        speechSetup.visibility=VISIBLE
    }
    private fun prepareSpeech(){
        pendingAutoListen=false;hideKeyboard();editor.visibility=GONE;send.visibility=GONE;keyboard.visibility=VISIBLE
        tts?.stop();speechSetup.visibility=GONE;systemSpeech.visibility=GONE
        response.visibility=GONE;speak.visibility=GONE
        listening=true;speechStart=SystemClock.elapsedRealtime();lastLevelUpdate=0L;timer.text="0:00";mic.text="停止"
        status.text="マイクを準備中…";state(OgState.RECORDING)
    }
    private fun beginSpeech() {
        if(!alive)return
        pendingAutoListen=false
        if(listening){
            if(meter!=null||modelCheckPending||recognizer==null){
                stopSpeech();error("マイク入力を停止しました。");speechSetup.visibility=VISIBLE;systemSpeech.visibility=VISIBLE
            }else runCatching{recognizer?.stopListening()}.onFailure{stopSpeech();error("音声入力を停止しました。")}
            return
        }
        if(!SpeechEngine.hasPermission(context)){permissionError();return}
        stopSpeech();prepareSpeech()
        startRecognizer(external=false,allowExternal=!activeSettings.localSpeechOnly)
    }
    private fun startRecognizer(external:Boolean,allowExternal:Boolean){
        val generation=speechGeneration
        val r=if(external)SpeechEngine.external(context)else SpeechEngine.createLocal(context)
        if(r==null){
            if(!external&&allowExternal){startRecognizer(true,true);return}
            startLocalMeter(if(external)"システム音声認識サービスがありません。" else "端末内音声認識サービスがありません。")
            return
        }
        recognizer=r;isExternalSpeech=external
        val requested=SpeechEngine.language()
        var started=false
        fun currentAttempt()=alive&&listening&&speechGeneration==generation&&recognizer===r
        fun startNow(language:String){
            if(started||!currentAttempt())return
            started=true;modelCheckPending=false
            status.text=if(external)"システム認識を開始（通信する場合があります）" else "端末内音声認識を開始"
            runCatching{r.startListening(SpeechEngine.intent(language,!external))}.onFailure{
                if(currentAttempt())recognitionFailed(SpeechRecognizer.ERROR_CLIENT,external,allowExternal)
            }
        }
        r.setRecognitionListener(object:RecognitionListener{
            override fun onReadyForSpeech(params:Bundle?){if(currentAttempt())status.text="聞いています…"}
            override fun onBeginningOfSpeech(){if(currentAttempt())state(OgState.RECORDING)}
            override fun onRmsChanged(rmsdB:Float){if(currentAttempt())updateMicLevel(((rmsdB+4f)/14f).coerceIn(0f,1f))}
            override fun onBufferReceived(buffer:ByteArray?)=Unit
            override fun onEndOfSpeech(){if(currentAttempt()){motion.amplitude(0f);status.text="認識中…";state(OgState.TRANSCRIBING)}}
            override fun onPartialResults(partialResults:Bundle?){if(currentAttempt()){val t=SpeechEngine.text(partialResults);if(t.isNotBlank())status.text=t}}
            override fun onResults(results:Bundle?){if(currentAttempt()){val t=SpeechEngine.text(results);stopSpeech();if(t.isBlank())error("音声を認識できませんでした。再試行してください。")else showResult(t,"音声認識結果")}}
            override fun onError(code:Int){if(currentAttempt())recognitionFailed(code,external,allowExternal)}
            override fun onEvent(eventType:Int,params:Bundle?)=Unit
        })
        if(external){startNow(requested);return}
        modelCheckPending=true
        // Check actual installed language support. OEMs that do not implement preflight
        // still get a direct start attempt, rather than being marked incompatible.
        handler.postDelayed({if(currentAttempt()&&!started)startNow(requested)},1600L)
        runCatching{
            r.checkRecognitionSupport(SpeechEngine.intent(requested),context.mainExecutor,object:RecognitionSupportCallback{
                override fun onSupportResult(support:RecognitionSupport){
                    if(!currentAttempt()||started)return
                    val installed=SpeechEngine.installedLanguage(support.installedOnDeviceLanguages,requested)
                    if(installed!=null){startNow(installed);return}
                    val downloadable=SpeechEngine.installedLanguage(support.supportedOnDeviceLanguages+support.pendingOnDeviceLanguages,requested)
                    if(downloadable!=null){started=true;recognitionFailed(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,false,allowExternal)}
                    else startNow(requested)
                }
                override fun onError(error:Int){startNow(requested)}
            })
        }.onFailure{startNow(requested)}
    }
    private fun releaseRecognizer(){
        val r=recognizer;recognizer=null;modelCheckPending=false
        runCatching{r?.cancel()};runCatching{r?.destroy()}
    }
    private fun recognitionFailed(code:Int,external:Boolean,allowExternal:Boolean){
        releaseRecognizer();motion.amplitude(0f)
        val recoverable=code in setOf(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,SpeechRecognizer.ERROR_CLIENT,SpeechRecognizer.ERROR_SERVER,SpeechRecognizer.ERROR_SERVER_DISCONNECTED,SpeechRecognizer.ERROR_AUDIO,SpeechRecognizer.ERROR_RECOGNIZER_BUSY,SpeechRecognizer.ERROR_NETWORK,SpeechRecognizer.ERROR_NETWORK_TIMEOUT)
        if(!external&&allowExternal&&recoverable){
            status.text="システム音声認識へ切り替え中…"
            val generation=speechGeneration
            handler.postDelayed({if(alive&&listening&&speechGeneration==generation)startRecognizer(true,true)},250L)
            return
        }
        if(recoverable){
            val detail=when(code){
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE->"音声認識モデルが未取得です。音声モデル設定から取得してください。"
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED->"この認識サービスは端末の言語に対応していません。"
                SpeechRecognizer.ERROR_AUDIO->"音声認識サービスでマイク入力エラーが発生しました。"
                else->"音声認識サービスを利用できません ($code)。"
            }
            val generation=speechGeneration
            status.text=detail
            handler.postDelayed({if(alive&&listening&&speechGeneration==generation)startLocalMeter(detail)},250L)
            return
        }
        stopSpeech()
        error(when(code){
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS->"音声サービスのマイク権限を確認してください。"
            SpeechRecognizer.ERROR_NO_MATCH,SpeechRecognizer.ERROR_SPEECH_TIMEOUT->"音声を認識できませんでした。もう一度話してください。"
            else->"音声認識エラー ($code)。再試行してください。"
        })
        speechSetup.visibility=VISIBLE;systemSpeech.visibility=VISIBLE
    }
    private fun updateMicLevel(value:Float){
        motion.amplitude(value);waveform.setLevel(value)
        val now=SystemClock.elapsedRealtime()
        if(now-lastLevelUpdate>=240L){
            val seconds=(now-speechStart)/1000
            timer.text=String.format(java.util.Locale.ROOT,"%d:%02d",seconds/60,seconds%60)
            lastLevelUpdate=now
        }
    }
    private fun startLocalMeter(detail:String){
        releaseRecognizer()
        if(!alive||!listening)return
        val generation=speechGeneration
        val monitor=MicrophoneLevelMonitor(context);meter=monitor
        speechSetup.visibility=VISIBLE;systemSpeech.visibility=VISIBLE
        status.text="$detail\nマイク入力のみ（文字起こしなし）"
        state(OgState.RECORDING)
        if(!monitor.start(
            {level->if(alive&&listening&&meter===monitor&&speechGeneration==generation)updateMicLevel(level)},
            {message->if(alive&&meter===monitor&&speechGeneration==generation){stopSpeech();error(message);speechSetup.visibility=VISIBLE;systemSpeech.visibility=VISIBLE}}
        )){
            stopSpeech();error("マイクを開始できません。権限と他の録音アプリを確認してください。");speechSetup.visibility=VISIBLE;systemSpeech.visibility=VISIBLE;return
        }
        // A failed recognizer must not leave a long-running microphone session.
        handler.postDelayed({if(alive&&meter===monitor&&speechGeneration==generation){stopSpeech();error("マイク入力テストを終了しました。");speechSetup.visibility=VISIBLE;systemSpeech.visibility=VISIBLE}},20000L)
    }
    private fun stopSpeech(){
        speechGeneration++;releaseRecognizer();meter?.stop();meter=null;listening=false;isExternalSpeech=false
        motion.amplitude(0f);waveform.setLevel(0f);mic.text="マイク"
    }
    private fun error(message:String){timer.text="Og";status.text=message;response.visibility=GONE;speak.visibility=GONE;state(OgState.ERROR)}
    private fun speakText() {
        if(!alive || lastResponse.isBlank()) return
        stopSpeech()
        if(tts==null) { tts=TextToSpeech(context.applicationContext){ result -> handler.post { if(alive) { ttsReady=result==TextToSpeech.SUCCESS; if(ttsReady) doSpeak() else error("読み上げエンジンを初期化できませんでした。") } } }; return }
        if(ttsReady) doSpeak() else error("読み上げエンジンを利用できません。")
    }
    private fun doSpeak() {
        val t=tts?:return
        if(t.setLanguage(java.util.Locale.getDefault()) < TextToSpeech.LANG_AVAILABLE){ error("読み上げ言語がありません。システム設定を確認してください。");return }
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId:String?) { handler.post { if(alive){ status.text="入力内容を読み上げ中"; state(OgState.SPEAKING) } } }
            override fun onDone(utteranceId:String?) { handler.post { if(alive){ status.text="読み上げ完了 / AI推論未接続";state(OgState.FOLLOW_UP) } } }
            @Deprecated("Deprecated by Android") override fun onError(utteranceId:String?) { handler.post { if(alive) error("読み上げに失敗しました。") } }
        })
        if(t.speak(lastResponse,TextToSpeech.QUEUE_FLUSH,null,"og-${System.currentTimeMillis()}")==TextToSpeech.ERROR) error("読み上げを開始できませんでした。")
    }
    fun dismiss() {
        if(!alive||current==OgState.DISMISSING)return
        stopSpeech(); tts?.stop(); hideKeyboard(); state(OgState.DISMISSING)
        onPanelModeChanged?.invoke(false)
        panel.alpha=0f
        handler.postDelayed({ shutdown(); close() },if(activeSettings.reduceMotion)0L else 340L)
    }
    fun shutdown() {
        glassHost.setSnapshot(null);glassHost.setLauncherImage(null);cameraCover.present(null,0f)
        alive=false; pendingAutoListen=false; handler.removeCallbacksAndMessages(null); panel.animate().cancel(); stopSpeech(); tts?.stop(); tts?.shutdown(); tts=null; ttsReady=false; motion.halt(); waveform.setLevel(0f);onPanelModeChanged?.invoke(false);visibility=GONE
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(cameraLayoutObserver)
        requestApplyInsets()
    }
    override fun onDetachedFromWindow() {
        if(viewTreeObserver.isAlive)viewTreeObserver.removeOnPreDrawListener(cameraLayoutObserver)
        shutdown(); super.onDetachedFromWindow()
    }
    private fun setupLab() {
        val holder=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)); background=glass(20,OgPalette.Elevated.toArgb()) }
        holder.addView(diagnostic); motion.onDiagnostics={diagnostic.text=it}
        val states=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL }
        listOf("起動" to OgState.INVOKING,"音声" to OgState.RECORDING,"思考" to OgState.THINKING,"回答" to OgState.STREAMING,"成功" to OgState.SUCCESS,"エラー" to OgState.ERROR).forEach { (label,s) ->
            states.addView(control(label){ stopSpeech(); response.visibility=if(s==OgState.STREAMING)VISIBLE else GONE; response.text="Motion Lab：回答形状を検証するテスト表示です。"; status.text="テスト状態：${s.name}"; state(s); if(s==OgState.INVOKING)handler.postDelayed({if(alive&&current==s)state(OgState.LISTENING)},400L) },LinearLayout.LayoutParams(0,dp(40),1f))
        }
        holder.addView(states)
        holder.addView(text("人工RMS（Motion Lab専用）",12,false))
        holder.addView(SeekBar(context).apply { max=100; progress=0; setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onStartTrackingTouch(seekBar:SeekBar?) { stopSpeech(); state(OgState.RECORDING) }; override fun onStopTrackingTouch(seekBar:SeekBar?)=Unit; override fun onProgressChanged(seekBar:SeekBar?,progress:Int,fromUser:Boolean){if(fromUser){motion.amplitude(progress/100f);waveform.setLevel(progress/100f)}} }) })
        val modes=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL }
        MotionStyle.entries.forEach { style -> modes.addView(control(style.name){ activeSettings=activeSettings.copy(style=style); motion.settings=activeSettings; status.text="Motion Lab：${style.name}" },LinearLayout.LayoutParams(0,dp(38),1f)) }
        holder.addView(modes); labPanel=holder
        addView(holder,LayoutParams(-1,-2,Gravity.BOTTOM).apply { leftMargin=dp(12); rightMargin=dp(12); bottomMargin=dp(12) })
    }
}

// A single white meter strip based on recognizer RMS callbacks. It is not an FFT.
private class SpeechWaveform(context:Context):View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val levels=FloatArray(40)
    private var cursor=0
    fun setLevel(value:Float){levels[cursor]=value.coerceIn(0f,1f);cursor=(cursor+1)%levels.size;invalidate()}
    override fun onDraw(canvas:Canvas){
        super.onDraw(canvas)
        val step=width/(levels.size+14f);val center=height/2f
        paint.color=Color.WHITE
        for(i in levels.indices){
            val value=levels[(cursor+i)%levels.size]
            val env=sin(Math.PI*(i+1)/(levels.size+1)).toFloat().coerceAtLeast(.15f)
            val h=(height*.045f+height*.43f*value)*env
            val x=width/2f+(i-(levels.size-1)/2f)*step
            paint.alpha=(145+100*env).toInt();canvas.drawRoundRect(x-step*.22f,center-h,x+step*.22f,center+h,step*.22f,step*.22f,paint)
        }
    }
}

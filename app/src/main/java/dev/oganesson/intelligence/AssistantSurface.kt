package dev.oganesson.intelligence

import android.content.Context
import android.graphics.Color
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
    private val scrollView=ScrollView(context).apply { isFillViewport=false;clipToPadding=false;isVerticalScrollBarEnabled=false }
    private val settingsStore = MotionPreferences(context)
    private val handler = Handler(Looper.getMainLooper())
    private val panel = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(16),dp(12),dp(16),dp(12)); isClickable = true; clipToPadding = false }
    private val heading = text("Og",22,true).apply { if(systemFloating) visibility=GONE }
    private val status = text("どうしましたか？",15,false).apply { setTextColor(0xffeeeeef.toInt()); gravity=Gravity.START; maxLines=5 }
    private val response = text("",17,false).apply { setTextIsSelectable(true); visibility = GONE; maxLines=6 }
    private val editor = EditText(context).apply {
        textSize=17f; setTextColor(Color.WHITE); setHintTextColor(0xffa1a1aa.toInt()); hint="Og に入力"; inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE; maxLines=3
        setPadding(dp(16),dp(10),dp(16),dp(10)); background=thinFill(22,0x332F3037); visibility=GONE; setSingleLine(false)
    }
    private val buttons = LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER }
    private val waveform = SpeechWaveform(context).apply { visibility=GONE }
    private val header = LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
    private val timer = text("Og",12,true).apply { setTextColor(0xffc7c7ce.toInt()) }
    private val orbControl = View(context).apply { contentDescription="Og。タップで音声入力、長押しで文字入力"; isClickable=true; isFocusable=true; importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_YES; setOnClickListener { beginSpeech() }; setOnLongClickListener { showKeyboard(); true } }
    private var speechStart = 0L
    private var lastPanelMode = false
    var onPanelModeChanged: ((Boolean)->Unit)? = null
    private val mic = control("マイク") { beginSpeech() }
    private val keyboard = control("入力") { showKeyboard() }
    private val speak = control("読上げ") { speakText() }.apply { visibility=GONE }
    private val send = control("送信") { acceptText() }.apply { visibility=GONE }
    private val expand = control("展開") { expanded = !expanded; applyExpanded() }.apply { if(systemFloating) visibility=GONE }
    private val end = control("×") { dismiss() }.apply { contentDescription="Og を閉じる"; textSize=21f; background=thinFill(22,0x22ffffff) }
    private var expanded = false
    private var alive = false
    private var pendingAutoListen = false
    private var listening = false
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var current = OgState.IDLE
    private var safe = Rect()
    private var imeBottom = 0
    private var lastResponse = ""
    private var activeSettings = settingsStore.load()
    private val diagnostic = text("描画計測中",12,false).apply { setTextColor(0xffa1a1aa.toInt()) }
    private var labPanel: LinearLayout? = null
    private val cameraLayoutObserver=ViewTreeObserver.OnPreDrawListener {
        if(motion.refreshGeometry())updateLayout()
        true
    }
    init {
        setBackgroundColor(Color.TRANSPARENT)
        clipChildren=false
        addView(motion, LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        addView(glassHost,LayoutParams(1,1,Gravity.TOP or Gravity.LEFT))
        motion.onGlassBlend={glassHost.blend(it)}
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
        scroll.addView(panel,FrameLayout.LayoutParams(-1,-2))
        addView(scroll,LayoutParams(-1,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { leftMargin=dp(12); rightMargin=dp(12) })
        scroll.addOnLayoutChangeListener { v,_,_,_,_,_,_,_,_ ->
            motion.panelBounds(RectF(v.left.toFloat(),v.top.toFloat(),v.right.toFloat(),v.bottom.toFloat()))
            val lp=glassHost.layoutParams as LayoutParams
            if(lp.width!=v.width||lp.height!=v.height||lp.leftMargin!=v.left||lp.topMargin!=v.top){
                lp.width=v.width.coerceAtLeast(1);lp.height=v.height.coerceAtLeast(1);lp.leftMargin=v.left;lp.topMargin=v.top;glassHost.layoutParams=lp
            }
        }
        panel.background=null // One optical surface: shader during morph; Backdrop at rest.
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
    private fun glass(radius: Int, color: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(color,Color.argb(Color.alpha(color),10,10,16))).apply { cornerRadius=dp(radius).toFloat(); setStroke(dp(1),0x3fffffff) }
    private fun control(label: String, action: () -> Unit) = text(label,12,true).apply { gravity=Gravity.CENTER; isClickable=true; isFocusable=true; background=thinFill(20,0x22ffffff); setOnClickListener { if(activeSettings.haptics) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); action() } }
    private fun isCompact() = !lab && current in setOf(OgState.IDLE,OgState.INVOKING,OgState.LISTENING,OgState.MINIMIZING,OgState.DISMISSING,OgState.CANCELLED)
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
    fun open(autoListen: Boolean = false) {
        if(alive && current!=OgState.DISMISSING) return
        handler.removeCallbacksAndMessages(null)
        activeSettings=settingsStore.load(); motion.settings=activeSettings;glassHost.configure(activeSettings)
        pendingAutoListen=systemFloating && autoListen && activeSettings.autoListenOnInvoke && SpeechEngine.hasPermission(context)
        waveform.setLevel(0f);timer.text="Og";lastPanelMode=false
        alive=true; visibility=VISIBLE; panel.visibility=VISIBLE; panel.alpha=0f; panel.translationY=-dp(8).toFloat()
        response.visibility=GONE; editor.visibility=GONE; editor.text.clear(); send.visibility=GONE; speak.visibility=GONE; keyboard.visibility=VISIBLE; expand.text="展開"; if(systemFloating) expand.visibility=GONE; lastResponse=""; expanded=false
        status.text=if(lab) "Motion Lab / 明示的なテストモード" else "音声またはテキストで入力"
        state(OgState.INVOKING)
        panel.animate().alpha(1f).translationY(0f).setDuration(if(activeSettings.reduceMotion)0L else 260L).start()
        handler.postDelayed({ if(alive && current==OgState.INVOKING) { state(OgState.LISTENING); maybeStartAutoListen() } },if(activeSettings.reduceMotion)0L else 380L)
        requestApplyInsets()
    }
    private fun state(next: OgState) {
        val wasCompact=isCompact();current=next;motion.state(next);updateLayout()
        if(wasCompact&&!isCompact()&&alive){panel.animate().cancel();panel.alpha=0f;panel.translationY=0f;panel.animate().alpha(1f).setDuration(if(activeSettings.reduceMotion)0L else 280L).start()}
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
        stopSpeech(); editor.visibility=VISIBLE; send.visibility=VISIBLE; keyboard.visibility=GONE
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
        timer.text="認識結果";lastResponse=value; response.text=value; response.visibility=VISIBLE; speak.visibility=VISIBLE; expand.visibility=VISIBLE; status.text="$label\nPhase 01：AIによる回答ではありません"; state(OgState.FOLLOW_UP)
    }
    private fun applyExpanded() { expand.text=if(expanded)"縮小" else "展開"; state(if(expanded)OgState.EXPANDING else OgState.FOLLOW_UP); updateLayout() }
    private fun beginSpeech() {
        if(!alive) return
        pendingAutoListen=false
        if(listening){ runCatching { recognizer?.stopListening() }; return }
        if(!SpeechEngine.hasPermission(context)) { error("マイク権限がありません。Oganessonの設定画面で許可してください。") ; return }
        hideKeyboard(); editor.visibility=GONE; send.visibility=GONE; keyboard.visibility=VISIBLE; tts?.stop(); stopSpeech()
        val r=SpeechEngine.recognizer(context,activeSettings.localSpeechOnly)
        if(r==null) { error(if(activeSettings.localSpeechOnly) "端末内音声認識が利用できません。設定で認識方式を変更するか、テキスト入力を使用してください。" else "利用可能な音声認識サービスがありません。テキスト入力を使用してください。") ; return }
        recognizer=r; listening=true; speechStart=SystemClock.elapsedRealtime();timer.text="0:00"; mic.text="停止"; response.visibility=GONE; speak.visibility=GONE
        status.text=if(SpeechEngine.localAvailable(context))"端末内音声認識を開始" else "システム音声認識を開始（通信の可能性あり）"
        state(OgState.RECORDING)
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { if(alive && recognizer===r) status.text="聞いています…" }
            override fun onBeginningOfSpeech() { if(alive && recognizer===r) state(OgState.RECORDING) }
            override fun onRmsChanged(rmsdB: Float) { if(alive && recognizer===r) { val level=((rmsdB+2f)/12f).coerceIn(0f,1f);motion.amplitude(level);waveform.setLevel(level);val seconds=(SystemClock.elapsedRealtime()-speechStart)/1000;timer.text=String.format(java.util.Locale.ROOT,"%d:%02d",seconds/60,seconds%60) } }
            override fun onBufferReceived(buffer: ByteArray?)=Unit
            override fun onEndOfSpeech() { if(alive && recognizer===r){ motion.amplitude(0f); status.text="認識中…"; state(OgState.TRANSCRIBING) } }
            override fun onPartialResults(partialResults: Bundle?) { if(alive && recognizer===r) { val t=SpeechEngine.text(partialResults); if(t.isNotBlank()) status.text=t } }
            override fun onResults(results: Bundle?) { if(alive && recognizer===r) { val t=SpeechEngine.text(results); stopSpeech(); if(t.isBlank()) error("音声を認識できませんでした。") else showResult(t,"音声認識結果") } }
            override fun onError(error: Int) { if(alive && recognizer===r){ stopSpeech(); this@AssistantSurface.error("音声認識エラー ($error)。再試行またはテキスト入力を使用してください。") } }
            override fun onEvent(eventType: Int, params: Bundle?)=Unit
        })
        runCatching { r.startListening(SpeechEngine.intent()) }.onFailure { stopSpeech(); error("音声認識を開始できませんでした。") }
    }
    private fun stopSpeech() { val r=recognizer; recognizer=null; listening=false; motion.amplitude(0f); waveform.setLevel(0f);mic.text="マイク"; runCatching { r?.cancel(); r?.destroy() } }
    private fun error(message: String) { timer.text="Og";status.text=message; response.visibility=GONE; speak.visibility=GONE; state(OgState.ERROR) }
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
        panel.animate().alpha(0f).setDuration(if(activeSettings.reduceMotion)0L else 220L).start()
        handler.postDelayed({ shutdown(); close() },if(activeSettings.reduceMotion)0L else 340L)
    }
    fun shutdown() {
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
        val holder=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)); background=glass(20,0xee15151e.toInt()) }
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
        paint.color=0xfff4f4f6.toInt()
        for(i in levels.indices){
            val value=levels[(cursor+i)%levels.size]
            val env=sin(Math.PI*(i+1)/(levels.size+1)).toFloat().coerceAtLeast(.15f)
            val h=(height*.045f+height*.43f*value)*env
            val x=width/2f+(i-(levels.size-1)/2f)*step
            paint.alpha=(145+100*env).toInt();canvas.drawRoundRect(x-step*.22f,center-h,x+step*.22f,center+h,step*.22f,step*.22f,paint)
        }
    }
}

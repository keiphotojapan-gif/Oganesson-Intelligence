package dev.oganesson.intelligence

import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Typeface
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
    private val settingsStore = MotionPreferences(context)
    private val handler = Handler(Looper.getMainLooper())
    private val panel = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(16),dp(12),dp(16),dp(12)); isClickable = true; clipToPadding = false }
    private val heading = text("Og",22,true).apply { if(systemFloating) visibility=GONE }
    private val status = text("音声またはテキストで入力",13,false).apply { setTextColor(0xffc6c6d2.toInt()); gravity=Gravity.CENTER }
    private val response = text("",17,false).apply { setTextIsSelectable(true); visibility = GONE; maxLines=6 }
    private val editor = EditText(context).apply {
        textSize=17f; setTextColor(Color.WHITE); setHintTextColor(0xffa1a1aa.toInt()); hint="Og に入力"; inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE; maxLines=3
        setPadding(dp(16),dp(10),dp(16),dp(10)); background=glass(22,0xdd202028.toInt()); visibility=GONE; setSingleLine(false)
    }
    private val buttons = LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER }
    private val mic = control("音声") { beginSpeech() }
    private val keyboard = control("入力") { showKeyboard() }
    private val speak = control("読上げ") { speakText() }.apply { visibility=GONE }
    private val send = control("送信") { acceptText() }.apply { visibility=GONE }
    private val expand = control("展開") { expanded = !expanded; applyExpanded() }.apply { if(systemFloating) visibility=GONE }
    private val end = control("×") { dismiss() }.apply { contentDescription="Og を閉じる" }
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
    init {
        setBackgroundColor(Color.TRANSPARENT)
        clipChildren=false
        addView(motion, LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        val scroll = ScrollView(context).apply { isFillViewport=false; clipToPadding=false; isVerticalScrollBarEnabled=false }
        panel.addView(heading,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(4) }); heading.gravity=Gravity.CENTER
        panel.addView(status,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
        panel.addView(response,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
        panel.addView(editor,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
        listOf(mic,keyboard,send,speak,expand,end).forEach { buttons.addView(it,LinearLayout.LayoutParams(0,dp(44),1f).apply { marginStart=dp(2); marginEnd=dp(2) }) }
        panel.addView(buttons,LinearLayout.LayoutParams(-1,-2))
        scroll.addView(panel,FrameLayout.LayoutParams(-1,-2))
        addView(scroll,LayoutParams(-1,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { leftMargin=dp(12); rightMargin=dp(12) })
        scroll.addOnLayoutChangeListener { v,_,_,_,_,_,_,_,_ -> motion.panelBounds(RectF(v.left.toFloat(),v.top.toFloat(),v.right.toFloat(),v.bottom.toFloat())) }
        panel.background=glass(28,if(systemFloating) 0xb8202028.toInt() else 0xc917171f.toInt())
        if(lab) setupLab()
        setOnApplyWindowInsetsListener { _,insets ->
            val bars=insets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            safe=Rect(bars.left,bars.top,bars.right,bars.bottom); imeBottom=insets.getInsets(WindowInsets.Type.ime()).bottom
            motion.geometry(insets); updateLayout(); insets
        }
        addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> updateLayout() }
    }
    private fun dp(value: Int) = (value*resources.displayMetrics.density+.5f).toInt()
    private fun text(value: String, size: Int, bold:Boolean) = TextView(context).apply { text=value; textSize=size.toFloat(); setTextColor(Color.WHITE); if(bold) typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL); includeFontPadding=false }
    private fun glass(radius: Int, color: Int) = GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(color,Color.argb(Color.alpha(color),10,10,16))).apply { cornerRadius=dp(radius).toFloat(); setStroke(dp(1),0x3fffffff) }
    private fun control(label: String, action: () -> Unit) = text(label,12,true).apply { gravity=Gravity.CENTER; isClickable=true; isFocusable=true; background=glass(20,0x663c3c4b); setOnClickListener { if(activeSettings.haptics) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); action() } }
    private fun updateLayout() {
        val scroll=getChildAt(1) as ScrollView
        val lp=scroll.layoutParams as LayoutParams
        val top=safe.top+dp(if(current in setOf(OgState.INVOKING,OgState.LISTENING,OgState.RECORDING,OgState.THINKING,OgState.TRANSCRIBING,OgState.MINIMIZING)) 114 else 18)
        val compact=systemFloating && current in setOf(OgState.INVOKING,OgState.LISTENING,OgState.RECORDING,OgState.THINKING,OgState.TRANSCRIBING,OgState.MINIMIZING)
        val widthLimit=min(dp(if(compact) 252 else 500),max(dp(120),width-safe.left-safe.right-dp(24)))
        val hLimit=max(dp(84),height-top-max(safe.bottom,imeBottom)-dp(if(lab) 210 else 16))
        val h=if(height>0 && (expanded || panel.measuredHeight>hLimit)) hLimit else -2
        if(lp.topMargin!=top||lp.width!=widthLimit||lp.height!=h) {
            lp.topMargin=top; lp.width=widthLimit; lp.height=h; scroll.layoutParams=lp
        }
        labPanel?.let { v -> val p=v.layoutParams as LayoutParams; if(p.bottomMargin!=safe.bottom+dp(10)){p.bottomMargin=safe.bottom+dp(10); v.layoutParams=p} }
    }
    fun touchableRegion(): Region {
        val r=Region()
        val v=getChildAt(1)
        if(alive && v.visibility==VISIBLE && v.width>0) r.union(Rect(v.left,v.top,v.right,v.bottom))
        return r
    }
    fun open(autoListen: Boolean = false) {
        if(alive && current!=OgState.DISMISSING) return
        handler.removeCallbacksAndMessages(null)
        activeSettings=settingsStore.load(); motion.settings=activeSettings
        pendingAutoListen=systemFloating && autoListen && activeSettings.autoListenOnInvoke && SpeechEngine.hasPermission(context)
        alive=true; visibility=VISIBLE; panel.visibility=VISIBLE; panel.alpha=0f; panel.translationY=-dp(8).toFloat()
        response.visibility=GONE; editor.visibility=GONE; editor.text.clear(); send.visibility=GONE; speak.visibility=GONE; keyboard.visibility=VISIBLE; expand.text="展開"; if(systemFloating) expand.visibility=GONE; lastResponse=""; expanded=false
        status.text=if(lab) "Motion Lab / 明示的なテストモード" else "音声またはテキストで入力"
        state(OgState.INVOKING)
        panel.animate().alpha(1f).translationY(0f).setDuration(if(activeSettings.reduceMotion)0L else 260L).start()
        handler.postDelayed({ if(alive && current==OgState.INVOKING) { state(OgState.LISTENING); maybeStartAutoListen() } },if(activeSettings.reduceMotion)0L else 380L)
        requestApplyInsets()
    }
    private fun state(next: OgState) { current=next; motion.state(next); updateLayout() }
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
        state(OgState.TYPING); status.text="テキスト入力 / AI推論未接続"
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
        lastResponse=value; response.text=value; response.visibility=VISIBLE; speak.visibility=VISIBLE; expand.visibility=VISIBLE; status.text="$label\nPhase 01：AIによる回答ではありません"; state(OgState.FOLLOW_UP)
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
        recognizer=r; listening=true; mic.text="停止"; response.visibility=GONE; speak.visibility=GONE
        status.text=if(SpeechEngine.localAvailable(context))"端末内音声認識を開始" else "システム音声認識を開始（通信の可能性あり）"
        state(OgState.RECORDING)
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { if(alive && recognizer===r) status.text="聞いています…" }
            override fun onBeginningOfSpeech() { if(alive && recognizer===r) state(OgState.RECORDING) }
            override fun onRmsChanged(rmsdB: Float) { if(alive && recognizer===r) motion.amplitude(((rmsdB+2f)/12f).coerceIn(0f,1f)) }
            override fun onBufferReceived(buffer: ByteArray?)=Unit
            override fun onEndOfSpeech() { if(alive && recognizer===r){ motion.amplitude(0f); status.text="認識中…"; state(OgState.TRANSCRIBING) } }
            override fun onPartialResults(partialResults: Bundle?) { if(alive && recognizer===r) { val t=SpeechEngine.text(partialResults); if(t.isNotBlank()) status.text=t } }
            override fun onResults(results: Bundle?) { if(alive && recognizer===r) { val t=SpeechEngine.text(results); stopSpeech(); if(t.isBlank()) error("音声を認識できませんでした。") else showResult(t,"音声認識結果") } }
            override fun onError(error: Int) { if(alive && recognizer===r){ stopSpeech(); this@AssistantSurface.error("音声認識エラー ($error)。再試行またはテキスト入力を使用してください。") } }
            override fun onEvent(eventType: Int, params: Bundle?)=Unit
        })
        runCatching { r.startListening(SpeechEngine.intent()) }.onFailure { stopSpeech(); error("音声認識を開始できませんでした。") }
    }
    private fun stopSpeech() { val r=recognizer; recognizer=null; listening=false; motion.amplitude(0f); mic.text="音声"; runCatching { r?.cancel(); r?.destroy() } }
    private fun error(message: String) { status.text=message; response.visibility=GONE; speak.visibility=GONE; state(OgState.ERROR) }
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
        if(!alive)return
        stopSpeech(); tts?.stop(); hideKeyboard(); state(OgState.DISMISSING)
        panel.animate().alpha(0f).setDuration(if(activeSettings.reduceMotion)0L else 220L).start()
        handler.postDelayed({ shutdown(); close() },if(activeSettings.reduceMotion)0L else 340L)
    }
    fun shutdown() {
        alive=false; pendingAutoListen=false; handler.removeCallbacksAndMessages(null); panel.animate().cancel(); stopSpeech(); tts?.stop(); tts?.shutdown(); tts=null; ttsReady=false; motion.halt(); visibility=GONE
    }
    override fun onDetachedFromWindow() { shutdown(); super.onDetachedFromWindow() }
    private fun setupLab() {
        val holder=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)); background=glass(20,0xee15151e.toInt()) }
        holder.addView(diagnostic); motion.onDiagnostics={diagnostic.text=it}
        val states=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL }
        listOf("起動" to OgState.INVOKING,"音声" to OgState.RECORDING,"思考" to OgState.THINKING,"回答" to OgState.STREAMING,"成功" to OgState.SUCCESS,"エラー" to OgState.ERROR).forEach { (label,s) ->
            states.addView(control(label){ stopSpeech(); response.visibility=if(s==OgState.STREAMING)VISIBLE else GONE; response.text="Motion Lab：回答形状を検証するテスト表示です。"; status.text="テスト状態：${s.name}"; state(s); if(s==OgState.INVOKING)handler.postDelayed({if(alive&&current==s)state(OgState.LISTENING)},400L) },LinearLayout.LayoutParams(0,dp(40),1f))
        }
        holder.addView(states)
        holder.addView(text("人工RMS（Motion Lab専用）",12,false))
        holder.addView(SeekBar(context).apply { max=100; progress=0; setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onStartTrackingTouch(seekBar:SeekBar?) { stopSpeech(); state(OgState.RECORDING) }; override fun onStopTrackingTouch(seekBar:SeekBar?)=Unit; override fun onProgressChanged(seekBar:SeekBar?,progress:Int,fromUser:Boolean){if(fromUser)motion.amplitude(progress/100f)} }) })
        val modes=LinearLayout(context).apply { orientation=LinearLayout.HORIZONTAL }
        MotionStyle.entries.forEach { style -> modes.addView(control(style.name){ activeSettings=activeSettings.copy(style=style); motion.settings=activeSettings; status.text="Motion Lab：${style.name}" },LinearLayout.LayoutParams(0,dp(38),1f)) }
        holder.addView(modes); labPanel=holder
        addView(holder,LayoutParams(-1,-2,Gravity.BOTTOM).apply { leftMargin=dp(12); rightMargin=dp(12); bottomMargin=dp(12) })
    }
}

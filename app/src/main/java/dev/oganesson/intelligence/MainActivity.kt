package dev.oganesson.intelligence

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.ModelDownloadListener
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop

class MainActivity : ComponentActivity() {
    private var refresh by mutableIntStateOf(0)
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }
    private val homeRoleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }
    private lateinit var prefs: MotionPreferences
    private var modelRecognizer:SpeechRecognizer?=null
    private var modelStatus by mutableStateOf("未確認")
    private var modelBusy by mutableStateOf(false)
    private fun releaseModelRecognizer(){
        val r=modelRecognizer;modelRecognizer=null;runCatching{r?.destroy()};modelBusy=false
    }
    private fun inspectSpeechModel(download:Boolean){
        if(modelBusy)return
        releaseModelRecognizer()
        val r=SpeechEngine.createLocal(this)
        if(r==null){modelStatus="端末内認識サービスが未対応です。システム認識を選択できます。";return}
        modelRecognizer=r;modelBusy=true
        val language=SpeechEngine.language()
        val request=SpeechEngine.intent(language)
        modelStatus="音声モデル ($language) を確認中…"
        fun finish(message:String){if(modelRecognizer===r){modelStatus=message;releaseModelRecognizer()}}
        fun requestDownload(){
            if(modelRecognizer!==r)return
            modelStatus="音声モデルを取得中…"
            runCatching{
                if(Build.VERSION.SDK_INT>=34){
                    r.triggerModelDownload(request,mainExecutor,object:ModelDownloadListener{
                        override fun onSuccess(){finish("音声モデル取得済み。Ogで音声入力を再試行してください。")}
                        override fun onProgress(completedPercent:Int){if(modelRecognizer===r)modelStatus="音声モデル取得中：$completedPercent%"}
                        override fun onScheduled(){finish("ダウンロード予約済み。完了後に状態を再確認してください。")}
                        override fun onError(error:Int){
                            if(error==SpeechRecognizer.ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS){
                                runCatching{r.triggerModelDownload(request)}.onSuccess{finish("取得要求を送信しました。状態を再確認してください。")}.onFailure{finish("モデル取得に失敗しました ($error)。")}
                            }else finish("モデル取得に失敗しました ($error)。認識サービスの設定を確認してください。")
                        }
                    })
                }else{
                    r.triggerModelDownload(request)
                    // Keep the binder alive briefly to dispatch the download request.
                    Handler(Looper.getMainLooper()).postDelayed({finish("取得要求を送信しました。状態を再確認してください。")},1200L)
                }
            }.onFailure{finish("モデル取得を開始できません。システム音声認識設定を確認してください。")}
        }
        runCatching{
            r.checkRecognitionSupport(request,mainExecutor,object:RecognitionSupportCallback{
                override fun onSupportResult(support:RecognitionSupport){
                    if(modelRecognizer!==r)return
                    if(SpeechEngine.installedLanguage(support.installedOnDeviceLanguages,language)!=null){
                        finish("端末内音声モデル ($language) 取得済み");return
                    }
                    if(download)requestDownload()
                    else if(SpeechEngine.installedLanguage(support.pendingOnDeviceLanguages,language)!=null)finish("音声モデル取得待ち")
                    else finish("端末内音声モデル未取得。モデル取得を実行してください。")
                }
                override fun onError(error:Int){if(modelRecognizer===r){if(download)requestDownload()else finish("モデル状態を確認できません ($error)。取得を試すかシステム認識を使用してください。")}}
            })
        }.onFailure{if(download)requestDownload()else finish("音声モデル状態を確認できません。")}
        Handler(Looper.getMainLooper()).postDelayed({if(modelRecognizer===r&&modelStatus.contains("確認中")){if(download)requestDownload()else finish("モデル状態の確認がタイムアウトしました。")}},3000L)
        Handler(Looper.getMainLooper()).postDelayed({if(modelRecognizer===r)finish("モデル取得を要求しました。完了後に再確認してください。")},120000L)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        prefs=MotionPreferences(this)
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(primary=OgPalette.Label,onPrimary=OgPalette.Base,background=OgPalette.Base,onBackground=OgPalette.Label,surface=OgPalette.Elevated,onSurface=OgPalette.Label,surfaceVariant=OgPalette.Tertiary,onSurfaceVariant=OgPalette.Secondary,outline=OgPalette.Separator,secondary=OgPalette.Secondary)) {
                SettingsScreen()
            }
        }
        inspectSpeechModel(false)
    }
    override fun onDestroy(){releaseModelRecognizer();super.onDestroy()}
    override fun onResume() { super.onResume(); refresh++ }
    private fun isAssistant():Boolean = runCatching { getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT) }.getOrDefault(false)
    private fun requestAssistant() {
        val manager=getSystemService(RoleManager::class.java)
        if(manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT) && !isAssistant()) {
            runCatching { roleLauncher.launch(manager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)) }.onFailure { openAssistantSettings() }
        } else openAssistantSettings()
    }
    private fun openAssistantSettings() { runCatching { startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }.onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) } }
    private fun preview(lab:Boolean) { startActivity(Intent(this,PreviewActivity::class.java).putExtra("lab",lab)) }
    private fun requestHomeRole(){
        val manager=getSystemService(RoleManager::class.java)
        if(!HomeRole.isSelected(this)&&manager.isRoleAvailable(RoleManager.ROLE_HOME)){
            runCatching{homeRoleLauncher.launch(manager.createRequestRoleIntent(RoleManager.ROLE_HOME))}.onFailure{HomeRole.settings(this)}
        }else HomeRole.settings(this)
    }
    private fun launchOverHome() {
        if(HomeRole.isSelected(this)){LauncherActivity.openFromSettings(this@MainActivity,true);return}
        if(!AssistantVoiceService.isReady(this)) {
            Toast.makeText(this,"Oganessonを標準デジタルアシスタントに設定してください。",Toast.LENGTH_LONG).show()
            requestAssistant()
            return
        }
        val app=applicationContext
        val home=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if(runCatching { startActivity(home) }.isFailure) {
            Toast.makeText(this,"ホーム画面を起動できません。システムのアシスタント操作を使用してください。",Toast.LENGTH_LONG).show()
            return
        }
        Handler(Looper.getMainLooper()).postDelayed({
            if(!AssistantVoiceService.requestSession(app)) Toast.makeText(app,"アシスタントを起動できませんでした。端末の設定を確認してください。",Toast.LENGTH_LONG).show()
        },400L)
    }
    @Composable private fun SettingsScreen() {
        var config by remember { mutableStateOf(prefs.load()) }
        val update: (MotionSettings)->Unit = {
            val changed=config.assistGlassSnapshot!=it.assistGlassSnapshot
            config=it;prefs.save(it)
            if(changed)AssistantVoiceService.refreshGlassConsent(this)
        }
        var showSnapshotConsent by remember { mutableStateOf(false) }
        var launchAfterConsent by remember { mutableStateOf(false) }
        val tick=refresh
        val backdropStatus=remember(tick){AssistBackdropDiagnostics.get(this)}
        val homeSelected=remember(tick){HomeRole.isSelected(this)}
        val homeOptics=remember(tick){HomeOpticsStatus.label(this)}
        val assistant=remember(tick) { isAssistant() }
        val voiceSelected=remember(tick) { AssistantVoiceService.isSelected(this) }
        val mic=remember(tick) { SpeechEngine.hasPermission(this) }
        val local=remember(tick) { SpeechEngine.localAvailable(this) }
        val muted=OgPalette.Secondary
        val reduced=config.reduceMotion||config.powerSaving
        val backdrop=rememberLayerBackdrop { drawRect(Color.Black);drawContent() }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().layerBackdrop(backdrop).background(Color.Black).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal=24.dp,vertical=16.dp)) {
            Spacer(Modifier.height(20.dp))
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
                Canvas(Modifier.size(98.dp)) {
                    val c=center; val b=Brush.linearGradient(listOf(OgPalette.Label,OgPalette.Gray,OgPalette.Label))
                    for(angle in listOf(0f,60f,120f)) rotate(angle,c) { drawOval(b,topLeft=Offset(c.x-size.width*.42f,c.y-size.height*.16f),size=androidx.compose.ui.geometry.Size(size.width*.84f,size.height*.32f),style=Stroke(2.2.dp.toPx())) }
                    drawCircle(Color.White,4.dp.toPx())
                }
            }
            Text("Oganesson",fontSize=32.sp,fontWeight=FontWeight.Medium,letterSpacing=(-.9f).sp,modifier=Modifier.align(Alignment.CenterHorizontally))
            Text("I N T E L L I G E N C E",fontSize=12.sp,color=muted,modifier=Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(10.dp))
            Text("Motion & Interface  ·  0.2.0 alpha12",fontSize=12.sp,color=muted,modifier=Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(26.dp))
            Text("下部の操作バーからホーム画面でOgを起動、またはMotion Labで動作を確認できます。",fontSize=13.sp,color=muted,lineHeight=20.sp)
            Text("標準アシスタントとして設定した後は、端末のアシスタント起動ジェスチャーや対応する電源ボタン操作で、ほかのアプリ上でもOgを呼び出せます。",fontSize=13.sp,color=muted,lineHeight=20.sp)
            Section("Oganesson Home")
            SettingAction("標準ホーム",if(homeSelected)"Oganesson Homeが選択済み" else "Androidの標準ホームに登録できます",if(homeSelected)"変更" else "登録"){requestHomeRole()}
            TextButton(onClick={LauncherActivity.openFromSettings(this@MainActivity)}){Text("ホームを開く・プレビュー")}
            TextButton(onClick={LauncherActivity.openFromSettings(this@MainActivity,true)}){Text("Oganesson HomeでOgを起動")}
            Text("ホーム光学描画："+homeOptics,fontSize=13.sp,color=muted,lineHeight=20.sp)
            Text("自分のホームの壁紙とアイコンを光学エンジンに直接渡します。自分のウィンドウだけを描画するため、画面コンテキスト取得の許可は不要です。",fontSize=12.sp,color=muted,lineHeight=18.sp)
            Section("システム統合")
            SettingAction("標準アシスタント",if(voiceSelected)"システム音声サービス選択済み" else if(assistant)"登録済み / 音声サービス未選択" else "未登録",if(assistant)"設定" else "登録") { requestAssistant() }
            SettingSwitch("呼び出し時に音声入力","標準アシスタントの呼び出し時だけ、許可済みのマイクを自動で使用します。非表示時は収音しません。",config.autoListenOnInvoke,reduced=reduced){update(config.copy(autoListenOnInvoke=it))}
            SettingAction("マイク",if(mic)"許可済み" else "未許可",if(mic)"設定" else "許可") { if(mic) startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:$packageName"))) else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
            Text("端末内認識サービス：${if(local)"検出済み" else "未検出"}",fontSize=13.sp,color=muted,modifier=Modifier.padding(vertical=8.dp))
            Text(modelStatus,fontSize=13.sp,color=muted,lineHeight=20.sp)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                TextButton(onClick={inspectSpeechModel(false)},enabled=!modelBusy){Text("状態を確認")}
                TextButton(onClick={inspectSpeechModel(true)},enabled=!modelBusy){Text("音声モデル取得")}
            }
            Text("未取得の場合もマイクの音量反応を確認できます。文字起こしには音声モデル、または通信を許可したシステム認識が必要です。",fontSize=12.sp,color=muted,lineHeight=18.sp)
            SettingSwitch("端末内音声認識のみ", "OFFにすると端末のシステム音声認識を使用する場合があり、音声が外部へ送信されることがあります。",config.localSpeechOnly,reduced=reduced) {update(config.copy(localSpeechOnly=it))}
            Section("Liquid Prism")
            SettingSwitch("ホーム・他アプリの背景屈折","Androidの仕様上、画面画像と画面コンテキストの両方の要求が必要です。画像だけを端末内の光学描画に使用します。コンテキストは読み取らず破棄します。",config.assistGlassSnapshot,reduced=reduced){
                if(it){launchAfterConsent=false;showSnapshotConsent=true}
                else update(config.copy(assistGlassSnapshot=false))
            }
            Text("前回の背景取得："+AssistBackdropDiagnostics.label(backdropStatus),fontSize=13.sp,color=muted,lineHeight=20.sp)
            Text("OSから画像が届かない場合は内蔵光学表現に切り替わります。Androidのアシスタント設定に「画面のテキスト」や「スクリーンショット」の項目があれば、両方を許可してください。保護画面は取得できません。",fontSize=12.sp,color=muted,lineHeight=18.sp)
            TextButton(onClick={openAssistantSettings()}){Text("Androidのアシスタント設定")}
            Text("カメラ付近の黒いプリズムをタップで音声入力、長押しで文字入力。戻る操作で閉じます。",fontSize=13.sp,color=muted,lineHeight=20.sp)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                MotionStyle.entries.forEach { mode ->
                    FilterChip(selected=config.style==mode,onClick={update(config.copy(style=mode))},label={Text(when(mode){MotionStyle.ORB->"Prism";MotionStyle.FUSION->"Soft";MotionStyle.EDGE->"Edge"},fontSize=12.sp)},modifier=Modifier.weight(1f))
                }
            }
            Text("インカメラ位置は自動検出します。位置情報が端末から取得できない場合のみ、下の微調整を使用してください。負の上下値は上方向です。",fontSize=12.sp,color=muted,lineHeight=18.sp)
            CameraOffsetSlider("カメラ位置・左右",config.cameraOffsetX,-40f..40f,reduced=reduced){update(config.copy(cameraOffsetX=it))}
            CameraOffsetSlider("カメラ位置・上下",config.cameraOffsetY,-28f..40f,reduced=reduced){update(config.copy(cameraOffsetY=it))}
            TextButton(onClick={update(config.copy(cameraOffsetX=0f,cameraOffsetY=0f))}){Text("カメラ位置を自動に戻す")}
            SettingSlider("内部プリズム光",config.strength,0f..1f,reduced=reduced) { update(config.copy(strength=it)) }
            SettingSlider("影の広がり",config.spread,0f..1f,reduced=reduced) { update(config.copy(spread=it)) }
            SettingSlider("アニメーション速度",config.speed,.5f..2f,reduced=reduced) { update(config.copy(speed=it)) }
            SettingSlider("音声への反応",config.audioResponse,0f..2f,reduced=reduced) { update(config.copy(audioResponse=it)) }
            SettingSlider("ガラス表現",config.glass,0f..1f,reduced=reduced) { update(config.copy(glass=it)) }
            SettingSwitch("動きを減らす","形状変化と音声による動きを軽減",config.reduceMotion,reduced=reduced){update(config.copy(reduceMotion=it))}
            SettingSwitch("省電力モード","描画頻度を約30fpsに制限",config.powerSaving,reduced=reduced){update(config.copy(powerSaving=it))}
            SettingSwitch("ハプティクス","操作に端末標準の振動を使用",config.haptics,reduced=reduced){update(config.copy(haptics=it))}
            TextButton(onClick={update(MotionSettings(assistGlassSnapshot=config.assistGlassSnapshot))}){Text("モーション設定を初期化")}
            Section("端末・プライバシー")
            Text("Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}\n${Build.MANUFACTURER} ${Build.MODEL}\nアプリ：0.2.0-alpha12",fontSize=14.sp,color=muted,lineHeight=22.sp)
            Spacer(Modifier.height(12.dp))
            Text("Phase 01ではAI推論は未接続です。音声認識結果・入力文字・読み上げを使用してUIを検証します。マイクは音声ボタンを押したとき、または自動音声入力を有効にしてアシスタントを呼び出したときだけ起動します。画面録画は行いません。背景屈折への明示的な同意がある場合のみ、Androidに画面画像とコンテキストを要求します。画像は描画だけに使用して終了時に破棄し、コンテキストは使用しません。",fontSize=13.sp,color=muted,lineHeight=21.sp)
            Spacer(Modifier.height(108.dp))
        }
        GlassActionDock(backdrop=backdrop,onLaunch={
            if(homeSelected||config.assistGlassSnapshot)launchOverHome()else {launchAfterConsent=true;showSnapshotConsent=true}
        },onLab={preview(true)},
            reduced=config.reduceMotion||config.powerSaving,
            modifier=Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal=20.dp,vertical=12.dp).fillMaxWidth())
        }
        if(showSnapshotConsent)AlertDialog(
            onDismissRequest={showSnapshotConsent=false},
            title={Text("背景を屈折させる")},
            text={Text("Androidの画面画像取得には、画面コンテキスト（画面のテキストやUI構造）の要求も必要です。許可するとOSから両方が届く場合があります。Oganessonは画像1枚だけを屈折描画に使い、コンテキストは読み取らず破棄します。保存・送信・連続録画は行いません。設定でいつでも無効にできます。")},
            confirmButton={TextButton(onClick={
                showSnapshotConsent=false;update(config.copy(assistGlassSnapshot=true))
                if(launchAfterConsent)launchOverHome()
            }){Text(if(launchAfterConsent)"許可して起動" else "許可する")}},
            dismissButton={TextButton(onClick={
                showSnapshotConsent=false
                if(launchAfterConsent)launchOverHome()
            }){Text(if(launchAfterConsent)"画像なしで起動" else "キャンセル")}}
        )
    }
    @Composable private fun Section(name:String) { Spacer(Modifier.height(25.dp)); Text(name,color=OgPalette.Secondary,fontSize=12.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(bottom=10.dp)); HorizontalDivider(color=OgPalette.Separator) }
    @Composable private fun SettingAction(label:String,desc:String,action:String,onClick:()->Unit) {
        Row(Modifier.fillMaxWidth().padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){ Column(Modifier.weight(1f)){Text(label,fontSize=16.sp);Text(desc,fontSize=12.sp,color=OgPalette.Secondary)};TextButton(onClick=onClick){Text(action)} }; HorizontalDivider(color=OgPalette.Separator)
    }
    @Composable private fun SettingSwitch(label:String,desc:String,checked:Boolean,reduced:Boolean,onChange:(Boolean)->Unit){
        Row(Modifier.fillMaxWidth().padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f).padding(end=10.dp)){Text(label,fontSize=16.sp);Text(desc,fontSize=12.sp,color=OgPalette.Secondary,lineHeight=18.sp)};OgLiquidToggle(checked,onChange,reduced=reduced)};HorizontalDivider(color=OgPalette.Separator)
    }
    @Composable private fun CameraOffsetSlider(label:String,value:Float,range:ClosedFloatingPointRange<Float>,reduced:Boolean,change:(Float)->Unit){
        Row(Modifier.fillMaxWidth().padding(top=12.dp)){Text(label,fontSize=15.sp,modifier=Modifier.weight(1f));Text("${value.toInt()} dp",fontSize=13.sp,color=OgPalette.Secondary)};OgLiquidSlider(value=value,onValueChange={change(kotlin.math.round(it))},valueRange=range,reduced=reduced)
    }
    @Composable private fun SettingSlider(label:String,value:Float,range:ClosedFloatingPointRange<Float>,reduced:Boolean,change:(Float)->Unit){
        Row(Modifier.fillMaxWidth().padding(top=12.dp)){Text(label,fontSize=15.sp,modifier=Modifier.weight(1f));Text("${(value*100).toInt()}%",fontSize=13.sp,color=OgPalette.Secondary)};OgLiquidSlider(value=value,onValueChange=change,valueRange=range,reduced=reduced)
    }
}

class PreviewActivity : ComponentActivity() {
    private var surface: AssistantSurface?=null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EdgeToEdgeAssistantWindow.apply(window)
        window.statusBarColor=android.graphics.Color.TRANSPARENT
        window.navigationBarColor=android.graphics.Color.TRANSPARENT
        window.decorView.setBackgroundColor(android.graphics.Color.BLACK)
        surface=AssistantSurface(this,intent.getBooleanExtra("lab",false)){finish()}.also {setContentView(it);it.open()}
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){
            override fun handleOnBackPressed(){
                val current=surface
                if(current!=null)current.dismiss() else finish()
            }
        })
    }
    override fun onStop(){surface?.shutdown();super.onStop(); if(!isChangingConfigurations)finish()}
    override fun onDestroy(){surface?.shutdown();surface=null;super.onDestroy()}
}

// Compatibility path for devices that invoke an ACTION_ASSIST activity instead of
// VoiceInteractionSession. This is translucent, not a privileged system overlay.
class AssistEntryActivity : ComponentActivity() {
    private var surface: AssistantSurface?=null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(AssistantVoiceService.requestSession(this,manualMic=true)) { finish(); return }
        AssistBackdropDiagnostics.set(this,AssistBackdropStatus.ACTIVITY_FALLBACK)
        EdgeToEdgeAssistantWindow.apply(window)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        window.decorView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0f)
        window.statusBarColor=android.graphics.Color.TRANSPARENT
        window.navigationBarColor=android.graphics.Color.TRANSPARENT
        surface=AssistantSurface(this,false,systemFloating=true){finish()}.also {setContentView(it);it.open(autoListen=false)}
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){
            override fun handleOnBackPressed(){
                val current=surface
                if(current!=null)current.dismiss() else finish()
            }
        })
    }
    override fun onStop(){surface?.shutdown();super.onStop();if(!isChangingConfigurations)finish()}
    override fun onDestroy(){surface?.shutdown();surface=null;super.onDestroy()}
}

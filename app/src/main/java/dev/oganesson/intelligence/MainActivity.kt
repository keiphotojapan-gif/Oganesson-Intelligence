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
    private lateinit var prefs: MotionPreferences
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        prefs=MotionPreferences(this)
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xfff2f2f4),background=Color.Black,surface=Color(0xff101014),onSurface=Color.White)) {
                SettingsScreen()
            }
        }
    }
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
    private fun launchOverHome() {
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
        val update: (MotionSettings)->Unit = { config=it; prefs.save(it) }
        val tick=refresh
        val assistant=remember(tick) { isAssistant() }
        val voiceSelected=remember(tick) { AssistantVoiceService.isSelected(this) }
        val mic=remember(tick) { SpeechEngine.hasPermission(this) }
        val local=remember(tick) { SpeechEngine.localAvailable(this) }
        val muted=Color(0xffa1a1aa)
        val reduced=config.reduceMotion||config.powerSaving
        val backdrop=rememberLayerBackdrop { drawRect(Color.Black);drawContent() }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().layerBackdrop(backdrop).background(Color.Black).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal=24.dp,vertical=16.dp)) {
            Spacer(Modifier.height(20.dp))
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
                Canvas(Modifier.size(98.dp)) {
                    val c=center; val b=Brush.linearGradient(listOf(Color(0xff64d9ff),Color(0xffa476ff),Color(0xffff85aa),Color(0xffffb47b)))
                    for(angle in listOf(0f,60f,120f)) rotate(angle,c) { drawOval(b,topLeft=Offset(c.x-size.width*.42f,c.y-size.height*.16f),size=androidx.compose.ui.geometry.Size(size.width*.84f,size.height*.32f),style=Stroke(2.2.dp.toPx())) }
                    drawCircle(Color.White,4.dp.toPx())
                }
            }
            Text("Oganesson",fontSize=32.sp,fontWeight=FontWeight.Medium,letterSpacing=(-.9f).sp,modifier=Modifier.align(Alignment.CenterHorizontally))
            Text("I N T E L L I G E N C E",fontSize=12.sp,color=muted,modifier=Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(10.dp))
            Text("Motion & Interface  ·  0.1.5 alpha06",fontSize=12.sp,color=muted,modifier=Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(26.dp))
            Text("下部の操作バーからホーム画面でOgを起動、またはMotion Labで動作を確認できます。",fontSize=13.sp,color=muted,lineHeight=20.sp)
            Text("標準アシスタントとして設定した後は、端末のアシスタント起動ジェスチャーや対応する電源ボタン操作で、ほかのアプリ上でもOgを呼び出せます。",fontSize=13.sp,color=muted,lineHeight=20.sp)
            Section("システム統合")
            SettingAction("標準アシスタント",if(voiceSelected)"システム音声サービス選択済み" else if(assistant)"登録済み / 音声サービス未選択" else "未登録",if(assistant)"設定" else "登録") { requestAssistant() }
            SettingSwitch("呼び出し時に音声入力","標準アシスタントの呼び出し時だけ、許可済みのマイクを自動で使用します。非表示時は収音しません。",config.autoListenOnInvoke,reduced=reduced){update(config.copy(autoListenOnInvoke=it))}
            SettingAction("マイク",if(mic)"許可済み" else "未許可",if(mic)"設定" else "許可") { if(mic) startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:$packageName"))) else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
            Text("端末内音声認識：${if(local)"利用可能" else "未対応またはモデル未導入"}",fontSize=13.sp,color=muted,modifier=Modifier.padding(vertical=8.dp))
            SettingSwitch("端末内音声認識のみ", "OFFにすると端末のシステム音声認識を使用する場合があり、音声が外部へ送信されることがあります。",config.localSpeechOnly,reduced=reduced) {update(config.copy(localSpeechOnly=it))}
            Section("Liquid Prism")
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
            TextButton(onClick={update(MotionSettings())}){Text("モーション設定を初期化")}
            Section("端末・プライバシー")
            Text("Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}\n${Build.MANUFACTURER} ${Build.MODEL}\nアプリ：0.1.5-alpha06",fontSize=14.sp,color=muted,lineHeight=22.sp)
            Spacer(Modifier.height(12.dp))
            Text("Phase 01ではAI推論は未接続です。音声認識結果・入力文字・読み上げを使用してUIを検証します。マイクは音声ボタンを押したとき、または自動音声入力を有効にしてアシスタントを呼び出したときだけ起動します。画面録画や他アプリの内容取得は行いません。",fontSize=13.sp,color=muted,lineHeight=21.sp)
            Spacer(Modifier.height(108.dp))
        }
        GlassActionDock(backdrop=backdrop,onLaunch={launchOverHome()},onLab={preview(true)},
            reduced=config.reduceMotion||config.powerSaving,
            modifier=Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal=20.dp,vertical=12.dp).fillMaxWidth())
        }
    }
    @Composable private fun Section(name:String) { Spacer(Modifier.height(25.dp)); Text(name,color=Color(0xffa1a1aa),fontSize=12.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(bottom=10.dp)); HorizontalDivider(color=Color(0xff27272d)) }
    @Composable private fun SettingAction(label:String,desc:String,action:String,onClick:()->Unit) {
        Row(Modifier.fillMaxWidth().padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){ Column(Modifier.weight(1f)){Text(label,fontSize=16.sp);Text(desc,fontSize=12.sp,color=Color(0xffa1a1aa))};TextButton(onClick=onClick){Text(action)} }; HorizontalDivider(color=Color(0xff27272d))
    }
    @Composable private fun SettingSwitch(label:String,desc:String,checked:Boolean,reduced:Boolean,onChange:(Boolean)->Unit){
        Row(Modifier.fillMaxWidth().padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f).padding(end=10.dp)){Text(label,fontSize=16.sp);Text(desc,fontSize=12.sp,color=Color(0xffa1a1aa),lineHeight=18.sp)};OgLiquidToggle(checked,onChange,reduced=reduced)};HorizontalDivider(color=Color(0xff27272d))
    }
    @Composable private fun CameraOffsetSlider(label:String,value:Float,range:ClosedFloatingPointRange<Float>,reduced:Boolean,change:(Float)->Unit){
        Row(Modifier.fillMaxWidth().padding(top=12.dp)){Text(label,fontSize=15.sp,modifier=Modifier.weight(1f));Text("${value.toInt()} dp",fontSize=13.sp,color=Color(0xffa1a1aa))};OgLiquidSlider(value=value,onValueChange={change(kotlin.math.round(it))},valueRange=range,reduced=reduced)
    }
    @Composable private fun SettingSlider(label:String,value:Float,range:ClosedFloatingPointRange<Float>,reduced:Boolean,change:(Float)->Unit){
        Row(Modifier.fillMaxWidth().padding(top=12.dp)){Text(label,fontSize=15.sp,modifier=Modifier.weight(1f));Text("${(value*100).toInt()}%",fontSize=13.sp,color=Color(0xffa1a1aa))};OgLiquidSlider(value=value,onValueChange=change,valueRange=range,reduced=reduced)
    }
}

class PreviewActivity : ComponentActivity() {
    private var surface: AssistantSurface?=null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EdgeToEdgeAssistantWindow.apply(window)
        window.statusBarColor=android.graphics.Color.TRANSPARENT
        window.navigationBarColor=android.graphics.Color.TRANSPARENT
        window.decorView.setBackgroundColor(0xff08080e.toInt())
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

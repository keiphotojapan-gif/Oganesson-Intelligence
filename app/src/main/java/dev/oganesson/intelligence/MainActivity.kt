package dev.oganesson.intelligence

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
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

class MainActivity : ComponentActivity() {
    private var refresh by mutableIntStateOf(0)
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }
    private lateinit var prefs: MotionPreferences
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        prefs=MotionPreferences(this)
        if(intent?.action==Intent.ACTION_ASSIST) {
            startActivity(Intent(this,PreviewActivity::class.java)); finish(); return
        }
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xffb5a0ff),background=Color.Black,surface=Color(0xff101014),onSurface=Color.White)) {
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
    @Composable private fun SettingsScreen() {
        var config by remember { mutableStateOf(prefs.load()) }
        val update: (MotionSettings)->Unit = { config=it; prefs.save(it) }
        val tick=refresh
        val assistant=remember(tick) { isAssistant() }
        val mic=remember(tick) { SpeechEngine.hasPermission(this) }
        val local=remember(tick) { SpeechEngine.localAvailable(this) }
        val muted=Color(0xffa1a1aa)
        Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal=24.dp,vertical=16.dp)) {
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
            Text("Motion & Interface  ·  0.1.0 alpha01",fontSize=12.sp,color=muted,modifier=Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(26.dp))
            Button(onClick={preview(false)},shape=RoundedCornerShape(24.dp),modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),colors=ButtonDefaults.buttonColors(containerColor=Color.White,contentColor=Color.Black)) { Text("Og を起動",fontWeight=FontWeight.SemiBold) }
            TextButton(onClick={preview(true)},modifier=Modifier.align(Alignment.CenterHorizontally)) { Text("Motion Lab を開く") }
            Section("システム統合")
            SettingAction("標準アシスタント",if(assistant)"登録済み" else "未登録",if(assistant)"設定" else "登録") { requestAssistant() }
            SettingAction("マイク",if(mic)"許可済み" else "未許可",if(mic)"設定" else "許可") { if(mic) startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:$packageName"))) else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
            Text("端末内音声認識：${if(local)"利用可能" else "未対応またはモデル未導入"}",fontSize=13.sp,color=muted,modifier=Modifier.padding(vertical=8.dp))
            SettingSwitch("端末内音声認識のみ", "OFFにすると端末のシステム音声認識を使用する場合があり、音声が外部へ送信されることがあります。",config.localSpeechOnly) { update(config.copy(localSpeechOnly=it)) }
            Section("モーション")
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                MotionStyle.entries.forEach { mode ->
                    FilterChip(selected=config.style==mode,onClick={update(config.copy(style=mode))},label={Text(mode.name,fontSize=12.sp)},modifier=Modifier.weight(1f))
                }
            }
            SettingSlider("発光の強さ",config.strength,0f..1f) { update(config.copy(strength=it)) }
            SettingSlider("光の広がり",config.spread,0f..1f) { update(config.copy(spread=it)) }
            SettingSlider("アニメーション速度",config.speed,.5f..2f) { update(config.copy(speed=it)) }
            SettingSlider("音声への反応",config.audioResponse,0f..2f) { update(config.copy(audioResponse=it)) }
            SettingSlider("ガラス表現",config.glass,0f..1f) { update(config.copy(glass=it)) }
            SettingSwitch("動きを減らす","形状変化と音声による動きを軽減",config.reduceMotion){update(config.copy(reduceMotion=it))}
            SettingSwitch("省電力モード","描画頻度を約30fpsに制限",config.powerSaving){update(config.copy(powerSaving=it))}
            SettingSwitch("ハプティクス","操作に端末標準の振動を使用",config.haptics){update(config.copy(haptics=it))}
            TextButton(onClick={update(MotionSettings())}){Text("モーション設定を初期化")}
            Section("端末・プライバシー")
            Text("Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}\n${Build.MANUFACTURER} ${Build.MODEL}\nアプリ：0.1.0-alpha01",fontSize=14.sp,color=muted,lineHeight=22.sp)
            Spacer(Modifier.height(12.dp))
            Text("Phase 01ではAI推論は未接続です。音声認識結果・入力文字・読み上げを使用してUIを検証します。マイクは音声ボタンを押したときだけ起動します。画面録画や他アプリの内容取得は行いません。",fontSize=13.sp,color=muted,lineHeight=21.sp)
            Spacer(Modifier.height(24.dp))
        }
    }
    @Composable private fun Section(name:String) { Spacer(Modifier.height(25.dp)); Text(name,color=Color(0xffa1a1aa),fontSize=12.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(bottom=10.dp)); HorizontalDivider(color=Color(0xff27272d)) }
    @Composable private fun SettingAction(label:String,desc:String,action:String,onClick:()->Unit) {
        Row(Modifier.fillMaxWidth().padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){ Column(Modifier.weight(1f)){Text(label,fontSize=16.sp);Text(desc,fontSize=12.sp,color=Color(0xffa1a1aa))};TextButton(onClick=onClick){Text(action)} }; HorizontalDivider(color=Color(0xff27272d))
    }
    @Composable private fun SettingSwitch(label:String,desc:String,checked:Boolean,onChange:(Boolean)->Unit){
        Row(Modifier.fillMaxWidth().padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f).padding(end=10.dp)){Text(label,fontSize=16.sp);Text(desc,fontSize=12.sp,color=Color(0xffa1a1aa),lineHeight=18.sp)};Switch(checked,onChange)};HorizontalDivider(color=Color(0xff27272d))
    }
    @Composable private fun SettingSlider(label:String,value:Float,range:ClosedFloatingPointRange<Float>,change:(Float)->Unit){
        Row(Modifier.fillMaxWidth().padding(top=12.dp)){Text(label,fontSize=15.sp,modifier=Modifier.weight(1f));Text("${(value*100).toInt()}%",fontSize=13.sp,color=Color(0xffa1a1aa))};Slider(value=value,onValueChange=change,valueRange=range)
    }
}

class PreviewActivity : Activity() {
    private var surface: AssistantSurface?=null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(false)
        window.statusBarColor=android.graphics.Color.TRANSPARENT
        window.navigationBarColor=android.graphics.Color.TRANSPARENT
        window.decorView.setBackgroundColor(0xff08080e.toInt())
        surface=AssistantSurface(this,intent.getBooleanExtra("lab",false)){finish()}.also {setContentView(it);it.open()}
    }
    @Deprecated("Android legacy back callback") override fun onBackPressed(){surface?.dismiss()?:finish()}
    override fun onStop(){surface?.shutdown();super.onStop(); if(!isChangingConfigurations)finish()}
    override fun onDestroy(){surface?.shutdown();surface=null;super.onDestroy()}
}

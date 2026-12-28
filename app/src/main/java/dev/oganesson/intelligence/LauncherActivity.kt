package dev.oganesson.intelligence

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** A normal Android HOME activity, not a privileged replacement of SystemUI.
 * Its wallpaper, apps, and dock belong to our own window. */
class LauncherActivity:ComponentActivity(){
    private val handler=Handler(Looper.getMainLooper())
    private val worker=Executors.newSingleThreadExecutor()
    private val prefs by lazy{getSharedPreferences("og_home",Context.MODE_PRIVATE)}
    private lateinit var root:FrameLayout
    private lateinit var home:ComposeView
    private var surface:AssistantSurface?=null
    private var opening=false
    private var generation=0
    private var appGeneration=0
    private var wallpaperGeneration=0
    private var resumed=false
    private var callbackRegistered=false
    private var refreshDeferred=false
    private var apps by mutableStateOf<List<HomeApp>>(emptyList())
    private var pins by mutableStateOf<List<String>>(emptyList())
    private var loaded by mutableStateOf(false)
    private var drawer by mutableStateOf(false)
    private var query by mutableStateOf("")
    private var wallpaper by mutableStateOf<ImageBitmap?>(null)
    private var wallpaperLoading by mutableStateOf(false)
    private var clock by mutableStateOf("")
    private var date by mutableStateOf("")
    private var reduced by mutableStateOf(false)
    private val launcherApps by lazy{getSystemService(LauncherApps::class.java)}
    private val callback=object:LauncherApps.Callback(){
        override fun onPackageRemoved(packageName:String,user:UserHandle){if(user==Process.myUserHandle())refreshApps()}
        override fun onPackageAdded(packageName:String,user:UserHandle){if(user==Process.myUserHandle())refreshApps()}
        override fun onPackageChanged(packageName:String,user:UserHandle){if(user==Process.myUserHandle())refreshApps()}
        override fun onPackagesAvailable(packageNames:Array<out String>,user:UserHandle,replacing:Boolean){if(user==Process.myUserHandle())refreshApps()}
        override fun onPackagesUnavailable(packageNames:Array<out String>,user:UserHandle,replacing:Boolean){if(user==Process.myUserHandle())refreshApps()}
    }
    private val wallpaperPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null){
            runCatching{contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
            val old=prefs.getString("wallpaper",null)
            prefs.edit().putString("wallpaper",uri.toString()).apply()
            if(old!=null&&old!=uri.toString())runCatching{contentResolver.releasePersistableUriPermission(Uri.parse(old),Intent.FLAG_GRANT_READ_URI_PERMISSION)}
            loadWallpaper(uri)
        }
    }
    private val clockTicker=object:Runnable{
        override fun run(){
            if(!resumed)return
            if(!opening&&surface==null)updateClock()
            handler.postDelayed(this,15000L)
        }
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        EdgeToEdgeAssistantWindow.apply(window)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        root=FrameLayout(this).apply{setBackgroundColor(android.graphics.Color.BLACK)}
        home=ComposeView(this).apply{
            setContent{
                MaterialTheme(colorScheme=darkColorScheme(primary=Color.White,onPrimary=Color.Black,
                    background=OgPalette.Base,surface=OgPalette.Elevated,onSurface=OgPalette.Label,
                    onSurfaceVariant=OgPalette.Secondary)){
                    HomeScreen()
                }
            }
        }
        root.addView(home,FrameLayout.LayoutParams(-1,-1))
        setContentView(root)
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){
            override fun handleOnBackPressed(){
                when{
                    surface!=null->surface?.dismiss()
                    opening->{opening=false;generation++}
                    drawer->closeDrawer()
                    !HomeRole.isSelected(this@LauncherActivity)->finish()
                    else->Unit
                }
            }
        })
        prefs.getString("wallpaper",null)?.let{loadWallpaper(Uri.parse(it))}
        updateClock()
    }
    override fun onResume(){
        super.onResume();resumed=true
        reduced=MotionPreferences(this).load().reduceMotion||MotionPreferences(this).load().powerSaving
        updateClock();handler.removeCallbacks(clockTicker);handler.post(clockTicker)
        if(!callbackRegistered)callbackRegistered=runCatching{launcherApps.registerCallback(callback,handler)}.isSuccess
        refreshApps()
        root.post{maybeInvoke()}
    }
    override fun onPause(){
        resumed=false;handler.removeCallbacks(clockTicker)
        if(callbackRegistered){runCatching{launcherApps.unregisterCallback(callback)};callbackRegistered=false}
        closeAssistant();super.onPause()
    }
    override fun onNewIntent(intent:Intent){
        super.onNewIntent(intent);setIntent(intent)
        // Home always returns to the home surface, not a stale drawer or recording.
        closeAssistant();closeDrawer();root.post{maybeInvoke()}
    }
    override fun onWindowFocusChanged(hasFocus:Boolean){
        super.onWindowFocusChanged(hasFocus)
        if(hasFocus&&::root.isInitialized)root.post{maybeInvoke()}
    }
    override fun onDestroy(){
        closeAssistant();handler.removeCallbacksAndMessages(null);worker.shutdownNow();super.onDestroy()
    }
    private fun maybeInvoke(){
        if(resumed&&hasWindowFocus()&&HomeLaunchRequest.consume())openOg()
    }
    private fun updateClock(){
        val now=Date()
        clock=DateFormat.getTimeInstance(DateFormat.SHORT,Locale.getDefault()).format(now)
        date=DateFormat.getDateInstance(DateFormat.FULL,Locale.getDefault()).format(now)
    }
    private fun blocked()=opening||surface!=null
    private fun refreshApps(){
        if(isDestroyed||worker.isShutdown)return
        if(blocked()){refreshDeferred=true;return}
        val request=++appGeneration
        worker.execute{
            val result=runCatching{LauncherCatalog.list(applicationContext)}.getOrDefault(emptyList())
            handler.post{
                if(isDestroyed||request!=appGeneration)return@post
                if(blocked()){refreshDeferred=true;return@post}
                apps=result;loaded=true
                if(result.isNotEmpty()){
                    val stored=if(prefs.contains("pins"))prefs.getString("pins","").orEmpty().split('\n').filter{it.isNotBlank()} else null
                    pins=HomeAppOrder.resolve(stored,result.map{it.id})
                    savePins()
                }
            }
        }
    }
    private fun savePins(){prefs.edit().putString("pins",pins.joinToString("\n")).apply()}
    private fun togglePin(app:HomeApp){
        if(blocked())return
        val was=app.id in pins
        val next=HomeAppOrder.toggle(pins,app.id)
        if(next==pins){Toast.makeText(this,"ホームには最大12個のアプリを配置できます。",Toast.LENGTH_SHORT).show();return}
        pins=next;savePins()
        Toast.makeText(this,if(was)"ホームから外しました" else "ホームに追加しました",Toast.LENGTH_SHORT).show()
    }
    private fun launch(app:HomeApp){
        if(blocked())return
        hideKeyboard()
        if(!LauncherCatalog.launch(this,app)){
            Toast.makeText(this,"アプリを起動できません。",Toast.LENGTH_SHORT).show();refreshApps()
        }else{drawer=false;query=""}
    }
    private fun hideKeyboard(){
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(home.windowToken,0)
        home.clearFocus()
    }
    private fun closeDrawer(){if(::home.isInitialized)hideKeyboard();drawer=false;query=""}
    private fun openDrawer(){if(!blocked()){query="";drawer=true}}
    private fun settings(){if(!blocked())startActivity(Intent(this,MainActivity::class.java))}
    private fun loadWallpaper(uri:Uri){
        val token=++wallpaperGeneration
        wallpaperLoading=true
        worker.execute{
            val image=runCatching{
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver,uri)){decoder,info,_->
                    decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                    val w=info.size.width;val h=info.size.height
                    val s=minOf(1f,2400f/maxOf(w,h).coerceAtLeast(1))
                    decoder.setTargetSize((w*s).roundToInt().coerceAtLeast(1),(h*s).roundToInt().coerceAtLeast(1))
                }.asImageBitmap()
            }.getOrNull()
            handler.post{
                if(isDestroyed||token!=wallpaperGeneration)return@post
                wallpaperLoading=false;wallpaper=image
                if(image==null){
                    prefs.edit().remove("wallpaper").apply()
                    Toast.makeText(this,"壁紙を読み込めませんでした。",Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    private fun resetWallpaper(){
        if(blocked())return
        wallpaperGeneration++;wallpaperLoading=false
        prefs.getString("wallpaper",null)?.let{runCatching{contentResolver.releasePersistableUriPermission(Uri.parse(it),Intent.FLAG_GRANT_READ_URI_PERMISSION)}}
        prefs.edit().remove("wallpaper").apply();wallpaper=null
    }
    private fun openOg(){
        if(blocked()||!resumed||isDestroyed)return
        if(wallpaperLoading){Toast.makeText(this,"壁紙の読み込み後に起動してください。",Toast.LENGTH_SHORT).show();return}
        if(drawer)closeDrawer()
        opening=true
        val ticket=++generation
        fun active()=resumed&&!isDestroyed&&opening&&generation==ticket
        fun capture(attempt:Int){
            if(!active())return
            HomeBackdropCapture.request(window,home,handler){result->
                if(!active()){result.bitmap?.recycle();return@request}
                if(result.bitmap==null&&attempt<3){
                    handler.postDelayed({capture(attempt+1)},100L);return@request
                }
                HomeOpticsStatus.set(this,result.status)
                opening=false
                // The home UI is frozen while the assistant is visible: no scrolling,
                // app launches or clock redraws. The captured pixels stay aligned.
                val overlay=AssistantSurface(this,false,systemFloating=true){closeAssistant()}
                surface=overlay
                overlay.isClickable=true
                overlay.setOnClickListener{overlay.dismiss()}
                root.addView(overlay,FrameLayout.LayoutParams(-1,-1))
                overlay.open(autoListen=true)
                overlay.setLauncherBackground(result.bitmap)
                overlay.requestApplyInsets()
                if(result.bitmap==null)Toast.makeText(this,"ホームの光学背景を取得できません。設定で状態を確認できます。",Toast.LENGTH_SHORT).show()
            }
        }
        // Wait for the launcher content (without the assistant) to be submitted.
        home.postOnAnimation{home.postOnAnimation{capture(0)}}
    }
    private fun closeAssistant(){
        opening=false;generation++
        val old=surface;surface=null
        old?.shutdown()
        if(old!=null&&::root.isInitialized)root.removeView(old)
        if(resumed&&!isDestroyed){
            updateClock()
            if(refreshDeferred){refreshDeferred=false;refreshApps()}
        }
    }
    @OptIn(ExperimentalFoundationApi::class)
    @Composable private fun HomeScreen(){
        val favorites=remember(apps,pins){pins.mapNotNull{id->apps.firstOrNull{it.id==id}}}
        val displayed=if(drawer)apps.filter{HomeAppOrder.matches(it.label,it.component.packageName,query)}else favorites
        val backdrop=rememberLayerBackdrop{drawRect(Color.Black);drawContent()}
        var menu by remember{mutableStateOf(false)}
        Box(Modifier.fillMaxSize().background(Color.Black)){
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop)){
                HomeWallpaper(wallpaper)
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal=20.dp)){
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        Text(if(drawer)"アプリ" else "OGANESSON",fontSize=if(drawer)24.sp else 12.sp,
                            fontWeight=FontWeight.SemiBold,letterSpacing=if(drawer)0.sp else 2.sp,color=Color.White,
                            modifier=Modifier.weight(1f))
                        if(drawer){
                            TextButton(onClick={closeDrawer()}){Text("閉じる",color=Color.White)}
                        }else{
                            Box{
                                TextButton(onClick={if(!blocked())menu=true}){Text("設定",color=Color.White)}
                                DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                                    DropdownMenuItem(text={Text("Oganesson設定")},onClick={menu=false;settings()})
                                    DropdownMenuItem(text={Text("写真を壁紙にする")},onClick={menu=false;if(!blocked())wallpaperPicker.launch(arrayOf("image/*"))})
                                    DropdownMenuItem(text={Text("標準壁紙に戻す")},onClick={menu=false;resetWallpaper()})
                                    DropdownMenuItem(text={Text("標準ホームを変更")},onClick={menu=false;if(!blocked())HomeRole.settings(this@LauncherActivity)})
                                }
                            }
                        }
                    }
                    if(drawer){
                        OutlinedTextField(value=query,onValueChange={query=it},singleLine=true,
                            placeholder={Text("アプリを検索")},modifier=Modifier.fillMaxWidth(),
                            shape=RoundedCornerShape(24.dp),trailingIcon={
                                if(query.isNotEmpty())TextButton(onClick={query=""}){Text("消去")}
                            })
                        Spacer(Modifier.height(12.dp))
                        Text("長押しでホームへの追加・削除",fontSize=12.sp,color=OgPalette.Secondary)
                    }else{
                        Spacer(Modifier.height(18.dp))
                        Text(clock,fontSize=64.sp,fontWeight=FontWeight.Light,letterSpacing=(-3).sp,color=Color.White,
                            maxLines=1,modifier=Modifier.fillMaxWidth())
                        Text(date,fontSize=15.sp,color=Color.White.copy(alpha=.78f))
                        Spacer(Modifier.height(26.dp))
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Text("ホーム",fontSize=13.sp,color=Color.White.copy(alpha=.70f),modifier=Modifier.weight(1f))
                            TextButton(onClick={openDrawer()}){Text("すべてのアプリ",color=Color.White)}
                        }
                    }
                    if(!loaded){
                        Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){CircularProgressIndicator(color=Color.White)}
                    }else if(displayed.isEmpty()){
                        Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
                            Text(if(drawer)"一致するアプリがありません" else "すべてのアプリから、長押しで追加できます。",fontSize=14.sp,color=Color.White.copy(alpha=.75f),textAlign=TextAlign.Center)
                        }
                    }else{
                        LazyVerticalGrid(columns=GridCells.Adaptive(76.dp),modifier=Modifier.weight(1f),
                            horizontalArrangement=Arrangement.spacedBy(5.dp),verticalArrangement=Arrangement.spacedBy(16.dp),
                            contentPadding=PaddingValues(top=10.dp,bottom=if(drawer)22.dp else 120.dp)){
                            items(displayed,key={it.id}){app->
                                HomeAppTile(app,drawer&&app.id in pins,onClick={launch(app)},onLongClick={togglePin(app)})
                            }
                        }
                    }
                    if(!drawer)Spacer(Modifier.height(10.dp))
                }
            }
            if(!drawer){
                HomeDock(backdrop,favorites.take(3),reduced,onApp={launch(it)},onOg={openOg()},onDrawer={openDrawer()},
                    modifier=Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal=18.dp,vertical=12.dp).fillMaxWidth())
            }
        }
    }
    companion object{
        /** Call only from an explicit in-app interaction. No external invocation extra. */
        fun openFromSettings(context:Context,invokeOg:Boolean=false){
            if(invokeOg)HomeLaunchRequest.arm()else HomeLaunchRequest.clear()
            runCatching{context.startActivity(Intent(context,LauncherActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
                .onFailure{HomeLaunchRequest.clear();Toast.makeText(context,"ホームを開けませんでした。",Toast.LENGTH_SHORT).show()}
        }
    }
}

@Composable private fun HomeWallpaper(image:ImageBitmap?){
    Box(Modifier.fillMaxSize().background(Color.Black)){
        if(image!=null){
            Image(image,contentDescription=null,contentScale=ContentScale.Crop,modifier=Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha=.30f)))
        }else{
            Canvas(Modifier.fillMaxSize()){
                drawRect(Brush.verticalGradient(listOf(Color(0xFF050506),Color(0xFF191B21),Color(0xFF000000))))
                drawRect(Brush.radialGradient(listOf(Color(0xFF3D444D),Color.Transparent),
                    center=Offset(size.width*.08f,size.height*.72f),radius=size.width*.93f))
                drawRect(Brush.radialGradient(listOf(Color(0xFF272B36),Color.Transparent),
                    center=Offset(size.width*.94f,size.height*.30f),radius=size.width*.78f))
            }
        }
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun HomeAppTile(app:HomeApp,pinned:Boolean,onClick:()->Unit,onLongClick:()->Unit){
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).combinedClickable(
        onClick=onClick,onLongClick=onLongClick,onLongClickLabel=if(pinned)"ホームから外す" else "ホームの配置を変更",role=Role.Button)
        .padding(vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally){
        Image(app.icon,contentDescription=null,modifier=Modifier.size(56.dp))
        Spacer(Modifier.height(5.dp))
        Text(app.label,fontSize=11.sp,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis,textAlign=TextAlign.Center)
        if(pinned)Text("●",fontSize=7.sp,color=Color.White.copy(alpha=.7f))
    }
}
@Composable private fun HomeDock(backdrop:Backdrop,apps:List<HomeApp>,reduced:Boolean,
    onApp:(HomeApp)->Unit,onOg:()->Unit,onDrawer:()->Unit,modifier:Modifier=Modifier){
    val shape=RoundedCornerShape(34.dp)
    val material=if(reduced)Modifier.clip(shape).background(OgPalette.Elevated)
    else Modifier.drawBackdrop(backdrop=backdrop,shape={shape},
        effects={vibrancy();blur(8.dp.toPx());lens(19.dp.toPx(),26.dp.toPx(),depthEffect=true,chromaticAberration=false)},
        onDrawSurface={drawRect(Color.Black.copy(alpha=.27f))})
    Row(modifier.then(material).heightIn(min=84.dp).padding(8.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceEvenly){
        apps.forEach{app->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(23.dp)).clickable(role=Role.Button){onApp(app)}.padding(3.dp),
                horizontalAlignment=Alignment.CenterHorizontally){
                Image(app.icon,contentDescription=null,modifier=Modifier.size(48.dp))
                Text(app.label,fontSize=10.sp,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
        if(apps.size<3)Box(Modifier.weight(1f).height(64.dp).clickable(role=Role.Button,onClick=onDrawer),
            contentAlignment=Alignment.Center){Text("アプリ",color=Color.White,fontSize=13.sp)}
        Column(Modifier.weight(1f).heightIn(min=64.dp).clip(RoundedCornerShape(25.dp)).clickable(role=Role.Button,onClick=onOg)
            .padding(4.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(20.dp)).background(Color.White),contentAlignment=Alignment.Center){
                Text("Og",fontSize=24.sp,letterSpacing=(-1).sp,fontWeight=FontWeight.SemiBold,color=Color.Black)
            }
            Text("Intelligence",fontSize=10.sp,color=Color.White,maxLines=1)
        }
    }
}

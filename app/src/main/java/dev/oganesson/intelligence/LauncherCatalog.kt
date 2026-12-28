package dev.oganesson.intelligence

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Process
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.text.Collator
import java.util.Locale

internal data class HomeApp(val component:ComponentName,val label:String,val icon:ImageBitmap){
    val id:String get()=component.flattenToString()
}
internal object LauncherCatalog {
    private fun bitmap(drawable:Drawable):ImageBitmap{
        val b=Bitmap.createBitmap(112,112,Bitmap.Config.ARGB_8888)
        val old=android.graphics.Rect(drawable.bounds)
        try{drawable.setBounds(0,0,b.width,b.height);drawable.draw(Canvas(b))}
        finally{drawable.bounds=old}
        return b.asImageBitmap()
    }
    fun list(context:Context):List<HomeApp>{
        val pm=context.packageManager
        val density=context.resources.displayMetrics.densityDpi
        val launcher=context.getSystemService(LauncherApps::class.java)
        val result=runCatching{
            launcher.getActivityList(null,Process.myUserHandle()).filter{it.componentName.packageName!=context.packageName}.mapNotNull{entry->
                runCatching{HomeApp(entry.componentName,entry.label.toString(),
                    bitmap(runCatching{entry.getIcon(density)}.getOrElse{pm.defaultActivityIcon}))}.getOrNull()
            }
        }.getOrDefault(emptyList())
        // The package-visibility manifest query is limited to launchable activities.
        val apps=if(result.isNotEmpty())result else pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0
        ).filter{it.activityInfo.packageName!=context.packageName&&it.activityInfo.exported}.mapNotNull{entry->
            runCatching{HomeApp(ComponentName(entry.activityInfo.packageName,entry.activityInfo.name),
                entry.loadLabel(pm).toString(),bitmap(entry.loadIcon(pm)))}.getOrNull()
        }
        val collator=Collator.getInstance(Locale.getDefault())
        return apps.distinctBy{it.id}.sortedWith{a,b->
            val c=collator.compare(a.label,b.label);if(c!=0)c else a.id.compareTo(b.id)
        }
    }
    fun launch(context:Context,app:HomeApp):Boolean{
        val direct=runCatching{
            context.getSystemService(LauncherApps::class.java).startMainActivity(app.component,Process.myUserHandle(),null,null)
        }.isSuccess
        return direct||runCatching{
            context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(app.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        }.isSuccess
    }
}

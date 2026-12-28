package dev.oganesson.intelligence

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.os.SystemClock

object HomeRole {
    fun isSelected(context:Context):Boolean=runCatching{
        context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
    }.getOrDefault(false)
    fun settings(context:Context){
        runCatching{context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))}
            .onFailure{context.startActivity(Intent(Settings.ACTION_SETTINGS))}
    }
}

/** In-process, short-lived request, set by an explicit button in our settings.
 * The exported HOME activity does not trust Intent extras to start the microphone. */
internal object HomeLaunchRequest {
    private var expiresAt=0L
    fun arm(){expiresAt=SystemClock.elapsedRealtime()+5000L}
    fun clear(){expiresAt=0L}
    fun consume():Boolean{
        val valid=expiresAt>0L&&SystemClock.elapsedRealtime()<=expiresAt
        clear()
        return valid
    }
}

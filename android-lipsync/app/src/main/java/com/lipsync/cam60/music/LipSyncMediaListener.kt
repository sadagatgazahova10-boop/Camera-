package com.lipsync.cam60.music

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * Minimal NotificationListenerService required by Android's MediaSessionManager.getActiveSessions()
 * to inspect and control YouTube Music (ReVanced / RVX / stock) and other active media players.
 * Does NOT read or store notification text.
 */
class LipSyncMediaListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        listenerConnected = true
        onConnectionChanged?.invoke(true)
    }

    override fun onListenerDisconnected() {
        listenerConnected = false
        onConnectionChanged?.invoke(false)
        super.onListenerDisconnected()
    }

    companion object {
        @Volatile
        var listenerConnected: Boolean = false
            private set

        @Volatile
        var onConnectionChanged: ((Boolean) -> Unit)? = null

        fun componentName(context: Context): ComponentName {
            return ComponentName(context, LipSyncMediaListener::class.java)
        }

        fun isAccessGranted(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val target = componentName(context).flattenToString()
            return enabled.split(":").any { entry ->
                entry.equals(target, ignoreCase = true) ||
                    ComponentName.unflattenFromString(entry) == componentName(context)
            }
        }
    }
}

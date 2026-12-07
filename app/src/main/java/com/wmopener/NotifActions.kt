package com.wmopener

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Boutons de la notification permanente : passage immédiat, ou mise en pause du mode auto. */
class NotifActions : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = Prefs(context)
        when (intent.action) {
            RUN -> {
                prefs.addLog("[notification] Passage demandé")
                OpenerWorker.runOnce(context)
            }
            PAUSE -> {
                prefs.autoEnabled = false
                prefs.addLog("Auto désactivé (notification)")
                OpenerWorker.schedule(context)
            }
        }
    }

    companion object {
        const val RUN = "com.wmopener.RUN"
        const val PAUSE = "com.wmopener.PAUSE"
    }
}

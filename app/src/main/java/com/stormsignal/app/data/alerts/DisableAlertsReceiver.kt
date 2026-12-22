package com.stormsignal.app.data.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.stormsignal.app.data.prefs.AppPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles the "خاموش‌کردن هشدارها" notification action button:
 * persists OFF in DataStore, cancels scheduled WorkManager checks, and clears open alerts.
 */
class DisableAlertsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != OpportunityAlertNotifier.ACTION_DISABLE_ALERTS) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AppPreferencesRepository(appContext).setAlertsEnabled(false)
                OpportunityAlertScheduler.cancel(appContext)
                OpportunityAlertNotifier.cancelAllAlerts(appContext)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

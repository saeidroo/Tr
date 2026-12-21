package com.stormsignal.app.data.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp

private const val TAG = "AppCheckInit"

/**
 * Configures Firebase App Check before Compose UI, ViewModels, or Firebase AI calls.
 * Must be called inside MainActivity.onCreate() with the launch intent.
 * Uses Play Integrity in release builds and Debug provider exclusively in debug builds
 * via source-set specific installAppCheckProvider().
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        installAppCheckProvider(context, intent)
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

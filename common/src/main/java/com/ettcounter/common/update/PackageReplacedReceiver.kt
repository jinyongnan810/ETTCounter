package com.ettcounter.common.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// Deletes any cached update APK immediately after Android replaces this package with the new version.
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            ApkUpdateManager.cleanupDownloadedApks(context)
        }
    }
}

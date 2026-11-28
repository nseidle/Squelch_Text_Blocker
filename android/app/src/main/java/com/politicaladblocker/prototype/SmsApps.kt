package com.politicaladblocker.prototype

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony

object SmsApps {
    val KNOWN_PACKAGES = setOf(
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.mms",
        "com.android.messaging",
    )

    /** The default SMS app, falling back to the first installed known messaging app. */
    fun defaultPackage(context: Context): String? =
        Telephony.Sms.getDefaultSmsPackage(context)
            ?: KNOWN_PACKAGES.firstOrNull { isInstalled(context, it) }

    fun watchedPackages(context: Context): Set<String> =
        KNOWN_PACKAGES + listOfNotNull(Telephony.Sms.getDefaultSmsPackage(context))

    private fun isInstalled(context: Context, packageName: String) = try {
        context.packageManager.getPackageInfo(packageName, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }
}

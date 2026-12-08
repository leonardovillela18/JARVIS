package br.com.jarvis.automation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

enum class AppLaunch { Opened, NotAllowed, Missing, Denied }

class AllowedAppLauncher(context: Context, private val allowedPackages: Set<String>) {
    private val app = context.applicationContext

    fun open(packageName: String, authorized: Boolean): AppLaunch {
        if (!authorized || packageName !in allowedPackages) return AppLaunch.NotAllowed
        return try {
            app.packageManager.getLaunchIntentForPackage(packageName)?.let {
                app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                AppLaunch.Opened
            } ?: AppLaunch.Missing
        } catch (_: ActivityNotFoundException) {
            AppLaunch.Missing
        } catch (_: SecurityException) {
            AppLaunch.Denied
        }
    }
}

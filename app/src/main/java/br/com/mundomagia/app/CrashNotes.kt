package br.com.mundomagia.app

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import br.com.mundomagia.domain.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MundoMagiaApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        CrashNotes.install(this)
    }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(NoAutofill)
        ObjectArt.start(this)
    }
}

/** Names and keys typed here are not offered to the autofill service of the phone. */
private object NoAutofill : Application.ActivityLifecycleCallbacks {
    override fun onActivityPostCreated(activity: Activity, savedInstanceState: Bundle?) {
        activity.window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

/** When the app ends by itself, what helps to find the reason stays on this phone, outside backups. Nothing is sent. */
internal object CrashNotes {
    private const val OWN = "br.com.mundomagia.app"
    private fun file(context: Context) = File(context.noBackupFilesDir, "last_crash.txt")

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, failure ->
            runCatching { write(context, failure) }
            // Android still ends the app and keeps its own record.
            if (previous != null) previous.uncaughtException(thread, failure) else android.os.Process.killProcess(android.os.Process.myPid())
        }
    }

    internal fun write(context: Context, failure: Throwable, at: Long = System.currentTimeMillis()) =
        file(context).writeText(CrashNote.of(failure, at, OWN).encode())

    internal fun reason(code: Int) = when (code) {
        ApplicationExitInfo.REASON_CRASH -> AppClosingReason.ERROR
        ApplicationExitInfo.REASON_CRASH_NATIVE -> AppClosingReason.NATIVE_ERROR
        ApplicationExitInfo.REASON_ANR -> AppClosingReason.FROZEN
        ApplicationExitInfo.REASON_LOW_MEMORY -> AppClosingReason.MEMORY
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> AppClosingReason.START_FAILURE
        else -> null
    }

    /** Reads files and asks the system: never on the main thread. */
    fun read(context: Context): List<AppClosing> {
        val system = runCatching {
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(context.packageName, 0, 30)
                // An app put away in the background and ended for memory did not fail in front of anyone.
                .filter { it.reason != ApplicationExitInfo.REASON_LOW_MEMORY || it.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE }
                .mapNotNull { info -> reason(info.reason)?.let { it to info.timestamp } }
        }.getOrDefault(emptyList())
        val note = runCatching { file(context).takeIf { it.isFile && it.length() in 1..4096 }?.readText()?.let(CrashNote::decode) }.getOrNull()
        return AppClosings.merge(system, note)
    }
}

/** Shown only when there is something to tell. */
@Composable
internal fun AppClosingsCard(closings: List<AppClosing>) {
    if (closings.isEmpty()) return
    MMBRSectionCard("O aplicativo fechou sozinho") {
        val format = SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", Locale.forLanguageTag("pt-BR"))
        closings.forEach { Text(format.format(Date(it.at)) + ": " + it.reason.words + ".") }
        Text("Guarde o relatório e mande para quem cuida do aplicativo.")
    }
}

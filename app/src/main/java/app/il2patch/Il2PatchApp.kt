package app.il2patch

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import java.io.File

/**
 * Il2PatchApp — Application class.
 *
 * This is the FIRST code that runs when Il2Patch opens,
 * before MainActivity / any tab shows.
 *
 * What it does:
 *  1. Applies the saved theme (System / Light / Dark) BEFORE the UI loads,
 *     so you don't get a white flash then dark mode.
 *  2. Holds global state shared by all 4 tabs:
 *     open file, work.bin, RVA on/off, dry-run on/off, undo journal.
 *  3. Creates Il2Patch folders on first launch.
 *  4. Cleans old temp files so you don't patch the wrong file.
 *
 * Manifest: AndroidManifest.xml -> android:name=".Il2PatchApp"
 * If you delete this file, you MUST also delete that line,
 * or the app will crash on launch with ClassNotFoundException.
 */
class Il2PatchApp : Application() {

    companion object {
        private const val TAG = "Il2PatchApp"
        private const val PREFS = "il2patch_settings"

        /** Global access — MainActivity uses Il2PatchApp.prefs / .state */
        lateinit var instance: Il2PatchApp
            private set

        val prefs: SharedPreferences
            get() = instance.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        /** Shared state for all 4 tabs. */
        val state = AppState
    }

    override fun onCreate() {
        super.onCreate()
        instance = this

        // 1. Theme FIRST — before any Activity is created
        applySavedTheme()

        // 2. Folders
        createFolders()
        installCrashLogger()

        // 3. Clean old temp files from last session
        cleanupTempFiles()

        Log.i(TAG, "Il2Patch started — night mode=${instance.getSharedPreferences("ui", Context.MODE_PRIVATE).getInt("night", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)}")
    }

    // ------------------------------------------------------------
    // 1. Theme
    // ------------------------------------------------------------

    private fun applySavedTheme() {
        // ONE theme source: MainActivity reads prefs "ui" / int "night", and so do we.
        // Old code read "il2patch_settings" / string "theme" here — a SECOND source that
        // MainActivity then overwrote a moment later, so the app could flash the wrong
        // theme for one frame on launch. Now both read the same value.
        val ui = instance.getSharedPreferences("ui", Context.MODE_PRIVATE)
        val themed = Themes.byId(ui.getString("theme_id", Themes.CLASSIC))
        val mode = if (themed != null) (if (themed.dark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO)
            else ui.getInt("night", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    /** Called from Settings tab when user changes theme. Same "ui"/"night" source.
        Named setAppTheme (NOT setTheme): Application already has setTheme(Int) —
        using that name hides the supertype member and the compiler rejects it. */
    fun setAppTheme(mode: Int) {
        instance.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putInt("night", mode).apply()
        applySavedTheme()
    }

    // ------------------------------------------------------------
    // 2. Folders
    // ------------------------------------------------------------

    /** App-private folders. Never in Downloads — patched files stay private. */
    val patchedDir: File get() = File(filesDir, "patched")
    val cacheDirIl2: File get() = File(cacheDir, "il2patch")
    val logsDir: File get() = File(filesDir, "logs")

    /** Writes uncaught crashes to filesDir/logs/crash.txt (capped), then lets Android handle the crash as usual. */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { recordError(t.name, e) } catch (_: Throwable) {}
            previous?.uncaughtException(t, e)
        }
    }

    /** Appends one error to the crash log. Safe to call from any thread; never throws. */
    fun recordError(thread: String, e: Throwable) {
        try {
            val f = File(logsDir, "crash.txt")
            val time = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())
            val version = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "?" } catch (_: Exception) { "?" }
            val device = Build.MANUFACTURER + " " + Build.MODEL + " (API " + Build.VERSION.SDK_INT + ")"
            val old = if (f.exists()) f.readText() else ""
            f.writeText(CrashLog.append(old, CrashLog.entry(time, version, device, thread, e)))
        } catch (_: Throwable) {}
    }

    private fun createFolders() {
        try {
            patchedDir.mkdirs()
            cacheDirIl2.mkdirs()
            logsDir.mkdirs()
        } catch (e: Exception) {
            Log.w(TAG, "createFolders failed: ${e.message}")
        }
    }

    // ------------------------------------------------------------
    // 3. Cleanup — don't patch a stale file
    // ------------------------------------------------------------

    private fun cleanupTempFiles() {
        try {
            // Old work.bin from a crashed session — MainActivity will
            // re-create it when the user opens a file again.
            // We do NOT delete the user's open file, only our temp copy.
            // App just launched, so nothing is open yet — any stale work.bin is safe to delete.
            // Leftover temp APKs from an interrupted build/import (cache only — the working copy lives in filesDir and is not touched).
            for (n in listOf("input.apk", "input.bundle", "signed.apk", "probe.apk", "unsigned.apk", "bundle_in.apk", "bundle_out.apk")) {
                File(cacheDir, n).let { if (it.exists()) it.delete() }
            }
            // Old metadata copies older than 7 days
            val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
            cacheDirIl2.listFiles()?.forEach { f ->
                if (f.lastModified() < cutoff) {
                    if (f.isDirectory) f.deleteRecursively() else f.delete()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "cleanup failed: ${e.message}")
        }
    }
}

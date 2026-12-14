package app.il2patch

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.View
import android.widget.TextView
import com.google.android.material.snackbar.Snackbar
import java.io.File
import app.il2patch.ui.theme.Il2PatchTheme

// Small shared helpers: toasts, status, logging, clipboard, background jobs.
// These are extension functions of MainActivity: same code as before, moved out of the 3,000-line class.

internal fun MainActivity.toast(msg: String) {
    runOnUiThread {
        val s = Snackbar.make(findViewById(android.R.id.content), msg, Snackbar.LENGTH_LONG)
        if (navReady) s.setAnchorView(nav); s.show()
    }
}

// ---------- MERGED: Material You helpers (added, no old logic changed) ----------
// Snackbar with Undo - shows after a patch, lets user undo 1 change instantly.
internal fun MainActivity.snackbarWithUndo(msg: String, undoAction: (() -> Unit)? = null) {
    runOnUiThread {
        val s = Snackbar.make(findViewById(android.R.id.content), msg, Snackbar.LENGTH_LONG)
        if (undoAction != null) {
            s.setAction("Undo") { undoAction() }
        }
        // Material You: use theme colors for snackbar
        s.setBackgroundTint(Il2PatchTheme.snackbarBackground(this))
        s.setTextColor(Il2PatchTheme.snackbarText(this))
        s.setActionTextColor(Il2PatchTheme.snackbarAction(this))
        s.show()
    }
}

// Show a patch result + offer Undo in one place. Call this after applyOne / doPatch / doReturnValue / flip.
internal fun MainActivity.showPatchedWithUndo(count: Int = 1) {
    snackbarWithUndo("Applied $count patch(es) - tap Undo to revert") { undo(false) }
}

internal fun MainActivity.ui(block: () -> Unit) { runOnUiThread { if (!isFinishing && !isDestroyed) block() } } // a dialog/snackbar after Back would crash

internal fun MainActivity.show(v: TextView, s: String) { runOnUiThread { v.text = s } }

internal fun MainActivity.setStatus(s: String) { st.status = s; runOnUiThread { statusText.text = s } }

internal fun MainActivity.logError(what: String, e: Throwable) {
    Il2PatchApp.instance.recordError(Thread.currentThread().name, e) // also kept on disk (Settings > diagnostics)
    log(what + ": " + e + "\n" + e.stackTrace.take(12).joinToString("\n") { "    at $it" })
}

internal fun MainActivity.copyToClipboard(label: String, text: String) {
    (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
        .setPrimaryClip(android.content.ClipData.newPlainText(label, text))
}

// Everything useful for a bug report. File NAMES only: no paths, no URIs.
internal fun MainActivity.diagnosticsText(): String {
    val sb = StringBuilder()
    sb.append("Il2Patch v").append(appVersion()).append("  |  Android ").append(Build.VERSION.RELEASE)
        .append(" (API ").append(Build.VERSION.SDK_INT).append(")  |  ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
    sb.append("File: ").append(st.srcName.ifEmpty { "none" }).append("  |  Metadata: ").append(st.metaName.ifEmpty { "none" }).append('\n')
    st.elf?.let { sb.append("Library: ").append(it.archName()).append('\n') }
    if (st.dumpReport.isNotBlank()) sb.append("\n--- Analyse report ---\n").append(st.dumpReport).append('\n')
    if (st.log.isNotBlank()) sb.append("\n--- Log (newest first) ---\n").append(st.log)
    try {
        val crash = java.io.File(Il2PatchApp.instance.logsDir, "crash.txt")
        if (crash.exists() && crash.length() > 0) sb.append("\n--- Saved errors and crashes (oldest first) ---\n").append(crash.readText().takeLast(6000))
    } catch (_: Exception) {}
    return sb.toString()
}

internal fun MainActivity.log(msg: String) { st.log = (msg + "\n" + st.log).take(20000) } // kept in memory; Files Info card shows the structured version

internal fun MainActivity.copyText(label: String, text: String) {
    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text)); toast("Copied: $text")
}

internal fun MainActivity.bg(block: () -> Unit) {
    runOnUiThread { busy++; progress.visibility = View.VISIBLE }
    bgExec.execute {
        try { block() }
        catch (e: OutOfMemoryError) { toast("Not enough memory for this step. Close other apps and try again."); logError("Out of memory", e) }
        catch (e: Throwable) { toast("Error: ${e.message ?: e.javaClass.simpleName}"); logError("Error", e) }
        finally { runOnUiThread { busy--; if (busy <= 0) progress.visibility = View.INVISIBLE } }
    }
}

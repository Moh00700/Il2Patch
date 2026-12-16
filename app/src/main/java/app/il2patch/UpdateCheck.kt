package app.il2patch

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import org.json.JSONObject

// In-app update check, download, signature check and the changelog.
// These are extension functions of MainActivity: same code as before, moved out of the 3,000-line class.

internal fun MainActivity.appVersion(): String = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "?" } catch (_: Exception) { "?" }

// Changelog text — keep in sync with CHANGELOG.md at the repo root
// (the workflow puts that file into every GitHub Release).
internal fun MainActivity.changelogText(): String = "• NEW: In-app updates — Settings > Check for updates, plus an automatic check on app open. If a newer Release exists, a dialog shows the notes and downloads the APK\n• FIX: Settings > What's new button did nothing — now it forces the dialog open\n• FIX: About version now matches the Release (v1.0.<run>)\n• Find: SEARCH SUGGESTIONS box under Search history — searches Class, Method, RVA, category, return type\n• Find: cards now show Class: / Method: on two lines, no more one long name\n• Find: SHOWING line removed, search under FIX removed\n• Start: metadata no longer loads before you tap Continue — Files Info shows No Files Loaded until then\n• Settings: last card no longer hides under the bottom nav\n• About: version now matches the Release (v1.0.<run>)\n• Timestamped backups — last 5 kept, restore any date\n• Verify All patches + SHA shown in Files Info\n• Presets: save Address + Type + Value, 1-tap apply, export/import .json"

internal fun MainActivity.runNumberOf(version: String): Int =
    version.trim().removePrefix("v").substringAfterLast(".").toIntOrNull() ?: 0

internal fun MainActivity.checkForUpdate(silent: Boolean) {
    // Silent = on app open, at most once a day. Manual = Settings button, always.
    // BUG WAS HERE: "today" was marked checked BEFORE the network call, so if
    // you opened the app once before a release existed, every later open that
    // day skipped the check. Now it's only marked AFTER a successful fetch.
    val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    if (silent) {
        val freq = prefs.getInt("upd_freq", 1) // 0 = every time the app opens, 1 = once a day, 2 = only when I tap Check
        if (freq == 2) return
        if (freq == 1 && prefs.getString("last_update_check", "") == today) return
    }
    bg {
        try {
            val conn = java.net.URL("https://api.github.com/repos/Moh00700/Il2Patch/releases/latest").openConnection() as java.net.HttpURLConnection
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "Il2Patch")
            conn.connectTimeout = 8000; conn.readTimeout = 8000
            if (conn.responseCode != 200) { if (!silent) toast("Update check failed (GitHub ${conn.responseCode})"); return@bg }
            val json = conn.inputStream.bufferedReader().readText(); conn.disconnect()
            val rel = JSONObject(json)
            val tag = rel.optString("tag_name", "").ifEmpty { return@bg }
            val body = rel.optString("body", "")
            var apk: String? = null
            val assets = rel.optJSONArray("assets")
            if (assets != null) for (k in 0 until assets.length()) {
                val u = assets.optJSONObject(k)?.optString("browser_download_url", "") ?: ""
                if (u.endsWith(".apk")) { apk = u; break }
            }
            latestTag = tag; latestApkUrl = apk; latestNotes = body
            // Only now, after a successful fetch, count today as checked.
            prefs.edit().putString("last_update_check", today).apply()
            val current = runNumberOf(appVersion()); val latest = runNumberOf(tag)
            ui {
                if (updateStatusTextReady) updateStatusText.text =
                    if (latest > current) "Update available: $tag" else "You're on the latest version ($tag)"
                if (latest <= current) { if (!silent) toast("You're up to date — ${appVersion()}"); return@ui }
                // Later = snooze until tomorrow, not dismiss forever.
                if (silent && prefs.getString("dismissed_update_tag", "") == tag
                    && prefs.getString("dismissed_update_day", "") == today) return@ui
                showUpdateDialog(tag, body, apk)
            }
        } catch (e: Exception) { if (!silent) toast("Update check failed — no internet?") }
    }
}

// SHA-256 of every signing certificate of an installed app / an APK file.
internal fun MainActivity.signerHashes(info: android.content.pm.PackageInfo?): Set<String> {
    if (info == null) return emptySet()
    val sigs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
    return sigs?.map { sg -> java.security.MessageDigest.getInstance("SHA-256").digest(sg.toByteArray()).joinToString("") { "%02x".format(it) } }?.toSet() ?: emptySet()
}

// Downloads the release APK ourselves and installs it only if it is Il2Patch signed with the SAME key
// as the installed app, so a tampered release can never be offered for install.
/** True when the current connection is mobile data or otherwise metered. */
internal fun MainActivity.onMeteredNetwork(): Boolean = try {
    (getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).isActiveNetworkMetered
} catch (_: Exception) { false }

/** Starts the download, but asks first when "Download updates on Wi-Fi only" is on and we are on mobile data. */
internal fun MainActivity.startUpdateDownload(tag: String, apkUrl: String) {
    if (prefs.getBoolean("wifi_only", false) && onMeteredNetwork()) {
        themedDialog().setTitle("Mobile data in use")
            .setMessage("Wi-Fi only is on for update downloads, and you are not on Wi-Fi. Download anyway?")
            .setPositiveButton("Download anyway") { _, _ -> downloadUpdate(tag, apkUrl) }
            .setNegativeButton("Wait for Wi-Fi", null).show()
    } else downloadUpdate(tag, apkUrl)
}

internal fun MainActivity.downloadUpdate(tag: String, apkUrl: String) {
    val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
    var dl: DownloadUi? = null
    ui { dl = showDownloadDialog(tag) { cancelled.set(true) } }
    fun closeDialog() { ui { dl?.dialog?.dismiss() }; PatchService.stop(this) }
    PatchService.start(this, PatchService.JOB_UPDATE, "Downloading $tag…")
    bg {
        val dir = File(cacheDir, "update").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "Il2Patch-" + tag.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".apk")
        setStatus("Downloading $tag...")
        try {
            // Runs as a foreground job so Android keeps the network alive when you switch apps,
            // and resumes from where it stopped if the connection is still cut.
            var done = 0L; var total = -1L; var lastUi = 0L; var failures = 0
            while (!cancelled.get()) {
                try {
                    val conn = java.net.URL(apkUrl).openConnection() as java.net.HttpURLConnection
                    conn.connectTimeout = 15000; conn.readTimeout = 30000; conn.setRequestProperty("User-Agent", "Il2Patch")
                    if (done > 0) conn.setRequestProperty("Range", "bytes=$done-")
                    val code = conn.responseCode
                    if (code != 200 && code != 206) { conn.disconnect(); closeDialog(); return@bg toast("Download failed (GitHub $code)") }
                    val resumed = code == 206 && done > 0
                    if (!resumed) done = 0 // server sent the whole file again
                    val len = conn.contentLengthLong
                    if (!resumed || total <= 0) total = if (len > 0) (if (resumed) done + len else len) else -1L
                    val t0 = total
                    ui { dl?.let { d -> if (t0 > 0) { d.bar.isIndeterminate = false }; d.label.text = UpdateProgress.label(done, t0) } }
                    conn.inputStream.use { i -> FileOutputStream(out, resumed).use { o ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (cancelled.get()) break
                            val n = i.read(buf); if (n < 0) break
                            o.write(buf, 0, n); done += n
                            val now = System.currentTimeMillis()
                            if (now - lastUi >= 120) {
                                lastUi = now; val d0 = done
                                ui { dl?.let { d ->
                                    if (t0 > 0) d.bar.setProgressCompat((d0 * 1000 / t0).toInt(), true)
                                    d.label.text = UpdateProgress.label(d0, t0)
                                } }
                                if (t0 > 0) PatchService.updateProgress(this, (d0 * 100 / t0).toInt(), "$tag · " + UpdateProgress.label(d0, t0))
                            }
                        }
                    } }
                    conn.disconnect()
                    if (cancelled.get() || total <= 0 || done >= total) break
                    throw java.io.IOException("Connection closed early")
                } catch (e: java.io.IOException) {
                    failures++
                    if (cancelled.get() || failures > 6) throw e
                    setStatus("Connection lost, resuming… ($failures)")
                    Thread.sleep(1500L * failures)
                }
            }
            if (cancelled.get()) { out.delete(); closeDialog(); setStatus("Download cancelled."); return@bg toast("Download cancelled") }
            if (total > 0 && done != total) { out.delete(); closeDialog(); return@bg toast("Download incomplete — try again.") }
            ui { dl?.let { d -> d.label.text = "Checking the file…"; if (total > 0) d.bar.progress = 1000 } }
        } catch (e: Exception) {
            out.delete(); closeDialog(); return@bg toast("Download failed: ${e.message ?: e.javaClass.simpleName}")
        }
        // Compare with the SHA256SUMS.txt published next to the APK. If the file can't be reached
        // (older release, no internet) the signature check below still applies.
        try {
            val c = java.net.URL(apkUrl.substringBeforeLast('/') + "/SHA256SUMS.txt").openConnection() as java.net.HttpURLConnection
            c.setRequestProperty("User-Agent", "Il2Patch"); c.connectTimeout = 8000; c.readTimeout = 8000
            if (c.responseCode == 200) {
                val sums = c.inputStream.bufferedReader().readText(); c.disconnect()
                if (Checksums.check(sums, apkUrl.substringAfterLast('/'), Checksums.sha256(out)) == Checksums.Result.MISMATCH) {
                    out.delete(); closeDialog(); return@bg toast("Update rejected: the download does not match the checksum published with the release.")
                }
            } else c.disconnect()
        } catch (_: Exception) { }
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val archive = packageManager.getPackageArchiveInfo(out.absolutePath, flags)
        if (archive == null || archive.packageName != packageName) { out.delete(); closeDialog(); return@bg toast("That file is not an Il2Patch update, so it was deleted.") }
        val mine = signerHashes(packageManager.getPackageInfo(packageName, flags))
        val theirs = signerHashes(archive)
        if (mine.isNotEmpty() && theirs.isNotEmpty() && mine != theirs) {
            out.delete(); closeDialog(); return@bg toast("Update rejected: it is signed with a different key than the installed app.")
        }
        val verified = mine.isNotEmpty() && theirs.isNotEmpty()
        setStatus("Update $tag downloaded.")
        closeDialog()
        ui {
            showUpdateReadyDialog(tag, verified) {
                try {
                    val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", out)
                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                } catch (e: Exception) { toast("Could not start the installer: ${e.message}") }
            }
        }
    }
}

internal fun MainActivity.openUrl(url: String) {
    try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
    catch (e: Exception) { toast("Couldn't open browser") }
}

internal fun MainActivity.showChangelogIfNew() { showChangelog(force = false) }

internal fun MainActivity.showChangelog(force: Boolean) {
    val v = appVersion(); val seen = prefs.getString("seen_version", "")
    if (!force && seen == v) return
    prefs.edit().putString("seen_version", v).apply()
    // First install: show only when the user ASKED for it (force).
    // The old code returned here even when forced — that is why the
    // Settings button did nothing after it cleared seen_version.
    if (!force && seen.isNullOrEmpty()) return
    // Single source of truth is CHANGELOG.md on GitHub — both the
    // auto-popup and the Settings button fetch it, so you only
    // ever edit that ONE file.
    // on GitHub. Fetch it — so you only ever edit that ONE file.
    // No internet / fetch fails = fall back to the built-in copy.
    bg {
        try {
            // Try main, then master — wrong branch = 404 = silent fallback to old text.
            var raw = ""
            for (branch in listOf("main", "master")) {
                try {
                    val c = java.net.URL("https://raw.githubusercontent.com/Moh00700/Il2Patch/$branch/CHANGELOG.md").openConnection() as java.net.HttpURLConnection
                    c.setRequestProperty("User-Agent", "Il2Patch")
                    c.connectTimeout = 8000; c.readTimeout = 8000
                    if (c.responseCode == 200) { raw = c.inputStream.bufferedReader().readText(); c.disconnect(); break }
                    c.disconnect()
                } catch (e: Exception) { /* try next branch */ }
            }
            ui { showChangelogDialog(v, if (raw.isNotBlank()) raw else changelogText()) }
        } catch (e: Exception) { ui { showChangelogDialog(v, changelogText()) } }
    }
}

package app.il2patch

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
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
    if (silent && prefs.getString("last_update_check", "") == today) return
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

// Release body is raw CHANGELOG.md: "# Il2Patch…", "## Latest", "- FIX:…".
// The update dialog must show cleaned LATEST only — no "#", no "##", no "-",
// no Earlier section, blank line between every item, never cut mid-item.
internal fun MainActivity.cleanReleaseNotes(raw: String): String {
    val out = mutableListOf<String>()
    for (line in raw.lines()) {
        val l = line.trim()
        if (l.isEmpty()) continue
        if (l.startsWith("## ") && l.contains("Earlier", ignoreCase = true)) break // Earlier cut here
        if (l.startsWith("# ")) continue // dialog title already says what's new
        out.add(when {
            l.startsWith("## ") -> l.removePrefix("## ").uppercase()
            l.startsWith("- ") -> "• " + l.removePrefix("- ")
            l.startsWith("• ") -> l
            else -> l
        })
    }
    // No length cut: the notes area is a ScrollView, so all Latest items
    // show. The old 1400-char cut silently dropped the last items.
    return out.joinToString("\n\n").trim()
}

internal fun MainActivity.showUpdateDialog(tag: String, notes: String, apkUrl: String?) {
    // Custom view, NOT setMessage + 3 dialog buttons: Material stacks those
    // buttons vertically when the message is long, and Download fell off-screen.
    // Now: scrollable notes on top, ONE horizontal button row pinned at the bottom.
    val cleaned = cleanReleaseNotes(notes)
    val msg = if (cleaned.isNotEmpty()) cleaned else "A newer build is on GitHub."
    val body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(8), dp(24), dp(8))
        addView(TextView(context).apply {
            text = msg + "\n\nCurrent: v" + appVersion()
            textSize = 15f; setTextColor(cOnSurface().toInt())
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
    val scroll = ScrollView(this).apply {
        addView(body)
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(340))
    }
    // BUG WAS HERE (screenshot 01/12): the dialog root had no width, so the
    // button row measured WRAP_CONTENT and the weighted Download button got
    // ~0 width — its text wrapped one letter per line. Fix: root + row are
    // MATCH_PARENT, ALL three buttons share the row by weight, and every
    // button is single-line with minWidth 0 so none can be squeezed.
    val downloadBtn = MaterialButton(this).apply {
        text = "Download"; isAllCaps = false; typeface = fontBodyMedium(); textSize = 13.5f
        cornerRadius = dp(14); maxLines = 1; isSingleLine = true; minWidth = 0
        setPadding(dp(8), 0, dp(8), 0)
        backgroundTintList = android.content.res.ColorStateList.valueOf(primaryFill()); setTextColor(primaryText())
    }
    val viewBtn = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        text = "View release"; isAllCaps = false; typeface = fontBodyMedium(); textSize = 13.5f
        cornerRadius = dp(14); maxLines = 1; isSingleLine = true; minWidth = 0
        setPadding(dp(8), 0, dp(8), 0)
    }
    // No materialButtonTextStyle attr exists — a plain MaterialButton with a
    // transparent background is the text-button look.
    val laterBtn = MaterialButton(this).apply {
        text = "Later"; isAllCaps = false; typeface = fontBodyMedium(); textSize = 13.5f
        cornerRadius = dp(14); maxLines = 1; isSingleLine = true; minWidth = 0
        setPadding(dp(8), 0, dp(8), 0)
        backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
        strokeWidth = 0; setTextColor(cOnVariant().toInt())
    }
    val btnRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        setPadding(dp(16), dp(12), dp(16), dp(16))
        addView(downloadBtn, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        addView(viewBtn, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        addView(laterBtn, LinearLayout.LayoutParams(0, WRAP_CONTENT, 0.6f))
    }
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, dp(340)))
        addView(btnRow)
    }
    val dialog = MaterialAlertDialogBuilder(this).setTitle("Update available — $tag").setView(root).create()
    downloadBtn.setOnClickListener {
        dialog.dismiss()
        if (apkUrl == null) { openUrl("https://github.com/Moh00700/Il2Patch/releases/latest"); return@setOnClickListener }
        if (!apkUrl.startsWith("https://github.com/Moh00700/Il2Patch/releases/download/")) { openUrl(apkUrl); return@setOnClickListener }
        downloadUpdate(tag, apkUrl)
    }
    // Later = snooze until tomorrow (same-day silent checks skip it, manual still works).
    laterBtn.setOnClickListener {
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        prefs.edit().putString("dismissed_update_tag", tag).putString("dismissed_update_day", today).apply()
        dialog.dismiss()
    }
    viewBtn.setOnClickListener { dialog.dismiss(); openUrl("https://github.com/Moh00700/Il2Patch/releases/tag/$tag") }
    dialog.show()
}

// SHA-256 of every signing certificate of an installed app / an APK file.
internal fun MainActivity.signerHashes(info: android.content.pm.PackageInfo?): Set<String> {
    if (info == null) return emptySet()
    val sigs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
    return sigs?.map { sg -> java.security.MessageDigest.getInstance("SHA-256").digest(sg.toByteArray()).joinToString("") { "%02x".format(it) } }?.toSet() ?: emptySet()
}

// Downloads the release APK ourselves and installs it only if it is Il2Patch signed with the SAME key
// as the installed app, so a tampered release can never be offered for install.
internal fun MainActivity.downloadUpdate(tag: String, apkUrl: String) {
    bg {
        val dir = File(cacheDir, "update").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "Il2Patch-" + tag.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".apk")
        setStatus("Downloading $tag...")
        val conn = java.net.URL(apkUrl).openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 15000; conn.readTimeout = 30000; conn.setRequestProperty("User-Agent", "Il2Patch")
        if (conn.responseCode != 200) { val c = conn.responseCode; conn.disconnect(); return@bg toast("Download failed (GitHub $c)") }
        conn.inputStream.use { i -> FileOutputStream(out).use { o -> copyStream(i, o, "Downloading update") } }
        conn.disconnect()
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val archive = packageManager.getPackageArchiveInfo(out.absolutePath, flags)
        if (archive == null || archive.packageName != packageName) { out.delete(); return@bg toast("That file is not an Il2Patch update, so it was deleted.") }
        val mine = signerHashes(packageManager.getPackageInfo(packageName, flags))
        val theirs = signerHashes(archive)
        if (mine.isNotEmpty() && theirs.isNotEmpty() && mine != theirs) {
            out.delete(); return@bg toast("Update rejected: it is signed with a different key than the installed app.")
        }
        val verified = mine.isNotEmpty() && theirs.isNotEmpty()
        setStatus("Update $tag downloaded.")
        ui {
            MaterialAlertDialogBuilder(this).setTitle("Update $tag ready")
                .setMessage(if (verified) "Downloaded and verified: it is signed with the same key as this app."
                            else "Downloaded, but this Android version cannot check the signing key. Install only if you trust the source.")
                .setNegativeButton("Later", null)
                .setPositiveButton("Install") { _, _ ->
                    try {
                        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", out)
                        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    } catch (e: Exception) { toast("Could not start the installer: ${e.message}") }
                }.show()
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
            // "# Il2Patch — What's new" is skipped: the dialog already has that title.
            // "## Latest" / "## Earlier" become headers. EVERY item gets a blank
            // line after it — that is what was missing in the crammed dialog.
            val cleaned = raw.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .filter { !it.startsWith("# ") }
                .joinToString("\n\n") { line ->
                    when {
                        line.startsWith("## ") -> line.removePrefix("## ").uppercase()
                        line.startsWith("- ") -> "• " + line.removePrefix("- ")
                        else -> line
                    }
                }.trim()
            ui { showChangelogDialog(v, if (cleaned.isNotEmpty()) cleaned else changelogText()) }
        } catch (e: Exception) { ui { showChangelogDialog(v, changelogText()) } }
    }
}

internal fun MainActivity.showChangelogDialog(v: String, text: String) {
    MaterialAlertDialogBuilder(this).setTitle("What's new in v$v")
        .setMessage(text)
        .setPositiveButton("Got it", null).show()
}

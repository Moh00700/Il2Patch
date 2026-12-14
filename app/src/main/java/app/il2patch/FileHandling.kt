package app.il2patch

import android.content.Intent
import android.os.Build
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.R as MR
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

// Opening, closing, backing up and restoring the game files; metadata; saving copies and APKs.
// These are extension functions of MainActivity: same code as before, moved out of the 3,000-line class.

// ---------- FILES INFO card (Start, under Undo all): one outlined block per loaded file ----------
internal fun MainActivity.isPackageName(n: String): Boolean { val l = n.lowercase(); return l.endsWith(".apk") || l.endsWith(".apks") || l.endsWith(".xapk") || l.endsWith(".apkm") }

// APK loaded -> folder buttons off. Folder files loaded -> APK button off. "Close loaded files" switches route.
internal fun MainActivity.updateImportButtons() {
    val apkLoaded = st.apkFile != null
    val folderLoaded = st.apkFile == null && (st.patcher != null || st.metaFile != null)
    fun set(b: MaterialButton?, on: Boolean) { b?.isEnabled = on; b?.alpha = if (on) 1f else 0.4f }
    set(apkImportBtn, !folderLoaded); set(libImportBtn, !apkLoaded); set(metaImportBtn, !apkLoaded)
    closeFilesBtn?.visibility = if (apkLoaded || folderLoaded) View.VISIBLE else View.GONE
    importNote?.let {
        it.text = when {
            apkLoaded -> "An APK is loaded, so the folder import is off. Tap Close loaded files to switch."
            folderLoaded -> "Files from a folder are loaded, so the APK import is off. Tap Close loaded files to switch."
            else -> ""
        }
        it.visibility = if (it.text.isEmpty()) View.GONE else View.VISIBLE
    }
}

internal fun MainActivity.closeFiles() {
    themedDialog().setTitle("Close loaded files?")
        .setMessage("Patches that were not saved to a file or built into an APK are lost. Your backups stay.")
        .setPositiveButton("Close") { _, _ ->
            bg {
                st.dump?.close(); st.dump = null; st.suggestions = emptyList(); st.dumpReport = ""
                st.patcher = null; st.elf = null; st.apkFile = null; st.apkEntry = null; st.bundleFile = null; st.bundleInner = null
                st.srcUri = null; st.srcName = ""; st.metaFile = null; st.metaName = ""
                history.clear(); clearPatched(); lastPatch = null; selectedKeys.clear()
                File(cacheDir, "input.apk").delete(); File(cacheDir, "input.bundle").delete()
                clearMetaCopies()
                prefs.edit().remove("last_meta_path").remove("last_meta_name").apply() // a closed game's metadata must not come back with the next file
                ui {
                    refreshHistory(); renderSuggestions(); sumText.text = summaryLine(); showTech("")
                    if (metaTextReady) metaText.text = "APK: found automatically. For a plain .so, pick global-metadata.dat."
                    refreshHint(); refreshFilesInfo(); refreshPatchSelectedBtn()
                }
                setStatus("Files closed.")
            }
        }.setNegativeButton("Cancel", null).show()
}

/** One loaded file as a small outlined block: dot + name + tag on top, then label / value rows (value may carry its own colour). */
private fun MainActivity.fileBlock(name: String, tag: String, dot: Int, rows: List<Triple<String, String, Int?>>, warn: String? = null): LinearLayout {
    val b = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(Ui.BLOCK_H), dp(Ui.BLOCK_V), dp(Ui.BLOCK_H), dp(Ui.BLOCK_V)); background = outlineDrawable(Ui.R_FIELD) }
    b.addView(LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(TextView(context).apply { text = "●"; textSize = 10f; setTextColor(dot) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
        addView(TextView(context).apply { text = name; typeface = android.graphics.Typeface.create(fontMono(), android.graphics.Typeface.BOLD); textSize = 14f; setTextColor(cOnSurface()); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(TextView(context).apply { text = tag; typeface = fontTitle(); textSize = 10.5f; letterSpacing = 0.1f; setTextColor(cPrimary()); setPadding(dp(8), 0, 0, 0) })
    })
    for ((k, v, color) in rows) b.addView(LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0)
        addView(TextView(context).apply { text = k; textSize = 12.5f; typeface = fontBody(); setTextColor(cOnVariant()) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 0.38f))
        addView(TextView(context).apply { text = v; textSize = 13f; typeface = fontMono(); setTextColor(color ?: cOnSurface()) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 0.62f))
    })
    if (warn != null) b.addView(TextView(this).apply {
        text = "⚠  $warn"; textSize = 12f; typeface = fontBody(); setTextColor(cWarning()); setLineSpacing(0f, 1.1f); setPadding(0, dp(10), 0, 0)
    })
    return b
}

internal fun MainActivity.refreshFilesInfo() {
    updateImportButtons()
    if (!filesInfoBodyReady) return
    filesInfoBody.removeAllViews()
    val hasLib = st.patcher != null
    val hasMeta = st.metaFile != null
    filesInfoStatus.text = if (!hasLib && !hasMeta) "No Files Loaded." else ""
    filesInfoStatus.visibility = if (!hasLib && !hasMeta) View.VISIBLE else View.GONE
    fun add(v: View) { filesInfoBody.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(10) }) }
    if (hasLib) {
        val label = (if (st.apkFile != null) (st.apkEntry ?: "libil2cpp.so") else st.srcName.ifEmpty { "libil2cpp.so" }).substringAfterLast('/') // file name only, no folders
        val e = st.elf
        val rows = ArrayList<Triple<String, String, Int?>>()
        rows.add(Triple("Size", "%.2f MB".format(st.patcher!!.size() / 1048576.0), null))
        if (e == null) rows.add(Triple("Format", "Not an ELF file (raw hex only)", cWarning()))
        else {
            val abi = e.abiName()
            prefs.edit().putString("last_arch", abi ?: e.archName()).apply() // shown on the "Continue" card next time
            rows.add(Triple("Architecture", (abi ?: e.archName()) + if (abi != null) "  ·  ${e.archName()}" else "", if (e.isPatchableArch) cSuccess() else cError()))
            rows.add(Triple("Segments", "${e.segments.size} loadable", null))
        }
        add(fileBlock(label, "LIBRARY", if (e != null && e.isPatchableArch) cSuccess() else cWarning(), rows, e?.let { archNote(it) }))
    }
    if (hasMeta) {
        val d = st.dump
        val rows = ArrayList<Triple<String, String, Int?>>()
        rows.add(Triple("Size", "%.2f MB".format((st.metaFile?.length() ?: 0L) / 1048576.0), null))
        if (d != null) {
            rows.add(Triple("Analysis", "Done", cSuccess()))
            rows.add(Triple("Methods", "%,d".format(d.resolvedMethods), null))
            rows.add(Triple("Suggestions", "%,d".format(st.suggestions.size), null))
        } else rows.add(Triple("Analysis", "Not run yet", cOnVariant()))
        add(fileBlock("global-metadata.dat", "METADATA", if (d != null) cSuccess() else cOnVariant(), rows))
    }
}

// 1. Auto-backup: timestamped, newest 3 overall, identical content stored once, in filesDir/backups/
internal fun MainActivity.backupDir(): File = File(filesDir, "backups").apply { mkdirs() }

internal fun MainActivity.backupOriginal() {
    try {
        val name = (st.srcName.ifEmpty { "libil2cpp.so" }).replace(Regex("[^A-Za-z0-9._-]"), "_")
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", java.util.Locale.US).format(java.util.Date())
        val sha = sha256(work)
        val all = backupDir().listFiles()?.filter { it.name.endsWith(".bak") } ?: emptyList()
        // Same bytes as ANY existing backup (whatever the source file was called)? Reuse it, store nothing new.
        val same = all.filter { prefs.getString("bak_sha_" + it.name, null) == sha }.maxByOrNull { it.name }
        if (same != null) { backupFile = same; prefs.edit().putString("orig_sha", sha).putString("orig_name", name).apply(); return }
        val b = File(backupDir(), "${stamp}__$name.bak")
        FileInputStream(work).use { i -> FileOutputStream(b).use { o -> copyStream(i, o, "Backing up original") } }
        backupFile = b
        prefs.edit().putString("orig_sha", sha).putString("orig_name", name).putString("bak_sha_" + b.name, sha).apply()
        // Keep only the newest 3 backups overall (each is a full copy, often 70+ MB).
        val keep = (all + b).sortedByDescending { it.name }
        keep.drop(3).forEach { old -> old.delete(); prefs.edit().remove("bak_sha_" + old.name).apply() }
    } catch (e: Exception) { log("Backup failed: $e") }
}

internal fun MainActivity.restoreBackup() {
    val list = backupDir().listFiles()?.filter { it.name.endsWith(".bak") }?.sortedByDescending { it.name } ?: emptyList()
    if (list.isEmpty()) return toast("No backup yet — load a file first")
    val labels = list.map { f ->
        val stamp = f.name.substringBefore("__").replace('_', ' ').replace(Regex("(\\d\\d)-(\\d\\d)-(\\d\\d)$"), "$1:$2")
        val nm = f.name.substringAfter("__").removeSuffix(".bak").let { if (it.length > 30) it.take(14) + "…" + it.takeLast(14) else it }
        "$stamp\n$nm  (${f.length() / (1024 * 1024)} MB)"
    }.toTypedArray()
    val totalMb = list.sumOf { it.length() } / (1024 * 1024)
    themedDialog().setTitle("Backups — $totalMb MB used")
        .setItems(labels) { _, i ->
            val f = list[i]
            themedDialog().setTitle(f.name.removeSuffix(".bak"))
                .setPositiveButton("Restore") { _, _ -> if (st.patcher == null) toast("Open a file first, then restore") else restoreBackupFile(f) }
                .setNegativeButton("Delete") { _, _ ->
                    if (f.delete()) { toast("Backup deleted"); if (backupFile == f) backupFile = null } else toast("Could not delete it")
                }
                .setNeutralButton("Cancel", null).show()
        }
        .setNeutralButton("Delete all") { _, _ ->
            themedDialog().setTitle("Delete all backups?").setMessage("This frees $totalMb MB. Restore will no longer be possible until you load a file again.")
                .setPositiveButton("Delete all") { _, _ -> list.forEach { it.delete() }; backupFile = null; toast("All backups deleted") }
                .setNegativeButton("Cancel", null).show()
        }
        .setNegativeButton("Close", null).show()
}

internal fun MainActivity.restoreBackupFile(b: File) {
    // The backup may be written back to YOUR original file only if it is the backup of the file that is
    // loaded now (same checksum as the pristine copy taken at load). Any other backup only restores the
    // in-app working copy, so we can never overwrite a different game's file.
    val bakSha = prefs.getString("bak_sha_" + b.name, null)
    val sameFile = bakSha != null && bakSha == prefs.getString("orig_sha", null)
    bg {
        FileInputStream(b).use { i -> FileOutputStream(work).use { o -> copyStream(i, o, "Restoring backup") } }
        st.patcher = Patcher(work)
        history.clear(); clearPatched(); lastPatch = null
        ui { refreshFilesInfo(); refreshHistory(); renderSuggestions(); refreshRecent() }
        val uri = st.srcUri
        var note = ""
        if (uri != null && st.apkFile == null) {
            note = when {
                !sameFile -> " (in the app only: this backup is of a different file)"
                !isWritable(uri) -> " (in the app only: the original file is read-only)"
                else -> try {
                    val current = try { contentResolver.openInputStream(uri)?.use { sha256(it) } } catch (_: Exception) { null }
                    if (current == bakSha) " (the original file was already unmodified)"
                    else {
                        (contentResolver.openOutputStream(uri, "wt") ?: throw IllegalStateException("cannot open original for writing")).use { o ->
                            FileInputStream(b).use { i -> copyStream(i, o, "Writing original back") }
                        }
                        " and written back to the original file"
                    }
                } catch (e: Exception) { log("Write-back failed: $e"); " in the app, but writing the original FAILED: ${e.message ?: e.javaClass.simpleName}" }
            }
        }
        setStatus("Original restored from backup"); toast("Restored: ${b.name}$note")
    }
}

// Continue-with-last-game fix: the .so was remembered (last_uri) but metadata was only in
// memory (st.metaFile). The picked metadata IS copied to filesDir/meta_*.dat, so remember
// that copy's path + name in prefs and restore it on start / on Continue.
// "Continue with last game" -> Clear: forget the remembered game and its saved metadata copy.
internal fun MainActivity.forgetLastGame() {
    prefs.edit().remove("last_uri").remove("last_name").remove("last_arch").remove("last_meta_path").remove("last_meta_name").apply()
    if (st.metaFile == null) clearMetaCopies()
    toast("Cleared")
}

// Metadata copies (20-40 MB each) live in filesDir/meta so backup rules can exclude them.
internal fun MainActivity.metaDir(): File = File(filesDir, "meta").apply { mkdirs() }

internal fun MainActivity.clearMetaCopies() {
    metaDir().listFiles()?.forEach { it.delete() }
    filesDir.listFiles { f -> f.name.startsWith("meta_") }?.forEach { it.delete() } // copies from older versions
}

internal fun MainActivity.restoreLastMetadata(): Boolean {
    if (st.metaFile != null && st.metaFile!!.exists()) return true
    val path = prefs.getString("last_meta_path", null) ?: return false
    val f = File(path)
    if (!f.exists() || !isValidMetadata(f)) { prefs.edit().remove("last_meta_path").remove("last_meta_name").apply(); return false }
    st.metaFile = f; st.metaName = prefs.getString("last_meta_name", "global-metadata.dat") ?: "global-metadata.dat"
    return true
}

internal fun MainActivity.isValidMetadata(f: File): Boolean {
    if (f.length() < 4) return false
    val b = ByteArray(4); FileInputStream(f).use { it.read(b) }
    return b[0] == 0xAF.toByte() && b[1] == 0x1B.toByte() && b[2] == 0xB1.toByte() && b[3] == 0xFA.toByte()
}

internal fun MainActivity.pickMeta() {
    val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" }
    @Suppress("DEPRECATION") startActivityForResult(i, MainActivity.REQ_PICK_META)
}

internal fun MainActivity.extractMetaFromApk(apk: File): File? {
    val out = File(metaDir(), "meta_apk.dat")
    java.util.zip.ZipFile(apk).use { z ->
        val e = z.entries().toList().firstOrNull { it.name.endsWith("global-metadata.dat") } ?: return null
        z.getInputStream(e).use { i -> FileOutputStream(out).use { o -> copyStream(i, o, "Extracting metadata") } }
    }
    return out
}

internal fun MainActivity.pickFile(apk: Boolean = false) {
    apkPick = apk
    val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
    }
    @Suppress("DEPRECATION") startActivityForResult(i, MainActivity.REQ_PICK)
}

internal fun MainActivity.pickText(req: Int) {
    val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" }
    @Suppress("DEPRECATION") startActivityForResult(i, req)
}

internal fun MainActivity.createDoc(req: Int, mime: String, title: String) {
    val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE); type = mime; putExtra(Intent.EXTRA_TITLE, title)
    }
    @Suppress("DEPRECATION") startActivityForResult(i, req)
}

internal fun MainActivity.copyStream(input: InputStream, output: OutputStream, label: String): Long {
    val buf = ByteArray(1 shl 16); var total = 0L; var next = 8L shl 20
    while (true) {
        val n = input.read(buf); if (n < 0) break
        output.write(buf, 0, n); total += n
        if (total >= next) { next += 8L shl 20; setStatus("$label... ${total shr 20} MB") }
    }
    return total
}

/** Size the file provider reports for [uri], or -1 when it does not say. */
internal fun MainActivity.querySize(uri: Uri): Long {
    var n = -1L
    try {
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) { val i = c.getColumnIndex(OpenableColumns.SIZE); if (i >= 0 && !c.isNull(i)) n = c.getLong(i) }
        }
    } catch (_: Exception) {}
    return n
}

/** Free bytes where the working copies live (app storage). */
internal fun MainActivity.freeBytes(): Long = try { filesDir.usableSpace } catch (_: Exception) { Long.MAX_VALUE }

/** Shows a "not enough space" dialog and returns true when [needed] bytes do not fit. */
internal fun MainActivity.lowOnSpace(needed: Long, what: String): Boolean {
    val msg = SpaceCheck.problem(needed, freeBytes(), what) ?: return false
    ui { themedDialog().setTitle("Not enough storage").setMessage(msg).setPositiveButton("OK", null).show() }
    setStatus("Not enough free space.")
    return true
}

/** Copies [uri] into [dest] and checks that everything arrived. Returns false (after telling the user) when the copy is short. */
internal fun MainActivity.copyUriChecked(uri: Uri, dest: File, label: String, expected: Long): Boolean {
    val written = (contentResolver.openInputStream(uri) ?: run { toast("Could not open that file"); return false })
        .use { i -> FileOutputStream(dest).use { o -> copyStream(i, o, label) } }
    if (expected > 0 && written < expected) {
        dest.delete()
        toast("The file copy is incomplete (${written shr 20} of ${expected shr 20} MB). Check the file and try again.")
        log("Copy incomplete: $written of $expected bytes")
        return false
    }
    return true
}

internal fun MainActivity.queryName(uri: Uri): String {
    var n = "file.bin"
    contentResolver.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) { val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (i >= 0) n = c.getString(i) ?: n }
    }
    return n
}

internal fun MainActivity.loadSource(uri: Uri) {
    bg {
        st.dump?.close(); st.dump = null; st.suggestions = emptyList(); st.dumpReport = ""
        // New file: drop the previous game's undo history so it can't be written into this one.
        history.clear(); clearPatched(); lastPatch = null
        ui { showTech(""); sumText.text = summaryLine(); refreshHistory(); renderSuggestions(); refreshHint() }
        readOnlyWarned = false
        val name = queryName(uri); st.srcUri = uri; st.srcName = name; st.patcher = null
        prefs.edit().putString("last_uri", uri.toString()).putString("last_name", name).apply() // 12. remember last game
        val lname = name.lowercase()
        val isBundle = lname.endsWith(".apks") || lname.endsWith(".xapk") || lname.endsWith(".apkm")
        val expected = querySize(uri)
        if (lowOnSpace(SpaceCheck.forLoad(expected, lname.endsWith(".apk"), isBundle), "open this file")) return@bg
        if (isBundle) {
            val bf = File(cacheDir, "input.bundle")
            if (!copyUriChecked(uri, bf, "Copying bundle", expected)) return@bg
            autoPickFromBundle(bf)
        } else if (lname.endsWith(".apk")) {
            st.bundleFile = null; st.bundleInner = null
            val f = File(cacheDir, "input.apk")
            if (!copyUriChecked(uri, f, "Copying APK", expected)) return@bg
            st.apkFile = f; st.apkEntry = null
            // No picker: libil2cpp.so is auto-picked from the APK (arm64 first),
            // and global-metadata.dat is pulled out in the same step. The old
            // "Pick the file to patch" dialog listed every .so in the APK
            // (Firebase, AppLovin, burst, ...) and made you hunt for the one
            // that matters. It only still appears if the APK has no libil2cpp.so.
            autoPickFromApk(f)
        } else {
            st.apkFile = null; st.apkEntry = null; st.bundleFile = null; st.bundleInner = null
            if (!copyUriChecked(uri, work, "Loading", expected)) return@bg
            finishLoad(name, restoreMeta = false)
        }
    }
}

// Split bundle (.apks / .xapk / .apkm): libil2cpp.so usually sits in a config split
// (e.g. split_config.arm64_v8a.apk) while global-metadata.dat sits in base.apk.
// Find both, then continue as a normal APK load. Runs inside loadSource's bg{}.
internal fun MainActivity.autoPickFromBundle(bundle: File) {
    val inners = try { ApkTools.listInnerApks(bundle) } catch (e: Exception) { ui { toast("Could not read this bundle: ${e.message}") }; return }
    if (inners.isEmpty()) { ui { toast("No APK files found inside this bundle") }; return }
    val inApk = File(cacheDir, "input.apk"); val probe = File(cacheDir, "probe.apk")
    val libs = ArrayList<Triple<String, String, Long>>() // inner apk, lib path inside it, size
    var metaFile: File? = null
    try {
        for (n in inners) {
            java.util.zip.ZipFile(bundle).use { z ->
                val e = z.getEntry(n) ?: return@use
                z.getInputStream(e).use { i -> FileOutputStream(probe).use { o -> copyStream(i, o, "Scanning ${n.substringAfterLast('/')}") } }
            }
            if (metaFile == null) {
                val m = try { extractMetaFromApk(probe) } catch (_: Exception) { null }
                if (m != null && isValidMetadata(m)) metaFile = m
            }
            val lp = ApkTools.listCandidates(probe).firstOrNull { it.endsWith("libil2cpp.so") }
            if (lp != null) {
                val size = java.util.zip.ZipFile(probe).use { it.getEntry(lp)?.size ?: -1L }
                libs.add(Triple(n, lp, size))
            }
        }
    } catch (e: Exception) { ui { toast("Could not scan this bundle: ${e.message}") }; return }
    finally { probe.delete() }
    if (libs.isEmpty()) { ui { toast("No libil2cpp.so found in this bundle") }; setStatus("No libil2cpp.so found."); return }
    val sorted = libs.sortedBy { AbiPick.rank(AbiPick.abiOf(it.second)) }
    fun load(inner: String) {
        java.util.zip.ZipFile(bundle).use { z ->
            val e = z.getEntry(inner) ?: return
            z.getInputStream(e).use { i -> FileOutputStream(inApk).use { o -> copyStream(i, o, "Extracting ${inner.substringAfterLast('/')}") } }
        }
        st.bundleFile = bundle; st.bundleInner = inner; st.apkFile = inApk; st.apkEntry = null
        val mf = metaFile
        if (mf != null) {
            val old = st.metaFile; if (old != null && old != mf) old.delete()
            st.metaFile = mf; st.metaName = "global-metadata.dat (from ${st.srcName})"
            prefs.edit().putString("last_meta_path", mf.absolutePath).putString("last_meta_name", st.metaName).apply()
        }
        autoPickFromApk(inApk)
    }
    if (sorted.size == 1) { load(sorted[0].first); return }
    ui { showAbiDialog(sorted.map { Pair(it.second, it.third) }) { idx -> bg { load(sorted[idx].first) } } }
}

// APK import, no picking: find libil2cpp.so, preferring arm64-v8a, extract it
// to work, and pull global-metadata.dat out of the same APK — so one APK
// pick loads BOTH files. Runs inside loadSource's bg{} — never on the UI thread.
internal fun MainActivity.autoPickFromApk(apk: File, chosen: String? = null) {
    val names = ApkTools.listCandidates(apk)
    // lib/<abi>/libil2cpp.so. One ABI: load it. More than one (e.g. arm64-v8a and armeabi-v7a):
    // ask which one, arm64-v8a listed first.
    val libs = names.filter { it.endsWith("libil2cpp.so") }.sortedBy { AbiPick.rank(AbiPick.abiOf(it)) }
    if (chosen == null && libs.size > 1) {
        val sizes = try { java.util.zip.ZipFile(apk).use { z -> libs.map { z.getEntry(it)?.size ?: -1L } } } catch (_: Exception) { libs.map { -1L } }
        ui { showAbiDialog(libs.indices.map { Pair(libs[it], sizes[it]) }) { idx -> bg { autoPickFromApk(apk, libs[idx]) } } }
        return
    }
    val lib = chosen ?: libs.firstOrNull()
    if (lib == null) { // only libil2cpp.so is offered: no list of other .so files
        ui { toast("No libil2cpp.so in this APK. Il2Patch works with Unity IL2CPP games only.") }
        setStatus("No libil2cpp.so found in this APK.")
        return
    }
    try {
        java.util.zip.ZipFile(apk).use { z ->
            val e = z.getEntry(lib) ?: run { ui { toast("Could not find $lib in the APK") }; return }
            z.getInputStream(e).use { i -> FileOutputStream(work).use { o -> copyStream(i, o, "Extracting libil2cpp.so") } }
        }
    } catch (e: Exception) { ui { toast("Could not read libil2cpp.so from this APK: ${e.message}") }; return }
    st.apkEntry = lib
    // Metadata from the same APK — no second pick. Replaces any older metadata
    // (it belongs to whatever game was loaded before, not this APK).
    try {
        val mf = extractMetaFromApk(apk)
        if (mf != null && isValidMetadata(mf)) {
            val old = st.metaFile; if (old != null && old != mf) old.delete()
            st.metaFile = mf; st.metaName = "global-metadata.dat (from ${st.srcName})"
            prefs.edit().putString("last_meta_path", mf.absolutePath).putString("last_meta_name", st.metaName).apply()
        }
    } catch (_: Exception) { /* metadata stays as-is — Analyse will ask for it */ }
    finishLoad("${st.srcName} > $lib (auto) + metadata")
}

/** One-line warning for library types the patcher cannot handle well, or null when all is fine. */
internal fun archNote(e: ElfInfo): String? = when {
    !e.isPatchableArch -> "${e.abiName() ?: e.archName()} libraries cannot be patched with ARM code. Patching is turned off for this file."
    e.machine == 0x28 -> "32-bit ARM: each function is Thumb or ARM code, and Analyse finds out which. Run Analyse before patching by address; raw hex always works. arm64-v8a is the safer choice if the APK has it."
    else -> null
}

internal fun MainActivity.finishLoad(label: String, restoreMeta: Boolean = true) {
    backupOriginal() // 1. pristine backup BEFORE any patch can touch the file
    val p = Patcher(work); st.patcher = p
    val e = ElfInfo.parse(work); st.elf = e
    val desc = if (e == null) "Not an ELF file (raw hex editing only)" else "ELF ${e.archName()}, ${e.segments.size} loadable segments"
    if (e != null) { val note = archNote(e); toast("Loaded ${e.abiName() ?: e.archName()} library" + (if (note != null) ". $note" else "")) }
    if (restoreMeta) restoreLastMetadata() // loose .so from a folder: metadata only if YOU import it
    ui { patchResult.text = "Nothing yet."; refreshHint(); refreshFilesInfo(); if (metaTextReady && st.metaName.isNotEmpty()) metaText.text = "Metadata: ${st.metaName}" }
    setStatus("Ready: $label"); log("Loaded $label")
}

internal fun MainActivity.saveCopy() {
    if (st.patcher == null) return toast("Open a file first")
    val entry = st.apkEntry; val name = if (entry != null) entry.substringAfterLast('/') else st.srcName
    createDoc(MainActivity.REQ_SAVE_COPY, "application/octet-stream", name)
}

internal fun MainActivity.buildApk() {
    if (st.patcher == null || st.apkFile == null || st.apkEntry == null) return toast("Open an .apk and pick a file inside it first")
    val bundleExt = listOf(".apks", ".xapk", ".apkm").firstOrNull { st.srcName.lowercase().endsWith(it) }
    if (st.bundleFile != null && bundleExt != null) createDoc(MainActivity.REQ_BUILD_APK, "application/octet-stream", st.srcName.dropLast(bundleExt.length) + "_patched" + bundleExt)
    else createDoc(MainActivity.REQ_BUILD_APK, "application/vnd.android.package-archive", st.srcName.removeSuffix(".apk") + "_patched.apk")
}

// After Build patched APK: offer Install (single APK) and Share straight away.
internal fun MainActivity.showBuiltDialog(uri: Uri, isBundle: Boolean) {
    val b = themedDialog().setTitle(if (isBundle) "Patched bundle saved" else "Patched APK saved")
        .setMessage(if (isBundle) "Install it with a split-APK installer such as SAI. Uninstall the original game first (the signature differs)."
                    else "Uninstall the original game first (the signature differs), then tap Install.")
        .setNegativeButton("Done", null)
        .setNeutralButton("Share") { _, _ ->
            try {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share patched file"))
            } catch (e: Exception) { toast("Could not share: ${e.message}") }
        }
    if (!isBundle) b.setPositiveButton("Install") { _, _ ->
        try {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) { toast("Could not start the installer — open the saved file from your Files app") }
    }
    b.show()
}

internal fun MainActivity.saveText() { createDoc(MainActivity.REQ_SAVE_PATCHES, "text/plain", "patches.txt") }

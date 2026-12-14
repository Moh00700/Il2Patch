package app.il2patch

/** Disk-space estimates and messages (pure, unit-tested). */
object SpaceCheck {
    private const val MB = 1L shl 20
    private const val MARGIN = 128 * MB

    /** Space needed to load a file of [size] bytes: the APK copy, the extracted library and some headroom. */
    fun forLoad(size: Long, isApk: Boolean, isBundle: Boolean): Long = when {
        size <= 0 -> 0
        isBundle -> size * 2 + MARGIN
        isApk -> size + 256 * MB
        else -> size + 64 * MB
    }

    /** Space needed to build a patched APK: unsigned copy + signed copy in cache, plus the file written to the chosen folder. */
    fun forBuild(apkSize: Long, bundleSize: Long): Long = (if (bundleSize > 0) bundleSize * 3 else apkSize * 3) + MARGIN

    fun format(bytes: Long): String = when {
        bytes >= 1L shl 30 -> String.format(java.util.Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
        else -> (bytes / MB).toString() + " MB"
    }

    /** null when there is enough room, otherwise a message the user can act on. */
    fun problem(needed: Long, free: Long, what: String): String? =
        if (needed <= 0 || free >= needed) null
        else "Not enough free space to $what. About ${format(needed)} is needed and ${format(free)} is free. Free some space (Settings > Clear cache also helps) and try again."
}

/** Crash and error log kept on the phone, newest entries last, capped in size (pure, unit-tested). */
object CrashLog {
    const val MAX_CHARS = 40_000

    fun entry(time: String, version: String, device: String, thread: String, error: Throwable): String {
        val sb = StringBuilder()
        sb.append("=== ").append(time).append("  v").append(version).append("  ").append(device).append("  thread=").append(thread).append(" ===\n")
        var t: Throwable? = error; var depth = 0
        while (t != null && depth < 4) {
            sb.append(if (depth == 0) "" else "Caused by: ").append(t.toString()).append('\n')
            t.stackTrace.take(14).forEach { sb.append("    at ").append(it).append('\n') }
            t = t.cause; depth++
        }
        return sb.toString()
    }

    /** Appends [entry] to [existing] and drops the oldest text if the log grows past [max]. */
    fun append(existing: String, entry: String, max: Int = MAX_CHARS): String {
        val all = if (existing.isEmpty()) entry else existing.trimEnd('\n') + "\n\n" + entry
        if (all.length <= max) return all
        val cut = all.length - max
        val nl = all.indexOf("\n=== ", cut)       // restart at a whole entry when possible
        return if (nl >= 0) all.substring(nl + 1) else all.substring(cut)
    }
}

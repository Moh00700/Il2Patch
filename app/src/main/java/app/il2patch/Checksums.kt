package app.il2patch

import java.io.File
import java.security.MessageDigest

/** Reads a SHA256SUMS.txt (the output of `sha256sum`) and hashes files, so a downloaded update can be checked. */
object Checksums {
    /** "hash  filename" lines → filename to lowercase hash. Lines that do not look like that are ignored. */
    fun parse(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.length < 66) continue
            val hash = line.substring(0, 64).lowercase()
            if (!hash.all { it in '0'..'9' || it in 'a'..'f' }) continue
            val rest = line.substring(64)
            if (rest.isEmpty() || !rest[0].isWhitespace()) continue
            val name = rest.trim().removePrefix("*")
            if (name.isNotEmpty()) out[name] = hash
        }
        return out
    }

    fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { i ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    enum class Result { OK, MISMATCH, NOT_LISTED }

    /** [sums] is the text of SHA256SUMS.txt; [name] is the downloaded file's name on the release page. */
    fun check(sums: String, name: String, actualHash: String): Result {
        val want = parse(sums)[name] ?: return Result.NOT_LISTED
        return if (want == actualHash.lowercase()) Result.OK else Result.MISMATCH
    }
}

package app.il2patch

import android.content.Context
import com.android.apksig.ApkSigner
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipExtraField
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.File
import java.util.Collections
import java.util.zip.CRC32
import java.util.zip.ZipEntry

object ApkTools {
    // Uncompressed .so files are aligned to 16 KB so the APK also installs on 16 KB-page Android 15+ devices
    // (16384 is a multiple of the old 4096, so older devices are unaffected).
    private const val SO_ALIGN = 16384

    /** Native libraries and il2cpp metadata inside an APK, il2cpp files first. */
    fun listCandidates(apk: File): List<String> {
        java.util.zip.ZipFile(apk).use { z ->
            val names = z.entries().toList()
                .map { it.name }
                .filter { !it.endsWith("/") && (it.endsWith(".so") || it.endsWith("global-metadata.dat")) }
            return names.sortedWith(
                compareByDescending<String> { it.contains("il2cpp") || it.contains("metadata") }.thenBy { it }
            )
        }
    }

    /**
     * Copies every entry of [inApk] unchanged (compressed data is copied raw, not recompressed),
     * replaces [entryName] with [newData], keeps stored entries aligned (16384 for .so),
     * then signs the result with v1+v2+v3 using this device's own key.
     */
    fun buildSignedApk(
        context: Context,
        inApk: File,
        entryName: String?,
        newData: File?,
        outApk: File,
        progress: (String) -> Unit
    ) {
        val unsigned = File(context.cacheDir, "unsigned.apk")
        unsigned.delete()
        outApk.delete()

        // entryName/newData null = just re-sign (used for the other APKs in a split bundle)
        val crc = CRC32()
        if (newData != null) {
            progress("Computing checksum...")
            newData.inputStream().use { i ->
                val b = ByteArray(1 shl 16)
                while (true) {
                    val n = i.read(b)
                    if (n < 0) break
                    crc.update(b, 0, n)
                }
            }
        }

        progress("Repacking APK...")
        ZipFile(inApk).use { zf ->
            ZipArchiveOutputStream(unsigned).use { zos ->
                for (e in Collections.list(zf.entries)) {
                    val name = e.name
                    val isOldSignature = name.startsWith("META-INF/") &&
                        (name.endsWith(".SF") || name.endsWith(".RSA") || name.endsWith(".DSA") ||
                            name.endsWith(".EC") || name == "META-INF/MANIFEST.MF")
                    if (isOldSignature) continue

                    if (newData != null && name == entryName) {
                        val ne = ZipArchiveEntry(name)
                        ne.method = ZipEntry.STORED
                        ne.size = newData.length()
                        ne.crc = crc.value
                        ne.setAlignment(if (name.endsWith(".so")) SO_ALIGN else 4)
                        zos.putArchiveEntry(ne)
                        newData.inputStream().use { it.copyTo(zos) }
                        zos.closeArchiveEntry()
                    } else {
                        val ne = ZipArchiveEntry(e)
                        ne.setExtraFields(arrayOf<ZipExtraField>())
                        if (ne.method == ZipEntry.STORED && !name.endsWith("/")) {
                            ne.setAlignment(if (name.endsWith(".so")) SO_ALIGN else 4)
                        }
                        zf.getRawInputStream(e).use { zos.addRawArchiveEntry(ne, it) }
                    }
                }
            }
        }

        progress("Signing APK...")
        val (key, cert, _) = SigningKeys.current(context)
        val signer = ApkSigner.SignerConfig.Builder("il2patch", key, listOf(cert)).build()
        ApkSigner.Builder(listOf(signer))
            .setInputApk(unsigned)
            .setOutputApk(outApk)
            .setCreatedBy("Il2Patch")
            .setV1SigningEnabled(true)
            .setV2SigningEnabled(true)
            .setV3SigningEnabled(true)
            .setV4SigningEnabled(false)
            .build()
            .sign()
        unsigned.delete()
        // Check our own work: a bad signature would only show up as "App not installed" later.
        progress("Verifying signature...")
        val check = com.android.apksig.ApkVerifier.Builder(outApk).build().verify()
        if (!check.isVerified) {
            val why = check.errors.firstOrNull()?.toString() ?: "unknown reason"
            outApk.delete()
            throw IllegalStateException("The signed APK failed its own signature check ($why)")
        }
    }

    private fun isInnerApk(name: String) = !name.endsWith("/") && name.lowercase().endsWith(".apk")

    /** APKs inside a .apks/.xapk/.apkm bundle, most likely to hold libil2cpp.so first. */
    fun listInnerApks(bundle: File): List<String> {
        java.util.zip.ZipFile(bundle).use { z ->
            fun rank(n: String): Int { val l = n.lowercase(); return when {
                "arm64" in l -> 0; "armeabi" in l || "v7a" in l -> 1; "x86_64" in l -> 2; "x86" in l -> 3; else -> 4 } }
            return z.entries().toList().map { it.name }.filter { isInnerApk(it) }.sortedBy { rank(it) }
        }
    }

    private fun crcOf(f: File): Long {
        val c = CRC32(); val b = ByteArray(1 shl 16)
        f.inputStream().use { i -> while (true) { val n = i.read(b); if (n < 0) break; c.update(b, 0, n) } }
        return c.value
    }

    /**
     * Split bundle: copies every entry, replaces [entryName] inside the APK [innerName] with
     * [newData], and re-signs EVERY APK in the bundle with this device's key. Android only
     * installs splits that all share one signer.
     */
    fun buildSignedBundle(
        context: Context,
        bundle: File,
        innerName: String,
        entryName: String,
        newData: File,
        outBundle: File,
        progress: (String) -> Unit
    ) {
        outBundle.delete()
        val tmpIn = File(context.cacheDir, "bundle_in.apk")
        val tmpOut = File(context.cacheDir, "bundle_out.apk")
        try {
            ZipFile(bundle).use { zf ->
                ZipArchiveOutputStream(outBundle).use { zos ->
                    val all = Collections.list(zf.entries)
                    val total = all.count { isInnerApk(it.name) }; var done = 0
                    for (e in all) {
                        if (isInnerApk(e.name)) {
                            done++
                            progress("Signing ${e.name.substringAfterLast('/')} ($done/$total)...")
                            zf.getInputStream(e).use { i -> tmpIn.outputStream().use { o -> i.copyTo(o) } }
                            if (e.name == innerName) buildSignedApk(context, tmpIn, entryName, newData, tmpOut, progress)
                            else buildSignedApk(context, tmpIn, null, null, tmpOut) { }
                            // Keep the original storage method (bundles usually ship inner APKs uncompressed).
                            val ne = ZipArchiveEntry(e.name)
                            if (e.method == ZipEntry.STORED) { ne.method = ZipEntry.STORED; ne.size = tmpOut.length(); ne.crc = crcOf(tmpOut) }
                            zos.putArchiveEntry(ne)
                            tmpOut.inputStream().use { it.copyTo(zos) }
                            zos.closeArchiveEntry()
                        } else {
                            val ne = ZipArchiveEntry(e)
                            ne.setExtraFields(arrayOf<ZipExtraField>())
                            zf.getRawInputStream(e).use { zos.addRawArchiveEntry(ne, it) }
                        }
                    }
                }
            }
        } finally { tmpIn.delete(); tmpOut.delete() }
    }
}

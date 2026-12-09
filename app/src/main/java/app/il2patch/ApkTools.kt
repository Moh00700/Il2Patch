package app.il2patch

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.android.apksig.ApkSigner
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipExtraField
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Collections
import java.util.Date
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import javax.security.auth.x500.X500Principal

object ApkTools {
    // Uncompressed .so files are aligned to 16 KB so the APK also installs on 16 KB-page Android 15+ devices
    // (16384 is a multiple of the old 4096, so older devices are unaffected).
    private const val SO_ALIGN = 16384

    private const val KS_ALIAS = "il2patch_patch_key"

    /**
     * Returns this install's own signing key, creating it in Android Keystore on first use.
     * The private key never leaves the device. It is lost if Il2Patch is uninstalled
     * or its data is cleared.
     */
    @Synchronized
    private fun signingKey(): Pair<PrivateKey, X509Certificate> {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(KS_ALIAS)) {
            val spec = KeyGenParameterSpec.Builder(KS_ALIAS, KeyProperties.PURPOSE_SIGN)
                .setKeySize(2048)
                // SHA-1 is needed for v1 signatures of APKs with a very old minSdk
                .setDigests(
                    KeyProperties.DIGEST_SHA1,
                    KeyProperties.DIGEST_SHA256,
                    KeyProperties.DIGEST_SHA512
                )
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setCertificateSubject(X500Principal("CN=Il2Patch"))
                .setCertificateNotBefore(Date(0L))
                .setCertificateNotAfter(Date(4102444800000L)) // year 2100
                .build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").run {
                initialize(spec)
                generateKeyPair()
            }
        }
        val key = ks.getKey(KS_ALIAS, null) as PrivateKey
        val cert = ks.getCertificate(KS_ALIAS) as X509Certificate
        return key to cert
    }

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
        val (key, cert) = signingKey()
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

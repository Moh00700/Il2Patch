package app.il2patch

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Date
import javax.security.auth.x500.X500Principal

/**
 * Which key signs patched APKs.
 *  - Portable key: made by Il2Patch, kept in the app's private storage, can be exported to a password-protected
 *    file and imported again (reinstall, new phone). Same key = a re-patched game installs over the old one.
 *  - Phone key (older installs): lives in Android Keystore and can never be exported. Kept so games already
 *    patched with it keep updating, until the user chooses to switch.
 * A new install gets a portable key on its first build.
 */
object SigningKeys {
    private const val KS_ALIAS = "il2patch_patch_key"
    private fun file(ctx: Context) = File(File(ctx.filesDir, "signing").apply { mkdirs() }, "portable.key")

    class Info(val portable: Boolean, val fingerprint: String)

    private fun phoneKey(): Pair<PrivateKey, X509Certificate>? = try {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(KS_ALIAS)) null else (ks.getKey(KS_ALIAS, null) as PrivateKey) to (ks.getCertificate(KS_ALIAS) as X509Certificate)
    } catch (_: Exception) { null }

    private fun portableKey(ctx: Context): Pair<PrivateKey, X509Certificate>? = try {
        val f = file(ctx); if (f.exists()) PortableKey.decodePlain(f.readBytes()) else null
    } catch (_: Exception) { null }

    private fun save(ctx: Context, key: PrivateKey, cert: X509Certificate) {
        val f = file(ctx); val tmp = File(f.parentFile, "portable.tmp")
        tmp.writeBytes(PortableKey.encodePlain(key, cert))
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw java.io.IOException("Could not save the signing key") }
    }

    /** The key to sign with now. Creates a portable key on first use unless an older phone key already exists. */
    @Synchronized
    fun current(ctx: Context): Triple<PrivateKey, X509Certificate, Boolean> {
        portableKey(ctx)?.let { return Triple(it.first, it.second, true) }
        phoneKey()?.let { return Triple(it.first, it.second, false) }
        val (k, c) = PortableKey.generate(); save(ctx, k, c)
        return Triple(k, c, true)
    }

    @Synchronized
    fun info(ctx: Context): Info? {
        portableKey(ctx)?.let { return Info(true, PortableKey.fingerprint(it.second)) }
        phoneKey()?.let { return Info(false, PortableKey.fingerprint(it.second)) }
        return null // nothing yet: a portable key is created on the first build
    }

    /** Replaces whatever key is in use with a fresh portable one. Games patched with the old key need one uninstall. */
    @Synchronized
    fun createNew(ctx: Context) { val (k, c) = PortableKey.generate(); save(ctx, k, c) }

    /** Password-protected export bytes, or null when the current key is the phone key (not exportable). */
    @Synchronized
    fun exportKey(ctx: Context, password: CharArray): ByteArray? {
        val (k, c, portable) = current(ctx)
        return if (portable) PortableKey.encodeProtected(k, c, password) else null
    }

    /** Imports an exported key file. False for a wrong password or a file that is not a key file. */
    @Synchronized
    fun importKey(ctx: Context, bytes: ByteArray, password: CharArray): Boolean {
        val kc = PortableKey.decodeProtected(bytes, password) ?: return false
        save(ctx, kc.first, kc.second); return true
    }
}

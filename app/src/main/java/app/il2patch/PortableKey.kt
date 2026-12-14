package app.il2patch

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The user's personal signing key. Pure Java crypto (no Android classes), so it is unit-tested on the JVM.
 * - makeCertificate: a minimal self-signed X.509 certificate (no extra library needed)
 * - KeyFile: the key + certificate as bytes, plain (kept in app storage) or password-protected (export file)
 */
object PortableKey {
    // ---------- tiny DER writer ----------
    private fun len(n: Int): ByteArray = when {
        n < 0x80 -> byteArrayOf(n.toByte())
        n < 0x100 -> byteArrayOf(0x81.toByte(), n.toByte())
        else -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
    }
    private fun tlv(tag: Int, body: ByteArray): ByteArray = byteArrayOf(tag.toByte()) + len(body.size) + body
    private fun seq(vararg parts: ByteArray) = tlv(0x30, parts.fold(ByteArray(0)) { a, b -> a + b })
    private fun set(vararg parts: ByteArray) = tlv(0x31, parts.fold(ByteArray(0)) { a, b -> a + b })
    private fun int(v: BigInteger) = tlv(0x02, v.toByteArray())          // BigInteger.toByteArray is already minimal two's complement
    private fun oid(vararg arcs: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]; val tmp = ArrayList<Int>()
            tmp.add(v and 0x7F); v = v shr 7
            while (v > 0) { tmp.add((v and 0x7F) or 0x80); v = v shr 7 }
            for (j in tmp.indices.reversed()) out.write(tmp[j])
        }
        return tlv(0x06, out.toByteArray())
    }
    private val sha256WithRsa get() = seq(oid(1, 2, 840, 113549, 1, 1, 11), byteArrayOf(0x05, 0x00))

    /** Self-signed certificate "CN=[commonName]" valid 2020 to 2100, signed with SHA256withRSA. */
    fun makeCertificate(publicKey: PublicKey, privateKey: PrivateKey, commonName: String = "Il2Patch"): X509Certificate {
        val name = seq(set(seq(oid(2, 5, 4, 3), tlv(0x0C, commonName.toByteArray(Charsets.UTF_8)))))
        val serial = BigInteger(63, SecureRandom()).add(BigInteger.ONE)
        val validity = seq(tlv(0x17, "200101000000Z".toByteArray()), tlv(0x18, "21000101000000Z".toByteArray()))
        val tbs = seq(tlv(0xA0, int(BigInteger.valueOf(2))), int(serial), sha256WithRsa, name, validity, name, publicKey.encoded)
        val sig = Signature.getInstance("SHA256withRSA").run { initSign(privateKey); update(tbs); sign() }
        val der = seq(tbs, sha256WithRsa, tlv(0x03, byteArrayOf(0) + sig))
        return CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
    }

    fun generate(): Pair<PrivateKey, X509Certificate> {
        val kp = java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        return kp.private to makeCertificate(kp.public, kp.private)
    }

    /** "AB:CD:..." (first 16 bytes of the SHA-256 of the certificate), for showing which key is in use. */
    fun fingerprint(cert: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(cert.encoded).take(16).joinToString(":") { "%02X".format(it) }

    // ---------- key file ----------
    private val MAGIC_PLAIN = "IL2KEYP1".toByteArray()
    private val MAGIC_ENC = "IL2KEYE1".toByteArray()
    private const val ITERATIONS = 150_000

    private fun payload(key: PrivateKey, cert: X509Certificate): ByteArray {
        val bo = ByteArrayOutputStream(); val d = DataOutputStream(bo)
        val k = key.encoded; val c = cert.encoded
        d.writeInt(k.size); d.write(k); d.writeInt(c.size); d.write(c); d.flush()
        return bo.toByteArray()
    }

    private fun parsePayload(b: ByteArray): Pair<PrivateKey, X509Certificate>? = try {
        val d = DataInputStream(ByteArrayInputStream(b))
        val kl = d.readInt(); require(kl in 1..20_000)
        val k = ByteArray(kl).also { d.readFully(it) }
        val cl = d.readInt(); require(cl in 1..20_000)
        val c = ByteArray(cl).also { d.readFully(it) }
        val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(k))
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(c)) as X509Certificate
        key to cert
    } catch (_: Exception) { null }

    /** Unprotected copy, kept inside the app's private storage. */
    fun encodePlain(key: PrivateKey, cert: X509Certificate): ByteArray = MAGIC_PLAIN + payload(key, cert)

    fun decodePlain(bytes: ByteArray): Pair<PrivateKey, X509Certificate>? =
        if (bytes.size > MAGIC_PLAIN.size && bytes.copyOfRange(0, MAGIC_PLAIN.size).contentEquals(MAGIC_PLAIN)) parsePayload(bytes.copyOfRange(MAGIC_PLAIN.size, bytes.size)) else null

    private fun aesKey(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        try { return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") } finally { spec.clearPassword() }
    }

    /** Password-protected export (PBKDF2 + AES-GCM). */
    fun encodeProtected(key: PrivateKey, cert: X509Certificate, password: CharArray): ByteArray {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also { rnd.nextBytes(it) }; val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, aesKey(password, salt), GCMParameterSpec(128, iv)) }
        return MAGIC_ENC + salt + iv + c.doFinal(payload(key, cert))
    }

    /** null for a wrong password, a damaged file or a file that is not a key file. */
    fun decodeProtected(bytes: ByteArray, password: CharArray): Pair<PrivateKey, X509Certificate>? {
        val h = MAGIC_ENC.size
        if (bytes.size < h + 16 + 12 + 16 || !bytes.copyOfRange(0, h).contentEquals(MAGIC_ENC)) return null
        return try {
            val salt = bytes.copyOfRange(h, h + 16); val iv = bytes.copyOfRange(h + 16, h + 28)
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, aesKey(password, salt), GCMParameterSpec(128, iv)) }
            parsePayload(c.doFinal(bytes, h + 28, bytes.size - h - 28))
        } catch (_: Exception) { null }
    }
}

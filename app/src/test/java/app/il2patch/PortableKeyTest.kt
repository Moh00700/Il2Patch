package app.il2patch

import org.junit.Assert.*
import org.junit.Test

class PortableKeyTest {
    private val pair by lazy { PortableKey.generate() }

    @Test fun certificateIsValidSelfSigned() {
        val (key, cert) = pair
        cert.verify(cert.publicKey)                       // signature checks out
        assertEquals("CN=Il2Patch", cert.subjectX500Principal.name)
        assertEquals("SHA256withRSA", cert.sigAlgName)
        assertEquals(3, cert.version)
        assertTrue(cert.notAfter.time > 4_000_000_000_000L) // year 2096+
        assertEquals("RSA", key.algorithm)
    }
    @Test fun certificatesGetDifferentSerials() {
        assertNotEquals(PortableKey.generate().second.serialNumber, pair.second.serialNumber)
    }
    @Test fun plainFileRoundTrip() {
        val (key, cert) = pair
        val back = PortableKey.decodePlain(PortableKey.encodePlain(key, cert))!!
        assertArrayEquals(key.encoded, back.first.encoded); assertArrayEquals(cert.encoded, back.second.encoded)
    }
    @Test fun protectedFileRoundTripAndWrongPassword() {
        val (key, cert) = pair
        val file = PortableKey.encodeProtected(key, cert, "correct horse".toCharArray())
        val back = PortableKey.decodeProtected(file, "correct horse".toCharArray())!!
        assertEquals(PortableKey.fingerprint(cert), PortableKey.fingerprint(back.second))
        assertNull(PortableKey.decodeProtected(file, "wrong".toCharArray()))
    }
    @Test fun damagedOrForeignFilesAreRejected() {
        val (key, cert) = pair
        val file = PortableKey.encodeProtected(key, cert, "pw".toCharArray())
        file[file.size - 3] = (file[file.size - 3].toInt() xor 1).toByte()
        assertNull(PortableKey.decodeProtected(file, "pw".toCharArray()))
        assertNull(PortableKey.decodeProtected("hello world, not a key".toByteArray(), "pw".toCharArray()))
        assertNull(PortableKey.decodePlain(ByteArray(10)))
    }
    @Test fun restoredKeySignsAndVerifies() {
        val (key, cert) = pair
        val (k2, c2) = PortableKey.decodeProtected(PortableKey.encodeProtected(key, cert, "x".toCharArray()), "x".toCharArray())!!
        val s = java.security.Signature.getInstance("SHA256withRSA").apply { initSign(k2); update("apk".toByteArray()) }.sign()
        assertTrue(java.security.Signature.getInstance("SHA256withRSA").apply { initVerify(c2.publicKey); update("apk".toByteArray()) }.verify(s))
    }
    @Test fun fingerprintLooksRight() {
        val f = PortableKey.fingerprint(pair.second)
        assertTrue(f.matches(Regex("([0-9A-F]{2}:){15}[0-9A-F]{2}")))
    }
}

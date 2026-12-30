package com.multiagenttool.android.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.Principal
import java.security.PublicKey
import java.security.cert.Certificate
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSessionContext

class PinnedTlsFactoryTest {

    private class FakeSelfSignedCert(
        private val derBytes: ByteArray,
        private val signatureValid: Boolean = true
    ) : X509Certificate() {
        private val dummyPublicKey: PublicKey = KeyPairGenerator.getInstance("EC")
            .apply { initialize(256) }
            .generateKeyPair()
            .public

        override fun getEncoded(): ByteArray = derBytes
        override fun checkValidity() = Unit
        override fun checkValidity(date: Date?) = Unit
        override fun verify(key: PublicKey?) {
            if (!signatureValid) throw CertificateException("Bad signature")
        }
        override fun verify(key: PublicKey?, sigProvider: String?) = verify(key)
        override fun getPublicKey(): PublicKey = dummyPublicKey
        override fun toString(): String = "FakeSelfSignedCert"
        override fun getVersion(): Int = 3
        override fun getSerialNumber(): BigInteger = BigInteger.ONE
        override fun getIssuerDN(): Principal = Principal { "CN=MultiAgentTool" }
        override fun getSubjectDN(): Principal = Principal { "CN=MultiAgentTool" }
        override fun getNotBefore(): Date = Date(0)
        override fun getNotAfter(): Date = Date(Long.MAX_VALUE)
        override fun getTBSCertificate(): ByteArray = derBytes
        override fun getSignature(): ByteArray = ByteArray(0)
        override fun getSigAlgName(): String = "SHA256withECDSA"
        override fun getSigAlgOID(): String = "1.2.840.10045.4.3.2"
        override fun getSigAlgParams(): ByteArray? = null
        override fun getIssuerUniqueID(): BooleanArray? = null
        override fun getSubjectUniqueID(): BooleanArray? = null
        override fun getKeyUsage(): BooleanArray? = null
        override fun getBasicConstraints(): Int = -1
        override fun hasUnsupportedCriticalExtension(): Boolean = false
        override fun getCriticalExtensionOIDs(): MutableSet<String>? = null
        override fun getNonCriticalExtensionOIDs(): MutableSet<String>? = null
        override fun getExtensionValue(oid: String?): ByteArray? = null
    }

    private class FakeSslSession(
        private val tlsProtocol: String,
        private val certs: Array<Certificate>
    ) : SSLSession {
        override fun getProtocol(): String = tlsProtocol
        override fun getPeerCertificates(): Array<Certificate> = certs
        override fun getId(): ByteArray = ByteArray(0)
        override fun getSessionContext(): SSLSessionContext? = null
        override fun getCreationTime(): Long = 0L
        override fun getLastAccessedTime(): Long = 0L
        override fun invalidate() = Unit
        override fun isValid(): Boolean = true
        override fun putValue(name: String?, value: Any?) = Unit
        override fun getValue(name: String?): Any? = null
        override fun removeValue(name: String?) = Unit
        override fun getValueNames(): Array<String> = emptyArray()
        override fun getLocalCertificates(): Array<Certificate>? = null
        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun getPeerCertificateChain(): Array<javax.security.cert.X509Certificate> = emptyArray()
        override fun getPeerPrincipal(): Principal = Principal { "CN=MultiAgentTool" }
        override fun getLocalPrincipal(): Principal? = null
        override fun getCipherSuite(): String = "TLS_AES_256_GCM_SHA384"
        override fun getPeerHost(): String = "192.168.1.5"
        override fun getPeerPort(): Int = 47821
        override fun getPacketBufferSize(): Int = 0
        override fun getApplicationBufferSize(): Int = 0
    }

    @Test
    fun trustManagerAcceptsMatchingFingerprintAndRejectsMismatch() {
        val cert = FakeSelfSignedCert("cert-bytes-1".toByteArray())
        val expected = PinnedTlsFactory.computeFingerprint(cert)
        val manager = PinnedCertificateTrustManager(expected)

        manager.checkServerTrusted(arrayOf(cert), "ECDHE_ECDSA")

        val other = FakeSelfSignedCert("cert-bytes-2".toByteArray())
        var rejected = false
        try {
            manager.checkServerTrusted(arrayOf(other), "ECDHE_ECDSA")
        } catch (_: CertificateException) {
            rejected = true
        }
        assertTrue(rejected)
    }

    @Test
    fun hostnameVerifierEnforcesTls13LocalHostAndPinnedFingerprint() {
        val cert = FakeSelfSignedCert("cert-bytes-1".toByteArray())
        val expected = PinnedTlsFactory.computeFingerprint(cert)
        val verifier = PinnedHostnameVerifier(
            allowedHosts = setOf("192.168.1.5", "my-mac.local"),
            expectedFingerprint = expected
        )

        val tls13Session = FakeSslSession("TLSv1.3", arrayOf(cert))
        val tls12Session = FakeSslSession("TLSv1.2", arrayOf(cert))

        assertTrue(verifier.verify("192.168.1.5", tls13Session))
        assertTrue(verifier.verify("MY-MAC.local", tls13Session))
        assertFalse(verifier.verify("192.168.1.5", tls12Session))
        assertFalse(verifier.verify("192.168.1.99", tls13Session))
        assertFalse(verifier.verify("8.8.8.8", tls13Session))
    }
}

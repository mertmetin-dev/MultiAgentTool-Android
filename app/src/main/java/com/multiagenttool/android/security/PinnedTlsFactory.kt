package com.multiagenttool.android.security

import com.multiagenttool.android.protocol.LocalHostValidator
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.TlsVersion
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSession
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Builds TLS 1.3 OkHttp clients pinned to a single desktop server certificate fingerprint.
 * Trust verification is never disabled: the leaf certificate's validity window, self-signature,
 * exact SHA-256 DER fingerprint, TLS version, and local hostname are all verified.
 */
object PinnedTlsFactory {

    private val TLS_1_3_ONLY = ConnectionSpec.Builder(ConnectionSpec.RESTRICTED_TLS)
        .tlsVersions(TlsVersion.TLS_1_3)
        .build()

    fun computeFingerprint(certificate: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(
            a.toByteArray(Charsets.US_ASCII),
            b.toByteArray(Charsets.US_ASCII)
        )
    }

    fun createClient(
        expectedFingerprint: String,
        allowedHosts: Collection<String>,
        readTimeoutSeconds: Long = 20L,
        retryOnConnectionFailure: Boolean = false
    ): OkHttpClient {
        val trustManager = PinnedCertificateTrustManager(expectedFingerprint)
        val sslContext = SSLContext.getInstance("TLSv1.3").apply {
            init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
        }
        val verifier = PinnedHostnameVerifier(
            allowedHosts = allowedHosts.map { it.lowercase() }.toSet(),
            expectedFingerprint = expectedFingerprint
        )

        return OkHttpClient.Builder()
            .connectionSpecs(listOf(TLS_1_3_ONLY))
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier(verifier)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(retryOnConnectionFailure)
            .connectTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
            .build()
    }
}

internal class PinnedCertificateTrustManager(
    private val expectedFingerprint: String
) : X509TrustManager {

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw CertificateException("Client certificates are not supported")
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        if (chain.isNullOrEmpty()) {
            throw CertificateException("Server presented an empty certificate chain")
        }

        val leaf = chain[0]
        leaf.checkValidity()
        try {
            leaf.verify(leaf.publicKey)
        } catch (e: Exception) {
            throw CertificateException("Server certificate signature check failed", e)
        }

        val actualFingerprint = PinnedTlsFactory.computeFingerprint(leaf)
        if (!PinnedTlsFactory.constantTimeEquals(actualFingerprint, expectedFingerprint)) {
            throw CertificateException("Server certificate fingerprint mismatch")
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

/**
 * The desktop self-signed certificate uses CN=MultiAgentTool without IP SANs, so standard hostname
 * matching cannot apply directly. Instead, this verifier enforces TLS 1.3, restricts the target
 * host to the paired local addresses, and re-verifies the peer certificate's pinned fingerprint.
 */
internal class PinnedHostnameVerifier(
    private val allowedHosts: Set<String>,
    private val expectedFingerprint: String
) : HostnameVerifier {

    override fun verify(hostname: String?, session: SSLSession?): Boolean {
        if (hostname.isNullOrBlank() || session == null) return false
        if (session.protocol != "TLSv1.3") return false
        if (!LocalHostValidator.isLocalHost(hostname)) return false
        if (hostname.lowercase() !in allowedHosts) return false

        val peerCert = try {
            session.peerCertificates.firstOrNull() as? X509Certificate
        } catch (_: Exception) {
            null
        } ?: return false

        val actualFingerprint = PinnedTlsFactory.computeFingerprint(peerCert)
        return PinnedTlsFactory.constantTimeEquals(actualFingerprint, expectedFingerprint)
    }
}

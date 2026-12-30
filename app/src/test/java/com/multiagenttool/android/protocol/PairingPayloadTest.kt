package com.multiagenttool.android.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingPayloadTest {

    private val validFingerprint = "A".repeat(43)
    private val validCode = "0123456789abcdefABCDEF"

    @Test
    fun parsesValidQrWithIpv4AndLocalMdns() {
        val uri = "multiagenttool://pair?v=1&h=192.168.1.5,My-Mac.local&p=47821&f=$validFingerprint&c=$validCode"
        val result = PairingPayload.parse(uri)
        assertTrue(result is PairingPayload.ParseResult.Success)
        val payload = (result as PairingPayload.ParseResult.Success).payload
        assertEquals(listOf("192.168.1.5", "My-Mac.local"), payload.hosts)
        assertEquals(47821, payload.port)
        assertEquals(validFingerprint, payload.fingerprint)
        assertEquals(validCode, payload.code)
    }

    @Test
    fun rejectsPublicIpv4OrExternalDomain() {
        val publicIp = "multiagenttool://pair?v=1&h=8.8.8.8&p=47821&f=$validFingerprint&c=$validCode"
        val externalDomain = "multiagenttool://pair?v=1&h=192.168.1.5,evil.com&p=47821&f=$validFingerprint&c=$validCode"

        assertEquals(
            PairingPayload.ParseResult.Invalid(PairingPayload.Reason.INVALID_HOST),
            PairingPayload.parse(publicIp)
        )
        assertEquals(
            PairingPayload.ParseResult.Invalid(PairingPayload.Reason.INVALID_HOST),
            PairingPayload.parse(externalDomain)
        )
    }

    @Test
    fun rejectsUnsupportedVersionAndBadFingerprint() {
        val badVersion = "multiagenttool://pair?v=2&h=10.0.0.2&p=47821&f=$validFingerprint&c=$validCode"
        val shortFp = "multiagenttool://pair?v=1&h=10.0.0.2&p=47821&f=short&c=$validCode"

        assertEquals(
            PairingPayload.ParseResult.Invalid(PairingPayload.Reason.UNSUPPORTED_VERSION),
            PairingPayload.parse(badVersion)
        )
        assertEquals(
            PairingPayload.ParseResult.Invalid(PairingPayload.Reason.INVALID_FINGERPRINT),
            PairingPayload.parse(shortFp)
        )
    }

    @Test
    fun rejectsNonPairingUri() {
        assertEquals(
            PairingPayload.ParseResult.Invalid(PairingPayload.Reason.INVALID_URI),
            PairingPayload.parse("https://example.com")
        )
    }
}

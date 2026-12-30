package com.multiagenttool.android.network

import com.multiagenttool.android.security.PinnedTlsFactory
import com.multiagenttool.android.state.BoardTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteCommandsTest {

    @Test
    fun parsesVoidSuccessWithoutValueField() {
        val client = RemoteClient()
        val result = client.parseVoidResponse(
            httpCode = 200,
            isSuccessful = true,
            rawBody = """{"ok":true}"""
        )
        assertEquals(RemoteResult.Success(Unit), result)
    }

    @Test
    fun parsesVoidRefusalWithErrorCode() {
        val client = RemoteClient()
        val result = client.parseVoidResponse(
            httpCode = 200,
            isSuccessful = true,
            rawBody = """{"ok":false,"code":"cardRunning","message":"cardRunning"}"""
        )
        assertEquals(RemoteResult.Refused("cardRunning", "cardRunning"), result)
    }

    @Test
    fun parsesInvalidJsonAsProtocolError() {
        val client = RemoteClient()
        val result = client.parseVoidResponse(
            httpCode = 500,
            isSuccessful = false,
            rawBody = "not-json"
        )
        assertTrue(result is RemoteResult.NetworkError)
        assertEquals(NetworkFailure.PROTOCOL_ERROR, (result as RemoteResult.NetworkError).reason)
    }

    @Test
    fun pinnedClientDisablesAutomaticConnectionRetries() {
        val client = PinnedTlsFactory.createClient(
            expectedFingerprint = "A".repeat(43),
            allowedHosts = listOf("192.168.1.10")
        )
        assertFalse(client.retryOnConnectionFailure)
    }

    @Test
    fun mapsDesktopBoardErrorCodesToTurkishCopy() {
        assertEquals(
            "Ajan bu kartta çalışıyor. Önce durdur ya da bitmesini bekle.",
            BoardTexts.describeRemoteRefusal("cardRunning", "cardRunning")
        )
        assertEquals(
            "Orchestrator için listenin adında bir proje klasörü olmalı.",
            BoardTexts.describeRemoteRefusal("noProjectFolder", "noProjectFolder")
        )
        assertEquals(
            "Kart arşivde. Önce arşivden çıkar.",
            BoardTexts.describeRemoteRefusal("cardArchived", "cardArchived")
        )
        assertEquals(
            "Bu kart orchestrator'de. Önce kartı açıp geri al.",
            BoardTexts.describeRemoteRefusal("cardWithOrchestrator", "cardWithOrchestrator")
        )
    }

    @Test
    fun mapsOlderDesktopUnsupportedRemoveToUnderstandableTurkishCopy() {
        assertEquals(
            "Bilgisayardaki uygulama bu işlemi desteklemiyor. Uygulamayı güncelleyip yeniden başlat.",
            BoardTexts.describeRemoteRefusal(null, "remove is not available remotely")
        )
    }
}

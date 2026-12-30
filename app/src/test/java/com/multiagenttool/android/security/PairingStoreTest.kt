package com.multiagenttool.android.security

import com.multiagenttool.android.protocol.PairedServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingStoreTest {

    private class MemoryBackend : KeyValueBackend {
        val values = mutableMapOf<String, String>()
        override fun read(key: String): String? = values[key]
        override fun write(key: String, value: String) {
            values[key] = value
        }
        override fun remove(key: String) {
            values.remove(key)
        }
    }

    private class XorCryptoBox(private val mask: Byte = 0x5A) : CryptoBox {
        var deleted = false
        override fun encrypt(plaintext: ByteArray): ByteArray =
            ByteArray(plaintext.size) { i -> (plaintext[i].toInt() xor mask.toInt()).toByte() }

        override fun decrypt(ciphertext: ByteArray): ByteArray = encrypt(ciphertext)

        override fun deleteKey() {
            deleted = true
        }
    }

    @Test
    fun savesLoadsAndClearsPairedServer() {
        val backend = MemoryBackend()
        val crypto = XorCryptoBox()
        val store = PairingStore(backend, crypto)

        val server = PairedServer(
            hosts = listOf("192.168.1.5", "mac.local"),
            port = 47821,
            fingerprint = "A".repeat(43),
            token = "B".repeat(43),
            computerName = "Merts-MacBook"
        )

        store.save(server)
        assertEquals(server, store.load())

        store.clear()
        assertNull(store.load())
        assertEquals(true, crypto.deleted)
    }

    @Test
    fun wipesCorruptedStorageEntry() {
        val backend = MemoryBackend()
        val crypto = XorCryptoBox()
        val store = PairingStore(backend, crypto)

        backend.write("paired_server_v1", "not-valid-base64!!!")
        assertNull(store.load())
        assertNull(backend.read("paired_server_v1"))
    }
}

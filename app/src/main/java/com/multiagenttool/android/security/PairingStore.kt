package com.multiagenttool.android.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.multiagenttool.android.protocol.PairedServer
import com.multiagenttool.android.protocol.ProtocolJson
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and decrypts small blobs using a hardware-backed key when available.
 */
interface CryptoBox {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(ciphertext: ByteArray): ByteArray
    fun deleteKey()
}

/**
 * Stores encrypted pairing bytes. Abstracted so PairingStore can be tested on the JVM.
 */
interface KeyValueBackend {
    fun read(key: String): String?
    fun write(key: String, value: String)
    fun remove(key: String)
}

class AndroidKeystoreCryptoBox(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : CryptoBox {

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        require(iv.size == IV_LENGTH_BYTES) { "Unexpected GCM IV length: ${iv.size}" }
        val encrypted = cipher.doFinal(plaintext)
        return ByteArray(iv.size + encrypted.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(encrypted, 0, this, iv.size, encrypted.size)
        }
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        require(ciphertext.size > IV_LENGTH_BYTES) { "Ciphertext is too short" }
        val iv = ciphertext.copyOfRange(0, IV_LENGTH_BYTES)
        val body = ciphertext.copyOfRange(IV_LENGTH_BYTES, ciphertext.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(body)
    }

    override fun deleteKey() {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (keyStore.containsAlias(keyAlias)) {
            keyStore.deleteEntry(keyAlias)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "multiagenttool_pairing_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH_BYTES = 12
        private const val GCM_TAG_BITS = 128
    }
}

class SharedPrefsBackend(context: Context) : KeyValueBackend {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun read(key: String): String? = prefs.getString(key, null)

    override fun write(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    companion object {
        private const val PREFS_NAME = "multiagenttool_pairing"
    }
}

/**
 * Persists the paired desktop server info and bearer token encrypted via Android Keystore.
 */
class PairingStore(
    private val backend: KeyValueBackend,
    private val crypto: CryptoBox
) {
    fun load(): PairedServer? {
        val encoded = backend.read(STORAGE_KEY) ?: return null
        return try {
            val raw = Base64.getDecoder().decode(encoded)
            val jsonText = crypto.decrypt(raw).toString(Charsets.UTF_8)
            ProtocolJson.json.decodeFromString(PairedServer.serializer(), jsonText)
        } catch (_: Exception) {
            // Corrupted or invalidated keystore entry: wipe and require a fresh pairing.
            clear()
            null
        }
    }

    fun save(server: PairedServer) {
        val jsonBytes = ProtocolJson.json.encodeToString(PairedServer.serializer(), server)
            .toByteArray(Charsets.UTF_8)
        val encrypted = crypto.encrypt(jsonBytes)
        backend.write(STORAGE_KEY, Base64.getEncoder().encodeToString(encrypted))
    }

    fun clear() {
        backend.remove(STORAGE_KEY)
        try {
            crypto.deleteKey()
        } catch (_: Exception) {
            // Best-effort cleanup if keystore is unavailable.
        }
    }

    companion object {
        private const val STORAGE_KEY = "paired_server_v1"

        fun create(context: Context): PairingStore = PairingStore(
            backend = SharedPrefsBackend(context),
            crypto = AndroidKeystoreCryptoBox()
        )
    }
}

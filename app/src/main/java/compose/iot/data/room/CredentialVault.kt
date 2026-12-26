package compose.iot.data.room

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import compose.iot.core.Credentials
import kotlinx.serialization.json.Json
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class CredentialVault(
    private val alias: String,
) {
    private val keys by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }

    private fun existingKey() = keys.getKey(alias, null) as SecretKey?

    private fun createKey(): SecretKey =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec
                    .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }

    fun seal(
        id: String,
        credentials: Credentials,
    ): SealedCredentials {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: createKey())
        cipher.updateAAD(id.encodeToByteArray())
        val clear = Json.encodeToString(listOf(credentials.username, credentials.password)).encodeToByteArray()
        return try {
            SealedCredentials(id, cipher.iv, cipher.doFinal(clear))
        } finally {
            clear.fill(0)
        }
    }

    fun open(row: SealedCredentials): Credentials {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, existingKey() ?: throw UnrecoverableKeyException(), GCMParameterSpec(128, row.iv))
        cipher.updateAAD(row.sourceId.encodeToByteArray())
        val clear = cipher.doFinal(row.ciphertext)
        return try {
            val (username, password) = Json.decodeFromString<List<String>>(clear.decodeToString())
            Credentials(username, password)
        } finally {
            clear.fill(0)
        }
    }
}

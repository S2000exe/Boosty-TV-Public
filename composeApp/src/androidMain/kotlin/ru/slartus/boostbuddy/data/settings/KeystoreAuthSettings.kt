package ru.slartus.boostbuddy.data.settings

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.russhwolf.settings.ObservableSettings
import com.russhwolf.settings.SettingsListener
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class KeystoreAuthSettings(
    private val settings: ObservableSettings,
    keyAlias: String,
) : ObservableSettings by settings {

    private val secretKey: SecretKey by lazy {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(keyAlias, null) as? SecretKey) ?: KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        ).apply {
            init(
                KeyGenParameterSpec.Builder(
                    keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
        }.generateKey()
    }

    override fun putString(key: String, value: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        cipher.updateAAD(key.toByteArray())
        val encrypted = cipher.iv + cipher.doFinal(value.toByteArray())
        settings.putString(key, PREFIX + Base64.encodeToString(encrypted, Base64.NO_WRAP))
    }

    override fun getString(key: String, defaultValue: String): String =
        getStringOrNull(key) ?: defaultValue

    override fun getStringOrNull(key: String): String? =
        settings.getStringOrNull(key)?.let { decrypt(key, it) }

    override fun addStringListener(
        key: String,
        defaultValue: String,
        callback: (String) -> Unit,
    ): SettingsListener = addStringOrNullListener(key) { callback(it ?: defaultValue) }

    override fun addStringOrNullListener(
        key: String,
        callback: (String?) -> Unit,
    ): SettingsListener = settings.addStringOrNullListener(key) { encrypted ->
        callback(encrypted?.let { decrypt(key, it) })
    }

    private fun decrypt(key: String, value: String): String? {
        if (!value.startsWith(PREFIX)) return null
        return try {
            val data = Base64.decode(value.removePrefix(PREFIX), Base64.NO_WRAP)
            if (data.size < IV_LENGTH + TAG_BITS / 8) return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(TAG_BITS, data, 0, IV_LENGTH))
            cipher.updateAAD(key.toByteArray())
            cipher.doFinal(data, IV_LENGTH, data.size - IV_LENGTH).decodeToString()
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private companion object {
        const val PREFIX = "v1:"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val TAG_BITS = 128
    }
}

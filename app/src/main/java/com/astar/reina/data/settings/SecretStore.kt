package com.astar.reina.data.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.secretsStore by preferencesDataStore(name = "secrets")

enum class Secret(val key: String) {
    MYMEMORY_EMAIL("mymemory_email"),
    AZURE_KEY("azure_key"),
    GOOGLE_KEY("google_key"),
}

/**
 * Claves de API y correo cifrados con AES-256-GCM. La clave AES vive en el Android Keystore
 * (no se puede extraer); en DataStore solo queda `base64(iv ‖ texto cifrado)`.
 * Nunca se registra (log) el valor de un secreto.
 */
class SecretStore(context: Context) {
    private val store = context.applicationContext.secretsStore
    /** Descifrados en memoria para no ir al Keystore en cada petición. */
    private val cache = ConcurrentHashMap<Secret, String>()

    /** Qué secretos están guardados (sin descifrarlos). */
    val present: Flow<Set<Secret>> = store.data.map { prefs ->
        Secret.entries.filterTo(HashSet()) { prefs[stringPreferencesKey(it.key)] != null }
    }

    suspend fun get(secret: Secret): String? {
        cache[secret]?.let { return it }
        val encoded = store.data.first()[stringPreferencesKey(secret.key)] ?: return null
        val value = withContext(Dispatchers.Default) { runCatching { decrypt(encoded) }.getOrNull() }
        if (value == null) {
            // Clave del Keystore perdida o dato corrupto: se descarta y el usuario la vuelve a escribir.
            remove(secret)
            return null
        }
        cache[secret] = value
        return value
    }

    suspend fun put(secret: Secret, value: String) {
        val clean = value.trim()
        if (clean.isEmpty()) return remove(secret)
        val encoded = withContext(Dispatchers.Default) { encrypt(clean) }
        store.edit { it[stringPreferencesKey(secret.key)] = encoded }
        cache[secret] = clean
    }

    suspend fun remove(secret: Secret) {
        cache.remove(secret)
        store.edit { it.remove(stringPreferencesKey(secret.key)) }
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(sealed, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val sealed = Base64.decode(encoded, Base64.NO_WRAP)
        val iv = sealed.copyOfRange(0, IV_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        }
        return String(cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES), Charsets.UTF_8)
    }

    @Synchronized
    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "reina_secrets_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

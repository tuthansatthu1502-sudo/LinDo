package do_.linux.lindo

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import do_.linux.lindo.core.diagnostics.DiagnosticCategory
import do_.linux.lindo.core.diagnostics.LinDoDiagnosticLogger
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal enum class KeystoreDecryptErrorAction {
    DELETE_KEY_AND_REMOVE_ENTRY,
    REMOVE_ENTRY_ONLY,
    PRESERVE_ENTRY_TRANSIENT
}

internal fun shouldRestoreProfileDuringKeystoreTransient(
    hasLiveCredentials: Boolean,
    hasTransientSessionSecretError: Boolean
): Boolean = hasLiveCredentials || !hasTransientSessionSecretError

internal fun shouldRestoreSessionAfterTransientRecovery(
    hasLiveCredentials: Boolean,
    stillHasTransientError: Boolean,
    recoveredCookies: String,
    recoveredApiKey: String?
): Boolean = !hasLiveCredentials &&
    !stillHasTransientError &&
    (recoveredCookies.isNotBlank() || !recoveredApiKey.isNullOrBlank())

internal fun classifyKeystoreDecryptError(err: Throwable?): KeystoreDecryptErrorAction {
    var cur = err
    var hasUnrecoverableKey = false
    var hasCorruptCiphertext = false
    while (cur != null) {
        if (cur is KeyPermanentlyInvalidatedException || cur is UnrecoverableKeyException) {
            hasUnrecoverableKey = true
        }
        if (cur is AEADBadTagException || cur is IllegalArgumentException) {
            hasCorruptCiphertext = true
        }
        cur = cur.cause?.takeIf { it !== cur }
    }
    return when {
        hasUnrecoverableKey -> KeystoreDecryptErrorAction.DELETE_KEY_AND_REMOVE_ENTRY
        hasCorruptCiphertext -> KeystoreDecryptErrorAction.REMOVE_ENTRY_ONLY
        else -> KeystoreDecryptErrorAction.PRESERVE_ENTRY_TRANSIENT
    }
}

internal class KeystoreGuardedEditor(
    private val editor: SharedPreferences.Editor,
    private val secretKeys: Set<String>,
    private val encryptSecret: (key: String, value: String) -> Result<String>,
    private val protectedTransientKeys: Set<String> = emptySet(),
    private val onSecretCommitted: (keys: Set<String>) -> Unit = {}
) : SharedPreferences.Editor {
    private var secretWriteFailed = false
    private var clearBlocked = false
    private var failedSecretKeys: MutableList<String>? = null
    private var writtenSecretKeys: MutableSet<String>? = null

    override fun putString(key: String?, value: String?): SharedPreferences.Editor {
        if (key != null && key in protectedTransientKeys) {
            LinDoDiagnosticLogger.warn(
                DiagnosticCategory.AUTH,
                "Keystore",
                "Preserving transiently unreadable secret ($key); skipping write/removal"
            )
            return this
        }
        if (key != null && key in secretKeys && value != null) {
            val enc = encryptSecret(key, value)
            if (enc.isSuccess) {
                editor.putString(key, enc.getOrThrow())
                if (writtenSecretKeys == null) writtenSecretKeys = linkedSetOf()
                writtenSecretKeys?.add(key)
            } else {
                secretWriteFailed = true
                if (failedSecretKeys == null) failedSecretKeys = mutableListOf()
                failedSecretKeys?.add(key)
                LinDoDiagnosticLogger.error(
                    DiagnosticCategory.AUTH,
                    "Keystore",
                    "Failed to encrypt secret preference ($key); refusing partial write",
                    throwable = enc.exceptionOrNull()
                )
            }
        } else {
            editor.putString(key, value)
        }
        return this
    }

    override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor {
        editor.putStringSet(key, values)
        return this
    }

    override fun putInt(key: String?, value: Int): SharedPreferences.Editor {
        editor.putInt(key, value)
        return this
    }

    override fun putLong(key: String?, value: Long): SharedPreferences.Editor {
        editor.putLong(key, value)
        return this
    }

    override fun putFloat(key: String?, value: Float): SharedPreferences.Editor {
        editor.putFloat(key, value)
        return this
    }

    override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor {
        editor.putBoolean(key, value)
        return this
    }

    override fun remove(key: String?): SharedPreferences.Editor {
        if (key != null && key in protectedTransientKeys) {
            LinDoDiagnosticLogger.warn(
                DiagnosticCategory.AUTH,
                "Keystore",
                "Preserving transiently unreadable secret ($key); skipping removal"
            )
            return this
        }
        editor.remove(key)
        return this
    }

    override fun clear(): SharedPreferences.Editor {
        if (protectedTransientKeys.isNotEmpty()) {
            clearBlocked = true
            LinDoDiagnosticLogger.error(
                DiagnosticCategory.AUTH,
                "Keystore",
                "Refusing clear() while transient secret entries are protected (${protectedTransientKeys.joinToString(",")})"
            )
            return this
        }
        editor.clear()
        return this
    }

    override fun commit(): Boolean {
        if (secretWriteFailed || clearBlocked) {
            LinDoDiagnosticLogger.error(
                DiagnosticCategory.AUTH,
                "Keystore",
                "Aborting commit due to keystore protection/encryption failure (${failedSecretKeys?.joinToString(",") ?: "clear_blocked"})"
            )
            return false
        }
        val ok = editor.commit()
        if (ok) {
            writtenSecretKeys?.let(onSecretCommitted)
        }
        return ok
    }

    override fun apply() {
        if (secretWriteFailed || clearBlocked) {
            LinDoDiagnosticLogger.error(
                DiagnosticCategory.AUTH,
                "Keystore",
                "Aborting apply due to keystore protection/encryption failure (${failedSecretKeys?.joinToString(",") ?: "clear_blocked"})"
            )
            return
        }
        editor.apply()
        writtenSecretKeys?.let(onSecretCommitted)
    }
}

/** Migrate existing plaintext secrets on read; keep UI preferences in their original format. */
internal class KeystorePreferences private constructor(
    private val backing: SharedPreferences,
    private val encryptRaw: ((value: String, recreate: Boolean) -> String)?,
    private val decryptRaw: ((storedCiphertext: String) -> String)?,
    private val deleteAlias: (() -> Unit)?
) : SharedPreferences by backing {
    constructor(context: Context) : this(
        backing = (context.applicationContext ?: context).getSharedPreferences("lindo_auth_session", Context.MODE_PRIVATE),
        encryptRaw = null,
        decryptRaw = null,
        deleteAlias = null
    )

    companion object {
        private const val KEY_ALIAS = "lindo.session.v1"
        internal const val CIPHERTEXT_PREFIX = "keystore:v1:"
        internal val SECRET_KEYS = setOf(
            "saved_accounts",
            "raw_cookies",
            "api_key",
            "pending_rsa_priv_b64",
            "pending_rsa_nonce",
            "composer_drafts",
            "pre_verify_temp_cf_value",
            "pre_verify_temp_cf_spec",
            "translation_openai_key"
        )

        internal fun createForTest(
            backing: SharedPreferences,
            encryptRaw: (value: String, recreate: Boolean) -> String,
            decryptRaw: (storedCiphertext: String) -> String,
            deleteAlias: () -> Unit = {}
        ): KeystorePreferences = KeystorePreferences(
            backing = backing,
            encryptRaw = encryptRaw,
            decryptRaw = decryptRaw,
            deleteAlias = deleteAlias
        )
    }

    private val secrets = SECRET_KEYS
    private val prefix = CIPHERTEXT_PREFIX
    private val keyLock = Any()
    @Volatile
    private var cachedKey: SecretKey? = null
    private val transientlyUnreadableKeys: MutableSet<String> =
        java.util.Collections.synchronizedSet(LinkedHashSet())

    internal fun isTransientlyUnreadable(key: String): Boolean =
        synchronized(transientlyUnreadableKeys) { key in transientlyUnreadableKeys }

    internal fun hasAnyTransientlyUnreadable(vararg keys: String): Boolean =
        synchronized(transientlyUnreadableKeys) { keys.any { it in transientlyUnreadableKeys } }

    internal fun clearTransientUnreadable(vararg keys: String) {
        synchronized(transientlyUnreadableKeys) {
            keys.forEach { transientlyUnreadableKeys.remove(it) }
        }
    }

    internal fun transientlyUnreadableKeysSnapshot(): Set<String> =
        synchronized(transientlyUnreadableKeys) { transientlyUnreadableKeys.toSet() }

    private fun key(recreate: Boolean = false): SecretKey {
        if (!recreate) {
            cachedKey?.let { return it }
        }
        return synchronized(keyLock) {
            if (!recreate) {
                cachedKey?.let { return@synchronized it }
            }
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (recreate) {
                cachedKey = null
                runCatching { store.deleteEntry(KEY_ALIAS) }
            } else {
                (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let {
                    cachedKey = it
                    return@synchronized it
                }
            }
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            }.generateKey().also { cachedKey = it }
        }
    }
    private fun deleteKeyAliasQuietly() {
        val override = deleteAlias
        if (override != null) {
            cachedKey = null
            runCatching { override() }
            return
        }
        synchronized(keyLock) {
            cachedKey = null
            runCatching {
                KeyStore.getInstance("AndroidKeyStore").apply {
                    load(null)
                    deleteEntry(KEY_ALIAS)
                }
            }
        }
    }
    private fun isUnrecoverableKeyError(err: Throwable?): Boolean =
        classifyKeystoreDecryptError(err) == KeystoreDecryptErrorAction.DELETE_KEY_AND_REMOVE_ENTRY

    private fun encrypt(value: String, recreate: Boolean = false): String {
        val override = encryptRaw
        if (override != null) return override(value, recreate)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(recreate))
        return prefix + Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val override = decryptRaw
        if (override != null) return override(stored)
        val bytes = Base64.decode(stored.removePrefix(prefix), Base64.NO_WRAP)
        if (bytes.size <= 12) {
            throw IllegalArgumentException("Ciphertext payload too short (${bytes.size} bytes)")
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        return String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
    }

    override fun getString(key: String?, defValue: String?): String? {
        val stored = backing.getString(key, defValue)
        if (stored == null) {
            if (key != null && key in secrets) {
                synchronized(transientlyUnreadableKeys) { transientlyUnreadableKeys.remove(key) }
            }
            return null
        }
        if (key !in secrets) return stored
        if (!stored.startsWith(prefix)) {
            if (key != null) {
                synchronized(transientlyUnreadableKeys) { transientlyUnreadableKeys.remove(key) }
            }
            if (stored != defValue) edit().putString(key, stored).apply()
            return stored
        }
        return try {
            val plaintext = decrypt(stored)
            if (key != null) {
                synchronized(transientlyUnreadableKeys) { transientlyUnreadableKeys.remove(key) }
            }
            plaintext
        } catch (err: Throwable) {
            when {
                err is GeneralSecurityException || err is ProviderException || err is IllegalArgumentException -> {
                    cachedKey = null
                    when (classifyKeystoreDecryptError(err)) {
                        KeystoreDecryptErrorAction.DELETE_KEY_AND_REMOVE_ENTRY -> {
                            deleteKeyAliasQuietly()
                            backing.edit().remove(key).apply()
                            if (key != null) {
                                synchronized(transientlyUnreadableKeys) { transientlyUnreadableKeys.remove(key) }
                            }
                            LinDoDiagnosticLogger.warn(
                                DiagnosticCategory.AUTH,
                                "Keystore",
                                "Unrecoverable keystore key; reset alias & entry ($key)",
                                throwable = err
                            )
                        }
                        KeystoreDecryptErrorAction.REMOVE_ENTRY_ONLY -> {
                            backing.edit().remove(key).apply()
                            if (key != null) {
                                synchronized(transientlyUnreadableKeys) { transientlyUnreadableKeys.remove(key) }
                            }
                            LinDoDiagnosticLogger.warn(
                                DiagnosticCategory.AUTH,
                                "Keystore",
                                "Corrupt ciphertext removed for key=$key",
                                throwable = err
                            )
                        }
                        KeystoreDecryptErrorAction.PRESERVE_ENTRY_TRANSIENT -> {
                            if (key != null) {
                                synchronized(transientlyUnreadableKeys) { transientlyUnreadableKeys.add(key) }
                            }
                            LinDoDiagnosticLogger.warn(
                                DiagnosticCategory.AUTH,
                                "Keystore",
                                "Transient keystore decrypt failure; preserving entry ($key)",
                                throwable = err
                            )
                        }
                    }
                    defValue
                }
                else -> {
                    if (key != null) {
                        synchronized(transientlyUnreadableKeys) { transientlyUnreadableKeys.add(key) }
                    }
                    LinDoDiagnosticLogger.warn(
                        DiagnosticCategory.AUTH,
                        "Keystore",
                        "Unexpected keystore decrypt failure; preserving entry ($key)",
                        throwable = err
                    )
                    defValue
                }
            }
        }
    }
    override fun getAll(): MutableMap<String, *> = backing.all.mapValues { (k, v) -> if (k in secrets) "[protected]" else v }.toMutableMap()
    override fun edit(): SharedPreferences.Editor = KeystoreGuardedEditor(
        editor = backing.edit(),
        secretKeys = secrets,
        encryptSecret = { _, value ->
            runCatching { encrypt(value) }.recoverCatching { err ->
                cachedKey = null
                val recreate = isUnrecoverableKeyError(err)
                encrypt(value, recreate = recreate)
            }
        },
        protectedTransientKeys = transientlyUnreadableKeysSnapshot(),
        onSecretCommitted = { written ->
            synchronized(transientlyUnreadableKeys) { transientlyUnreadableKeys.removeAll(written) }
        }
    )
}

package io.github.morphling0717.canto.remote.core.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import io.github.morphling0717.canto.remote.core.model.CantoJson
import io.github.morphling0717.canto.remote.core.model.StoredHostSession
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class RemotePreferences(
    val isPlaybillTheme: Boolean = false,
    val ecoMode: Boolean = false,
    val hardwareVolumeControl: Boolean = true,
    val wakeLockEnabled: Boolean = false,
    val localLyricOffsetMs: Int = 0,
    val teleprompterFontScale: Float = 1.0f,
    val teleprompterOled: Boolean = false,
    val teleprompterMirror: Boolean = false,
    val teleprompterShowAux: Boolean = true,
)

/**
 * Hardware-backed Android Keystore (AES-256-GCM) vault for Canto paired host credentials
 * plus lightweight user preferences. Bound by host identity rather than transient LAN IP.
 */
class HostSessionVault(context: Context) {
    private val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun loadSession(): StoredHostSession? {
        val blob = prefs.getString(KEY_SESSION_ENC, null) ?: return null
        val json = decrypt(blob) ?: return null
        return runCatching { CantoJson.decodeFromString<StoredHostSession>(json) }.getOrNull()
    }

    fun saveSession(session: StoredHostSession?) {
        if (session == null) {
            prefs.edit().remove(KEY_SESSION_ENC).apply()
            return
        }
        val json = CantoJson.encodeToString(StoredHostSession.serializer(), session)
        val enc = encrypt(json) ?: return
        prefs.edit().putString(KEY_SESSION_ENC, enc).apply()
    }

    fun loadPrefs(): RemotePreferences = RemotePreferences(
        isPlaybillTheme = prefs.getBoolean("pref_playbill", false),
        ecoMode = prefs.getBoolean("pref_eco", false),
        hardwareVolumeControl = prefs.getBoolean("pref_hw_vol", true),
        wakeLockEnabled = prefs.getBoolean("pref_wakelock", false),
        localLyricOffsetMs = prefs.getInt("pref_tp_offset", 0),
        teleprompterFontScale = prefs.getFloat("pref_tp_scale", 1.0f).coerceIn(0.75f, 1.8f),
        teleprompterOled = prefs.getBoolean("pref_tp_oled", false),
        teleprompterMirror = prefs.getBoolean("pref_tp_mirror", false),
        teleprompterShowAux = prefs.getBoolean("pref_tp_aux", true),
    )

    fun savePrefs(p: RemotePreferences) {
        prefs.edit()
            .putBoolean("pref_playbill", p.isPlaybillTheme)
            .putBoolean("pref_eco", p.ecoMode)
            .putBoolean("pref_hw_vol", p.hardwareVolumeControl)
            .putBoolean("pref_wakelock", p.wakeLockEnabled)
            .putInt("pref_tp_offset", p.localLyricOffsetMs)
            .putFloat("pref_tp_scale", p.teleprompterFontScale)
            .putBoolean("pref_tp_oled", p.teleprompterOled)
            .putBoolean("pref_tp_mirror", p.teleprompterMirror)
            .putBoolean("pref_tp_aux", p.teleprompterShowAux)
            .apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(plainText: String): String? = runCatching {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ct.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ct, 0, combined, 1 + iv.size, ct.size)
        Base64.encodeToString(combined, Base64.NO_WRAP)
    }.getOrNull()

    private fun decrypt(encoded: String): String? = runCatching {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        if (ivLen < 8 || combined.size <= 1 + ivLen) return null
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ct = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.getOrNull()

    companion object {
        private const val PREF_NAME = "canto_remote_vault_v1"
        private const val KEY_SESSION_ENC = "host_session_aes_gcm"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "canto_remote_master_key_v1"
    }
}

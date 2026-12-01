package com.example.cofresenhas

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistência local (SharedPreferences): guarda o cofre cifrado, o salt e o
 * wrappedDek (DEK cifrado pela KEK derivada da senha) e o envelope biométrico.
 * O DEK nunca é gravado em claro — sem a senha ou a biometria, é só bytes embaralhados.
 */
class VaultStore(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences("cofre_prefs", Context.MODE_PRIVATE)

    fun hasVault(): Boolean = prefs.contains(KEY_VAULT)

    // Conta local (identidade)
    fun hasAccount(): Boolean = prefs.contains(KEY_EMAIL)
    fun saveAccount(email: String, name: String) =
        prefs.edit().putString(KEY_EMAIL, email).putString(KEY_NAME, name).apply()
    fun getEmail(): String = prefs.getString(KEY_EMAIL, "") ?: ""
    fun getName(): String = prefs.getString(KEY_NAME, "") ?: ""

    // Salt da KEK (PBKDF2 da senha) e DEK embrulhado: IV + texto cifrado + tag
    fun saveSalt(salt: ByteArray) = prefs.edit().putString(KEY_SALT, salt.b64()).apply()
    fun getSalt(): ByteArray? = prefs.getString(KEY_SALT, null)?.unb64()
    fun saveWrappedDek(salt: ByteArray, wrappedDek: ByteArray) =
        prefs.edit().putString(KEY_SALT, salt.b64()).putString(KEY_WRAPPED_DEK, wrappedDek.b64()).apply()
    fun getWrappedDek(): ByteArray? = prefs.getString(KEY_WRAPPED_DEK, null)?.unb64()
    fun hasWrappedDek(): Boolean = prefs.contains(KEY_WRAPPED_DEK)
    fun clearWrappedDek() = prefs.edit().remove(KEY_WRAPPED_DEK).apply()

    // Só migração: DEK em claro deixado por versões antigas. Nunca é gravado de novo.
    fun getLegacyDek(): ByteArray? = prefs.getString(KEY_DEK, null)?.unb64()
    fun clearLegacyDek() = prefs.edit().remove(KEY_DEK).apply()

    // Só migração: verificador de senha de versões antigas (hash salgado)
    fun getPasswordCheck(): Pair<ByteArray, ByteArray>? {
        val salt = prefs.getString(KEY_PWD_SALT, null)?.unb64() ?: return null
        val hash = prefs.getString(KEY_PWD_HASH, null)?.unb64() ?: return null
        return salt to hash
    }
    fun clearPasswordCheck() = prefs.edit().remove(KEY_PWD_SALT).remove(KEY_PWD_HASH).apply()

    // Cofre cifrado
    fun saveVaultBlob(blob: ByteArray) = prefs.edit().putString(KEY_VAULT, blob.b64()).apply()
    fun getVaultBlob(): ByteArray? = prefs.getString(KEY_VAULT, null)?.unb64()

    // Envelope biométrico
    fun isBiometricEnabled(): Boolean = prefs.getBoolean(KEY_BIO_ENABLED, false)

    fun saveBiometric(iv: ByteArray, wrappedKey: ByteArray) {
        prefs.edit()
            .putString(KEY_BIO_IV, iv.b64())
            .putString(KEY_BIO_KEY, wrappedKey.b64())
            .putBoolean(KEY_BIO_ENABLED, true)
            .apply()
    }

    fun getBiometric(): Pair<ByteArray, ByteArray>? {
        val iv = prefs.getString(KEY_BIO_IV, null)?.unb64() ?: return null
        val key = prefs.getString(KEY_BIO_KEY, null)?.unb64() ?: return null
        return iv to key
    }

    fun clearBiometric() {
        prefs.edit().remove(KEY_BIO_IV).remove(KEY_BIO_KEY).putBoolean(KEY_BIO_ENABLED, false).apply()
        KeystoreManager.deleteKey()
    }

    private fun ByteArray.b64(): String = Base64.encodeToString(this, Base64.NO_WRAP)
    private fun String.unb64(): ByteArray = Base64.decode(this, Base64.NO_WRAP)

    companion object {
        private const val KEY_SALT = "salt"
        private const val KEY_WRAPPED_DEK = "wrapped_dek"
        private const val KEY_DEK = "dek" // legado, só para migrar
        private const val KEY_PWD_SALT = "pwd_salt"
        private const val KEY_PWD_HASH = "pwd_hash"
        private const val KEY_VAULT = "vault"
        private const val KEY_EMAIL = "account_email"
        private const val KEY_NAME = "account_name"
        private const val KEY_BIO_ENABLED = "bio_enabled"
        private const val KEY_BIO_IV = "bio_iv"
        private const val KEY_BIO_KEY = "bio_key"

        fun entriesToJson(entries: List<PasswordEntry>): ByteArray {
            val array = JSONArray()
            entries.forEach {
                array.put(
                    JSONObject()
                        .put("id", it.id)
                        .put("service", it.service)
                        .put("username", it.username)
                        .put("password", it.password)
                )
            }
            return array.toString().toByteArray(Charsets.UTF_8)
        }

        fun jsonToEntries(bytes: ByteArray): MutableList<PasswordEntry> {
            val array = JSONArray(String(bytes, Charsets.UTF_8))
            val list = mutableListOf<PasswordEntry>()
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                list.add(
                    PasswordEntry(
                        id = o.getString("id"),
                        service = o.getString("service"),
                        username = o.getString("username"),
                        password = o.getString("password")
                    )
                )
            }
            return list
        }
    }
}

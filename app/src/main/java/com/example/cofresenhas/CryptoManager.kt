package com.example.cofresenhas

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Núcleo de criptografia do cofre: derivação de chave com PBKDF2-HMAC-SHA256
 * e cifragem autenticada com AES-GCM (confidencialidade + integridade).
 */
object CryptoManager {

    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val SALT_SIZE_BYTES = 16
    private const val IV_SIZE_BYTES = 12
    private const val GCM_TAG_BITS = 128

    private val secureRandom = SecureRandom()

    fun generateSalt(): ByteArray = ByteArray(SALT_SIZE_BYTES).also { secureRandom.nextBytes(it) }

    /** Deriva a chave AES da senha-mestra. [keyBits] pode ser 128, 192 ou 256. */
    fun deriveKey(masterPassword: CharArray, salt: ByteArray, keyBits: Int = 256): SecretKey {
        val spec = PBEKeySpec(masterPassword, salt, PBKDF2_ITERATIONS, keyBits)
        val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
        val keyBytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(keyBytes, "AES")
    }

    fun keyFromBytes(keyBytes: ByteArray): SecretKey = SecretKeySpec(keyBytes, "AES")

    /** Embrulha o DEK: KEK = PBKDF2(senha, salt); wrappedDek = IV + AES-GCM(KEK, dek) + tag. */
    fun wrapDek(dek: ByteArray, password: CharArray, salt: ByteArray): ByteArray =
        encrypt(dek, deriveKey(password, salt))

    /** Desembrulha o DEK; lança AEADBadTagException se a senha estiver errada ou o wrappedDek, adulterado. */
    fun unwrapDek(wrappedDek: ByteArray, password: CharArray, salt: ByteArray): ByteArray =
        unwrapDek(wrappedDek, deriveKey(password, salt))

    /** Desembrulha com uma KEK já derivada (evita refazer o PBKDF2 em ensaios repetidos). */
    fun unwrapDek(wrappedDek: ByteArray, kek: SecretKey): ByteArray = decrypt(wrappedDek, kek)

    /** Cifra com AES-GCM. Saída = IV (12 bytes) + texto cifrado + tag de autenticação. */
    fun encrypt(plaintext: ByteArray, key: SecretKey): ByteArray {
        val iv = ByteArray(IV_SIZE_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext)
        return iv + ciphertext
    }

    /** Decifra o que foi produzido por [encrypt]; falha se a chave estiver errada ou o dado adulterado. */
    fun decrypt(data: ByteArray, key: SecretKey): ByteArray {
        val iv = data.copyOfRange(0, IV_SIZE_BYTES)
        val ciphertext = data.copyOfRange(IV_SIZE_BYTES, data.size)
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }
}

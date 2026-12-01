package com.example.cofresenhas

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import javax.crypto.AEADBadTagException
import javax.crypto.SecretKey

class VaultViewModel(app: Application) : AndroidViewModel(app) {

    private val store = VaultStore(app)

    // Estado observável pela UI (Compose)
    var unlocked by mutableStateOf(false)
        private set
    var needsAccount by mutableStateOf(!store.hasAccount())
        private set
    var isSetup by mutableStateOf(!store.hasVault())
        private set
    var biometricEnabled by mutableStateOf(store.isBiometricEnabled())
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var infoMessage by mutableStateOf<String?>(null)
        private set

    var accountEmail by mutableStateOf(store.getEmail())
        private set
    var accountName by mutableStateOf(store.getName())
        private set

    val entries = mutableStateListOf<PasswordEntry>()

    // DEK da sessão (só existe em memória enquanto o cofre está aberto; apagado ao bloquear)
    private var sessionKey: SecretKey? = null

    // DEK em claro vindo de um cofre no modelo antigo: só em memória, até o 1º desbloqueio com senha
    private var pendingLegacyDek: ByteArray? = null
    private var syncFailed = false

    /** true enquanto não existe wrappedDek local, ou seja, falta criar/migrar a senha do cofre. */
    var vaultPasswordMissing by mutableStateOf(!store.hasWrappedDek())
        private set

    fun clearError() { errorMessage = null; infoMessage = null }
    fun uiError(msg: String) { errorMessage = msg }

    // Login com Firebase (conta na nuvem)
    private val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
    private var pendingPassword: String? = null
    var firebaseUser by mutableStateOf(auth.currentUser)
        private set

    init {
        auth.currentUser?.email?.let { accountEmail = it }
    }

    /** true se a conta tem login por e-mail/senha (e não só Google). */
    val hasPasswordLogin: Boolean
        get() = auth.currentUser?.providerData?.any { it.providerId == "password" } == true

    fun firebaseSignUp(email: String, password: String) {
        errorMessage = null
        val e = email.trim()
        if (!e.contains("@") || password.length < 6) {
            errorMessage = "Informe um e-mail válido e uma senha de 6+ caracteres."
            return
        }
        auth.createUserWithEmailAndPassword(e, password)
            .addOnSuccessListener {
                firebaseUser = auth.currentUser
                accountEmail = firebaseUser?.email ?: ""
                pendingPassword = password
                syncDown()
            }
            .addOnFailureListener { ex ->
                errorMessage = "Não foi possível criar a conta: ${ex.localizedMessage}"
            }
    }

    fun firebaseSignIn(email: String, password: String) {
        errorMessage = null
        auth.signInWithEmailAndPassword(email.trim(), password)
            .addOnSuccessListener {
                firebaseUser = auth.currentUser
                accountEmail = firebaseUser?.email ?: ""
                pendingPassword = password
                syncDown()
            }
            .addOnFailureListener { ex ->
                errorMessage = "Login falhou: ${ex.localizedMessage}"
            }
    }

    /** Envia um e-mail com link para redefinir a senha da conta (Firebase). */
    fun sendPasswordReset(email: String) {
        errorMessage = null
        infoMessage = null
        val e = email.trim()
        if (!e.contains("@")) {
            errorMessage = "Digite seu e-mail acima para receber o link de redefinição."
            return
        }
        auth.sendPasswordResetEmail(e)
            .addOnSuccessListener {
                infoMessage = "Enviamos um link de redefinição para $e. Confira sua caixa de entrada (e o spam)."
            }
            .addOnFailureListener { ex ->
                errorMessage = "Não foi possível enviar o e-mail: ${ex.localizedMessage}"
            }
    }

    fun firebaseSignOut() {
        auth.signOut()
        firebaseUser = null
        lock()
    }
    fun changePassword(currentPassword: String, newPassword: String) {
        errorMessage = null
        if (newPassword.length < 6) { errorMessage = "A nova senha precisa ter ao menos 6 caracteres."; return }
        val key = sessionKey ?: run { errorMessage = "Desbloqueie o cofre antes de trocar a senha."; return }

        // Conta Google: não há senha no Firebase, só a senha do cofre.
        if (!hasPasswordLogin) {
            if (!vaultPasswordMatches(currentPassword)) { errorMessage = "Senha atual incorreta."; return }
            rewrapDek(key, newPassword)
            senhaAlterada = true
            return
        }

        val user = auth.currentUser ?: run { errorMessage = "Ninguém está logado."; return }
        val email = user.email ?: run { errorMessage = "Conta sem e-mail."; return }

        // Só o DEK é recifrado com a nova KEK; o blob do cofre não muda.
        val credential = com.google.firebase.auth.EmailAuthProvider.getCredential(email, currentPassword)
        user.reauthenticate(credential)
            .addOnSuccessListener {
                user.updatePassword(newPassword)
                    .addOnSuccessListener {
                        rewrapDek(key, newPassword)
                        senhaAlterada = true
                    }
                    .addOnFailureListener { ex ->
                        errorMessage = "Falhou ao atualizar a senha: ${ex.localizedMessage}"
                    }
            }
            .addOnFailureListener {
                errorMessage = "Senha atual incorreta."
            }
    }

    private fun vaultPasswordMatches(password: String): Boolean {
        val salt = store.getSalt() ?: return false
        val wrapped = store.getWrappedDek() ?: return false
        return try { CryptoManager.unwrapDek(wrapped, password.toCharArray(), salt); true } catch (e: Exception) { false }
    }

    /** Novo salt + nova KEK; recifra apenas o DEK e atualiza a nuvem. */
    private fun rewrapDek(key: SecretKey, password: String) {
        val salt = CryptoManager.generateSalt()
        store.saveWrappedDek(salt, CryptoManager.wrapDek(key.encoded, password.toCharArray(), salt))
        vaultPasswordMissing = false
        syncUp()
    }

    fun firebaseSignInWithGoogle(idToken: String) {
        errorMessage = null
        val credential = com.google.firebase.auth.GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential)
            .addOnSuccessListener {
                firebaseUser = auth.currentUser
                accountEmail = firebaseUser?.email ?: ""
                syncDown()
            }
            .addOnFailureListener { ex ->
                errorMessage = "Login com Google falhou: ${ex.localizedMessage}"
            }
    }

    // Sincronização do cofre (Firestore)
    private val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
    var syncing by mutableStateOf(false)
        private set

    var senhaAlterada by mutableStateOf(false)
        private set

    fun limparAvisoSenha() { senhaAlterada = false }
    fun syncDown() {
        val uid = auth.currentUser?.uid ?: run { finishAutoUnlock(); return }
        syncing = true
        syncFailed = false
        db.collection("cofres").document(uid).get()
            .addOnSuccessListener { doc ->
                val saltB64 = doc.getString("salt")
                val blobB64 = doc.getString("blob")
                val wrappedB64 = doc.getString("wrappedDek")
                val dekB64 = doc.getString("dek")
                val b64 = { v: String -> android.util.Base64.decode(v, android.util.Base64.NO_WRAP) }
                when {
                    // Modelo atual: salt + wrappedDek + blob andam juntos.
                    blobB64 != null && wrappedB64 != null && saltB64 != null -> {
                        store.saveVaultBlob(b64(blobB64))
                        store.saveWrappedDek(b64(saltB64), b64(wrappedB64))
                        store.clearLegacyDek()
                        pendingLegacyDek = null
                    }
                    // Modelo anterior (dek em claro na nuvem): o dek fica só na memória até
                    // o primeiro desbloqueio com a senha, que embrulha e apaga o campo.
                    blobB64 != null && dekB64 != null -> {
                        store.saveVaultBlob(b64(blobB64))
                        store.clearWrappedDek()
                        store.clearLegacyDek()
                        pendingLegacyDek = b64(dekB64)
                    }
                    // Modelo mais antigo (cofre cifrado direto pela chave da senha): migra com a senha.
                    blobB64 != null && saltB64 != null -> {
                        store.saveVaultBlob(b64(blobB64))
                        store.saveSalt(b64(saltB64))
                        store.clearWrappedDek()
                        store.clearLegacyDek()
                    }
                }
                syncing = false
                finishAutoUnlock()
            }
            .addOnFailureListener {
                errorMessage = "Não foi possível sincronizar: ${it.localizedMessage}"
                syncFailed = true
                syncing = false
                finishAutoUnlock()
            }
    }

    private fun finishAutoUnlock() {
        val pwd = pendingPassword
        pendingPassword = null
        openOrRecover(pwd)
    }

    /**
     * Abre o cofre com a senha: se já há wrappedDek, desembrulha o DEK; senão migra
     * um cofre antigo ou cria um novo (sempre embrulhando o DEK). Sem senha (conta
     * Google), fica na tela de bloqueio pedindo a senha do cofre.
     */
    private fun openOrRecover(password: String?) {
        errorMessage = null
        vaultPasswordMissing = !store.hasWrappedDek()
        if (password == null) return
        if (store.hasWrappedDek()) openWithPassword(password) else setupVault(password)
    }

    fun syncUp() {
        val uid = auth.currentUser?.uid ?: return
        val blob = store.getVaultBlob() ?: return
        val b64 = { v: ByteArray -> android.util.Base64.encodeToString(v, android.util.Base64.NO_WRAP) }
        val data = hashMapOf<String, Any>("blob" to b64(blob), "updatedAt" to System.currentTimeMillis())
        val salt = store.getSalt()
        val wrapped = store.getWrappedDek()
        if (salt != null && wrapped != null) {
            data["salt"] = b64(salt)
            data["wrappedDek"] = b64(wrapped)
            data["dek"] = com.google.firebase.firestore.FieldValue.delete() // nunca o DEK em claro
        }
        // Sem wrappedDek (cofre antigo aberto por biometria) só o blob sobe; o resto da nuvem fica intacto.
        db.collection("cofres").document(uid).set(data, com.google.firebase.firestore.SetOptions.merge())
            .addOnFailureListener { errorMessage = "Falha ao enviar para a nuvem: ${it.localizedMessage}" }
    }

    fun createAccount(email: String, name: String) {
        errorMessage = null
        val e = email.trim()
        if (!e.contains("@") || !e.contains(".") || e.length < 5) {
            errorMessage = "Informe um e-mail válido."; return
        }
        store.saveAccount(e, name.trim())
        accountEmail = e
        accountName = name.trim()
        needsAccount = false
        isSetup = true
    }

    /** Gera um DEK aleatório de 256 bits. */
    private fun randomDek(): ByteArray =
        ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }

    private fun opensBlob(key: SecretKey): Boolean =
        try { loadEntriesWith(key); true } catch (e: Exception) { false }

    /** Desembrulha o DEK com a senha; AEADBadTagException = senha incorreta. */
    private fun openWithPassword(password: String) {
        val salt = store.getSalt()
        val wrapped = store.getWrappedDek()
        if (salt == null || wrapped == null) { errorMessage = "Falha ao abrir o cofre."; return }
        val dek = try {
            CryptoManager.unwrapDek(wrapped, password.toCharArray(), salt)
        } catch (e: AEADBadTagException) {
            errorMessage = "Senha incorreta."; return
        } catch (e: Exception) {
            errorMessage = "Falha ao abrir o cofre."; return
        }
        unlockWithMasterKeyBytes(dek)
    }

    /**
     * Cofre sem wrappedDek: migra o DEK em claro de versões antigas (mesmo DEK, então
     * blob e biometria continuam valendo), migra o modelo mais antigo (chave derivada
     * da senha, DEK novo) ou cria um cofre vazio. Depois embrulha o DEK com a senha,
     * apaga o DEK em claro (local e nuvem) e sobe salt + wrappedDek + blob.
     */
    private fun setupVault(password: String) {
        val legacy = pendingLegacyDek ?: store.getLegacyDek()
        var key = legacy?.let { CryptoManager.keyFromBytes(it) }?.takeIf { opensBlob(it) }
        var aviso: String? = null
        if (key == null) {
            val hadVault = store.hasVault()
            if (syncFailed) {
                // Sem confirmar a nuvem, criar um cofre novo poderia sobrescrever o existente.
                errorMessage = "Sem conexão: não foi possível verificar o cofre na nuvem. Tente de novo."
                return
            }
            if (hadVault) {
                val old = store.getSalt()?.let { CryptoManager.deriveKey(password.toCharArray(), it) }
                if (old != null && opensBlob(old)) {
                    store.clearBiometric() // o DEK muda; a biometria antiga embrulhava a chave antiga
                    biometricEnabled = false
                } else {
                    entries.clear()
                    aviso = "Não foi possível recuperar o cofre anterior (a senha antiga foi redefinida). " +
                        "Um cofre novo foi criado para esta conta."
                }
            } else {
                entries.clear()
            }
            key = CryptoManager.keyFromBytes(randomDek())
            store.saveVaultBlob(CryptoManager.encrypt(VaultStore.entriesToJson(entries), key))
        }
        val salt = CryptoManager.generateSalt()
        store.saveWrappedDek(salt, CryptoManager.wrapDek(key.encoded, password.toCharArray(), salt))
        store.clearLegacyDek()
        store.clearPasswordCheck()
        pendingLegacyDek = null
        sessionKey = key
        unlocked = true
        isSetup = false
        vaultPasswordMissing = false
        aviso?.let { infoMessage = it }
        syncUp()
    }

    /** Confere a senha contra o verificador local antigo (só para migrar, sem internet). */
    private fun localPasswordMatches(password: String): Boolean {
        val (salt, hash) = store.getPasswordCheck() ?: return false
        val calc = CryptoManager.deriveKey(password.toCharArray(), salt).encoded
        return calc.contentEquals(hash)
    }

    /** Sincroniza de novo e abre/migra o cofre com a senha (via syncDown -> openOrRecover). */
    private fun resyncAndOpen(password: String) {
        pendingPassword = password
        syncDown()
    }

    /**
     * Desbloqueio pela senha (tela de bloqueio). Com wrappedDek, desembrulha o DEK e
     * pronto. Sem ele (cofre antigo), confirma a senha pelo verificador local ou pelo
     * Firebase e então migra.
     */
    fun unlockWithAccountPassword(password: String) {
        errorMessage = null
        if (store.hasWrappedDek()) { openWithPassword(password); return }
        if (localPasswordMatches(password)) { resyncAndOpen(password); return }
        val user = auth.currentUser ?: run { errorMessage = "Ninguém está logado."; return }
        val email = user.email ?: run { errorMessage = "Conta sem e-mail."; return }
        val credential = com.google.firebase.auth.EmailAuthProvider.getCredential(email, password)
        user.reauthenticate(credential)
            .addOnSuccessListener { resyncAndOpen(password) }
            .addOnFailureListener { errorMessage = "Senha incorreta." }
    }

    /** Conta Google, primeira vez: o usuário cria a senha do cofre (mesmo fluxo de migração/criação). */
    fun createVaultPassword(password: String, confirm: String) {
        errorMessage = null
        if (password.length < 6) { errorMessage = "A senha do cofre precisa ter ao menos 6 caracteres."; return }
        if (password != confirm) { errorMessage = "As senhas não conferem."; return }
        resyncAndOpen(password)
    }

    /** Abre o cofre com o DEK (liberado pela senha ou pelo Keystore/biometria). */
    fun unlockWithMasterKeyBytes(keyBytes: ByteArray) {
        errorMessage = null
        val key = CryptoManager.keyFromBytes(keyBytes)
        try {
            loadEntriesWith(key)
            sessionKey = key
            unlocked = true
            isSetup = false
        } catch (e: Exception) {
            errorMessage = "Falha ao abrir o cofre."
        }
    }

    private fun loadEntriesWith(key: SecretKey) {
        val blob = store.getVaultBlob() ?: ByteArray(0)
        val list = if (blob.isEmpty()) mutableListOf()
        else VaultStore.jsonToEntries(CryptoManager.decrypt(blob, key))
        entries.clear()
        entries.addAll(list)
    }

    fun lock() {
        sessionKey = null
        pendingLegacyDek?.fill(0)
        pendingLegacyDek = null
        entries.clear()
        unlocked = false
    }

    fun addEntry(service: String, username: String, password: String) {
        if (service.isBlank() || password.isBlank()) {
            errorMessage = "Preencha ao menos o serviço e a senha."; return
        }
        entries.add(PasswordEntry(service = service.trim(), username = username.trim(), password = password))
        persist()
    }

    fun deleteEntry(entry: PasswordEntry) {
        entries.removeAll { it.id == entry.id }
        persist()
    }

    private fun persist() {
        val key = sessionKey ?: return
        store.saveVaultBlob(CryptoManager.encrypt(VaultStore.entriesToJson(entries), key))
        syncUp()
    }

    fun isAutofillEnabled(context: android.content.Context): Boolean {
        val afm = context.getSystemService(
            android.view.autofill.AutofillManager::class.java
        )
        return afm?.hasEnabledAutofillServices() == true
    }
    fun masterKeyBytes(): ByteArray =
        sessionKey?.encoded ?: throw IllegalStateException("Cofre bloqueado.")

    fun saveBiometric(iv: ByteArray, wrappedKey: ByteArray) {
        store.saveBiometric(iv, wrappedKey)
        biometricEnabled = true
        errorMessage = "Biometria ativada com sucesso."
    }

    fun getBiometricBlob(): Pair<ByteArray, ByteArray>? = store.getBiometric()

    fun clearBiometric() {
        store.clearBiometric()
        biometricEnabled = false
    }

    fun generatePassword(length: Int = 18): String {
        val chars = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789!@#%&*?"
        val rnd = java.security.SecureRandom()
        return (1..length).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
    }
}

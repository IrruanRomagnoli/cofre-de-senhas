package com.example.cofresenhas

import android.content.Intent
import android.os.Bundle
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.widget.RemoteViews
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import javax.crypto.AEADBadTagException
import javax.crypto.SecretKey

/**
 * Tela de desbloqueio disparada pelo serviço de autofill. Após autenticar,
 * decifra o cofre, monta os Datasets (usuário/senha) e devolve ao Android,
 * que preenche os campos do app/site de origem.
 */
class AutofillAuthActivity : FragmentActivity() {

    private lateinit var store: VaultStore
    private var usernameId: AutofillId? = null
    private var passwordId: AutofillId? = null

    private val errorState = mutableStateOf<String?>(null)

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = VaultStore(this)
        usernameId = intent.getParcelableExtra(EXTRA_USERNAME_ID)
        passwordId = intent.getParcelableExtra(EXTRA_PASSWORD_ID)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFADC6FF),
                    onPrimary = Color(0xFF10294F),
                    primaryContainer = Color(0xFF2B4678),
                    onPrimaryContainer = Color(0xFFD8E2FF)
                )
            ) {
                Surface(Modifier.fillMaxSize()) {
                    UnlockUi(
                        biometricEnabled = store.isBiometricEnabled(),
                        error = errorState.value,
                        onUnlock = { unlockWithPassword(it) },
                        onBiometric = { promptBiometric() }
                    )
                }
            }
        }
    }

    /** Senha do cofre: deriva a KEK e desembrulha o DEK; nada em claro é lido do disco. */
    private fun unlockWithPassword(password: String) {
        val salt = store.getSalt()
        val wrapped = store.getWrappedDek()
        if (salt == null || wrapped == null) {
            errorState.value = "Abra o app e desbloqueie com a senha para ativar o preenchimento."
            return
        }
        val dek = try {
            CryptoManager.unwrapDek(wrapped, password.toCharArray(), salt)
        } catch (e: AEADBadTagException) {
            errorState.value = "Senha incorreta."; return
        } catch (e: Exception) {
            errorState.value = "Não foi possível abrir o cofre."; return
        }
        try {
            finishWithDatasets(CryptoManager.keyFromBytes(dek))
        } catch (e: Exception) {
            errorState.value = "Não foi possível abrir o cofre."
        }
    }

    private fun promptBiometric() {
        val blob = store.getBiometric() ?: return
        val (iv, wrapped) = blob
        try {
            val cipher = KeystoreManager.getDecryptCipher(iv)
            val executor = ContextCompat.getMainExecutor(this)
            val prompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    try {
                        val keyBytes = result.cryptoObject!!.cipher!!.doFinal(wrapped)
                        finishWithDatasets(CryptoManager.keyFromBytes(keyBytes))
                    } catch (e: Exception) {
                        errorState.value = "Falha ao desbloquear."
                    }
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    cancel() // usuário cancelou a biometria
                }
            })
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Cofre de Senhas")
                .setSubtitle("Desbloqueie para preencher")
                .setNegativeButtonText("Cancelar")
                .setAllowedAuthenticators(BIOMETRIC_STRONG)
                .build()
            prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
        } catch (e: KeyPermanentlyInvalidatedException) {
            store.clearBiometric()
            errorState.value = "A biometria mudou. Abra o app e ative novamente."
        } catch (e: Exception) {
            errorState.value = "Erro na biometria."
        }
    }

    private fun finishWithDatasets(key: SecretKey) {
        val blob = store.getVaultBlob() ?: ByteArray(0)
        val entries = if (blob.isEmpty()) emptyList()
        else VaultStore.jsonToEntries(CryptoManager.decrypt(blob, key)) // lança se a chave estiver errada

        val pkg = intent.getStringExtra(EXTRA_PACKAGE)
        val domain = intent.getStringExtra(EXTRA_DOMAIN)
        val matches = matchEntries(entries, pkg, domain)

        if (matches.isEmpty()) { cancel(); return }

        val builder = FillResponse.Builder()
        for (entry in matches) {
            val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
                val label = if (entry.username.isBlank()) entry.service else "${entry.service} — ${entry.username}"
                setTextViewText(android.R.id.text1, label)
            }
            val dataset = Dataset.Builder()
            usernameId?.let { dataset.setValue(it, AutofillValue.forText(entry.username), presentation) }
            passwordId?.let { dataset.setValue(it, AutofillValue.forText(entry.password), presentation) }
            builder.addDataset(dataset.build())
        }

        val reply = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, builder.build())
        setResult(RESULT_OK, reply)
        finish()
    }

    /** Mostra primeiro as credenciais que combinam com o site/app; senão, todas. */
    private fun matchEntries(entries: List<PasswordEntry>, pkg: String?, domain: String?): List<PasswordEntry> {
        val haystack = (listOfNotNull(pkg, domain).joinToString(" ")).lowercase()
        if (haystack.isBlank()) return entries
        val filtered = entries.filter { e ->
            val s = e.service.trim().lowercase()
            s.isNotEmpty() && (haystack.contains(s) || s.contains(haystack.substringAfterLast('.').substringBefore('/')))
        }
        return filtered.ifEmpty { entries }
    }

    private fun cancel() {
        setResult(RESULT_CANCELED)
        finish()
    }

    companion object {
        const val EXTRA_USERNAME_ID = "extra_username_id"
        const val EXTRA_PASSWORD_ID = "extra_password_id"
        const val EXTRA_PACKAGE = "extra_package"
        const val EXTRA_DOMAIN = "extra_domain"
    }
}

@Composable
private fun UnlockUi(
    biometricEnabled: Boolean,
    error: String?,
    onUnlock: (String) -> Unit,
    onBiometric: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    // Dispara a biometria automaticamente quando ela estiver ativada.
    LaunchedEffect(biometricEnabled) {
        if (biometricEnabled) onBiometric()
    }
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(12.dp))
        Text("Cofre de Senhas", style = MaterialTheme.typography.titleLarge)
        Text("Desbloqueie para preencher", style = MaterialTheme.typography.bodyMedium)

        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Senha do cofre") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Button(onClick = { onUnlock(password) }, modifier = Modifier.fillMaxWidth()) {
            Text("Desbloquear e preencher")
        }
        if (biometricEnabled) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onBiometric, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Fingerprint, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Usar biometria")
            }
        }
    }
}

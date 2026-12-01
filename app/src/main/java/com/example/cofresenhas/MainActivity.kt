package com.example.cofresenhas

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

// Paleta do tema escuro
private val Fundo         = Color(0xFF0B0B0D)
private val FundoTopo     = Color(0xFF14141A)
private val Superficie    = Color(0xFF141418)
private val SuperficieAlt = Color(0xFF1B1B21)
private val Borda         = Color(0xFF26262C)
private val Divisor       = Color(0xFF1F1F25)
private val TextoForte    = Color(0xFFF3F3F5)
private val TextoFraco    = Color(0xFF8B8B94)
private val Acento        = Color(0xFFADC6FF)

// Paleta específica da tela de login (visual da referência)
private val LoginTopo     = Color(0xFF2C2C30) // cinza-escuro no topo do degradê
private val LoginFundo    = Color(0xFF000000) // preto puro embaixo
private val LoginCampo    = Color(0xFF1C1C1E) // fundo dos campos
private val LoginBorda    = Color(0xFF34343A) // borda discreta dos campos
private val FormaSutil    = Color(0xFF3A3A40) // forma geométrica, levemente mais clara que o fundo

/** Cores padronizadas para todos os campos de texto do app. */
@Composable
private fun campoColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Superficie,
    unfocusedContainerColor = Superficie,
    focusedBorderColor = Acento.copy(alpha = 0.55f),
    unfocusedBorderColor = Borda,
    cursorColor = Acento,
    focusedLabelColor = Acento.copy(alpha = 0.8f),
    unfocusedLabelColor = TextoFraco,
    focusedTextColor = TextoForte,
    unfocusedTextColor = TextoForte,
    focusedLeadingIconColor = TextoFraco,
    unfocusedLeadingIconColor = TextoFraco,
    focusedTrailingIconColor = TextoFraco,
    unfocusedTrailingIconColor = TextoFraco
)

/** Fundo com gradiente vertical sutil, usado em todas as telas. */
@Composable
private fun FundoGradiente(content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(FundoTopo, Fundo, Fundo))),
        content = content
    )
}

/** Cor estável por serviço (tom dessaturado, coerente com o visual minimalista). */
private fun corDoServico(nome: String): Color {
    val tons = listOf(
        Color(0xFF6E8BC7), Color(0xFF7BAE9A), Color(0xFFC79A6E),
        Color(0xFFB07EA8), Color(0xFF9A9AC7), Color(0xFFC77E7E),
        Color(0xFF7EB0C7), Color(0xFFA8B07E)
    )
    val idx = (nome.trim().lowercase().hashCode() and 0x7FFFFFFF) % tons.size
    return tons[idx]
}

/** Selo arredondado com o cadeado, usado no topo das telas de acesso. */
@Composable
private fun BadgeCadeado(tamanho: Int = 64) {
    Box(
        modifier = Modifier
            .size(tamanho.dp)
            .clip(RoundedCornerShape((tamanho / 3).dp))
            .background(SuperficieAlt)
            .border(BorderStroke(1.dp, Borda), RoundedCornerShape((tamanho / 3).dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.Lock,
            contentDescription = null,
            tint = Acento,
            modifier = Modifier.size((tamanho / 2).dp)
        )
    }
}

/** Botão primário alto e arredondado, padrão do app. */
@Composable
private fun BotaoPrimario(texto: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.height(54.dp),
        shape = RoundedCornerShape(16.dp)
    ) { Text(texto, fontWeight = FontWeight.SemiBold) }
}
class MainActivity : FragmentActivity() {

    private val vm: VaultViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Acento,
                    onPrimary = Color(0xFF10294F),
                    primaryContainer = Color(0xFF2B4678),
                    onPrimaryContainer = Color(0xFFD8E2FF),
                    background = Fundo,
                    onBackground = TextoForte,
                    surface = Superficie,
                    onSurface = TextoForte,
                    surfaceVariant = SuperficieAlt,
                    onSurfaceVariant = TextoFraco,
                    surfaceContainerHigh = SuperficieAlt,
                    outline = Borda,
                    error = Color(0xFFE59A9A)
                )
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Transparent
                ) {
                    VaultApp(
                        vm = vm,
                        onUnlockBiometric = { promptBiometricUnlock() },
                        onEnableBiometric = { promptEnableBiometric() },
                        onGoogleSignIn = {signInWithGoogle()}
                    )
                }
            }
        }
    }

    private fun canUseBiometric(): Boolean =
        BiometricManager.from(this).canAuthenticate(BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS

    private fun promptInfo(subtitle: String) =
        BiometricPrompt.PromptInfo.Builder()
            .setTitle("Cofre de Senhas")
            .setSubtitle(subtitle)
            .setNegativeButtonText("Usar senha")
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .build()

    private fun buildPrompt(
        onSuccess: (BiometricPrompt.CryptoObject?) -> Unit
    ): BiometricPrompt {
        val executor = ContextCompat.getMainExecutor(this)
        return BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                try { onSuccess(result.cryptoObject) }
                catch (e: Exception) { vm.uiError("Erro biométrico: ${e.message}") }
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                // usuário cancelou ou erro — silencioso, ele pode usar a senha-mestra
            }
        })
    }

    /** ATIVAR biometria: embrulha a Senha com a chave do Keystore. */
    private fun promptEnableBiometric() {
        if (!canUseBiometric()) { vm.uiError("Biometria indisponível neste aparelho."); return }
        try {
            if (!KeystoreManager.keyExists()) KeystoreManager.createKey()
            val cipher = KeystoreManager.getEncryptCipher()
            buildPrompt { crypto ->
                val c = crypto!!.cipher!!
                val wrapped = c.doFinal(vm.masterKeyBytes())
                vm.saveBiometric(c.iv, wrapped)
            }.authenticate(promptInfo("Confirme para ativar o desbloqueio por biometria"),
                BiometricPrompt.CryptoObject(cipher))
        } catch (e: Exception) {
            vm.uiError("Não foi possível ativar a biometria: ${e.message}")
        }
    }

    private fun signInWithGoogle() {
        val credentialManager = androidx.credentials.CredentialManager.create(this)
        val googleIdOption = com.google.android.libraries.identity.googleid.GetGoogleIdOption.Builder()
            .setServerClientId("975762717297-k2prpaffqjdrfh344mkue14cbjmfjlrk.apps.googleusercontent.com")
            .setFilterByAuthorizedAccounts(false)
            .build()
        val request = androidx.credentials.GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()
        lifecycleScope.launch {
            try {
                val result = credentialManager.getCredential(this@MainActivity, request)
                val cred = result.credential
                val googleCred = com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.createFrom(cred.data)
                vm.firebaseSignInWithGoogle(googleCred.idToken)
            } catch (e: Exception) {
                vm.uiError("Não foi possível entrar com o Google: ${e.message}")
            }
        }
    }
    /** DESBLOQUEAR por biometria: desembrulha a Senha. */
    private fun promptBiometricUnlock() {
        val blob = vm.getBiometricBlob() ?: return
        val (iv, wrappedKey) = blob
        try {
            val cipher = KeystoreManager.getDecryptCipher(iv)
            buildPrompt { crypto ->
                val keyBytes = crypto!!.cipher!!.doFinal(wrappedKey)
                vm.unlockWithMasterKeyBytes(keyBytes)
            }.authenticate(promptInfo("Desbloqueie seu cofre"),
                BiometricPrompt.CryptoObject(cipher))
        } catch (e: KeyPermanentlyInvalidatedException) {
            vm.clearBiometric()
            vm.uiError("A biometria mudou. Use a senha-mestra e ative novamente.")
        } catch (e: Exception) {
            vm.uiError("Erro ao desbloquear: ${e.message}")
        }
    }
}

@Composable
private fun VaultApp(
    vm: VaultViewModel,
    onUnlockBiometric: () -> Unit,
    onEnableBiometric: () -> Unit,
    onGoogleSignIn: () -> Unit
) {
    when {
            vm.firebaseUser == null -> FirebaseAuthScreen(vm, onGoogleSignIn = onGoogleSignIn)
            vm.syncing -> SyncingScreen()
            vm.unlocked -> UnlockedScreen(vm, onEnableBiometric)
            else -> LockScreen(vm, onUnlockBiometric)
        }
    }
@Composable
private fun FirebaseAuthScreen(vm: VaultViewModel, onGoogleSignIn: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var senhaVisivel by remember { mutableStateOf(false) }

    // Cores dos campos para o visual escuro desta tela.
    val loginCampoColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = LoginCampo,
        unfocusedContainerColor = LoginCampo,
        focusedBorderColor = Acento.copy(alpha = 0.55f),
        unfocusedBorderColor = LoginBorda,
        cursorColor = Acento,
        focusedTextColor = TextoForte,
        unfocusedTextColor = TextoForte,
        focusedPlaceholderColor = TextoFraco,
        unfocusedPlaceholderColor = TextoFraco,
        focusedTrailingIconColor = TextoFraco,
        unfocusedTrailingIconColor = TextoFraco
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(LoginTopo, LoginFundo)))
    ) {
        // Forma geométrica no topo, atrás do conteúdo: uma "pirâmide/seta" 3D
        // como na referência — face esquerda clara, face direita escura (dobra
        // no meio) e as bordas se dissolvem no fundo embaixo (sem linha reta).
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val apiceY = size.height * 0.085f
            val baseY = size.height * 0.42f
            val meiaLargura = size.width * 0.42f

            // Face esquerda (mais clara) e face direita (mais escura), com a
            // dobra central indo do ápice até o meio da base.
            val faceEsq = Path().apply {
                moveTo(cx, apiceY)
                lineTo(cx, baseY)                       // dobra central
                lineTo(cx - meiaLargura, baseY)         // canto inferior esquerdo
                close()
            }
            val faceDir = Path().apply {
                moveTo(cx, apiceY)
                lineTo(cx + meiaLargura, baseY)         // canto inferior direito
                lineTo(cx, baseY)                       // dobra central
                close()
            }
            // Gradientes verticais que desaparecem (transparente) perto da base,
            // para a forma se fundir no fundo sem borda dura.
            val brushEsq = Brush.verticalGradient(
                colors = listOf(Color(0xFF4A4A54), Color.Transparent),
                startY = apiceY, endY = baseY
            )
            val brushDir = Brush.verticalGradient(
                colors = listOf(Color(0xFF303036), Color.Transparent),
                startY = apiceY, endY = baseY
            )
            drawPath(faceEsq, brush = brushEsq)
            drawPath(faceDir, brush = brushDir)

            // Brilho fino nas arestas (silhueta esquerda e dobra central),
            // também desaparecendo em direção à base.
            val brilho = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                startY = apiceY, endY = baseY
            )
            drawLine(
                brush = brilho,
                start = androidx.compose.ui.geometry.Offset(cx, apiceY),
                end = androidx.compose.ui.geometry.Offset(cx - meiaLargura, baseY),
                strokeWidth = 1.5.dp.toPx()
            )
            drawLine(
                brush = brilho,
                start = androidx.compose.ui.geometry.Offset(cx, apiceY),
                end = androidx.compose.ui.geometry.Offset(cx, baseY),
                strokeWidth = 1.5.dp.toPx()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = 48.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            // Marca: losango desenhado com cadeado branco + nome/subtítulo.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val r = size.minDimension / 2f
                        val losango = Path().apply {
                            moveTo(cx, cy - r)
                            lineTo(cx + r, cy)
                            lineTo(cx, cy + r)
                            lineTo(cx - r, cy)
                            close()
                        }
                        drawPath(
                            losango,
                            color = Color.White,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        "IRRUPASS",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Gerenciador de senhas",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextoFraco
                    )
                }
            }

            Spacer(Modifier.height(110.dp))
            Text(
                "Login",
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(36.dp))

            // Campo de e-mail
            Text(
                "Email",
                style = MaterialTheme.typography.labelMedium,
                color = TextoFraco,
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp)
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it; vm.clearError() },
                placeholder = { Text("ex.: voce@gmail.com") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                shape = RoundedCornerShape(14.dp),
                colors = loginCampoColors,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(18.dp))

            // Campo de senha com label + "Esqueci a senha"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "Senha",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextoFraco,
                    modifier = Modifier.padding(start = 4.dp)
                )
                TextButton(
                    onClick = { vm.sendPasswordReset(email) },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                ) {
                    Text(
                        "Esqueci a senha",
                        color = Acento,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it; vm.clearError() },
                placeholder = { Text("••••••••") },
                singleLine = true,
                visualTransformation = if (senhaVisivel) VisualTransformation.None
                else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                shape = RoundedCornerShape(14.dp),
                colors = loginCampoColors,
                trailingIcon = {
                    IconButton(onClick = { senhaVisivel = !senhaVisivel }) {
                        Icon(
                            if (senhaVisivel) Icons.Filled.Visibility
                            else Icons.Filled.VisibilityOff,
                            contentDescription = "Mostrar/ocultar senha"
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            vm.errorMessage?.let {
                Spacer(Modifier.height(10.dp))
                Text(
                    it, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            vm.infoMessage?.let {
                Spacer(Modifier.height(10.dp))
                Text(
                    it, color = Color(0xFF9CCC9C),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(28.dp))
            BotaoPrimario("Entrar", Modifier.fillMaxWidth()) { vm.firebaseSignIn(email, password) }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { vm.firebaseSignUp(email, password) },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, LoginBorda)
            ) { Text("Criar conta", color = TextoForte, fontWeight = FontWeight.Medium) }

            Spacer(Modifier.height(22.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                HorizontalDivider(Modifier.weight(1f), color = LoginBorda)
                Text("  ou  ", color = TextoFraco, style = MaterialTheme.typography.bodySmall)
                HorizontalDivider(Modifier.weight(1f), color = LoginBorda)
            }
            Spacer(Modifier.height(22.dp))

            OutlinedButton(
                onClick = onGoogleSignIn,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, LoginBorda),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_google_logo),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text("Continuar com Google", color = Color.Black, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun SyncingScreen() {
    FundoGradiente {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(color = Acento, strokeWidth = 3.dp)
            Spacer(Modifier.height(20.dp))
            Text(
                "Sincronizando seu cofre…",
                style = MaterialTheme.typography.bodyMedium,
                color = TextoFraco
            )
        }
    }
}




/**
 * Tela de bloqueio: aparece quando a conta está logada mas o cofre foi bloqueado
 * (ou ao reabrir o app). A senha do cofre desembrulha o DEK (o DEK nunca fica em
 * claro no disco ou na nuvem); a biometria libera o DEK pelo Keystore.
 */
@Composable
private fun LockScreen(vm: VaultViewModel, onUnlockBiometric: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirma by remember { mutableStateOf("") }
    var senhaVisivel by remember { mutableStateOf(false) }
    // Conta Google sem senha do cofre ainda: o usuário cria uma
    val criando = vm.vaultPasswordMissing && !vm.hasPasswordLogin

    FundoGradiente {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BadgeCadeado(72)
            Spacer(Modifier.height(20.dp))
            Text(
                if (vm.accountName.isNotBlank()) "Olá, ${vm.accountName}" else "Bem-vindo de volta",
                style = MaterialTheme.typography.headlineSmall,
                color = TextoForte,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(vm.accountEmail, style = MaterialTheme.typography.bodyMedium, color = TextoFraco)
            Spacer(Modifier.height(32.dp))

            OutlinedTextField(
                value = password,
                onValueChange = { password = it; vm.clearError() },
                label = { Text(if (criando) "Crie a senha do cofre" else if (vm.hasPasswordLogin) "Senha da conta" else "Senha do cofre") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                visualTransformation = if (senhaVisivel) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { senhaVisivel = !senhaVisivel }) {
                        Icon(
                            if (senhaVisivel) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            contentDescription = "Mostrar/ocultar senha"
                        )
                    }
                },
                shape = RoundedCornerShape(16.dp),
                colors = campoColors(),
                modifier = Modifier.fillMaxWidth()
            )
            if (criando) {
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = confirma,
                    onValueChange = { confirma = it; vm.clearError() },
                    label = { Text("Confirmar senha do cofre") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    visualTransformation = if (senhaVisivel) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(16.dp),
                    colors = campoColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            vm.errorMessage?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Spacer(Modifier.height(20.dp))
            if (criando) {
                BotaoPrimario("Criar cofre", Modifier.fillMaxWidth()) { vm.createVaultPassword(password, confirma) }
            } else {
                BotaoPrimario("Desbloquear", Modifier.fillMaxWidth()) { vm.unlockWithAccountPassword(password) }
            }

            if (vm.biometricEnabled) {
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onUnlockBiometric,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Borda)
                ) {
                    Icon(Icons.Filled.Fingerprint, contentDescription = null, tint = Acento)
                    Spacer(Modifier.width(8.dp))
                    Text("Usar biometria", color = TextoForte, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnlockedScreen(vm: VaultViewModel, onEnableBiometric: () -> Unit) {
    var showAdd by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(vm.senhaAlterada) {
        if (vm.senhaAlterada) {
            Toast.makeText(context, "Senha alterada com sucesso", Toast.LENGTH_LONG).show()
            vm.limparAvisoSenha()
        }
    }

    FundoGradiente {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = TextoForte,
                        actionIconContentColor = TextoFraco
                    ),
                    title = {
                        Column {
                            Text(
                                "Minhas senhas",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                when (vm.entries.size) {
                                    0 -> "Cofre vazio"
                                    1 -> "1 senha guardada"
                                    else -> "${vm.entries.size} senhas guardadas"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextoFraco
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Outlined.Settings, contentDescription = "Configurações")
                        }
                        IconButton(onClick = {
                            context.startActivity(Intent(context, BenchmarkActivity::class.java))
                        }) {
                            Icon(Icons.Outlined.Speed, contentDescription = "Benchmark AES")
                        }
                        IconButton(onClick = {
                            context.startActivity(Intent(context, SecurityTestActivity::class.java))
                        }) {
                            Icon(Icons.Outlined.Security, contentDescription = "Ensaios de segurança")
                        }
                        IconButton(onClick = { vm.lock() }) {
                            Icon(Icons.Outlined.Lock, contentDescription = "Bloquear")
                        }
                        IconButton(onClick = { vm.firebaseSignOut() }) {
                            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = "Sair da conta")
                        }
                    }
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { showAdd = true },
                    containerColor = Acento,
                    contentColor = Color(0xFF10294F),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Adicionar")
                }
            }
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {

                if (!vm.biometricEnabled) {
                    CartaoAcao(
                        icone = Icons.Filled.Fingerprint,
                        texto = "Ativar desbloqueio por biometria",
                        onAtivar = onEnableBiometric
                    )
                }

                val context = LocalContext.current
                if (!vm.isAutofillEnabled(context)) {
                    CartaoAcao(
                        icone = Icons.Filled.Key,
                        texto = "Ativar preenchimento automático",
                        onAtivar = {
                            val intent = android.content.Intent(
                                android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE,
                                android.net.Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                        }
                    )
                }

                vm.errorMessage?.let {
                    Text(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Acento,
                        style = MaterialTheme.typography.bodySmall)
                }
                vm.infoMessage?.let {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(SuperficieAlt)
                            .border(BorderStroke(1.dp, Borda), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Info, contentDescription = null, tint = Acento,
                            modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(it, Modifier.weight(1f), color = TextoFraco,
                            style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { vm.clearError() }) { Text("OK", color = Acento) }
                    }
                }

                if (vm.entries.isEmpty()) {
                    EstadoVazio()
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(vm.entries, key = { it.id }) { entry ->
                            EntryCard(entry, onCopy = { copyToClipboard(context, entry.password) },
                                onDelete = { vm.deleteEntry(entry) })
                        }
                    }
                }
            }
        }
    }

    if (showAdd) AddEntryDialog(vm, onDismiss = { showAdd = false })
    if (showSettings) SettingsDialog(vm, onDismiss = { showSettings = false })
}

/** Cartão sutil de chamada para ação (biometria, autofill). */
@Composable
private fun CartaoAcao(icone: androidx.compose.ui.graphics.vector.ImageVector, texto: String, onAtivar: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Superficie)
            .border(BorderStroke(1.dp, Borda), RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icone, contentDescription = null, tint = Acento, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(texto, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = TextoForte)
        TextButton(onClick = onAtivar) { Text("Ativar", color = Acento, fontWeight = FontWeight.SemiBold) }
    }
}

/** Estado vazio elegante. */
@Composable
private fun EstadoVazio() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(SuperficieAlt)
                    .border(BorderStroke(1.dp, Borda), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = TextoFraco,
                    modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text("Seu cofre está vazio", style = MaterialTheme.typography.titleMedium,
                color = TextoForte, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text("Toque em  +  para guardar sua primeira senha",
                style = MaterialTheme.typography.bodyMedium, color = TextoFraco,
                textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun EntryCard(entry: PasswordEntry, onCopy: () -> Unit, onDelete: () -> Unit) {
    var revealed by remember { mutableStateOf(false) }
    val inicial = entry.service.trim().firstOrNull()?.uppercase() ?: "?"
    val cor = corDoServico(entry.service)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Superficie)
            .border(BorderStroke(1.dp, Borda), RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(cor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Text(inicial, color = cor, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(entry.service, style = MaterialTheme.typography.titleMedium,
                    color = TextoForte, fontWeight = FontWeight.SemiBold)
                if (entry.username.isNotBlank())
                    Text(entry.username, style = MaterialTheme.typography.bodySmall, color = TextoFraco)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, contentDescription = "Excluir", tint = TextoFraco)
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = Divisor)
        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (revealed) entry.password else "•".repeat(entry.password.length.coerceAtMost(14)),
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = if (revealed) 0.5.sp else 2.sp
                ),
                color = TextoForte
            )
            IconButton(onClick = { revealed = !revealed }) {
                Icon(if (revealed) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                    contentDescription = "Mostrar/ocultar", tint = TextoFraco)
            }
            IconButton(onClick = onCopy) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar", tint = Acento)
            }
        }
    }
}

@Composable
private fun AddEntryDialog(vm: VaultViewModel, onDismiss: () -> Unit) {
    var service by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = Superficie,
        title = { Text("Nova senha", fontWeight = FontWeight.Bold, color = TextoForte) },
        text = {
            Column {
                OutlinedTextField(service, { service = it }, label = { Text("Serviço") },
                    singleLine = true, shape = RoundedCornerShape(14.dp), colors = campoColors(),
                    leadingIcon = { Icon(Icons.Outlined.Language, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(username, { username = it }, label = { Text("Usuário / e-mail") },
                    singleLine = true, shape = RoundedCornerShape(14.dp), colors = campoColors(),
                    leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    password, { password = it }, label = { Text("Senha") },
                    singleLine = true,
                    visualTransformation = VisualTransformation.None,
                    shape = RoundedCornerShape(14.dp), colors = campoColors(),
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    trailingIcon = {
                        IconButton(onClick = { password = vm.generatePassword() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Gerar senha", tint = Acento)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text("Toque no ícone para gerar uma senha forte.",
                    style = MaterialTheme.typography.bodySmall, color = TextoFraco)
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.addEntry(service, username, password); onDismiss() }) {
                Text("Salvar", color = Acento, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = TextoFraco) } }
    )
}
@Composable
private fun SettingsDialog(vm: VaultViewModel, onDismiss: () -> Unit) {
    var atual by remember { mutableStateOf("") }
    var nova by remember { mutableStateOf("") }
    var confirma by remember { mutableStateOf("") }
    var erroLocal by remember { mutableStateOf<String?>(null) }
    var senhaVisivel by remember { mutableStateOf(false) }

    val transformacao = if (senhaVisivel) VisualTransformation.None else PasswordVisualTransformation()
    val olho: @Composable () -> Unit = {
        IconButton(onClick = { senhaVisivel = !senhaVisivel }) {
            Icon(
                if (senhaVisivel) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                contentDescription = "Mostrar/ocultar senha"
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = Superficie,
        title = { Text("Configurações", fontWeight = FontWeight.Bold, color = TextoForte) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.AccountCircle, contentDescription = null, tint = TextoFraco,
                        modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(vm.accountEmail, style = MaterialTheme.typography.bodyMedium, color = TextoFraco)
                }
                Spacer(Modifier.height(20.dp))
                HorizontalDivider(color = Divisor)
                Spacer(Modifier.height(16.dp))
                Text("Alterar senha", style = MaterialTheme.typography.titleSmall,
                    color = TextoForte, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(atual, { atual = it }, label = { Text("Senha atual") },
                    singleLine = true, visualTransformation = transformacao, shape = RoundedCornerShape(14.dp),
                    colors = campoColors(), trailingIcon = olho, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(nova, { nova = it }, label = { Text("Nova senha") },
                    singleLine = true, visualTransformation = transformacao, shape = RoundedCornerShape(14.dp),
                    colors = campoColors(), trailingIcon = olho, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(confirma, { confirma = it }, label = { Text("Confirmar nova senha") },
                    singleLine = true, visualTransformation = transformacao, shape = RoundedCornerShape(14.dp),
                    colors = campoColors(), trailingIcon = olho, modifier = Modifier.fillMaxWidth())
                (erroLocal ?: vm.errorMessage)?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (nova != confirma) {
                    erroLocal = "As novas senhas não conferem."
                } else {
                    erroLocal = null
                    vm.changePassword(atual, nova)
                    onDismiss()
                }

            }) { Text("Salvar", color = Acento, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Fechar", color = TextoFraco) } }
    )
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("senha", text))
    Toast.makeText(context, "Senha copiada", Toast.LENGTH_SHORT).show()
}

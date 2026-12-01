package com.example.cofresenhas

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.crypto.AEADBadTagException

/**
 * Ensaios de segurança do AES-GCM (128, 192 e 256 bits) sobre o CryptoManager:
 * ida e volta, senha incorreta, adulteração bit a bit e unicidade do IV.
 */
class SecurityTestActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFADC6FF),
                    onPrimary = Color(0xFF10294F),
                    primaryContainer = Color(0xFF2B4678),
                    onPrimaryContainer = Color(0xFFD8E2FF)
                )
            ) {
                Surface(Modifier.fillMaxSize()) { SecurityTestScreen() }
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun SecurityTestScreen() {
        var running by remember { mutableStateOf(false) }
        var report by remember { mutableStateOf("") }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Ensaios de segurança") },
                    navigationIcon = {
                        IconButton(onClick = { finish() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)
            ) {
                Button(
                    onClick = {
                        if (running) return@Button
                        running = true; report = ""
                        lifecycleScope.launch {
                            report = withContext(Dispatchers.Default) { runTests() }
                            running = false
                        }
                    },
                    enabled = !running,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (running) "Executando..." else "Rodar ensaios") }

                Spacer(Modifier.height(12.dp))
                if (running) LinearProgressIndicator(Modifier.fillMaxWidth())

                if (report.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, report)
                            }
                            startActivity(Intent.createChooser(send, "Compartilhar resultado"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Compartilhar resultado (WhatsApp, e-mail...)") }
                    Spacer(Modifier.height(16.dp))
                    SelectionContainer {
                        Text(
                            report,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        )
                    }
                }
            }
        }
    }

    private fun runTests(): String {
        val keyBitsList = listOf(128, 192, 256)
        val salt = CryptoManager.generateSalt()
        val vault = """
            [{"servico":"Gmail","usuario":"fulano.teste@gmail.com","senha":"Gm@il-Fake#2024"},
             {"servico":"Instagram","usuario":"fulano_teste","senha":"1nsta-Fake!987"},
             {"servico":"Banco Fake","usuario":"00011122233","senha":"B4nc0-Fake$555"}]
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val good = keyBitsList.map { CryptoManager.deriveKey("senha-de-teste-123".toCharArray(), salt, it) }
        val wrong = keyBitsList.map { CryptoManager.deriveKey("senha-de-teste-124".toCharArray(), salt, it) }
        val hex = { b: ByteArray -> b.joinToString("") { "%02x".format(it) } }

        val sb = StringBuilder()
        sb.append("# Ensaios de segurança - IRRUPASS\n")
        sb.append("# aparelho: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
        sb.append("# tamanho do cofre de teste: ${vault.size} bytes\n")

        sb.append("\na) Ida e volta\n")
        keyBitsList.forEachIndexed { i, bits ->
            val ok = try {
                CryptoManager.decrypt(CryptoManager.encrypt(vault, good[i]), good[i]).contentEquals(vault)
            } catch (e: Exception) { false }
            sb.append("AES-$bits: ${if (ok) "OK (conteudo identico)" else "FALHOU"}\n")
        }

        sb.append("\nb) Senha incorreta\n")
        keyBitsList.forEachIndexed { i, bits ->
            val blob = CryptoManager.encrypt(vault, good[i])
            val res = try {
                CryptoManager.decrypt(blob, wrong[i])
                "FALHOU (decifrou com senha errada)"
            } catch (e: AEADBadTagException) {
                "OK (AEADBadTagException)"
            } catch (e: Exception) {
                "rejeitado com outra excecao: ${e.javaClass.simpleName}"
            }
            sb.append("AES-$bits: $res\n")
        }

        sb.append("\nc) Adulteracao (1 bit por vez)\n")
        keyBitsList.forEachIndexed { i, bits ->
            val blob = CryptoManager.encrypt(vault, good[i])
            var tag = 0; var other = 0; var accepted = 0
            for (bit in 0 until blob.size * 8) {
                val c = blob.copyOf()
                c[bit / 8] = (c[bit / 8].toInt() xor (1 shl (bit % 8))).toByte()
                try {
                    CryptoManager.decrypt(c, good[i]); accepted++
                } catch (e: AEADBadTagException) { tag++ } catch (e: Exception) { other++ }
            }
            sb.append("AES-$bits: ${blob.size * 8} bits testados | AEADBadTagException: $tag | outra excecao: $other | ACEITOS: $accepted\n")
        }

        sb.append("\nd) Unicidade do IV\n")
        val n = 1000
        keyBitsList.forEachIndexed { i, bits ->
            val ivs = HashSet<String>(); val blobs = HashSet<String>()
            repeat(n) {
                val blob = CryptoManager.encrypt(vault, good[i])
                ivs.add(hex(blob.copyOfRange(0, 12))); blobs.add(hex(blob))
            }
            sb.append("AES-$bits: IVs distintos ${ivs.size}/$n | textos cifrados distintos ${blobs.size}/$n\n")
        }

        // Envelope do DEK: wrappedDek = IV + AES-GCM(KEK, dek) + tag, KEK = PBKDF2(senha, salt)
        val dek = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        val wrapped = CryptoManager.wrapDek(dek, "senha-de-teste-123".toCharArray(), salt)
        sb.append("\nf) Embrulho do DEK: senha incorreta (wrappedDek: ${wrapped.size} bytes)\n")
        val certa = try {
            CryptoManager.unwrapDek(wrapped, "senha-de-teste-123".toCharArray(), salt).contentEquals(dek)
        } catch (e: Exception) { false }
        sb.append("senha correta: ${if (certa) "OK (DEK identico)" else "FALHOU"}\n")
        val errada = try {
            CryptoManager.unwrapDek(wrapped, "senha-de-teste-124".toCharArray(), salt)
            "FALHOU (desembrulhou com senha errada)"
        } catch (e: AEADBadTagException) {
            "OK (AEADBadTagException)"
        } catch (e: Exception) {
            "rejeitado com outra excecao: ${e.javaClass.simpleName}"
        }
        sb.append("senha errada: $errada\n")

        // KEK derivada uma vez só: 480 PBKDF2 de 120.000 iterações seriam lentos demais no aparelho.
        sb.append("\ng) Embrulho do DEK: adulteracao (1 bit por vez)\n")
        val kek = CryptoManager.deriveKey("senha-de-teste-123".toCharArray(), salt)
        var tagW = 0; var otherW = 0; var acceptedW = 0
        for (bit in 0 until wrapped.size * 8) {
            val c = wrapped.copyOf()
            c[bit / 8] = (c[bit / 8].toInt() xor (1 shl (bit % 8))).toByte()
            try {
                CryptoManager.unwrapDek(c, kek); acceptedW++
            } catch (e: AEADBadTagException) { tagW++ } catch (e: Exception) { otherW++ }
        }
        sb.append("${wrapped.size * 8} bits testados | AEADBadTagException: $tagW | outra excecao: $otherW | ACEITOS: $acceptedW\n")

        sb.append("\nEnsaio e (instalacao nova + Firestore): manual.\n")
        return sb.toString()
    }
}

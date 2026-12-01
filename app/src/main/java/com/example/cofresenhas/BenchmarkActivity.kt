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
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.sqrt

/**
 * Benchmark do AES: mede cifragem e decifragem para chaves de 128, 192 e 256
 * bits sobre volumes variados (100 repetições, chaves intercaladas), calculando
 * média, desvio-padrão, mediana, mínimo e throughput, e exporta os resultados em CSV.
 */
class BenchmarkActivity : ComponentActivity() {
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
                Surface(Modifier.fillMaxSize()) { BenchmarkScreen() }
            }
        }
    }

    private data class Row(
        val keyBits: Int, val label: String, val bytes: Int,
        val reps: Int,
        val encMean: Double, val encSd: Double, val encMed: Double, val encMin: Double,
        val decMean: Double, val decSd: Double, val decMed: Double, val decMin: Double,
        val throughputMean: Double, val throughputMed: Double
    )

    @Composable
    private fun BenchmarkScreen() {
        var running by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf("Toque para iniciar a medição.") }
        val rows = remember { mutableStateListOf<Row>() }
        var csv by remember { mutableStateOf("") }
        var csvPath by remember { mutableStateOf("") }
        var info by remember { mutableStateOf("") }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)
        ) {
            Text("Benchmark AES", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                "Compara 128, 192 e 256 bits — tempo, desvio-padrão e throughput.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))

            Button(
                onClick = {
                    if (running) return@Button
                    running = true; rows.clear(); csv = ""; info = ""
                    lifecycleScope.launch {
                        val result = withContext(Dispatchers.Default) {
                            runBenchmark({ s -> status = s }, { info = it })
                        }
                        rows.addAll(result)
                        csv = buildCsv(result, info)
                        csvPath = saveCsv(csv)
                        status = "Concluído. CSV salvo em:\n$csvPath"
                        running = false
                    }
                },
                enabled = !running,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (running) "Executando..." else "Rodar benchmark") }

            Spacer(Modifier.height(12.dp))
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text(status, style = MaterialTheme.typography.bodySmall)
            if (info.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(info, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }

            if (rows.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Text("Resultados", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                ResultsTable(rows)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, csv)
                        }
                        startActivity(Intent.createChooser(send, "Compartilhar CSV"))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Compartilhar CSV (WhatsApp, e-mail...)") }
                Spacer(Modifier.height(20.dp))
                Text("CSV (toque e segure para copiar)", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                SelectionContainer {
                    Text(
                        csv,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    )
                }
            }
        }
    }

    @Composable
    private fun ResultsTable(rows: List<Row>) {
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Row {
                listOf("Chave", "Tam.", "Cifra med(ms)", "Decifra med(ms)", "MB/s med").forEach {
                    Text(it, Modifier.width(90.dp), fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp, style = MaterialTheme.typography.labelMedium)
                }
            }
            Spacer(Modifier.height(4.dp))
            rows.forEach { r ->
                Row {
                    cell("${r.keyBits}b"); cell(r.label)
                    cell(fmt(r.encMed)); cell(fmt(r.decMed)); cell(fmt(r.throughputMed))
                }
            }
        }
    }

    @Composable
    private fun cell(t: String) =
        Text(t, Modifier.width(90.dp), fontFamily = FontFamily.Monospace, fontSize = 12.sp)

    private fun deviceInfo(keyBitsList: List<Int>, keys: List<SecretKey>): String {
        val providers = keyBitsList.zip(keys).map { (bits, key) ->
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, ByteArray(12).also { SecureRandom().nextBytes(it) }))
            "provedor_AES_GCM_$bits: ${cipher.provider.name}"
        }
        return (listOf(
            "fabricante: ${Build.MANUFACTURER}",
            "modelo: ${Build.MODEL}",
            "android: ${Build.VERSION.RELEASE}",
            "sdk: ${Build.VERSION.SDK_INT}",
            "abis: ${Build.SUPPORTED_ABIS.joinToString(" ")}"
        ) + providers).joinToString("\n")
    }

    private fun runBenchmark(onStatus: (String) -> Unit, onInfo: (String) -> Unit): List<Row> {
        val sizes = linkedMapOf("1 KB" to 1024, "10 KB" to 10 * 1024, "100 KB" to 100 * 1024, "1 MB" to 1024 * 1024)
        val keyBitsList = listOf(128, 192, 256)
        val reps = 100
        val warmup = 50
        val rnd = SecureRandom()
        val salt = ByteArray(16).also { rnd.nextBytes(it) }

        onStatus("Derivando chaves...")
        // PBKDF2 fora da medição
        val keys = keyBitsList.map { CryptoManager.deriveKey("benchmark".toCharArray(), salt, it) }
        onInfo(deviceInfo(keyBitsList, keys))

        onStatus("Aquecimento global...")
        val warmData = ByteArray(100 * 1024).also { rnd.nextBytes(it) }
        for (k in keys) repeat(100) { CryptoManager.decrypt(CryptoManager.encrypt(warmData, k), k) }

        val out = mutableListOf<Row>()
        for ((label, size) in sizes) {
            onStatus("Medindo $label (3 chaves intercaladas) ...")
            val data = ByteArray(size).also { rnd.nextBytes(it) }
            for (k in keys) repeat(warmup) { CryptoManager.decrypt(CryptoManager.encrypt(data, k), k) }

            val enc = Array(3) { DoubleArray(reps) }
            val dec = Array(3) { DoubleArray(reps) }
            for (i in 0 until reps) {
                for (j in 0 until 3) {
                    val idx = (i + j) % 3   // gira a ordem para diluir variações do sistema
                    var t = System.nanoTime()
                    val ct = CryptoManager.encrypt(data, keys[idx])
                    enc[idx][i] = (System.nanoTime() - t) / 1_000_000.0
                    t = System.nanoTime()
                    CryptoManager.decrypt(ct, keys[idx])
                    dec[idx][i] = (System.nanoTime() - t) / 1_000_000.0
                }
            }
            val mb = size / 1_048_576.0
            for (idx in 0 until 3) {
                val e = enc[idx]; val d = dec[idx]
                val eMean = e.average(); val eMed = median(e)
                val dMean = d.average()
                out.add(Row(keyBitsList[idx], label, size, reps,
                    eMean, stdDev(e, eMean), eMed, e.min(),
                    dMean, stdDev(d, dMean), median(d), d.min(),
                    mb / (eMean / 1000.0), mb / (eMed / 1000.0)))
            }
        }
        return out.sortedWith(compareBy({ it.keyBits }, { it.bytes }))
    }

    private fun median(a: DoubleArray): Double {
        val s = a.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    private fun stdDev(a: DoubleArray, mean: Double): Double {
        if (a.size < 2) return 0.0
        val v = a.sumOf { (it - mean) * (it - mean) } / (a.size - 1)
        return sqrt(v)
    }

    private fun fmt(d: Double) = String.format(java.util.Locale.US, "%.3f", d)

    private fun buildCsv(rows: List<Row>, info: String): String {
        val sb = StringBuilder()
        info.lines().forEach { sb.append("# ").append(it).append("\n") }
        sb.append("chave_bits,tamanho,tamanho_bytes,repeticoes,cifragem_ms_media,cifragem_ms_desvio,cifragem_ms_mediana,cifragem_ms_min,decifragem_ms_media,decifragem_ms_desvio,decifragem_ms_mediana,decifragem_ms_min,throughput_mbs_media,throughput_mbs_mediana\n")
        rows.forEach { r ->
            sb.append("${r.keyBits},${r.label},${r.bytes},${r.reps},")
                .append(listOf(r.encMean, r.encSd, r.encMed, r.encMin, r.decMean, r.decSd, r.decMed, r.decMin,
                    r.throughputMean, r.throughputMed).joinToString(",") { fmt(it) })
                .append("\n")
        }
        return sb.toString()
    }

    private fun saveCsv(csv: String): String {
        return try {
            val dir = getExternalFilesDir(null) ?: filesDir
            val file = File(dir, "benchmark_aes.csv")
            file.writeText(csv)
            File(filesDir, "benchmark_aes.csv").writeText(csv)
            file.absolutePath
        } catch (e: Exception) {
            "(não foi possível salvar: ${e.message})"
        }
    }
}

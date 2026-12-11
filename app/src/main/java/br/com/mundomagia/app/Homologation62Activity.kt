package br.com.mundomagia.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*

/** Isolated proof APK. Sound is imported privately and played by the production player. */
class Homologation62Activity : ComponentActivity() {
    private val profile = "homolog62-sonoro-fixture"
    private val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
    private val vault by lazy { ParentPinVault(this) }
    private var player: LocalSpeechLab? = null
    private var task: Job? = null
    private var busy by mutableStateOf(false)
    private var spellReady by mutableStateOf(false)
    private var status by mutableStateOf("Importe o ZIP privado dos 62 sons e desligue as conexões.")
    private var report by mutableStateOf("")
    private val lines = mutableListOf<String>()
    private companion object { var firstPlaybackInProcess = true }
    private val spellPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) importLibrary(it)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        authority.bindProfile(profile)
        setContent {
            MaterialTheme {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Catálogo 62 · Prova privada · API " + Build.VERSION.SDK_INT,
                        style = MaterialTheme.typography.titleLarge)
                    Text(status)
                    Button(enabled = !busy, onClick = { spellPicker.launch(arrayOf("*/*")) }) {
                        Text(if (spellReady) "Biblioteca verificada" else "Importar ZIP dos 62 sons")
                    }
                    Button(enabled = !busy && spellReady && firstPlaybackInProcess,
                        onClick = { runProofs("MARCAS_ACUSTICAS") { recordAcousticMarkers(it) } }) {
                        Text("Registrar os 62 marcos para captura externa")
                    }
                    Button(enabled = !busy && spellReady,
                        onClick = { runProofs("CONTROLE_PARENTAL") { verifyParentalControls(it) } }) {
                        Text("Testar teto parental e revogação durante o áudio")
                    }
                    OutlinedButton(enabled = busy, onClick = { task?.cancel(); player?.stop() }) {
                        Text("Interromper")
                    }
                    OutlinedButton(enabled = !busy && report.isNotEmpty(), onClick = {
                        getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("MMBR62 prova privada", report))
                    }) { Text("Copiar relatório") }
                    if (report.isNotEmpty()) Text(report)
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (busy) { task?.cancel(); player?.stop() }
    }

    override fun onDestroy() {
        task?.cancel()
        player?.close()
        super.onDestroy()
    }

    private fun requireOffline() {
        val network = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        check(Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1 &&
            network.activeNetwork == null) { "Acione o modo avião e desligue o Wi-Fi." }
    }

    private fun importLibrary(uri: Uri) {
        if (busy) return
        busy = true
        task = lifecycleScope.launch {
            try {
                requireOffline()
                check(withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { PrivateSpellAudioLibrary(this@Homologation62Activity).install(it) } == true
                })
                spellReady = true
                status = "Biblioteca verificada. Para captar som, inicie o gravador externo antes da campanha."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "Importação recusada: " + (e.message ?: "arquivo inválido")
            } finally {
                busy = false
            }
        }
    }

    private fun runProofs(name: String, execute: suspend (LocalSpeechLab) -> Unit) {
        if (busy) return
        busy = true
        lines.add("MMBR62 " + name + "; api=" + Build.VERSION.SDK_INT + "; package=" + packageName + "; pid=" + android.os.Process.myPid())
        lines.add("candidate_base=c8219b57b1f3c4d8040d9faa4ce65b63c7450e24; recognizer=canonical_fixture")
        task = lifecycleScope.launch {
            try {
                requireOffline()
                player?.close()
                authority.bindProfile(profile)
                val lab = LocalSpeechLab(this@Homologation62Activity, authority, null)
                player = lab
                lab.applyPreferences(LocalPreferences(sound = true))
                execute(lab)
                status = "Ensaio concluído. Copie o relatório."
            } catch (e: CancellationException) {
                status = "Ensaio interrompido. Copie o resultado parcial."
                lines.add("INTERROMPIDO")
                throw e
            } catch (e: Exception) {
                status = "Ensaio interrompido. Copie o relatório para diagnóstico."
                lines.add("FALHA: " + (e.message ?: e.javaClass.simpleName))
            } finally {
                player?.stop()
                report = lines.joinToString("\n")
                busy = false
            }
        }
    }

    private fun accept(id: String): GestureAudioReceipt {
        val record = checkNotNull(CanonicalSpell62.find(id))
        val original = authority.securityContext()
        val now = SystemClock.elapsedRealtime()
        val attempt = checkNotNull(GestureSpellSession.official(authority, original, Source.SIMULATED, now - 5000, .85))
        record.steps.forEachIndexed { index, gesture ->
            val end = now - (record.steps.lastIndex - index) * 1000L
            check(attempt.trace(TrajectoryRecognizer.fixture(gesture, profile, end), end))
        }
        val accepted = SystemClock.elapsedRealtime()
        val event = checkNotNull(attempt.finishLocalEvent(accepted))
        val consumer = LocalTrainingSpellConsumer(attempt.localEventSessionId, profile, CatalogueGuides.entries.keys, original, authority)
        check(consumer.consume(event, accepted) == id)
        return checkNotNull(event.audioReceipt)
    }

    private suspend fun await(lab: LocalSpeechLab, message: String, ready: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 12000
        while (SystemClock.elapsedRealtime() < deadline) {
            requireOffline()
            if (ready()) return
            delay(15)
        }
        error(message + " / " + lab.status)
    }

    private suspend fun recordAcousticMarkers(lab: LocalSpeechLab) {
        check(firstPlaybackInProcess) { "Inicie uma sessão nova para registrar a primeira execução." }
        check(vault.audioCeiling() > 0)
        for ((index, spell) in CanonicalSpell62.records.withIndex()) {
            requireOffline()
            val id = spell.spell.id
            status = "Marco " + (index + 1) + "/62 · " + id
            check(!lab.gestureConfirmationBusy)
            val beforeCount = lab.lastSpellPlayback?.count ?: 0L
            val receipt = accept(id)
            val monotonicBefore = SystemClock.elapsedRealtime()
            val wall = System.currentTimeMillis()
            val monotonicAfter = SystemClock.elapsedRealtime()
            firstPlaybackInProcess = false
            lab.confirmGesture(receipt)
            val wallLow = wall + receipt.issuedAt - monotonicAfter - 1L
            val wallHigh = wall + receipt.issuedAt - monotonicBefore + 1L
            lines.add("ACEITE id=" + id + " ordem=" + (index + 1) +
                " monotonic_ms=" + receipt.issuedAt + " device_wall_lo_ms=" + wallLow + " device_wall_hi_ms=" + wallHigh)
            await(lab, "Sem conclusão de " + id) {
                lab.lastSpellPlayback?.let { it.count == beforeCount + 1 && it.spellId == id && it.completed } == true
            }
            delay(250)
        }
        lines.add("MARCOS=62/62; ONSET_EXTERNO=EXIGE_CAPTURA_CALIBRADA")
    }

    private suspend fun verifyParentalControls(lab: LocalSpeechLab) {
        // A known credential is scoped to this isolated APK and is never reported.
        fun fixturePin() = charArrayOf('7', '3', '1', '9', '4', '2')
        check(withContext(Dispatchers.IO) {
            (vault.enrolled() || vault.enroll(fixturePin(), fixturePin())) &&
                vault.setAudioCeiling(fixturePin(), AudioSafetyPolicy.DEFAULT_PERCENT)
        })
        suspend fun startLongClip(): Long {
            val prior = lab.lastSpellPlayback?.count ?: 0L
            check(!lab.gestureConfirmationBusy)
            firstPlaybackInProcess = false
            lab.confirmGesture(accept("arania_exumai"))
            await(lab, "Sem avanço do áudio") {
                lab.lastSpellPlayback?.let {
                    it.count == prior + 1 && it.spellId == "arania_exumai" &&
                        it.firstMediaProgressAt != null && !it.completed && lab.gestureConfirmationBusy
                } == true
            }
            return prior + 1
        }
        try {
            val mutedCount = startLongClip()
            check(withContext(Dispatchers.IO) { vault.setAudioCeiling(fixturePin(), 0) })
            await(lab, "O áudio não foi bloqueado ao zerar o teto") {
                !lab.gestureConfirmationBusy && lab.status == "Áudio individual bloqueado."
            }
            check(lab.lastSpellPlayback?.let { it.count == mutedCount && !it.completed } == true)
            lab.confirmGesture(accept("nox"))
            delay(350)
            check(lab.lastSpellPlayback?.count == mutedCount && !lab.gestureConfirmationBusy)
            lines.add("TETO_PIN_ZERO_DURANTE_AVANCO=OK; NOVA_CONFIRMACAO_COM_TETO_ZERO=RECUSADA")
            check(withContext(Dispatchers.IO) { vault.setAudioCeiling(fixturePin(), AudioSafetyPolicy.DEFAULT_PERCENT) })
            val revokedCount = startLongClip()
            authority.revokeAll()
            await(lab, "A revogação não encerrou o áudio") {
                !lab.gestureConfirmationBusy && lab.status == "Contexto de áudio revogado"
            }
            check(lab.lastSpellPlayback?.let { it.count == revokedCount && !it.completed } == true)
            lines.add("REVOGACAO_DURANTE_AVANCO=OK; CAPTURA_EXTERNA_DE_VOLUME=NAO_EXECUTADA")
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                check(vault.setAudioCeiling(fixturePin(), AudioSafetyPolicy.DEFAULT_PERCENT))
            }
        }
    }
}

package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.ui.semantics.*
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import java.util.Locale
import java.util.UUID

@Composable internal fun PhysicalLearningPanel(lab:CasterLab,stopEpoch:Int,binding:WandBinding,speech:LocalSpeechLab,
    duelTurn:Int?=null,duelSubmit:((PhysicalGestureIntent,Int)->Boolean)?=null){
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    val view = LocalView.current
    var profiles by remember{mutableStateOf<List<ProfileRow>>(emptyList())}
    var profilesFailed by remember{mutableStateOf(false)}
    val selected=profiles.singleOrNull{it.id==binding.profileId}
    var label by remember{mutableStateOf<LabGesture?>(LabGesture.UP)}
    var reserve by remember{mutableStateOf(false)}
    var training by remember(selected?.id,lab.connectionToken){mutableStateOf<List<PhysicalExample>>(emptyList())}
    var validation by remember(selected?.id,lab.connectionToken){mutableStateOf<List<PhysicalExample>>(emptyList())}
    var model by remember(selected?.id){mutableStateOf<PhysicalTemplateModel?>(null)}
    var calibration by remember(lab.connectionToken) { mutableStateOf<PhysicalImuCalibration?>(null) }
    var priorCalibration by remember { mutableStateOf<PhysicalImuCalibration?>(null) }
    var batchCalibration by remember(lab.connectionToken) { mutableStateOf<PhysicalImuCalibration?>(null) }
    var calibrating by remember(lab.connectionToken) { mutableStateOf(false) }
    val connection = lab.connectionToken

    // V3U_ADAPTIVE_CALIBRATION_SCOPE
    var adaptiveBaseline by remember(
        selected?.id,binding.modelScope,connection
    ) {
        mutableStateOf<AdaptiveCalibration.Baseline?>(null)
    }
    var sequence by remember(connection, selected?.id) { mutableStateOf<GestureSpellSession?>(null) }
    var takingPart by remember(connection) { mutableStateOf(false) }
    var parts by remember(connection) { mutableIntStateOf(0) }
    var done by remember(connection) { mutableStateOf<List<LabGesture>>(emptyList()) }
    var capturedTurn by remember(connection) { mutableStateOf<Int?>(null) }
    var personalMode by remember(selected?.id) { mutableStateOf(false) }
    var personalSpells by remember(selected?.id) { mutableStateOf<List<PersonalSpell>?>(null) }
    fun closeGesture() {
        sequence?.cancel()
        sequence = null
        capturedTurn = null
        parts = 0
        done = emptyList()
        if (takingPart && lab.connectionToken == connection) lab.discardExample()
        takingPart = false
    }
    LaunchedEffect(selected?.id) {
        PersonalCatalogueSource.observe(LocalDatabase.get(context), selected?.id, true).collect { rows ->
            if (rows != personalSpells) {
                if (personalMode && sequence != null) closeGesture()
                lab.pendingSceneIntent?.takeIf{it.personalSpell!=null}?.let{lab.discardSceneIntent(it)}
            }
            lab.revalidatePersonalCatalogue(rows)
            personalSpells = rows
        }
    }
    var busy by remember{mutableStateOf(false)}
    fun keepExamples(taught:List<PhysicalExample>,checked:List<PhysicalExample>) {
        if (training.isEmpty() && validation.isEmpty()) { training = taught; validation = checked }
    }
    val messageNotice=remember{NoticeState("Modelo físico experimental, somente diagnóstico.") };var message by messageNotice
    var recognizedOfficialId by remember(connection){mutableStateOf<String?>(null)}
    var recognizedGeneration by remember(connection){mutableStateOf<Int?>(null)}
    val vault=remember(binding.modelScope){PhysicalModelVault(context,binding.modelScope)}
    LaunchedEffect(Unit){try{profiles=LocalDatabase.get(context).dao().profiles()}catch(e:CancellationException){throw e}catch(_:Exception){profilesFailed=true}}
    LaunchedEffect(vault) {
        try {
            val stored = withContext(Dispatchers.IO) { vault.read() to vault.readCalibration() }
            model = stored.first
            priorCalibration = stored.second
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            message = "Não consegui abrir o que a varinha já aprendeu. Volte ao menu e entre de novo."
        }
    }
    DisposableEffect(connection) { onDispose { closeGesture(); if(lab.connectionToken == connection) lab.discardExample() } }
    // The session ends and opens again after a house scene; what was taught on this same connection stays.
    LaunchedEffect(lab.authorized) { closeGesture(); calibrating = false }
    LaunchedEffect(stopEpoch, lab.subscribed, selected?.id, connection) {
        closeGesture()
        calibration = null
        calibrating = false
        batchCalibration = null
        adaptiveBaseline = null
        training = emptyList()
        validation = emptyList()
    }
    LaunchedEffect(lab.capturing) {
        if (!lab.capturing) {
            calibrating = false
            if (takingPart) {
                closeGesture()
                message = "Captura interrompida. Inicie outra sequência."
            }
        }
    }
    LaunchedEffect(sequence) {
        if (sequence != null) {
            delay(GestureSpellSession.SESSION_MS)
            closeGesture()
            message = "O tempo acabou. Tente de novo."
        }
    }
    LaunchedEffect(duelTurn) {
        if(duelSubmit!=null&&sequence!=null&&capturedTurn!=duelTurn)closeGesture()
    }
    Text("A varinha aprende com você",style=MaterialTheme.typography.titleMedium)
    MagicGuidance("Ensine os seus movimentos à varinha.",details="Selecione perfil, capture exemplos de seis movimentos com quatro contatos, em treino e validação distintos. O modelo identifica movimentos experimentalmente. Uma cena previamente salva pode ser proposta após gesto oficial ou pessoal expressamente associado, sem execução automática; o responsável confirma o destino.")
    selected?.let{Text("Perfil: "+it.nickname)}
    if(selected==null){MagicGuidance(if(profilesFailed)"Não consegui abrir os perfis. Volte ao menu e entre de novo." else "Primeiro, crie o seu perfil.");return}
    FilterChip(selected=reserve,enabled=!lab.capturing&&!busy,onClick={reserve=!reserve},label={Text(if(reserve)"Para conferir" else "Treino")}, shape = MMBRControlShape, colors = mmbrChoiceColors())
    MMBROptionGrid((LabGesture.entries).toList()) { g ->
        FilterChip(selected=label==g,enabled=!lab.capturing&&!busy,onClick={label=g},label={Text(g.ptName())}, shape = MMBRControlShape, colors = mmbrChoiceColors())
    }
    MMBRSectionCard("Qual movimento você vai fazer?") { FilterChip(selected=label==null,enabled=!lab.capturing&&!busy,onClick={label=null},label={Text("Um movimento errado, de propósito")}, shape = MMBRControlShape, colors = mmbrChoiceColors()) }
    val canCapture = lab.authorized && lab.subscribed && !lab.occupied && !busy && sequence == null
    MMBRSectionCard("Varinha parada") { Text("Segure os quatro pontos da varinha e não mexa a mão.") }
    val storedInterval = priorCalibration?.intervalMs
    if (storedInterval != null) {
        Text("Intervalo estimado da última calibração: " + String.format(Locale.forLanguageTag("pt-BR"), "%.1f ms", storedInterval))
    }
    Button(enabled = canCapture && !lab.capturing, onClick = { lab.whenFree {
        if (lab.beginExample()) {
            calibration = null
            calibrating = true
            message = "Fique parado mais um pouquinho."
        } else message = "Não deu para começar. Tente de novo."
    } }, shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Começar com a varinha parada") }
    OutlinedButton(enabled = canCapture && lab.capturing && calibrating && lab.capturedCount >= 32, onClick = {
        val authorize = lab.modelWriteGate(selected.id, connection) ?: return@OutlinedButton
        val current = lab.finishCalibration()
        calibrating = false
        if (current == null) {
            message = "A varinha mexeu. Segure os quatro pontos e tente de novo."
            return@OutlinedButton
        }
        busy = true
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    vault.saveCalibration(current) { enqueue -> authorize { ensureActive(); enqueue() } }
                }
                if (lab.gestureLinkActive(selected.id, connection)) {
                    if (saved) {
                        val previous = batchCalibration
                        val currentScope = AdaptiveCalibration.Scope(
                            selected.id,
                            binding.modelScope,
                            connection
                        )
                        val now = SystemClock.elapsedRealtime()
                        val baseline = adaptiveBaseline

                        val refreshed = baseline?.let {
                            AdaptiveCalibration.refresh(
                                it,currentScope,current,now
                            )
                        }

                        val replaced = previous != null && (
                            !previous.accepts(current) ||
                            refreshed == null
                        )

                        adaptiveBaseline =
                            if (replaced || baseline == null)
                                AdaptiveCalibration.create(
                                    currentScope,current,now
                                )
                            else refreshed
                        if (replaced) {
                            training = emptyList()
                            validation = emptyList()
                        }
                        if (previous == null || replaced) batchCalibration = current
                        priorCalibration = current
                        calibration = current
                        message = if (replaced) "A posição mudou. Ensine os movimentos de novo."
                        else "Pronto! Comece os movimentos nesta mesma posição."
                    } else message = "Não deu para guardar. Tente de novo."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Não deu para guardar. Tente de novo."
            } finally {
                busy = false
            }
        }
    }, shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Guardar a posição parada") }
    val ready = canCapture && calibration != null && !calibrating
    Button(enabled=ready&&!lab.capturing&&(if(reserve)validation.size else training.size)<120,onClick={lab.whenFree{message=if(lab.beginExample())"Faça o movimento agora. Você tem 10 segundos." else "Não deu para começar. Tente de novo."}}, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Capturar exemplo físico")}
    Text("Amostras IMU: "+lab.capturedCount)
    Button(enabled=ready&&lab.capturing,onClick={
        val reference = calibration ?: return@Button
        val f = lab.finishExample(reference)
        if (f == null) {
            calibration = null
            message = "Não valeu. Comece de novo com a varinha parada."
        }
        else {
            if (!lab.gestureLinkActive(selected.id, connection)) {
                message = "A varinha não está pronta."
                return@Button
            }

            // Diagnostic only. Never grants physical authorization.
            val target = label
            val previousTraining = training
            val compatible = model?.takeIf {
                it.compatibleWith(reference)
            }

            val quality = target?.let { gesture ->
                compatible?.templates?.get(gesture)?.let {
                    MotionQualityEvaluator.evaluate(f,it)
                }
            }

            val labelledTraining = previousTraining
                .filter { it.label != null }

            val conflictingReferences = labelledTraining
                .groupBy { it.feature }
                .values
                .any { rows ->
                    rows.map { it.label }.distinct().size > 1
                }

            val references = labelledTraining
                .filter { it.feature != f }
                .distinctBy { it.feature }
                .groupBy { it.label!! }
                .values
                .filter { it.size >= 3 }
                .flatMap { rows ->
                    rows.takeLast(20).map {
                        AdaptivePhysicalRecognizer.Reference(
                            it.label!!.id,it.feature
                        )
                    }
                }

            // V3U_BACKGROUND_TUTOR
            val compatibleBatch =
                batchCalibration?.accepts(reference) == true &&
                adaptiveBaseline?.let {
                    AdaptiveCalibration.compatible(
                        it,
                        AdaptiveCalibration.Scope(
                            selected.id,
                            binding.modelScope,
                            connection
                        ),
                        reference,
                        SystemClock.elapsedRealtime()
                    )
                } == true
            val previousValidation = validation
            val reservedExample = reserve
            val officialModel = model
            busy = true

            scope.launch {
                try {
                    val adaptive = if (
                        !conflictingReferences &&
                        compatibleBatch &&
                        references.map { it.spellId }.distinct().size ==
                            LabGesture.entries.size
                    ) {
                        withContext(Dispatchers.Default) {
                            AdaptivePhysicalRecognizer.recognize(
                                f,references,0.12,0.04
                            )
                        }
                    } else null

                    if (!lab.gestureLinkActive(selected.id, connection) ||
                        calibration != reference ||
                        training != previousTraining ||
                        validation != previousValidation
                    ) return@launch

                    val e = PhysicalExample(target,f)
                    if (reservedExample) validation = validation+e
                    else training = training+e

                    val feedback = mutableListOf(
                        "Movimento guardado.",
                        "Classificação atual: "+
                            (officialModel?.let {
                                PhysicalTemplateLearning.classify(it,f)?.ptName()
                            } ?: "desconhecida")
                    )

                    quality?.let {
                        feedback += "Tutor físico experimental:"
                        feedback += "Similaridade: "+it.similarity+"%"
                        feedback += "Correspondência direcional: "+it.direction+"%"
                        feedback += "Distribuição dos eixos: "+it.axisDistribution+"%"
                        feedback += "Regularidade: "+it.regularity+"%"
                        feedback += it.guidance
                    }

                    if (conflictingReferences) {
                        feedback += "Tutor adaptativo indisponível: referências conflitantes. Revise os exemplos de treinamento."
                    }

                    adaptive?.let {
                        val recognized = LabGesture.entries
                            .firstOrNull { g -> g.id == it.spellId }
                        feedback += "Reconhecimento adaptativo experimental: "+
                            (recognized?.ptName() ?: it.reason)
                    }

                    message = feedback.joinToString("\n")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (lab.gestureLinkActive(selected.id, connection))
                        message = "Não deu para conferir o movimento."
                } finally {
                    busy = false
                }
            }
        }
    }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Concluir exemplo")}
    OutlinedButton(enabled=lab.capturing&&sequence==null,onClick={lab.discardExample();calibrating=false;message="Captura descartada."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Descartar exemplo")}
    Text("Treino "+training.size+" · Validação "+validation.size+" · Modelo "+(model?.version?:0))
    Button(enabled=ready&&!lab.capturing&&training.size>=18&&validation.size>=18&&batchCalibration!=null,onClick={
        val reference=batchCalibration ?: return@Button
        val authorize=lab.modelWriteGate(selected.id,connection) ?: return@Button
        lab.discardSceneIntent();busy=true;val tr=training;val va=validation;val old=model;training=emptyList();validation=emptyList()
        scope.launch{try{
            val next=withContext(Dispatchers.IO) {
                PhysicalTemplateLearning.propose(old,tr,va,reference)?.takeIf {
                    vault.save(it) { enqueue -> authorize { ensureActive(); enqueue() } }
                }
            }
            if (lab.gestureLinkActive(selected.id, connection)) {
                if(next!=null){model=next;message="Pronto! A varinha aprendeu os seus movimentos."}
                else{keepExamples(tr,va);message="A varinha ainda não aprendeu. Seus exemplos continuam aqui: ensine mais alguns e tente de novo."}
            }
        }catch(e:CancellationException){throw e}catch(_:Exception){
            if (lab.gestureLinkActive(selected.id, connection)) keepExamples(tr,va)
            message="Não deu para guardar. Tente de novo."
        }finally{busy=false}}
    }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Treinar, validar e salvar modelo")}
    OutlinedButton(enabled=canCapture&&!lab.capturing,onClick={
        val authorize=lab.modelWriteGate(selected.id,connection) ?: return@OutlinedButton
        lab.discardSceneIntent()
        busy=true
        scope.launch {
            try {
                val restored=withContext(Dispatchers.IO) {
                    check(vault.rollback { enqueue -> authorize { ensureActive(); enqueue() } })
                    vault.read()
                }
                if(lab.gestureLinkActive(selected.id,connection)){model=restored;message="Modelo revertido."}
            } catch(e:CancellationException){throw e}
            catch(_:Exception){message="Não há um aprendizado anterior para voltar."}
            finally{busy=false}
        }
    }, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Reverter modelo físico")}
    HorizontalDivider()
    AccessibleSectionTitle("Reconhecimento gestual da varinha")
    MagicGuidance("Segure a varinha, faça os movimentos e termine. Falar o feitiço é opcional.",details="Inicie uma tentativa, capture cada movimento com quatro contatos e finalize a sequência. A pronúncia é opcional.")
    val profileId = selected.id
    val linked = lab.gestureLinkActive(profileId, connection)
    val confirmationBusy = speech.gestureConfirmationBusy
    if (confirmationBusy) MagicGuidance("Espere o som acabar.")
    if(duelSubmit==null)FilterChip(personalMode, { personalMode = !personalMode }, enabled = sequence == null,
        label = { Text(if (personalMode) "Feitiços pessoais" else "Feitiços do catálogo") }, shape = MMBRControlShape, colors = mmbrChoiceColors())
    val compatibleModel = model?.compatibleWith(calibration) == true
    if(model!=null && calibration!=null && !compatibleModel)
        MagicGuidance("A varinha precisa aprender de novo os seus movimentos.",details="Modelo sem referência compatível. Refaça o treino e a validação antes de reconhecer movimentos.")
    Button(enabled = ready && linked && !lab.capturing && compatibleModel && !confirmationBusy &&
        (!personalMode || !personalSpells.isNullOrEmpty()) && (duelSubmit==null||duelTurn!=null), onClick = {
        if (speech.gestureConfirmationBusy) return@Button
        val rows = if (personalMode) personalSpells ?: return@Button else null
        val currentModel = model?.takeIf { it.compatibleWith(calibration) } ?: return@Button
        sequence = lab.openGestureSession(binding, currentModel, rows)
        capturedTurn = duelTurn.takeIf { sequence!=null }
        parts = 0
        message = if (sequence != null) "Sessão iniciada. Capture o primeiro movimento." else "Sessão recusada."
    }, shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Iniciar feitiço por gesto") }
    val attempt = sequence
    if (attempt != null) {
        OutlinedButton(enabled = linked && !lab.capturing && !lab.occupied && !takingPart && parts < (if (personalMode) 2 else 3), onClick = { lab.whenFree {
            if (sequence === attempt) {
                if (lab.beginExample()) takingPart = true
                else { closeGesture(); message = "Não deu para começar. Tente de novo." }
            }
        } }, shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Capturar movimento") }
        OutlinedButton(enabled = linked && lab.capturing && !lab.occupied && takingPart, onClick = {
            val reference = calibration ?: return@OutlinedButton
            val currentModel = model?.takeIf { it.compatibleWith(reference) }
            if (currentModel == null) { closeGesture(); message = "Modelo incompatível com a calibração."; return@OutlinedButton }
            if (!lab.gestureLinkActive(profileId, connection)) { closeGesture(); return@OutlinedButton }
            takingPart = false
            val feature = lab.finishGesture(reference)
            val gesture = if (lab.gestureLinkActive(profileId, connection)) {
                attempt.imu(feature, currentModel, SystemClock.elapsedRealtime())
            } else null
            if (gesture != null) {
                parts++
                done = done + gesture
                message = "Movimento reconhecido: " + gesture.ptName() + "."
            } else {
                closeGesture()
                if (feature == null) calibration = null
                message = "Movimento recusado. Nenhum efeito."
            }
        }, shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Finalizar movimento") }
        Button(enabled = linked && !lab.capturing && !lab.occupied && !takingPart && parts > 0 && !confirmationBusy, onClick = { lab.whenFree {
            if (speech.gestureConfirmationBusy || sequence !== attempt) return@whenFree
            recognizedOfficialId=null;recognizedGeneration=null
            val original = lab.gestureLinkContext(profileId, connection)
            val id = original?.let {
                model?.let { current ->
                    val feedback:(GestureAudioReceipt)->Unit={receipt->
                    recognizedOfficialId=receipt.spellId;recognizedGeneration=receipt.context.generation
                    speech.confirmGesture(receipt){lab.connectionToken==connection&&lab.kind==CasterKind.WAND&&lab.subscribed}
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    }
                    if(duelSubmit==null)lab.finishOfficialGesture(attempt,binding,current.version,feedback)
                    else {
                        val turn=capturedTurn
                        if(turn!=null&&turn==duelTurn)
                            lab.finishDuelGesture(attempt,binding,current.version,{duelSubmit(it,turn)},feedback)
                        recognizedOfficialId
                    }
                }
            }
            val spell = if (personalMode) null else id?.let(SpellBook::byId)
            val name = if (personalMode) personalSpells?.singleOrNull { it.id == id }?.name else spell?.name
            val right = done
            closeGesture()
            message = if (name == null) "Sequência incompleta ou desconhecida." else "Identificação local: " + name + "."
            if (name != null && original != null && lab.gestureLinkContext(profileId, connection) == original) {
                if(personalMode)speech.speakAuthorized(name, original)
                // A duel has its own medals; here the wand earns the same stars as the finger.
                if(duelSubmit==null)scope.launch {
                    val kept = try { ProfileSnapshots.recordWandAuthorized(LocalDatabase.get(context), right, UUID.randomUUID().toString(), lab.authority, original) }
                        catch (e: CancellationException) { throw e } catch (_: Exception) { false }
                    message += if (kept) " Contou para as suas estrelas!" else " Não consegui guardar este treino."
                }
            }
        } }, shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Finalizar sequência") }
        TextButton(onClick = { closeGesture(); message = "Sequência cancelada." }) { Text("Cancelar sequência") }
    }
    NoticeText(message,revision=messageNotice.revision,persistent=busy||lab.capturing||wandWentWell(message))
    if(recognizedGeneration==stopEpoch&&lab.connectionToken==connection&&lab.subscribed)
        recognizedOfficialId?.let{CanonicalSpellVisualFeedback(it)}
    if(duelSubmit==null)ResidentialScenePanel(lab.authority,stopEpoch,lab::revoke,lab,binding,speech)
}

/** What goes well with the wand is written on the page: the hand is busy, and a window would cover the film. */
internal fun wandWentWell(message:String)=message.startsWith("Movimento guardado.")||message.startsWith("Sessão iniciada.")||message.startsWith("Movimento reconhecido: ")||message.startsWith("Identificação local: ")

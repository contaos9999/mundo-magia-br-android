package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.SchoolBook
import br.com.mundomagia.domain.LocalTutor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable fun SchoolPanel(db:LocalDatabase,profile:ProfileRow,enabled:Boolean,onStart:()->Unit,speech:LocalSpeechLab) {
    val dao=db.dao();val scope=rememberCoroutineScope()
    var completed by remember(profile.id){mutableStateOf<Set<String>>(emptySet())}
    var ready by remember(profile.id){mutableStateOf(false)}
    var busy by remember(profile.id){mutableStateOf(false)}
    var choice by remember(profile.id){mutableIntStateOf(-1)}
    val statusNotice=remember(profile.id){NoticeState("Carregando escola") };var status by statusNotice
    LaunchedEffect(profile.id){
        try{
            val credits=dao.schoolCredits(profile.id);require(credits.all{it.rulesVersion==SchoolBook.rulesVersion})
            completed=credits.map{it.lessonId}.toSet();require(SchoolBook.valid(completed));ready=true;status="Progresso local carregado"
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Progresso indisponível; dados preservados"}
    }
    AccessibleSectionTitle("Escola de magia",large=true)
    MagicGuidance("Sete anos, 28 lições e exames, com créditos anteriores preservados. Sem varinha, rede ou efeitos físicos.")
    NoticeText("Professor virtual: "+status,revision=statusNotice.revision,persistent=busy||status=="Carregando escola"||status=="Progresso local carregado")
    if(!ready){return}
    val progress=SchoolBook.progress(completed)
    MMBRSectionCard("Progresso escolar") {
        val years=(1..7).count{y->SchoolBook.allLessons.filter{it.year==y}.all{it.id in completed}}
        MagicProgressTrack("Lições concluídas: "+completed.size+"/28",completed.size,28)
        MagicProgressTrack("Anos completos: $years/7",years,7)
    }
    var review by remember(profile.id){mutableStateOf(false)}
    OutlinedButton(onClick={review=!review}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text(if(review)"Fechar revisão" else "Revisar lições concluídas")}
    if(review)MMBROptionGrid(SchoolBook.allLessons.filter{it.id in completed}) { old ->
        Text(old.title);Text(old.question+" "+old.options[old.answer])
        val explanation=LocalTutor.schoolPrompt(old.id)?.takeIf { it.appliesTo(old.id) }?.text.orEmpty()
        Text(explanation)
        OutlinedButton(enabled=!busy&&speech.ttsReady,onClick={onStart();speech.speakText((old.title+". "+old.options[old.answer]+". "+explanation).take(500))}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Ouvir revisão")}
    }
    MagicGuidance("Créditos escolares contribuem para as conquistas da companheira Aurora.")
    MMBRSectionCard("Medalhas da escola"){
        if(progress.medals.isEmpty())MagicGuidance("Nenhuma medalha escolar registrada.")
        else {MagicAchievementSeal(true);Text("Medalhas: "+progress.medals.joinToString(", "))}
    }
    val lesson=progress.nextLesson
    if(lesson==null){MMBRSectionCard("Jornada escolar concluída"){MagicAchievementSeal(true);MagicGuidance("Todas as lições foram concluídas. Você pode revisitar as lições e ouvir as orientações do professor.")};return}
    MMBRSectionCard("Lição atual") {
    Text("Ano "+lesson.year+" — "+lesson.title,style=MaterialTheme.typography.titleMedium)
    Text(lesson.story)
    OutlinedButton(enabled=!busy&&speech.ttsReady,onClick={onStart();speech.speakText(lesson.story.take(500))}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Ouvir lição")}
    }
    var study by remember(lesson.id){mutableStateOf(false)}
    OutlinedButton(onClick={study=!study}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text(if(study)"Fechar orientação" else "Consultar orientação de estudo")}
    if(study){
        val prompt = LocalTutor.schoolPrompt(lesson.id)?.takeIf { it.appliesTo(lesson.id) }
        if (prompt != null) {
            MagicGuidance(prompt.text)
            OutlinedButton(enabled=!busy&&speech.ttsReady,onClick={onStart();speech.speakText(prompt.text)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Ouvir orientação")}
        } else MagicGuidance("Orientação indisponível para esta lição.")
        var studyContext by remember(profile.id) { mutableStateOf<SchoolStudyContext?>(null) }
        LaunchedEffect(profile.id, completed) {
            try { studyContext = SchoolProgressRepository.studyContext(db, profile.id) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { studyContext = null }
        }
        studyContext?.let {
            Text("Atividades concluídas no perfil: ${it.trainingCompleted} treinos, ${it.gamesCompleted} jogos e ${it.medals.size} conquistas.")
        }
    }
    MMBRSectionCard("Desafio da lição"){Text(lesson.question)}
    OutlinedButton(enabled=!busy&&speech.ttsReady,onClick={onStart();speech.speakText((lesson.question+". "+lesson.options.joinToString(". ")).take(500))}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Ouvir pergunta e alternativas")}
    MMBROptionGrid((lesson.options.withIndex()).toList()) { (i,answer) ->
        FilterChip(selected=choice==i,onClick={choice=i},enabled=enabled&&!busy,label={Text(answer)}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    Button(enabled=enabled&&!busy&&choice in lesson.options.indices,onClick={
        onStart();busy=true
        val selected=choice
        scope.launch{
            try{
                val outcome=SchoolProgressRepository.submit(db,profile.id,lesson.id,selected,System.currentTimeMillis())
                completed=outcome.completed;status=outcome.message;choice=-1
            }catch(e:CancellationException){throw e}catch(_:Exception){status="Falha ao registrar missão; tente novamente."}finally{busy=false}
        }
    }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Responder missão")}
}

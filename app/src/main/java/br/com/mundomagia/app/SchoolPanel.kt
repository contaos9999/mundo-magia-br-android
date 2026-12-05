package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.SchoolBook
import br.com.mundomagia.domain.SchoolStudyContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable fun SchoolPanel(db:LocalDatabase,profile:ProfileRow,enabled:Boolean,onStart:()->Unit,speech:LocalSpeechLab) {
    val dao=db.dao();val scope=rememberCoroutineScope()
    var completed by remember(profile.id){mutableStateOf<Set<String>>(emptySet())}
    var ready by remember(profile.id){mutableStateOf(false)}
    var busy by remember(profile.id){mutableStateOf(false)}
    var choice by remember(profile.id){mutableIntStateOf(-1)}
    var status by remember(profile.id){mutableStateOf("Carregando escola")}
    LaunchedEffect(profile.id){
        try{
            val credits=dao.schoolCredits(profile.id);require(credits.all{it.rulesVersion==SchoolBook.rulesVersion})
            completed=credits.map{it.lessonId}.toSet();require(SchoolBook.valid(completed));ready=true;status="Progresso local carregado"
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Progresso indisponível; dados preservados"}
    }
    AccessibleSectionTitle("V3.0 — Escola de magia, prévia local",large=true)
    Text("Sete anos, 28 lições e exames, com créditos anteriores preservados. Sem varinha, rede ou efeitos físicos.")
    if(!ready){Text(status);return}
    val progress=SchoolBook.progress(completed)
    Text("Lições concluídas: "+completed.size+"/28 · Anos completos: "+(1..7).count{y->SchoolBook.allLessons.filter{it.year==y}.all{it.id in completed}}+"/7")
    var review by remember(profile.id){mutableStateOf(false)}
    OutlinedButton(onClick={review=!review}){Text(if(review)"Fechar revisão" else "Revisar lições concluídas")}
    if(review)for(old in SchoolBook.allLessons.filter{it.id in completed}){
        Text(old.title);Text(old.question+" "+old.options[old.answer])
        val explanation=SchoolStudyContent.guidance(old.id).orEmpty()
        Text(explanation)
        OutlinedButton(enabled=!busy&&speech.ttsReady,onClick={onStart();speech.speakText((old.title+". "+old.options[old.answer]+". "+explanation).take(500))}){Text("Ouvir revisão")}
    }
    Text("Créditos escolares contribuem para as conquistas da companheira Aurora.")
    Text("Medalhas: "+if(progress.medals.isEmpty())"Nenhuma" else progress.medals.joinToString(", "))
    val lesson=progress.nextLesson
    if(lesson==null){Text("Currículo local concluído!");return}
    Text("Ano "+lesson.year+" — "+lesson.title,style=MaterialTheme.typography.titleMedium)
    Text(lesson.story)
    OutlinedButton(enabled=!busy&&speech.ttsReady,onClick={onStart();speech.speakText(lesson.story.take(500))}){Text("Ouvir lição")}
    var study by remember(lesson.id){mutableStateOf(false)}
    OutlinedButton(onClick={study=!study}){Text(if(study)"Fechar orientação" else "Consultar orientação de estudo")}
    if(study){
        val explanation=SchoolStudyContent.guidance(lesson.id).orEmpty()
        Text(explanation)
        OutlinedButton(enabled=!busy&&speech.ttsReady,onClick={onStart();speech.speakText(explanation)}){Text("Ouvir orientação")}
    }
    Text(lesson.question)
    OutlinedButton(enabled=!busy&&speech.ttsReady,onClick={onStart();speech.speakText((lesson.question+". "+lesson.options.joinToString(". ")).take(500))}){Text("Ouvir pergunta e alternativas")}
    for((i,answer) in lesson.options.withIndex())FilterChip(selected=choice==i,onClick={choice=i},enabled=enabled&&!busy,label={Text(answer)})
    Button(enabled=enabled&&!busy&&choice in lesson.options.indices,onClick={
        onStart();busy=true
        val selected=choice
        scope.launch{
            try{
                val outcome=SchoolProgressRepository.submit(db,profile.id,lesson.id,selected,System.currentTimeMillis())
                completed=outcome.completed;status=outcome.message;choice=-1
            }catch(e:CancellationException){throw e}catch(_:Exception){status="Falha ao registrar missão; tente novamente."}finally{busy=false}
        }
    }){Text("Responder missão")}
    Text("Professor virtual: "+status)
}

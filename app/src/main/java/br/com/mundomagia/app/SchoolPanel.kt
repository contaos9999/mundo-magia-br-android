package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.room.withTransaction
import br.com.mundomagia.domain.SchoolBook
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable fun SchoolPanel(db:LocalDatabase,profile:ProfileRow,enabled:Boolean,onStart:()->Unit) {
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
    Text("V3.0 — Escola de magia, prévia local",style=MaterialTheme.typography.titleLarge)
    Text("Sete anos, 28 lições e exames, com créditos anteriores preservados. Sem varinha, rede ou efeitos físicos.")
    if(!ready){Text(status);return}
    val progress=SchoolBook.progress(completed)
    Text("Lições concluídas: "+completed.size+"/28 · Anos completos: "+(1..7).count{y->SchoolBook.allLessons.filter{it.year==y}.all{it.id in completed}}+"/7")
    var review by remember(profile.id){mutableStateOf(false)}
    OutlinedButton(onClick={review=!review}){Text(if(review)"Fechar revisão" else "Revisar lições concluídas")}
    if(review)for(old in SchoolBook.allLessons.filter{it.id in completed}){Text(old.title);Text(old.question+" "+old.options[old.answer])}
    Text("Companheira original: coruja Aurora · nível "+progress.companionLevel)
    Text("Medalhas: "+if(progress.medals.isEmpty())"Nenhuma" else progress.medals.joinToString(", "))
    val lesson=progress.nextLesson
    if(lesson==null){Text("Currículo local concluído!");return}
    Text("Ano "+lesson.year+" — "+lesson.title,style=MaterialTheme.typography.titleMedium)
    Text(lesson.story)
    Text(lesson.question)
    for((i,answer) in lesson.options.withIndex())FilterChip(selected=choice==i,onClick={choice=i},enabled=enabled&&!busy,label={Text(answer)})
    Button(enabled=enabled&&!busy&&choice in lesson.options.indices,onClick={
        onStart();busy=true
        val selected=choice
        scope.launch{
            try{
                val outcome=db.withTransaction{
                    val rows=dao.schoolCredits(profile.id);require(rows.all{it.rulesVersion==SchoolBook.rulesVersion})
                    val current=rows.map{it.lessonId}.toSet()
                    val feedback=SchoolBook.feedback(lesson.id,selected,current)
                    if(SchoolBook.correct(lesson.id,selected,current)){
                        dao.recordSchoolCredit(SchoolCreditRow(profile.id,lesson.id,SchoolBook.rulesVersion,System.currentTimeMillis()))
                        (current+lesson.id) to "Missão concluída. Medalha: "+lesson.medal
                    }else current to feedback
                }
                completed=outcome.first;status=outcome.second;choice=-1
            }catch(e:CancellationException){throw e}catch(_:Exception){status="Falha ao registrar missão; tente novamente."}finally{busy=false}
        }
    }){Text("Responder missão")}
    Text("Professor virtual: "+status)
}

package br.com.mundomagia.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import br.com.mundomagia.domain.HouseDeed
import br.com.mundomagia.domain.CompanionRewards
import kotlinx.coroutines.CancellationException

/** Keeps all original confirmation and dismissal callbacks, including policy checks. */
@Composable internal fun MagicConfirmDialog(onDismissRequest:()->Unit,confirmButton:@Composable ()->Unit,
    dismissButton:(@Composable ()->Unit)?=null,title:(@Composable ()->Unit)?=null,text:(@Composable ()->Unit)?=null){
    val queue=LocalMagicNoticeQueue.current
    val emergency=LocalMagicEmergency.current
    DisposableEffect(queue){queue?.beginConfirmation();onDispose{queue?.endConfirmation()}}
    Dialog(onDismissRequest=onDismissRequest,properties=DialogProperties(dismissOnClickOutside=false)){
        // No other app may cover the question and steal the answer.
        val window=(LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect{window?.setHideOverlayWindows(true)}
        Surface(Modifier.fillMaxWidth().heightIn(max=580.dp),shape=RoundedCornerShape(20.dp),color=Color(0xFF101F35),contentColor=Color(0xFFF8F1E2),border=BorderStroke(2.dp,Color(0xFFE2C17F))){
            Column(Modifier.background(Brush.verticalGradient(listOf(Color(0xFF24354F),Color(0xFF091426)))).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text("MUNDO MAGIA BR · CONFIRMAÇÃO",modifier=Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,color=Color(0xFFE2C17F))
                    if(emergency!=null)AccessibleEmergencyStop{try{emergency()}finally{onDismissRequest()}}
                }
                Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                    ProvideTextStyle(MaterialTheme.typography.titleLarge){title?.invoke()}
                    HorizontalDivider(color=Color(0xFF786541))
                    ProvideTextStyle(MaterialTheme.typography.bodyLarge){text?.invoke()}
                }
                Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    confirmButton()
                    dismissButton?.invoke()
                }
            }
        }
    }
}

@Composable internal fun MagicLoadingCard(title:String,description:String){
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),color=Color(0xFF14243B),contentColor=Color(0xFFF8F1E2),border=BorderStroke(1.dp,Color(0xFFB89A58))){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(title,style=MaterialTheme.typography.titleMedium,color=Color(0xFFE2C17F),modifier=Modifier.semantics{heading()})
            Text(description)
            LinearProgressIndicator(modifier=Modifier.fillMaxWidth(),color=Color(0xFFE2C17F))
        }
    }
}

/** Observe real Room facts globally; initial load is baseline, not a new award. */
@Composable internal fun MagicJourneyCelebrations(db:LocalDatabase,profileId:String){
    val queue=LocalMagicNoticeQueue.current?:return
    val revision=remember(profileId){NoticeState("")}
    var celebration by revision
    LaunchedEffect(db,profileId){
        var previous:Set<String>?=null
        try{
            db.dao().companionFacts(profileId).collect{facts->
                if(facts==null){previous=null;return@collect}
                if(HouseJourney.settle(db,profileId)){
                    celebration="A missão de hoje está cumprida! Mais ${HouseDeed.MISSION.points} pontos para você e para a sua casa."
                    queue.offer(MagicNoticeEvent(revision.revision,celebration,MagicNoticeKind.ACHIEVEMENT))
                }
                val progress=CompanionRewards.evaluate(facts)
                val medals=(progress.medals+progress.archivedMedals).distinctBy{it.id}
                val ids=medals.map{it.id}.toSet()
                val before=previous
                if(before!=null){
                    val gained=medals.filter{it.id !in before}
                    if(gained.isNotEmpty()){
                        celebration="Nova conquista: "+gained.joinToString(" · "){it.title}+". Aurora acompanha sua evolução: nível "+progress.level+"."
                        queue.offer(MagicNoticeEvent(revision.revision,celebration,MagicNoticeKind.ACHIEVEMENT))
                    }
                }
                previous=ids
            }
        }catch(e:CancellationException){throw e}catch(_:Exception){/* existing profile/companion error UI reports unavailable data */}
    }
}

package br.com.mundomagia.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.LocalTutor
import br.com.mundomagia.domain.SchoolBook
import br.com.mundomagia.domain.SchoolLesson
import br.com.mundomagia.domain.SpellBook
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Every lesson is a place of the castle with its own drawing. */
internal val lessonPictures: Map<String, AdventurePicture> = mapOf(
    "year1-light" to AdventurePicture.LANTERN, "advanced-1-light" to AdventurePicture.LIGHTHOUSE, "advanced-1-safety" to AdventurePicture.HOUSE, "advanced-1-exam" to AdventurePicture.PAIR,
    "year2-books" to AdventurePicture.BOOKS, "advanced-2-books" to AdventurePicture.SHELF, "advanced-2-objects" to AdventurePicture.OPENBOOK, "advanced-2-exam" to AdventurePicture.FEATHER,
    "year3-repair" to AdventurePicture.MAP, "advanced-3-repair" to AdventurePicture.LETTER, "advanced-3-map" to AdventurePicture.GLASS, "advanced-3-exam" to AdventurePicture.SIGN,
    "year4-defense" to AdventurePicture.SHIELD, "advanced-4-shield" to AdventurePicture.RAIN, "advanced-4-choices" to AdventurePicture.WANDS, "advanced-4-exam" to AdventurePicture.HOURGLASS,
    "year5-flowers" to AdventurePicture.GARDEN, "advanced-5-flowers" to AdventurePicture.ICE, "advanced-5-water" to AdventurePicture.CLOUD, "advanced-5-exam" to AdventurePicture.BOAT,
    "year6-objects" to AdventurePicture.KEY, "advanced-6-paths" to AdventurePicture.BOX, "advanced-6-doors" to AdventurePicture.DOOR, "advanced-6-exam" to AdventurePicture.BRIDGE,
    "year7-final" to AdventurePicture.MOON, "advanced-7-recall" to AdventurePicture.OWL, "advanced-7-review" to AdventurePicture.LINK, "advanced-7-exam" to AdventurePicture.MEDAL,
)

private val schoolSteps = listOf(
    MagicStep("Toque no lugar que brilha.") { phase ->
        listOf(AdventurePicture.LANTERN, AdventurePicture.BOOKS, AdventurePicture.MAP).forEachIndexed { i, picture ->
            val at = Offset(size.width * (i + 1) / 4f, size.height / 2f)
            if (i == 1) drawCircle(Color(0xFFFFD27E).copy(alpha = .2f + .3f * phase), size.height * .4f, at)
            adventurePicture(picture, at, size.height * .5f, phase)
        }
    },
    MagicStep("Ouça a história do lugar.") { phase -> adventurePicture(AdventurePicture.OPENBOOK, center, size.height * .9f, phase) },
    MagicStep("Toque na resposta e ganhe a medalha!") { phase -> adventurePicture(AdventurePicture.MEDAL, center, size.height * .9f, phase); floatingDust(phase, 12, Color(0xFFFFD27E)) },
)

@Composable fun SchoolPanel(db:LocalDatabase,profile:ProfileRow,enabled:Boolean,onStart:()->Unit,speech:LocalSpeechLab) {
    val dao=db.dao();val scope=rememberCoroutineScope()
    var completed by remember(profile.id){mutableStateOf<Set<String>?>(null)}
    var failed by remember(profile.id){mutableStateOf(false)}
    var busy by remember(profile.id){mutableStateOf(false)}
    var place by rememberSaveable(profile.id){mutableStateOf<String?>(null)}
    var hint by remember(profile.id,place){mutableStateOf<String?>(null)}
    var won by remember(profile.id,place){mutableStateOf(false)}
    LaunchedEffect(profile.id){
        try{
            val credits=dao.schoolCredits(profile.id);require(credits.all{it.rulesVersion==SchoolBook.rulesVersion})
            val saved=credits.map{it.lessonId}.toSet();require(SchoolBook.valid(saved));completed=saved
        }catch(e:CancellationException){throw e}catch(_:Exception){failed=true}
    }
    if(failed){MagicGuidance("Não consegui abrir o mapa. Chame o responsável.",details="Progresso indisponível; dados preservados.");return}
    val done=completed
    if(done==null){MagicGuidance("Abrindo o castelo.");return}
    val lesson=SchoolBook.allLessons.firstOrNull{it.id==place&&(it.id in done||SchoolBook.open(it,done))}
    fun go(id:String?){onStart();place=id}
    if(lesson==null){CastleMap(db,profile,done){go(it)};return}
    BackHandler{go(null)}
    LessonPlace(lesson,lesson.id in done,won,hint,enabled&&!busy,{speech.speakText(it.take(500))},speech.ttsReady,
        next=SchoolBook.progress(done).nextLesson,onOpen={go(it)}){selected->
        onStart();busy=true
        scope.launch{
            try{
                val outcome=SchoolProgressRepository.submit(db,profile.id,lesson.id,selected,System.currentTimeMillis())
                completed=outcome.completed;won=outcome.credited
                hint=if(outcome.credited)null else "Ainda não. Tente outra resposta!"
            }catch(e:CancellationException){throw e}catch(_:Exception){hint="Não consegui guardar. Tente de novo."}finally{busy=false}
        }
    }
}

@Composable private fun CastleMap(db:LocalDatabase,profile:ProfileRow,completed:Set<String>,onOpen:(String)->Unit){
    val progress=SchoolBook.progress(completed);val next=progress.nextLesson
    AccessibleSectionTitle("Mapa do castelo",large=false)
    MagicStepGuide("school",schoolSteps)
    var study by remember(profile.id){mutableStateOf<SchoolStudyContext?>(null)}
    LaunchedEffect(profile.id,completed){
        try{study=SchoolProgressRepository.studyContext(db,profile.id)}catch(e:CancellationException){throw e}catch(_:Exception){study=null}
    }
    MagicProgressTrack("Lições concluídas: "+completed.size+"/28",completed.size,28)
    if(next==null){MagicAchievementSeal(true);MagicGuidance("Você visitou o castelo todo! Toque em um lugar para ver de novo.")}
    else Button(onClick={onOpen(next.id)},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Ir para: "+next.title,textAlign=TextAlign.Center)}
    (1..7).forEach{year->CastleFloor(year,completed,next?.id,onOpen)}
    MagicGuidance("Cada lugar ajuda a Aurora a crescer.",details="Sete anos, 28 lições. Os créditos já ganhos continuam valendo e nada aqui usa varinha, rede ou aparelhos da casa."+
        (study?.let{" Atividades concluídas no perfil: ${it.trainingCompleted} treinos, ${it.gamesCompleted} jogos e ${it.medals.size} conquistas."}?:"")+
        if(progress.medals.isEmpty())"" else " Medalhas da escola: "+progress.medals.joinToString(", ")+".")
}

@Composable private fun CastleFloor(year:Int,completed:Set<String>,next:String?,onOpen:(String)->Unit){
    val lessons=SchoolBook.yearLessons(year)
    val reached=lessons.any{it.id in completed||SchoolBook.open(it,completed)}
    val shape=RoundedCornerShape(topStart=4.dp,topEnd=4.dp,bottomStart=16.dp,bottomEnd=16.dp)
    val medals=remember{mutableStateMapOf<Int,Offset>()}
    val feet=remember{mutableStateMapOf<Int,Float>()}
    var floor by remember{mutableStateOf<LayoutCoordinates?>(null)}
    Column(Modifier.fillMaxWidth()){
        // The battlements make each year look like one storey of the tower.
        Canvas(Modifier.fillMaxWidth().height(14.dp).clearAndSetSemantics{}){
            val tooth=size.width/17f
            for(i in 0..16 step 2)drawRect(if(reached)Color(0xFF4C587F) else Color(0xFF2A3350),Offset(i*tooth,0f),Size(tooth,size.height))
        }
        Column(Modifier.fillMaxWidth().clip(shape)
            .background(Brush.verticalGradient(if(reached)listOf(Color(0xFF33406B),Color(0xFF16213F)) else listOf(Color(0xFF1D2540),Color(0xFF121A30))))
            .border(1.dp,Color(0xFF5B6791),shape).onGloballyPositioned{floor=it}
            .drawBehind{
                val row=26.dp.toPx();var y=row;var odd=false
                while(y<size.height){
                    drawLine(Color.White.copy(alpha=.05f),Offset(0f,y),Offset(size.width,y),1.dp.toPx())
                    var x=if(odd)30.dp.toPx() else 60.dp.toPx()
                    while(x<size.width){drawLine(Color.White.copy(alpha=.05f),Offset(x,y-row),Offset(x,y),1.dp.toPx());x+=60.dp.toPx()}
                    y+=row;odd=!odd
                }
                // Going down a row, the path starts under the longest name of that row, whatever the letter size.
                if(reached)for(i in 0 until lessons.lastIndex){
                    val a=medals[i];val b=medals[i+1]
                    if(a!=null&&b!=null)drawLine(if(lessons[i].id in completed)Color(0xFFFFD27E) else Color(0xFF7C88AF),if(a.y==b.y)a else Offset(a.x,lessons.indices.filter{medals[it]?.y==a.y}.maxOf{feet[it]?:a.y}),b,4.dp.toPx(),StrokeCap.Round,PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(),9.dp.toPx())))
                }
            }.padding(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            AccessibleSectionTitle("Ano $year",large=false)
            if(!reached){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                    LockMark(Modifier.size(28.dp));Spacer(Modifier.width(10.dp))
                    Text("Abre depois do ano ${year-1}",style=MaterialTheme.typography.bodyMedium,color=Color(0xFFC9D2EA))
                }
            }else{
            val columns=if(LocalDensity.current.fontScale>=1.6f)1 else 2
            lessons.withIndex().chunked(columns).forEach{pair->
                Row(Modifier.fillMaxWidth()){
                    pair.forEach{(i,lesson)->
                        Box(Modifier.weight(1f),contentAlignment=Alignment.TopCenter){
                            CastlePlace(lesson,lesson.id in completed,SchoolBook.open(lesson,completed),lesson.id==next,{place->
                                floor?.takeIf{it.isAttached&&place.isAttached}?.let{parent->
                                    val foot=parent.localPositionOf(place,Offset(0f,place.size.height.toFloat())).y
                                    if(feet[i]!=foot)feet[i]=foot
                                }
                            },{medal->
                                floor?.takeIf{it.isAttached&&medal.isAttached}?.let{parent->
                                    val at=parent.localPositionOf(medal,Offset(medal.size.width/2f,medal.size.height/2f))
                                    if(medals[i]!=at)medals[i]=at
                                }
                            }){onOpen(lesson.id)}
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable private fun CastlePlace(lesson:SchoolLesson,done:Boolean,open:Boolean,next:Boolean,onFoot:(LayoutCoordinates)->Unit,onPlaced:(LayoutCoordinates)->Unit,onClick:()->Unit){
    val glow=scenePhase(next&&LocalMagicMotion.current,1_400,androidx.compose.animation.core.RepeatMode.Reverse,still=.8f)
    Column(Modifier.fillMaxWidth().onGloballyPositioned(onFoot).clip(RoundedCornerShape(16.dp))
        .clickable(enabled=done||open,role=Role.Button,onClickLabel=if(done)"Ver de novo" else "Entrar",onClick=onClick).padding(6.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){
        Box(Modifier.size(92.dp).onGloballyPositioned(onPlaced),contentAlignment=Alignment.Center){
            if(next)Canvas(Modifier.matchParentSize()){drawCircle(Color(0xFFFFD27E).copy(alpha=.15f+.35f*glow.value))}
            Box(Modifier.size(80.dp).clip(CircleShape).background(Color(0xFF14264F)).border(if(done||next)3.dp else 1.5.dp,if(done||next)Color(0xFFFFD27E) else Color(0xFF7C88AF),CircleShape),contentAlignment=Alignment.Center){
                PictureTile(lessonPictures.getValue(lesson.id),Modifier.size(58.dp).alpha(if(done||open)1f else .3f),moving=next)
                if(!done&&!open)LockMark(Modifier.size(28.dp))
            }
            if(done)Canvas(Modifier.size(30.dp).align(Alignment.BottomEnd)){drawCircle(Color(0xFF14243B));star(center,size.minDimension*.42f)}
        }
        Text(lesson.title,style=MaterialTheme.typography.bodyMedium,color=Color.White,textAlign=TextAlign.Center)
        Text(when{done->"Medalha ganha";next->"Toque aqui";open->"Aberto";else->"Fechado"},style=MaterialTheme.typography.bodySmall,color=Color(0xFFFFD27E),textAlign=TextAlign.Center)
    }
}

@Composable internal fun LockMark(modifier:Modifier){
    Canvas(modifier.clearAndSetSemantics{}){
        val w=size.minDimension
        drawArc(Color(0xFFD5DCF0),180f,180f,false,Offset(w*.27f,w*.1f),Size(w*.46f,w*.6f),style=androidx.compose.ui.graphics.drawscope.Stroke(w*.1f))
        drawRoundRect(Color(0xFFD5DCF0),Offset(w*.15f,w*.42f),Size(w*.7f,w*.5f),androidx.compose.ui.geometry.CornerRadius(w*.1f))
        drawCircle(Color(0xFF14243B),w*.08f,Offset(w*.5f,w*.65f))
    }
}

@Composable private fun LessonPlace(lesson:SchoolLesson,done:Boolean,won:Boolean,hint:String?,enabled:Boolean,read:(String)->Unit,canRead:Boolean,
    next:SchoolLesson?,onOpen:(String?)->Unit,onAnswer:(Int)->Unit){
    val magic=remember(lesson.id){androidx.compose.animation.core.Animatable(1f)}
    val motion=LocalMagicMotion.current
    LaunchedEffect(won){if(won&&motion){magic.snapTo(0f);magic.animateTo(1f,androidx.compose.animation.core.tween(1_300))}}
    AccessibleSectionTitle(lesson.title,large=false)
    StoryScene(lessonPictures.getValue(lesson.id),magic=magic.value)
    val tip=LocalTutor.schoolPrompt(lesson.id)?.takeIf{it.appliesTo(lesson.id)}?.text
    if(done){
        if(won){Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){MagicAchievementSeal(true)};GestureHint("Muito bem! Sua nova medalha: "+lesson.medal+".")}
        StoryText(lesson.story)
        AnswerCard(lesson.options[lesson.answer],true,true){}
        tip?.let{StoryText(it,lesson.title+". "+lesson.options[lesson.answer]+". "+it)}
        if(won&&next!=null)Button(onClick={onOpen(next.id)},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Próximo lugar")}
    }else{
        StoryText(lesson.story)
        StoryText(lesson.question,lesson.question+". "+lesson.options.joinToString(". "))
        GestureHint(hint)
        // Spells show the drawing that casts them; rules and attitudes are read in full width.
        if(lesson.options.all{o->SpellBook.entries.any{it.name==o}})PictureGrid(lesson.options.withIndex().toList()){(i,o)->AnswerCard(o,enabled,false){onAnswer(i)}}
        else lesson.options.forEachIndexed{i,o->AnswerCard(o,enabled,false){onAnswer(i)}}
        WandChoice(lesson.options,enabled,onAnswer)
        var help by rememberSaveable(lesson.id){mutableStateOf(false)}
        if(tip!=null){
            if(help)MagicGuidance(tip)
            else TextButton(onClick={help=true;if(canRead)read(tip)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Pedir uma dica ao professor")}
        }
    }
    OutlinedButton(onClick={onOpen(null)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Voltar ao mapa")}
}

@Composable private fun AnswerCard(text:String,enabled:Boolean,right:Boolean,onClick:()->Unit){
    val spell=SpellBook.entries.firstOrNull{it.name==text}
    if(spell!=null)SpellCard(spell.id,enabled,right,onClick)
    else PictureCard(text,onClick,enabled,highlighted=right){}
}

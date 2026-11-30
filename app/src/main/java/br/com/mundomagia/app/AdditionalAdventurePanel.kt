package br.com.mundomagia.app
import android.content.Context
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import br.com.mundomagia.domain.*
import org.json.JSONObject

@Composable fun AdditionalAdventurePanel(profile:ProfileRow,speech:LocalSpeechLab,onStart:()->Unit){
    val context=LocalContext.current
    val store=remember(profile.id){context.getSharedPreferences("adventures_"+profile.id,Context.MODE_PRIVATE)}
    var story by remember(profile.id){mutableStateOf(AdventureBook.stories.first())}
    fun load(s:AdventureStory):AdventureRun{
        val raw=store.getString(s.id,null)?:return AdventureRun(s)
        val j=JSONObject(raw)
        return AdventureRun(s,AdventureSave(j.getInt("version"),j.getString("story"),j.getString("node"),j.getBoolean("paused")))
    }
    var run by remember(profile.id){mutableStateOf<AdventureRun?>(runCatching{load(story)}.getOrNull())}
    var current by remember(profile.id){mutableStateOf(run?.node)}
    var paused by remember(profile.id){mutableStateOf(run?.paused?:false)}
    var status by remember(profile.id){mutableStateOf("Escolha uma missão narrada.")}
    fun persist(r:AdventureRun):Boolean{
        val s=r.save();return store.edit().putString(s.story,JSONObject().put("version",s.version).put("story",s.story).put("node",s.node).put("paused",s.paused).toString()).commit()
    }
    Text("Aventuras narradas adicionais",style=MaterialTheme.typography.titleMedium)
    Text("Três histórias originais, duas rotas cada, sem varinha, rede ou automação. A retomada é local por perfil.")
    for(s in AdventureBook.stories)FilterChip(selected=story.id==s.id,onClick={
        onStart();story=s;run=runCatching{load(s)}.getOrNull();current=run?.node;paused=run?.paused?:false;status=if(run==null)"Progresso incompatível; dados mantidos." else "Missão carregada."
    },label={Text(s.title)})
    val r=run;val n=current
    if(r!=null&&n!=null){
        Text(n.text)
        OutlinedButton(enabled=speech.ttsReady,onClick={onStart();speech.speakText(n.text)}){Text("Ouvir narração local")}
        for((i,c) in n.choices.withIndex())Button(enabled=!paused,onClick={
            val before=r.save();val feedback=r.choose(i)
            if(persist(r)){current=r.node;status=feedback}else{val old=AdventureRun(story,before);run=old;current=old.node;paused=old.paused;status="Não foi possível salvar. Progresso anterior mantido."}
        }){Text(c.label)}
        OutlinedButton(onClick={
            val old=r.save();r.pause(!paused)
            if(persist(r))paused=r.paused else {run=AdventureRun(story,old);status="Não foi possível salvar pausa."}
        }){Text(if(paused)"Retomar" else "Pausar")}
        if(n.complete)Text("Missão concluída.")
    }
    Text(status)
}

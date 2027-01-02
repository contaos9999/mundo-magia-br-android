package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZoneId

internal object ResidentialSceneStorage {
    fun encode(s:ResidentialScene):String {
        require(s.valid())
        val row=JSONObject().put("version",if(PersonalResidentialAssociation.isReference(s.spellId))4 else if(s.identified())3 else 2).put("spell",s.spellId?:JSONObject.NULL).put("name",s.name).put("provider",s.provider.name).put("base",s.base)
            .put("start",s.window.startMinute).put("end",s.window.endMinute).put("zone",s.window.zone)
            .put("steps",JSONArray().apply{s.steps.forEach{put(JSONObject().put("resource",it.resource).put("on",it.on))}})
        if(s.identified())row.put("id",s.definitionId).put("revision",s.revision).put("owner",s.ownerProfileId?:JSONObject.NULL)
        return row.toString()
    }
    fun decode(raw:String):ResidentialScene {
        require(raw.length<=8192)
        val j=JSONObject(raw);val v=j.get("version") as? Int?:error("scene version")
        require(v in 1..4&&j.keys().asSequence().toSet()==setOf("version","name","provider","base","start","end","zone","steps")+
            (if(v>=2)setOf("spell") else emptySet())+(if(v>=3)setOf("id","revision","owner") else emptySet()))
        if(v>=3){
            require(j.get("id") is String&&j.get("revision") is Int&&(j.isNull("owner")||j.get("owner") is String))
            require(j.getInt("revision")>0)
            require(listOf("name","provider","base","zone").all{j.get(it) is String}&&j.get("start") is Int&&j.get("end") is Int)
            require(j.isNull("spell")||j.get("spell") is String)
        }
        val a=j.getJSONArray("steps");require(a.length() in 1..6)
        return ResidentialScene(j.getString("name"),SceneProvider.valueOf(j.getString("provider")),j.getString("base"),
            (0 until a.length()).map{val x=a.getJSONObject(it);require(x.keys().asSequence().toSet()==setOf("resource","on"));if(v>=3)require(x.get("resource") is String&&x.get("on") is Boolean);ResidentialStep(x.getString("resource"),x.getBoolean("on"))},
            SceneWindow(j.getInt("start"),j.getInt("end"),j.getString("zone")),if(v>=2&&!j.isNull("spell"))j.getString("spell") else null,
            if(v>=3)j.getString("id") else null,if(v>=3)j.getInt("revision") else 0,
            if(v>=3&&!j.isNull("owner"))j.getString("owner") else null).also{require(it.valid()&&(v==4)==PersonalResidentialAssociation.isReference(it.spellId))}
    }
}
@Composable internal fun ResidentialScenePanel(authority:ProtectedSessionAuthority,stopEpoch:Int,onStopAll:()->Unit,
    physicalLab:CasterLab?=null,physicalBinding:WandBinding?=null,speech:LocalSpeechLab?=null){
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    val prefs=remember{context.getSharedPreferences("residential_scene_defs",Context.MODE_PRIVATE)}
    val profile=authority.securityContext().profileId
    fun loadSaved()=runCatching{prefs.getStringSet("definitions",emptySet())!!.toSet().map(ResidentialSceneStorage::decode).sortedBy{it.name}.also{require(ResidentialDefinitions.valid(it))}}.getOrNull()
    var editorSettings by remember(profile){mutableStateOf<SceneEditorSettingsDelivery?>(null)}
    LaunchedEffect(context,profile,physicalLab){
        if(physicalLab==null){
            editorSettings=try{LocalPreferencesStore(context).readSceneEditorSettings().takeIf{it.compatible()}}
            catch(e:CancellationException){throw e}catch(_:Exception){null}
        }
    }
    var personalRows by remember(profile){mutableStateOf<List<PersonalSpell>?>(null)}
    LaunchedEffect(context,profile){
        PersonalCatalogueSource.observe(LocalDatabase.get(context),profile,true).collect{personalRows=it}
    }
    suspend fun currentPersonal():List<PersonalSpell>? {
        val id=profile?:return null
        return PersonalCatalogueSource.current(LocalDatabase.get(context),id)
    }
    fun matchesPersonal(scene:ResidentialScene,rows:List<PersonalSpell>?):Boolean{
        if(!PersonalResidentialAssociation.isReference(scene.spellId))return true
        val spell=rows?.singleOrNull{PersonalResidentialAssociation.reference(it)==scene.spellId}?:return false
        return PersonalResidentialAssociation.matches(scene,spell,true,rows)
    }
    fun sceneFor(intent:PhysicalGestureIntent,rows:List<PersonalSpell>?)=loadSaved()?.singleOrNull{
        it.ownedBy(intent.context.profileId)&&PersonalResidentialAssociation.matchesIntent(it,intent,true,rows)
    }
    var saved by remember(profile){mutableStateOf(loadSaved())}
    var editing by remember(profile){mutableStateOf<ResidentialScene?>(null)}
    var draftId by remember(profile){mutableStateOf(java.util.UUID.randomUUID().toString())}
    var name by remember(profile){mutableStateOf("")};var base by remember(profile){mutableStateOf("")};var resource by remember(profile){mutableStateOf("")}
    var provider by remember(profile){mutableStateOf(SceneProvider.HA)};var on by remember(profile){mutableStateOf(true)}
    var steps by remember(profile){mutableStateOf<List<ResidentialStep>>(emptyList())}
    var from by remember(profile){mutableStateOf("08:00")};var until by remember(profile){mutableStateOf("22:00")};var zone by remember(profile){mutableStateOf(ZoneId.systemDefault().id)}
    val tokenText=remember(profile){SecretText()};var token by tokenText;var fingerprint by remember(profile){mutableStateOf("")}
    var spellId by remember(profile){mutableStateOf<String?>(null)}
    var tvShutdownConfirmed by remember(profile){mutableStateOf(false)}
    var page by remember(profile){mutableIntStateOf(0)}
    var pendingOrigin by remember(profile){mutableStateOf<PhysicalGestureIntent?>(null)}
    var pending by remember(profile){mutableStateOf<ResidentialScene?>(null)};var busy by remember{mutableStateOf(false)};val statusNotice=remember{NoticeState("Nenhuma execução.")};var status by statusNotice
    // The wand page: the key of each house is written once, before the spell, and lives only while the page is open.
    val wandKeys=remember(profile){mutableMapOf<String,SecretText>()}
    fun wandKey(house:String)=wandKeys.getOrPut(house){SecretText()}
    var wandCertificates by remember(profile){mutableStateOf<Map<String,String>>(emptyMap())}
    fun house(scene:ResidentialScene)=scene.provider.name+" "+scene.base
    LaunchedEffect(stopEpoch){pending=null;pendingOrigin=null;tvShutdownConfirmed=false;token="";wandKeys.values.forEach{it.text=""}}
    fun spellFits(id:String)=SceneSpellPolicy.allowed(ResidentialScene("Cena",provider,base,steps.toList(),SceneWindow(0,1439,"UTC")),id)
    // The devices changed after the spell was chosen and it no longer fits.
    LaunchedEffect(steps,provider){spellId?.let{if(steps.isNotEmpty()&&!PersonalResidentialAssociation.isReference(it)&&!spellFits(it))spellId=null}}
    fun minutes(s:String):Int {require(s.matches(Regex("[0-9]{2}:[0-9]{2}")));val p=s.split(":");val a=p[0].toInt();val b=p[1].toInt();require(a in 0..23&&b in 0..59);return a*60+b}
    fun clock(n:Int)="%02d:%02d".format(n/60,n%60)
    fun definition()=runCatching{
        val old=editing
        val next=ResidentialScene(name.trim(),provider,base.trim().removeSuffix("/"),steps.toList(),SceneWindow(minutes(from),minutes(until),zone),spellId,
            old?.definitionId?:draftId,if(old?.identified()==true)old.revision else 1,profile)
        val versioned=if(old?.identified()==true&&old!=next)next.copy(revision=Math.addExact(old.revision,1))else next
        versioned.also{require(ResidentialSceneEditorPolicy.admits(it)&&it.ownedBy(profile)&&matchesPersonal(it,personalRows))}
    }.getOrNull()
    var removing by remember(profile){mutableStateOf<ResidentialScene?>(null)}
    fun save(rows: List<ResidentialScene>, completion: String) {
        val original = saved ?: return
        if(!ResidentialSceneEditorPolicy.settingsCompatible(editorSettings)){status="Preferências do editor indisponíveis ou incompatíveis.";return}
        busy = true
        onStopAll()
        val expected=authority.generation()
        val bound=sceneEditTarget(original,rows)
        scope.launch {
            var grant:ProtectedSessionAuthority.Grant?=null
            try {
                val issued=authority.issue(expected,ProtectedScope.SCENE_EDIT,bound,true)
                grant=issued
                val security=authority.securityContext()
                // Re-read the versioned producer immediately before persistence. DataStore has its own background work.
                val currentSettings=LocalPreferencesStore(context).readSceneEditorSettings()
                val stored = withContext(Dispatchers.IO) {
                    ResidentialSceneEditorPolicy.settingsCompatible(currentSettings)&&
                        rows.filterNot{it in original}.all(ResidentialSceneEditorPolicy::admits)&&
                        currentPersonal().let{live->rows.filterNot{it in original}.all{matchesPersonal(it,live)}}&&
                        LightingScheduleVault(context).replaceSceneDefinitionsAuthorized(original,rows,authority,issued,security)
                }
                if (stored) {
                    saved = rows
                    val retained=rows.singleOrNull{it.definitionId==draftId}
                    if(editing!=null&&retained==null){draftId=java.util.UUID.randomUUID().toString();name="";steps=emptyList();spellId=null;page=0}
                    editing = retained
                    status = completion
                } else status = "Não foi guardada. Tente de novo."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status = "Não sei se foi guardada. Olhe a lista de cenas."
            } finally {
                authority.revoke(grant)
                busy = false
            }
        }
    }
    fun execute(s:ResidentialScene,intent:PhysicalGestureIntent?=null){
        if((physicalLab==null)!=(intent==null))return
        if(!s.ownedBy(authority.securityContext().profileId)){status="Cena de outro perfil.";return}
        if(!s.window.permits(System.currentTimeMillis())){
            status="Agora não é hora desta cena. Ela funciona "+HomeSentences.hours(s.window)+"."
            pending=null;if(intent!=null)physicalLab?.discardSceneIntent(intent);return
        }
        val originalDefinition=editing
        if(intent==null&&(definition()!=s||(originalDefinition!=null&&originalDefinition !in loadSaved().orEmpty()))){
            status="Definição alterada; revise novamente.";pending=null;return
        }
        if(intent==null&&PersonalResidentialAssociation.isReference(s.spellId)){status="Esta cena só acontece com o gesto da varinha.";return}
        if(intent!=null&&(physicalBinding==null||!PersonalResidentialAssociation.matchesIntent(s,intent,true,personalRows)))return
        val shutdownApproved=tvShutdownConfirmed
        if(s.requiresTvShutdownConfirmation()&&!shutdownApproved){status="Um adulto precisa marcar que pode desligar a TV.";return}
        val native=s.provider==SceneProvider.NATIVE_MATTER
        if(native&&!NativeMatterSceneBridge.available()){
            status="Esta versão não fala com lâmpadas Matter. Nada foi enviado."
            return
        }
        val typed=if(intent==null)token else wandKey(house(s)).text
        val typedCertificate=if(intent==null)fingerprint else wandCertificates[house(s)].orEmpty()
        val useSaved=intent!=null&&typed.isEmpty()&&HomeAssistantCredentialVault(context).hasForScene(s,profile)
        if (s.provider == SceneProvider.INDEPENDENT_MATTER && !PrivateRoomClient.validSecret(typed)) {
            status = "Confira a chave do controlador e tente de novo."
            return
        }
        if((!native&&!useSaved&&(typed.isBlank()||typed.any{it.isWhitespace()||it.isISOControl()}))||(s.provider==SceneProvider.HUE&&!typedCertificate.matches(Regex("[0-9a-fA-F]{64}")))){status="Confira a chave da casa.";return}
        // Only the Hue route has a certificate to check.
        var secret=if(native)CharArray(0) else typed.toCharArray();val cert=if(native||intent!=null&&s.provider!=SceneProvider.HUE)"" else typedCertificate;val started=SystemClock.elapsedRealtime()
        val access = ProtectedScope.RESIDENTIAL_SCENE
        val boundTarget = residentialExecutionTarget(s,false,cert)
        pending=null;pendingOrigin=null;tvShutdownConfirmed=false;token="";busy=true;if(intent==null)onStopAll()
        val generation = authority.generation()
        scope.launch {
            var grant: ProtectedSessionAuthority.Grant? = null
            try {
                val authorized = if(intent==null){
                    if(originalDefinition!=null&&originalDefinition !in loadSaved().orEmpty())null
                    else if(!s.ownedBy(authority.securityContext().profileId))null
                    else authority.issue(generation,access,boundTarget,explicit=true)
                }
                else {
                    val lab=checkNotNull(physicalLab)
                    val binding=checkNotNull(physicalBinding)
                    val address=lab.wandAddress()
                    // Re-read both durable associations right before the authorization.
                    val bindingStillCurrent=address!=null&&runCatching{WandBindingVault(context).read(address)==binding}.getOrDefault(false)
                    val livePersonal=if(intent.personalSpell!=null)withContext(Dispatchers.IO){currentPersonal()} else null
                    val sceneStillCurrent=sceneFor(intent,livePersonal)==s
                    // The answer light of the spell or a reading may still be on its way: the tap waits for it.
                    withTimeoutOrNull(3_500){while(lab.busy)delay(30)}
                    if(bindingStillCurrent&&sceneStillCurrent)lab.authorizeScene(intent,binding,s,cert,livePersonal)
                    else {lab.discardSceneIntent(intent);null}
                }
                grant = authorized
                if (authorized == null) {
                    if (authority.generation() == generation) status = "Autorização recusada."
                    return@launch
                }
                val securityContext=intent?.context?:authority.securityContext()
                val stillAuthorized = { authority.decisionForContext(authorized,access,boundTarget,securityContext)==PolicyDecision.ALLOW }
                val report=withContext(Dispatchers.IO){
                    if(useSaved)secret=checkNotNull(HomeAssistantCredentialVault(context).readForScene(s,authority,authorized,securityContext))
                    val durable=if(intent!=null)s else originalDefinition
                    val permitted={stillAuthorized()&&SystemClock.elapsedRealtime()-started in 0..59999&&s.window.permits(System.currentTimeMillis())&&
                        (durable==null||durable in loadSaved().orEmpty())}
                    val gate=HomeRequestGate(authority,authorized,access,boundTarget,securityContext)
                    val nativeGate by lazy{NativeMatterSceneAdmission(authority,authorized,securityContext,s,System::currentTimeMillis)}
                    val ha by lazy{HomeAssistantTransport(secret,permitted,gate)}
                    val hue by lazy{HueLightAdapter(secret,cert,permitted,gate)}
                    fun nativeTarget(step:ResidentialStep)=checkNotNull(NativeMatterSceneTarget.parse(s.base,step.resource))
                    fun endpoint(step:ResidentialStep)=HomeEndpoint.parse(s.base,step.resource)!!
                    fun light(step:ResidentialStep)=LightTarget.parse(if(s.provider==SceneProvider.HUE)LightProvider.PHILIPS_HUE else LightProvider.MATTER_VIA_HOME_ASSISTANT,s.base,step.resource)!!
                    fun brand(step:ResidentialStep)=s.provider.platform?.let{MatterRegistry.verifyEntity(s.base,step.resource,it,secret,permitted,gate)}==true
                    if(s.provider==SceneProvider.INDEPENDENT_MATTER){
                        val discovered=IndependentMatterClient.discover(s.base,String(secret),permitted,gate).map{it.first}.toSet()
                        require(s.steps.all{it.resource in discovered}&&permitted())
                    }
                    val port=object:ResidentialPort{
                        override fun observe(step:ResidentialStep):HomeObservation=when(s.provider){
                            SceneProvider.HA->ha.observePowerForScene(endpoint(step),step.on)
                            SceneProvider.SAMSUNG_HA,SceneProvider.LG_WEBOS_HA,SceneProvider.ANDROID_TV_HA->
                                if(brand(step))ha.observePowerForScene(endpoint(step),step.on)else HomeObservation(HomeResult.UNAVAILABLE,null)
                            else->super.observe(step)
                        }
                        override fun read(step:ResidentialStep):Boolean?=when(s.provider){
                            SceneProvider.NATIVE_MATTER->NativeMatterSceneBridge.read(context,nativeTarget(step),nativeGate,permitted)
                            SceneProvider.HUE->hue.read(light(step))
                            SceneProvider.INDEPENDENT_MATTER -> IndependentMatterClient.read(
                                s.base, String(secret), step.resource, permitted,gate,
                            ).on
                            SceneProvider.MATTER_HA->if(MatterRegistry.verify(light(step),secret,permitted,gate))when(ha.read(endpoint(step))){"on"->true;"off"->false;else->null} else null
                            SceneProvider.HA->ha.readPowerForScene(endpoint(step),step.on)
                            SceneProvider.SAMSUNG_HA,SceneProvider.LG_WEBOS_HA,SceneProvider.ANDROID_TV_HA->if(brand(step))ha.readPowerForScene(endpoint(step),step.on) else null
                        }
                        override fun write(step:ResidentialStep):Boolean=when(s.provider){
                            SceneProvider.NATIVE_MATTER->NativeMatterSceneBridge.write(context,nativeTarget(step),step.on,nativeGate,permitted)
                            SceneProvider.HUE->hue.set(light(step),step.on)
                            SceneProvider.INDEPENDENT_MATTER -> IndependentMatterClient.dispatch(
                                s.base, String(secret), step.resource, if (step.on) "on" else "off", null, permitted,gate,
                            ).confirmed
                            SceneProvider.HA->permitted()&&ha.power(endpoint(step),step.on)
                            SceneProvider.SAMSUNG_HA,SceneProvider.LG_WEBOS_HA,SceneProvider.ANDROID_TV_HA->brand(step)&&permitted()&&ha.power(endpoint(step),step.on)
                            SceneProvider.MATTER_HA->MatterRegistry.verify(light(step),secret,permitted,gate)&&ha.power(endpoint(step),step.on)
                        }
                    }
                    ResidentialGrant(s,started).executeDelivered(ResidentialAdapterDelivery.forScene(s,port),true,SystemClock::elapsedRealtime,System::currentTimeMillis,authority,authorized,false,cert,securityContext,shutdownApproved,permitted)
                }
                if(stillAuthorized())status=ResidentialSceneSummary.format(report,s.steps.size)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (authority.generation() == generation) status = "A cena não funcionou. Olhe os aparelhos antes de tentar de novo."
            } finally {
                if(intent!=null){
                    physicalLab?.discardSceneIntent(intent)
                    grant?.let{physicalLab?.finishScene(it)}
                }else authority.revoke(grant)
                secret.fill('\u0000')
                busy = false
            }
        }
    }
    if(physicalLab!=null){
        val intent=physicalLab.pendingSceneIntent
        LaunchedEffect(intent){
            pending=null;pendingOrigin=null
            if(intent!=null){
                delay((PhysicalGestureIntent.CONFIRM_MS-(SystemClock.elapsedRealtime()-intent.issuedAt)).coerceAtLeast(0))
                physicalLab.discardSceneIntent(intent)
            }
        }
        DisposableEffect(physicalLab){onDispose{physicalLab.cancelSceneHandoff()}}
        AccessibleSectionTitle("Cena com a varinha")
        MagicGuidance("Faça o feitiço e confirme com um toque em até 15 segundos.",details="Somente cena previamente salva, gesto físico identificado e confirmação do destino em até 15 segundos. Reconhecimento físico experimental; nenhuma ação automática.")
        LaunchedEffect(personalRows,intent){
            if(intent?.personalSpell!=null&&personalRows!=null&&sceneFor(intent,personalRows)==null)physicalLab.discardSceneIntent(intent)
        }
        val keys=remember{HomeAssistantCredentialVault(context)}
        fun ready(scene:ResidentialScene)=scene.provider==SceneProvider.NATIVE_MATTER||wandKey(house(scene)).text.isNotBlank()||keys.hasForScene(scene,profile)
        val mine=remember(saved,profile){saved.orEmpty().filter{it.ownedBy(profile)&&it.spellId!=null}}
        val typedHouses=mine.filter{it.provider!=SceneProvider.NATIVE_MATTER&&!keys.hasForScene(it,profile)}.groupBy(::house)
        if(typedHouses.isNotEmpty())MMBRSectionCard("Antes do feitiço, um adulto escreve a chave"){
            typedHouses.forEach{(home,scenes)->
                Text(scenes.joinToString(", "){it.name}+" · "+scenes.first().base)
                SecretField(wandKey(home),"Chave da casa (não fica guardada)",2048,!busy)
                if(scenes.first().provider==SceneProvider.HUE)OutlinedTextField(wandCertificates[home].orEmpty(),{wandCertificates=wandCertificates+(home to it.take(64))},label={Text("SHA-256 certificado conferido")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!busy, shape = MMBRControlShape)
            }
            MagicGuidance("A chave vale enquanto esta página estiver aberta.",details="Ela fica só na memória do celular e some ao sair desta página. Para não escrever de novo nas cenas do Home Assistant, guarde a chave de cada aparelho em Home Assistant.")
        }
        val scene=intent?.let{sceneFor(it,personalRows)}
        val possible=scene!=null&&(scene.provider!=SceneProvider.NATIVE_MATTER||NativeMatterSceneBridge.available())
        // One question, opened by the spell itself: the time is short.
        LaunchedEffect(intent,scene){if(intent!=null&&scene!=null&&possible&&!busy&&ready(scene)){pending=scene;pendingOrigin=intent}}
        val chosen=pending?.takeIf{intent!=null&&pendingOrigin===intent&&!busy}
        // The film of the spell comes first and the question after it. A long film gives way while there is time to answer.
        val film=speech?.optionalVisualCue?.serial
        LaunchedEffect(intent,chosen!=null,film){if(intent!=null&&chosen!=null&&film!=null){
            delay((intent.issuedAt+FILM_BEFORE_QUESTION_MS-SystemClock.elapsedRealtime()).coerceAtLeast(0))
            speech.dismissOptionalVisual(film)
        }}
        val asking=chosen?.takeIf{film==null}
        if(intent!=null&&!busy){
            if(scene==null||!possible)MagicGuidance("Ainda não há uma cena pronta.",details="Não há cena elegível ou o SDK Matter não está disponível neste APK.")
            else if(chosen==null){
                if(!ready(scene))MagicGuidance("Escreva a chave da casa e confirme.")
                Button(enabled=ready(scene),onClick={pending=scene;pendingOrigin=intent},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Conferir antes de usar")}
            }
            asking?.let{s->MagicConfirmDialog(onDismissRequest={pending=null;pendingOrigin=null;physicalLab.discardSceneIntent(intent)},title={Text("Tem certeza?")},
                text={Column{SceneStepsPicture(s.steps);Text(s.name+" · "+s.base);Text(s.steps.joinToString("\n"){it.resource+": "+if(it.on)"ligar" else "desligar"});Text("Os aparelhos da casa vão mudar de verdade.")}},
                confirmButton={Button(onClick={execute(s,intent)}, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Sim, fazer a magia")}},
                dismissButton={TextButton(onClick={pending=null;pendingOrigin=null;physicalLab.discardSceneIntent(intent)}){Text("Não")}})}
        }
        if(intent!=null||busy)OutlinedButton(onClick={physicalLab.cancelSceneHandoff();status="Cancelado. Um pedido já enviado ainda pode acontecer."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Cancelar o gesto")}
        NoticeText(status,revision=statusNotice.revision,persistent=busy)
        return
    }
    fun open(scene:ResidentialScene?){
        onStopAll();editing=scene;draftId=scene?.definitionId?:java.util.UUID.randomUUID().toString();name=scene?.name.orEmpty();base=scene?.base.orEmpty();resource="";steps=scene?.steps.orEmpty();spellId=scene?.spellId
        if(scene==null){from="08:00";until="22:00";zone=ZoneId.systemDefault().id}else{provider=scene.provider;from=clock(scene.window.startMinute);until=clock(scene.window.endMinute);zone=scene.window.zone}
        page=if(scene==null)1 else SCENE_PAGES
    }
    val wide=Modifier.fillMaxWidth().heightIn(min=56.dp)
    val technical="Definições persistem sem segredos. Até seis ações, apenas equipamentos próprios não críticos. A janela é uma autorização de horário, não uma promessa de execução em segundo plano. Cada execução exige confirmação; sem repetição ou restauração automática."
    // Says on the spot, not at the last step, that an address or a name will not be accepted.
    val devicesReady=steps.isNotEmpty()&&base.isNotBlank()&&runCatching{
        ResidentialScene("Cena",provider,base.trim().removeSuffix("/"),steps.toList(),SceneWindow(0,1439,"UTC"),null,draftId,1,profile).valid()}.getOrDefault(false)
    if(page==0){
        MagicGuidance("Uma cena muda as luzes.",details=technical)
        Button(enabled=!busy,onClick={open(null)},modifier=wide,shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Criar uma cena")}
        if(saved?.none{it.ownedBy(profile)}==true)MMBRSectionCard("Como funciona"){
            Row(Modifier.fillMaxWidth(),Arrangement.SpaceEvenly,Alignment.CenterVertically){
                HomePicture(HomeDrawing.LAMP_OFF,Modifier.size(72.dp));DevicePicture(NearbyKind.WAND,Modifier.size(72.dp));HomePicture(HomeDrawing.LAMP,Modifier.size(72.dp))
            }
            Text("Você faz o feitiço, um adulto confirma e a luz muda.")
        }
        if(saved==null)MagicGuidance("Não consegui abrir as cenas. Elas continuam guardadas.",details="Definições incompatíveis; dados preservados, edição bloqueada.")
        PictureGrid(saved.orEmpty().filter{it.ownedBy(profile)}) { s ->
            PictureCard(s.name,{open(s)},!busy,note=sceneSpellName(s.spellId,personalRows)){SceneStepsPicture(s.steps)}
        }
    }else GuidedPages(page,SCENE_PAGES,{page=it},canGo=!busy&&when(page){2->devicesReady;else->true}){
        when(page){
            1->{
                AccessibleSectionTitle("O que vai mudar?",large=false)
                PictureGrid(SceneProvider.entries.filter{it!=SceneProvider.NATIVE_MATTER||NativeMatterSceneBridge.available()}) { p ->
                    PictureCard(sceneProviderName(p),{if(p!=provider){provider=p;steps=emptyList();spellId=null;base="";resource="";token=""};page=2},!busy,highlighted=p==provider,chosen=p==provider){HomePicture(sceneProviderDrawing(p))}
                }
            }
            2->{
                AccessibleSectionTitle("Quais aparelhos?",large=false)
                MagicGuidance("Um adulto escreve os nomes.",details=when(provider){SceneProvider.NATIVE_MATTER->"Use a referência exibida em Matter neste celular (matter-fabric:...) e o nó e a saída da luz, por exemplo 123/1.";SceneProvider.INDEPENDENT_MATTER->"Use o endereço HTTPS do controlador e o identificador autorizado da luz.";SceneProvider.HUE->"Use o endereço HTTPS da caixinha Hue e o identificador da luz.";else->"Use o endereço HTTPS do servidor da casa, com IP privado, e a entidade. Exemplo: light.sala."})
                OutlinedTextField(base,{base=it.take(100)},label={Text(if(provider==SceneProvider.NATIVE_MATTER)"Referência" else "Endereço (https)")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!busy, shape = MMBRControlShape)
                OutlinedTextField(resource,{resource=it.take(100)},label={Text("Nome do aparelho")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!busy, shape = MMBRControlShape)
                PictureGrid(listOf(true,false)){turn->
                    val tv=provider in TV_SCENES||resource.startsWith("media_player.")
                    PictureCard(if(tv)if(turn)"Ligar" else "Desligar" else if(turn)"Acender" else "Apagar",{on=turn},!busy,highlighted=on==turn,chosen=on==turn){HomePicture(if(tv)if(turn)HomeDrawing.TV else HomeDrawing.TV_OFF else if(turn)HomeDrawing.LAMP else HomeDrawing.LAMP_OFF,Modifier.size(72.dp))}
                }
                OutlinedButton(enabled=!busy&&steps.size<6&&resource.isNotBlank(),onClick={val item=ResidentialStep(resource.trim(),on);if(steps.none{it.resource==item.resource}){steps=steps+item;resource=""}else status="Este aparelho já está na cena."},modifier=wide, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Juntar à cena")}
                steps.forEach { item -> Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    SceneStepsPicture(listOf(item),44);Text(HomeSentences.deviceName(item.resource).replaceFirstChar{it.uppercase()},Modifier.weight(1f).padding(start=8.dp))
                    TextButton(enabled=!busy,onClick={steps=steps.filterNot{it==item}},modifier=Modifier.heightIn(min=48.dp).semantics{contentDescription="Tirar "+HomeSentences.deviceName(item.resource)}){Text("Tirar")}
                }}
                if(steps.isNotEmpty()&&!devicesReady)MagicGuidance("Confira o endereço e os nomes.",details="O endereço precisa começar com https:// e ser da rede da casa, por exemplo https://192.168.1.8:8123. Os nomes precisam combinar com o tipo escolhido no primeiro passo.")
            }
            3->{
                AccessibleSectionTitle("Em que horário pode?",large=false)
                ClockChooser("Começa",from,!busy){from=it}
                ClockChooser("Termina",until,!busy){until=it}
                AdultTools("Fuso horário"){OutlinedTextField(zone,{zone=it.take(80)},label={Text("Fuso horário IANA")},enabled=!busy,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)}
            }
            4->{
                AccessibleSectionTitle("Qual feitiço?",large=false)
                MagicGuidance("Escolha um feitiço, se quiser.",details="O feitiço prepara a cena. Um adulto sempre confirma antes de qualquer aparelho mudar. Um feitiço criado por você só funciona com o gesto da varinha.")
                PictureCard("Sem feitiço",{spellId=null},!busy,highlighted=spellId==null,chosen=spellId==null){}
                // Only the spells that this scene accepts: another one would be refused when saving.
                val shutsTv=ResidentialScene("Cena",provider,base,steps.toList(),SceneWindow(0,1439,"UTC")).requiresTvShutdownConfirmation()
                val fitting=SceneSpellPolicy.supported.filter(::spellFits).sorted()
                if(fitting.isEmpty())MagicGuidance("Nenhum feitiço combina com esta cena. Tudo bem: ela funciona pelo botão Usar esta cena.",details="Um feitiço acende luzes, apaga luzes ou liga a televisão. Uma cena que mistura essas ações, ou que desliga uma televisão, só acontece pelo botão, com a confirmação de um adulto.")
                PictureGrid(fitting) { id ->
                    SpellCard(id,!busy,spellId==id){spellId=id}
                }
                MMBROptionGrid(PersonalResidentialAssociation.eligible(true,profile,personalRows).orEmpty().toList().takeUnless{shutsTv}.orEmpty()) { spell ->
                    val reference=PersonalResidentialAssociation.reference(spell)!!
                    FilterChip(selected=spellId==reference,enabled=!busy,onClick={spellId=reference},label={Text("Meu feitiço: "+spell.name)}, shape = MMBRControlShape, colors = mmbrChoiceColors())
                }
                if(PersonalResidentialAssociation.isReference(spellId)&&personalRows?.none{PersonalResidentialAssociation.reference(it)==spellId}!=false)
                    MagicGuidance("Escolha o feitiço de novo antes de salvar.",details="Associação pessoal indisponível ou alterada. Remova ou escolha novamente antes de salvar.")
            }
            else->{
                AccessibleSectionTitle("Sua cena",large=false)
                Box(Modifier.fillMaxWidth(),Alignment.Center){SceneStepsPicture(steps,56)}
                StoryText(HomeSentences.scene(steps,sceneSpellName(spellId,personalRows),from,until))
                OutlinedTextField(name,{name=it.take(40)},label={Text("Nome da cena")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!busy, shape = MMBRControlShape)
                if(editorSettings?.compatible()!=true)MagicGuidance("Não dá para mudar a cena agora.",details="Preferências do editor indisponíveis; alterações bloqueadas.")
                Button(enabled = !busy && saved != null && editorSettings?.compatible()==true, onClick = {
                    val scene = definition()
                    if (scene == null) { status = "Falta alguma coisa: confira o nome, o endereço e os aparelhos."; return@Button }
                    val rows = (saved.orEmpty().filterNot { it == editing } + scene).sortedBy { it.name }
                    if (!ResidentialDefinitions.permitsEdit(saved.orEmpty(),rows,profile)) {
                        val others = saved.orEmpty().filterNot { it == editing }
                        status = when {
                            rows.size > 20 -> "Já existem 20 cenas. Apague uma para guardar outra."
                            others.any { it.name == scene.name } -> "Já existe uma cena com este nome. Escolha outro nome."
                            scene.spellId != null && others.any { it.spellId == scene.spellId } -> "Este feitiço já está em outra cena. Escolha outro feitiço."
                            else -> "Já existe uma cena com este nome ou feitiço."
                        }
                        return@Button
                    }
                    save(rows, "Cena guardada! Se havia um horário marcado, ele foi cancelado.")
                },modifier=wide, shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Guardar a cena") }
                MMBRSectionCard("Usar agora"){
                    if(provider!=SceneProvider.NATIVE_MATTER)SecretField(tokenText,"Chave da casa (não fica guardada)",2048,!busy)
                    if(provider==SceneProvider.HUE)OutlinedTextField(fingerprint,{fingerprint=it.take(64)},label={Text("SHA-256 certificado conferido")},modifier=Modifier.fillMaxWidth(),enabled=!busy, shape = MMBRControlShape)
                    if(PersonalResidentialAssociation.isReference(spellId))MagicGuidance("Esta cena só acontece com o gesto da varinha.")
                    Button(enabled=!busy&&!PersonalResidentialAssociation.isReference(spellId),onClick={tvShutdownConfirmed=false;pending=definition();if(pending==null)status="Falta alguma coisa: confira o nome, o endereço e os aparelhos."},modifier=wide, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Usar esta cena")}
                }
                editing?.takeIf{it in saved.orEmpty()}?.let{old->TextButton(enabled = !busy && editorSettings?.compatible()==true, onClick = { removing = old },modifier=Modifier.heightIn(min=48.dp)) { Text("Apagar esta cena") }}
            }
        }
    }
    androidx.activity.compose.BackHandler(page>0){if(!busy){if(page>1)page-- else{onStopAll();pending=null;page=0}}}
    removing?.let{old->MagicConfirmDialog(onDismissRequest={removing=null},title={Text("Tem certeza?")},
        text={Text("A cena "+old.name+" será apagada e não dá para desfazer.")},
        confirmButton={TextButton(onClick={removing=null;save(saved.orEmpty().filterNot{it==old},"Cena apagada. Se havia um horário marcado, ele foi cancelado.")}){Text("Sim, apagar")}},
        dismissButton={TextButton(onClick={removing=null}){Text("Não")}})}
    if(page>0)TextButton(onClick={onStopAll();pending=null;page=0},modifier=Modifier.heightIn(min=48.dp)){Text("Ver todas as cenas")}
    pending?.let{s->MagicConfirmDialog(onDismissRequest={pending=null},title={Text("Um adulto confirma")},text={Column{
        Text(s.name+" · "+sceneProviderName(s.provider)+" · "+s.base+"\n"+s.steps.joinToString("\n"){it.resource+": "+if(it.on)"ligar" else "desligar"}+"\nJanela: "+clock(s.window.startMinute)+"–"+clock(s.window.endMinute)+" "+s.window.zone)
        MagicGuidance("Vou conferir o aparelho antes de fazer a magia.",details="Capacidade declarada da rota; disponibilidade e estado reais serão verificados antes de qualquer envio.")
        if(s.requiresTvShutdownConfirmation()){
            MagicGuidance("Alguém pode estar vendo a TV. Pergunte antes de desligar.",details="A TV pode estar sendo usada para exibição. O desligamento pode interromper a transmissão.")
            Row{Checkbox(tvShutdownConfirmed,{tvShutdownConfirmed=it});Text("Autorizo expressamente desligar a TV indicada, mesmo se estiver em uso.")}
        }
    }},confirmButton={Button(enabled=!s.requiresTvShutdownConfirmation()||tvShutdownConfirmed,onClick={execute(s)}, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Autorizar uma vez")}},dismissButton={TextButton(onClick={pending=null}){Text("Cancelar")}})}
    if(busy)OutlinedButton(onClick={onStopAll();status="Cancelado. Um pedido já enviado ainda pode acontecer."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Parar a cena")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy)
}

private const val SCENE_PAGES=5
private val TV_SCENES=setOf(SceneProvider.SAMSUNG_HA,SceneProvider.LG_WEBOS_HA,SceneProvider.ANDROID_TV_HA)

internal fun sceneProviderName(p:SceneProvider)=when(p){SceneProvider.HA->"Home Assistant";SceneProvider.MATTER_HA->"Matter pelo Home Assistant";SceneProvider.INDEPENDENT_MATTER->"Controlador Matter";SceneProvider.NATIVE_MATTER->"Matter neste celular";SceneProvider.HUE->"Philips Hue";SceneProvider.SAMSUNG_HA->"TV Samsung";SceneProvider.LG_WEBOS_HA->"TV LG";SceneProvider.ANDROID_TV_HA->"TV com Google"}
private fun sceneProviderDrawing(p:SceneProvider)=when(p){SceneProvider.HA->HomeDrawing.HUB;SceneProvider.MATTER_HA,SceneProvider.NATIVE_MATTER->HomeDrawing.NEW_LAMP;SceneProvider.INDEPENDENT_MATTER->HomeDrawing.CONTROL;SceneProvider.HUE->HomeDrawing.BRIDGE;else->HomeDrawing.TV}
private fun sceneSpellName(id:String?,personal:List<PersonalSpell>?)=id?.let{spell->SpellBook.byId(spell)?.name?:personal?.firstOrNull{PersonalResidentialAssociation.reference(it)==spell}?.name}

/** What the scene does, drawn: each lamp or television as it will be. */
@Composable internal fun SceneStepsPicture(steps:List<ResidentialStep>,size:Int=60){
    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
        steps.take(if(size<60)6 else 2).forEach{step->val tv=step.resource.startsWith("media_player.")
            HomePicture(if(tv)if(step.on)HomeDrawing.TV else HomeDrawing.TV_OFF else if(step.on)HomeDrawing.LAMP else HomeDrawing.LAMP_OFF,Modifier.size(size.dp))}
    }
}

/** Out of the 15 seconds the question lives, how long the film of the spell may use. */
private const val FILM_BEFORE_QUESTION_MS=8_000L

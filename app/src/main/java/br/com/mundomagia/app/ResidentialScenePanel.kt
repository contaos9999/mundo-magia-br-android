package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
@Composable internal fun ResidentialScenePanel(vault:ParentPinVault,authority:ProtectedSessionAuthority,stopEpoch:Int,onStopAll:()->Unit,
    physicalLab:CasterLab?=null,physicalBinding:WandBinding?=null){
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
    var token by remember(profile){mutableStateOf("")};var pin by remember(profile){mutableStateOf("")};var fingerprint by remember(profile){mutableStateOf("")}
    var spellId by remember(profile){mutableStateOf<String?>(null)}
    var tvShutdownConfirmed by remember(profile){mutableStateOf(false)}
    var pendingOrigin by remember(profile){mutableStateOf<PhysicalGestureIntent?>(null)}
    var pending by remember(profile){mutableStateOf<ResidentialScene?>(null)};var busy by remember{mutableStateOf(false)};val statusNotice=remember{NoticeState("Nenhuma execução.")};var status by statusNotice
    LaunchedEffect(stopEpoch){pending=null;pendingOrigin=null;tvShutdownConfirmed=false;token="";pin=""}
    fun minutes(s:String):Int {require(s.matches(Regex("[0-9]{2}:[0-9]{2}")));val p=s.split(":");val a=p[0].toInt();val b=p[1].toInt();require(a in 0..23&&b in 0..59);return a*60+b}
    fun clock(n:Int)="%02d:%02d".format(n/60,n%60)
    fun definition()=runCatching{
        val old=editing
        val next=ResidentialScene(name.trim(),provider,base.trim().removeSuffix("/"),steps.toList(),SceneWindow(minutes(from),minutes(until),zone),spellId,
            old?.definitionId?:draftId,if(old?.identified()==true)old.revision else 1,profile)
        val versioned=if(old?.identified()==true&&old!=next)next.copy(revision=Math.addExact(old.revision,1))else next
        versioned.also{require(ResidentialSceneEditorPolicy.admits(it)&&it.ownedBy(profile)&&matchesPersonal(it,personalRows))}
    }.getOrNull()
    fun save(rows: List<ResidentialScene>, completion: String) {
        val original = saved ?: return
        if(!ResidentialSceneEditorPolicy.settingsCompatible(editorSettings)){status="Preferências do editor indisponíveis ou incompatíveis.";return}
        val pass = pin.toCharArray()
        pin = ""
        busy = true
        onStopAll()
        val expected=authority.generation()
        val bound=sceneEditTarget(original,rows)
        scope.launch {
            var grant:ProtectedSessionAuthority.Grant?=null
            try {
                val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                val issued=authority.issue(expected,ProtectedScope.SCENE_EDIT,bound,verified,true)
                grant=issued
                val security=authority.securityContext()
                val stored = withContext(Dispatchers.IO) {
                    // Re-read the versioned producer immediately before persistence.
                    val currentSettings=LocalPreferencesStore(context).readSceneEditorSettings()
                    ResidentialSceneEditorPolicy.settingsCompatible(currentSettings)&&
                        rows.filterNot{it in original}.all(ResidentialSceneEditorPolicy::admits)&&
                        currentPersonal().let{live->rows.filterNot{it in original}.all{matchesPersonal(it,live)}}&&
                        LightingScheduleVault(context).replaceSceneDefinitionsAuthorized(original,rows,authority,issued,security)
                }
                if (stored) {
                    saved = rows
                    val retained=rows.singleOrNull{it.definitionId==draftId}
                    if(editing!=null&&retained==null){draftId=java.util.UUID.randomUUID().toString();name="";steps=emptyList();spellId=null}
                    editing = retained
                    status = completion
                } else status = "Alteração recusada. Confira o PIN e a definição atual."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status = "Alteração não confirmada."
            } finally {
                authority.revoke(grant)
                pass.fill('\u0000')
                busy = false
            }
        }
    }
    fun execute(s:ResidentialScene,intent:PhysicalGestureIntent?=null){
        if((physicalLab==null)!=(intent==null))return
        if(!s.ownedBy(authority.securityContext().profileId)){status="Cena de outro perfil.";return}
        val originalDefinition=editing
        if(intent==null&&(definition()!=s||(originalDefinition!=null&&originalDefinition !in loadSaved().orEmpty()))){
            status="Definição alterada; revise novamente.";pending=null;return
        }
        if(intent==null&&PersonalResidentialAssociation.isReference(s.spellId)){status="Cena pessoal exige gesto físico.";return}
        if(intent!=null&&(physicalBinding==null||!PersonalResidentialAssociation.matchesIntent(s,intent,true,personalRows)))return
        val shutdownApproved=tvShutdownConfirmed
        if(s.requiresTvShutdownConfirmation()&&!shutdownApproved){status="Desligamento de TV exige confirmação específica do responsável.";return}
        val native=s.provider==SceneProvider.NATIVE_MATTER
        if(native&&!NativeMatterSceneBridge.available()){
            status="SDK Matter embarcado indisponível nesta versão; nenhuma ação enviada."
            return
        }
        if (s.provider == SceneProvider.INDEPENDENT_MATTER && !PrivateRoomClient.validSecret(token)) {
            status = "Confira a chave do controlador Matter e autorize a cena."
            return
        }
        if(!vault.enrolled()||!PinRules.valid(pin.toCharArray())||(!native&&(token.isBlank()||token.any{it.isWhitespace()||it.isISOControl()}))||(s.provider==SceneProvider.HUE&&!fingerprint.matches(Regex("[0-9a-fA-F]{64}")))){status="PIN, credencial ou certificado inválido.";return}
        val secret=if(native)CharArray(0) else token.toCharArray();val pass=pin.toCharArray();val cert=if(native)"" else fingerprint;val started=SystemClock.elapsedRealtime()
        val access = ProtectedScope.RESIDENTIAL_SCENE
        val boundTarget = residentialExecutionTarget(s,false,cert)
        pending=null;pendingOrigin=null;tvShutdownConfirmed=false;token="";pin="";busy=true;if(intent==null)onStopAll()
        val generation = authority.generation()
        scope.launch {
            var grant: ProtectedSessionAuthority.Grant? = null
            try {
                val verified = withContext(Dispatchers.IO) { vault.verify(pass) }
                val authorized = if(intent==null){
                    if(originalDefinition!=null&&originalDefinition !in loadSaved().orEmpty())null
                    else if(!s.ownedBy(authority.securityContext().profileId))null
                    else authority.issue(generation,access,boundTarget,verified,explicit=true)
                }
                else {
                    val lab=checkNotNull(physicalLab)
                    val binding=checkNotNull(physicalBinding)
                    val address=lab.wandAddress()
                    // Re-read both durable associations after PIN verification.
                    val bindingStillCurrent=address!=null&&runCatching{WandBindingVault(context).read(address)==binding}.getOrDefault(false)
                    val livePersonal=if(intent.personalSpell!=null)withContext(Dispatchers.IO){currentPersonal()} else null
                    val sceneStillCurrent=sceneFor(intent,livePersonal)==s
                    if(bindingStillCurrent&&sceneStillCurrent)lab.authorizeScene(intent,binding,s,cert,verified,livePersonal)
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
                    ResidentialGrant(s,started).executeDelivered(ResidentialAdapterDelivery.forScene(s,port),verified,true,SystemClock::elapsedRealtime,System::currentTimeMillis,authority,authorized,false,cert,securityContext,shutdownApproved,permitted)
                }
                if(stillAuthorized())status=ResidentialSceneSummary.format(report,s.steps.size)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (authority.generation() == generation) status = "Cena não confirmada; confira estados reais."
            } finally {
                if(intent!=null){
                    physicalLab?.discardSceneIntent(intent)
                    grant?.let{physicalLab?.finishScene(it)}
                }else authority.revoke(grant)
                secret.fill('\u0000')
                pass.fill('\u0000')
                busy = false
            }
        }
    }
    if(physicalLab!=null){
        val intent=physicalLab.pendingSceneIntent
        LaunchedEffect(intent){
            pending=null;pendingOrigin=null;token="";pin="";fingerprint=""
            if(intent!=null){
                delay((PhysicalGestureIntent.CONFIRM_MS-(SystemClock.elapsedRealtime()-intent.issuedAt)).coerceAtLeast(0))
                physicalLab.discardSceneIntent(intent)
            }
        }
        DisposableEffect(physicalLab){onDispose{physicalLab.cancelSceneHandoff()}}
        AccessibleSectionTitle("Cena residencial por gesto — experimental")
        MagicGuidance("Faça o feitiço e chame um adulto para confirmar em até 15 segundos.",details="Somente cena previamente salva, gesto físico identificado, PIN e confirmação do destino em até 15 segundos. Reconhecimento físico experimental; nenhuma ação automática.")
        LaunchedEffect(personalRows,intent){
            if(intent?.personalSpell!=null&&personalRows!=null&&sceneFor(intent,personalRows)==null)physicalLab.discardSceneIntent(intent)
        }
        if(intent!=null&&!busy){
            val scene=sceneFor(intent,personalRows)
            if(scene==null||(scene.provider==SceneProvider.NATIVE_MATTER&&!NativeMatterSceneBridge.available())){
                MagicGuidance("Ainda não há uma cena pronta.",details="Não há cena elegível ou o SDK Matter não está disponível neste APK.")
            }else{
                Text(scene.name+" · "+scene.base)
                scene.steps.forEach{Text(it.resource+" — "+if(it.on)"ligar" else "desligar")}
                if(scene.provider!=SceneProvider.NATIVE_MATTER)OutlinedTextField(token,{token=it.take(2048)},label={Text("Credencial temporária")},visualTransformation=PasswordVisualTransformation(), shape = MMBRControlShape)
                else Text("Fabric e nó pareado; nenhuma credencial externa ou fallback.")
                if(scene.provider==SceneProvider.HUE)OutlinedTextField(fingerprint,{fingerprint=it.take(64)},label={Text("SHA-256 certificado conferido")}, shape = MMBRControlShape)
                OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},visualTransformation=PasswordVisualTransformation(), shape = MMBRControlShape)
                Button(enabled=pin.length==6&&(scene.provider==SceneProvider.NATIVE_MATTER||token.isNotBlank()),onClick={pending=scene;pendingOrigin=intent}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Revisar destino do gesto")}
                pending?.takeIf{pendingOrigin===intent}?.let{s->MagicConfirmDialog(onDismissRequest={pending=null;pendingOrigin=null;physicalLab.discardSceneIntent(intent)},title={Text("Confirmar cena uma vez")},
                    text={Column{Text(s.name+" · "+s.base);Text(s.steps.joinToString("\\n"){it.resource+" — "+if(it.on)"ligar" else "desligar"});Text("Ação real; confirme os dispositivos próprios.")}},
                    confirmButton={Button(enabled=pendingOrigin===intent,onClick={execute(s,intent)}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Autorizar uma vez")}},
                    dismissButton={TextButton(onClick={pending=null;pendingOrigin=null;physicalLab.discardSceneIntent(intent)}){Text("Cancelar")}})}
            }
        }
        if(intent!=null||busy)OutlinedButton(onClick={physicalLab.cancelSceneHandoff();status="Cancelado; confira efeitos em trânsito."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Cancelar intenção gestual")}
        NoticeText(status,revision=statusNotice.revision,persistent=busy)
        return
    }
    AccessibleSectionTitle("Cenas residenciais reais — experimental",large=true)
    MagicGuidance("Monte uma cena para a sua casa. Um adulto confirma sempre que ela for usada.",details="Definições persistem sem segredos. Até seis ações, apenas equipamentos próprios não críticos. A janela é uma autorização de horário, não uma promessa de execução em segundo plano. Cada execução exige PIN e confirmação; sem repetição ou restauração automática.")
    MMBROptionGrid((SceneProvider.entries.filter{it!=SceneProvider.NATIVE_MATTER||NativeMatterSceneBridge.available()}).toList()) { p ->
        FilterChip(selected=p==provider,enabled=!busy,onClick={provider=p;steps=emptyList();spellId=null;base="";resource="";token=""},label={Text(when(p){SceneProvider.HA->"Home Assistant";SceneProvider.MATTER_HA->"Matter via HA";SceneProvider.INDEPENDENT_MATTER->"Matter independente";SceneProvider.NATIVE_MATTER->"Matter direto no Android";SceneProvider.HUE->"Hue direto";SceneProvider.SAMSUNG_HA->"Samsung TV via HA";SceneProvider.LG_WEBOS_HA->"LG webOS via HA";SceneProvider.ANDROID_TV_HA->"Android TV Remote via HA"})}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    MMBRSectionCard("Definição e ações da cena") {
    OutlinedTextField(name,{name=it.take(40)},label={Text("Nome")},enabled=!busy, shape = MMBRControlShape)
    OutlinedTextField(base,{base=it.take(100)},label={Text(when(provider){SceneProvider.NATIVE_MATTER->"Referência da fabric local (matter-fabric:...)";SceneProvider.INDEPENDENT_MATTER->"Origem HTTPS do controlador";else->"HTTPS IP privado"})},enabled=!busy, shape = MMBRControlShape)
    OutlinedTextField(resource,{resource=it.take(100)},label={Text(when(provider){SceneProvider.NATIVE_MATTER->"Nó/endpoint da luz (ex.: 123/1)";SceneProvider.INDEPENDENT_MATTER->"ID autorizado da luz";else->"Entidade ou UUID da luz"})},enabled=!busy, shape = MMBRControlShape)
    Row{Checkbox(checked=on,onCheckedChange={on=it},enabled=!busy);Text(if(on)"Ligar" else "Desligar")}
    OutlinedButton(enabled=!busy&&steps.size<6,onClick={val item=ResidentialStep(resource.trim(),on);if(item.resource.isNotEmpty()&&steps.none{it.resource==item.resource}){steps=steps+item;resource=""}}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Adicionar ação")}
    }
    MMBROptionGrid(steps.toList()) { item -> androidx.compose.foundation.layout.Column{Text(item.resource+" — "+if(item.on)"ligar" else "desligar");TextButton(enabled=!busy,onClick={steps=steps.filterNot{it==item}}){Text("Remover")}}}
    MMBRSectionCard("Janela de autorização") {
    OutlinedTextField(from,{from=it.take(5)},label={Text("Início HH:mm")},enabled=!busy, shape = MMBRControlShape)
    OutlinedTextField(until,{until=it.take(5)},label={Text("Fim HH:mm")},enabled=!busy, shape = MMBRControlShape)
    OutlinedTextField(zone,{zone=it.take(80)},label={Text("Fuso horário IANA")},enabled=!busy, shape = MMBRControlShape)
    }
    run {
        Text("Feitiço associado")
        FilterChip(selected = spellId == null, enabled = !busy, onClick = { spellId = null }, label = { Text("Sem feitiço") }, shape = MMBRControlShape, colors = MMBRChoiceColors())
        MMBROptionGrid(SceneSpellPolicy.supported.filter{provider !in setOf(SceneProvider.INDEPENDENT_MATTER,SceneProvider.NATIVE_MATTER)||it in setOf("lumos","nox")}.sorted()) { id ->
            FilterChip(selected = spellId == id, enabled = !busy, onClick = { spellId = id },
                label = { Text(SpellBook.byId(id)!!.name) }, shape = MMBRControlShape, colors = MMBRChoiceColors())
        }
    }
    MagicGuidance("Escolha um feitiço seu para esta cena, se quiser.",details="Associação pessoal opcional: selecione expressamente um feitiço deste perfil e salve com PIN. Sem seleção, não há atuação residencial pessoal.")
    MMBROptionGrid(PersonalResidentialAssociation.eligible(true,profile,personalRows).orEmpty().toList()) { spell ->
        val reference=PersonalResidentialAssociation.reference(spell)!!
        FilterChip(selected=spellId==reference,enabled=!busy,onClick={spellId=reference},label={Text("Pessoal: "+spell.name)}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    if(PersonalResidentialAssociation.isReference(spellId)&&personalRows?.none{PersonalResidentialAssociation.reference(it)==spellId}!=false)
        MagicGuidance("Escolha o feitiço de novo antes de salvar.",details="Associação pessoal indisponível ou alterada. Remova ou escolha novamente antes de salvar.")
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},visualTransformation=PasswordVisualTransformation(),enabled=!busy, shape = MMBRControlShape)
    if(editorSettings?.compatible()!=true)MagicGuidance("Não dá para mudar a cena agora.",details="Preferências do editor indisponíveis; alterações bloqueadas.")
    Button(enabled = !busy && saved != null && editorSettings?.compatible()==true && pin.length == 6, onClick = {
        val scene = definition()
        if (scene == null) { status = "Definição ou associação inválida."; return@Button }
        val rows = (saved.orEmpty().filterNot { it == editing } + scene).sortedBy { it.name }
        if (!ResidentialDefinitions.permitsEdit(saved.orEmpty(),rows,profile)) { status = "Nome, feitiço, perfil ou revisão em conflito."; return@Button }
        save(rows, "Definição salva e programação anterior revogada.")
    }, shape = MMBRControlShape, colors = MMBRPrimaryColors()) { Text("Salvar definição com PIN") }
    if(saved==null)MagicGuidance("Não consegui abrir as cenas. Elas continuam guardadas.",details="Definições incompatíveis; dados preservados, edição bloqueada.")
    OutlinedButton(enabled=!busy,onClick={
        onStopAll();editing=null;draftId=java.util.UUID.randomUUID().toString();name="";base="";resource="";steps=emptyList();spellId=null;status="Nova definição."
    }, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Nova cena")}
    MMBROptionGrid(saved.orEmpty().filter{it.ownedBy(profile)}) { s ->
        OutlinedButton(enabled=!busy,onClick={onStopAll();editing=s;draftId=s.definitionId?:java.util.UUID.randomUUID().toString();name=s.name;base=s.base;provider=s.provider;steps=s.steps;from=clock(s.window.startMinute);until=clock(s.window.endMinute);zone=s.window.zone;spellId=s.spellId;status="Carregada; nenhuma ação enviada."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text(s.name)}
        TextButton(enabled = !busy && editorSettings?.compatible()==true && pin.length == 6, onClick = {
            save(saved.orEmpty().filterNot { it == s }, "Cena excluída e programação anterior revogada.")
        }) { Text("Excluir com PIN") }
    }
    if(provider!=SceneProvider.NATIVE_MATTER)OutlinedTextField(token,{token=it.take(2048)},label={Text("Credencial temporária")},visualTransformation=PasswordVisualTransformation(),enabled=!busy, shape = MMBRControlShape)
    else Text("Use a referência exibida ao preparar a fabric local e um nó pareado. Sem senha externa, sem agendamento e sem fallback automático.")
    if(provider==SceneProvider.HUE)OutlinedTextField(fingerprint,{fingerprint=it.take(64)},label={Text("SHA-256 certificado conferido")},enabled=!busy, shape = MMBRControlShape)
    Button(enabled=!busy&&!PersonalResidentialAssociation.isReference(spellId),onClick={tvShutdownConfirmed=false;pending=definition();if(pending==null)status="Cena inválida."}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Revisar execução manual")}
    pending?.let{s->MagicConfirmDialog(onDismissRequest={pending=null},title={Text("Confirmar ação residencial")},text={Column{
        Text(s.name+" · "+s.provider.name+" · "+s.base+"\n"+s.steps.joinToString("\n"){it.resource+" — "+if(it.on)"ligar" else "desligar"}+"\nJanela: "+clock(s.window.startMinute)+"–"+clock(s.window.endMinute)+" "+s.window.zone)
        MagicGuidance("Vou conferir o aparelho antes de fazer a magia.",details="Capacidade declarada da rota; disponibilidade e estado reais serão verificados antes de qualquer envio.")
        if(s.requiresTvShutdownConfirmation()){
            MagicGuidance("Alguém pode estar vendo a TV. Pergunte antes de desligar.",details="A TV pode estar sendo usada para exibição. O desligamento pode interromper a transmissão.")
            Row{Checkbox(tvShutdownConfirmed,{tvShutdownConfirmed=it});Text("Autorizo expressamente desligar a TV indicada, mesmo se estiver em uso.")}
        }
    }},confirmButton={Button(enabled=!s.requiresTvShutdownConfirmation()||tvShutdownConfirmed,onClick={execute(s)}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Autorizar uma vez")}},dismissButton={TextButton(onClick={pending=null}){Text("Cancelar")}})}
    OutlinedButton(onClick={onStopAll();status="Cancelado; ação em trânsito pode ter efeito."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Cancelar cena")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy)
}

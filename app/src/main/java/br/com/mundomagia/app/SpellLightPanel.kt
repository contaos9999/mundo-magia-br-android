package br.com.mundomagia.app
import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*
import br.com.mundomagia.domain.*
import java.util.UUID

@Composable fun SpellLightPanel(vault:ParentPinVault,speech:LocalSpeechLab,authority:ProtectedSessionAuthority,stopEpoch:Int,onStopAll:()->Unit){
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    var provider by remember{mutableStateOf(LightProvider.HOME_ASSISTANT)}
    var url by remember{mutableStateOf("")};var resource by remember{mutableStateOf("")}
    var token by remember{mutableStateOf("")};var fingerprint by remember{mutableStateOf("")};var pin by remember{mutableStateOf("")}
    var expected by remember{mutableStateOf(LightOperation.ON)}
    var busy by remember{mutableStateOf(false)};var ask by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("Desarmado.")}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){status=if(it)"Permissão concedida. Arme novamente." else "Microfone recusado."}
    LaunchedEffect(stopEpoch){ask=false;token="";pin=""}
    fun arm(){
        val target=LightTarget.parse(provider,url,resource)?:run{status="Endereço ou recurso inválido.";return}
        if(!vault.enrolled()||!PinRules.valid(pin.toCharArray())||token.isBlank()||token.any{it.isWhitespace()||it.isISOControl()}||(provider==LightProvider.PHILIPS_HUE&&!fingerprint.matches(Regex("[0-9a-fA-F]{64}")))){status="Confira PIN, token e certificado.";return}
        if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){ask=false;permission.launch(Manifest.permission.RECORD_AUDIO);return}
        val secret=token.toCharArray();val pass=pin.toCharArray();val cert=fingerprint;val op=expected
        val access = ProtectedScope.VOICE_LIGHT
        val boundTarget = protectedActionTarget(target.provider.name, target.base, target.resource, op.name, cert.lowercase())
        ask=false;token="";pin="";busy=true;onStopAll()
        val generation = authority.generation()
        scope.launch {
            var grant: ProtectedSessionAuthority.Grant? = null
            try {
                val verified = withContext(Dispatchers.IO) { vault.verify(pass) }
                val authorized = authority.issue(generation, access, boundTarget, verified, explicit = true)
                grant = authorized
                if (authorized == null) {
                    if (authority.generation() == generation) status = "Autorização recusada."
                    return@launch
                }
                val permitted = { authority.allows(authorized, access, boundTarget) }
                val armed=ArmedLightSession(target,SystemClock.elapsedRealtime(),op)
                var event:VoiceLightEvent?=null
                speech.listen { spell,confidence->event=VoiceLightEvent(UUID.randomUUID().toString(),spell.id,confidence.toDouble(),Source.REAL,SystemClock.elapsedRealtime()) }
                status="Sessão única armada. Diga "+if(op==LightOperation.ON)"Lumos." else "Nox."
                val start=SystemClock.elapsedRealtime()
                while(permitted()&&speech.listening&&SystemClock.elapsedRealtime()-start<12000)delay(50)
                val e=event
                val accepted=e?.let{armed.consume(it,SystemClock.elapsedRealtime(),verified,permitted())}
                if (accepted == null || !authority.beginOnce(authorized,access,boundTarget)) {
                    armed.revoke()
                    if (authority.generation() == generation) status = "Nenhum comando autorizado."
                    return@launch
                }
                val gate=HomeRequestGate(authority,authorized,access,boundTarget)
                val adapter=if(target.provider==LightProvider.PHILIPS_HUE)HueLightAdapter(secret,cert,permitted,gate) else HaLightAdapter(secret,permitted,gate)
                val result=withContext(Dispatchers.IO){
                    if(target.provider==LightProvider.MATTER_VIA_HOME_ASSISTANT&&!MatterRegistry.verify(target,secret,permitted,gate))HomeObservation(HomeResult.BLOCKED,null)
                    else LightDispatch.execute(target,accepted,adapter,permitted)
                }
                if(permitted())status=when(result.result){HomeResult.CONFIRMED->"Estado confirmado: "+result.state;HomeResult.BLOCKED->"Ação bloqueada: autorização ou vínculo Matter não confirmado.";else->"Sem confirmação. Nenhum reenvio."}
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (authority.generation() == generation) status = "Operação não confirmada."
            } finally {
                if (authority.generation() == generation) speech.stop()
                authority.revoke(grant)
                secret.fill('\u0000')
                pass.fill('\u0000')
                busy = false
            }
        }
    }
    AccessibleSectionTitle("Lumos / Nox — luz residencial experimental",large=true)
    Text("Sessão de voz real única, com PIN, destino e ação escolhidos antes de escutar. Nenhum feitiço de treino, jogo ou simulação atua. Matter requer dispositivo já comissionado no Home Assistant.")
    for(v in LightProvider.entries)FilterChip(selected=provider==v,enabled=!busy,onClick={provider=v},label={Text(when(v){LightProvider.HOME_ASSISTANT->"Home Assistant";LightProvider.MATTER_VIA_HOME_ASSISTANT->"Matter via Home Assistant";LightProvider.PHILIPS_HUE->"Philips Hue direto"})})
    OutlinedTextField(value=url,onValueChange={url=it.take(100)},label={Text("HTTPS com IP privado")},enabled=!busy)
    OutlinedTextField(value=resource,onValueChange={resource=it.take(100)},label={Text(if(provider==LightProvider.PHILIPS_HUE)"UUID da luz Hue" else "Entidade light.sala")},enabled=!busy)
    if(provider==LightProvider.PHILIPS_HUE)OutlinedTextField(value=fingerprint,onValueChange={fingerprint=it.filter{c->c.isDigit()||c.lowercaseChar() in 'a'..'f'}.take(64)},label={Text("SHA-256 do certificado verificado fora do app")},enabled=!busy)
    OutlinedTextField(value=token,onValueChange={token=it.take(2048)},label={Text("Token / chave de aplicação, não salvo")},visualTransformation=PasswordVisualTransformation(),enabled=!busy)
    OutlinedTextField(value=pin,onValueChange={pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},visualTransformation=PasswordVisualTransformation(),enabled=!busy)
    FilterChip(selected=expected==LightOperation.ON,enabled=!busy,onClick={expected=LightOperation.ON},label={Text("Lumos: ligar")})
    FilterChip(selected=expected==LightOperation.OFF,enabled=!busy,onClick={expected=LightOperation.OFF},label={Text("Nox: desligar")})
    Button(enabled=!busy,onClick={ask=true}){Text("Armar uma ação por voz")}
    if(ask)AlertDialog(onDismissRequest={ask=false},title={Text("Autorizar ação física única")},text={Text("Você autoriza "+(if(expected==LightOperation.ON)"ligar " else "desligar ")+resource+" mediante a palavra selecionada? Use apenas iluminação não crítica, em ambiente seguro.")},confirmButton={Button(onClick={arm()}){Text("Autorizar e ouvir")}},dismissButton={TextButton(onClick={ask=false}){Text("Cancelar")}})
    OutlinedButton(onClick={onStopAll();status="Sessão cancelada; comando já enviado pode ter efeito."}){Text("Desarmar")}
    Text(status)
}

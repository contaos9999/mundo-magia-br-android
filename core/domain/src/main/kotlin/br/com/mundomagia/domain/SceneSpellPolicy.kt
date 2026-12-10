package br.com.mundomagia.domain

/** Only a saved scene can be armed; a word never resolves to an arbitrary device or operation. */
object SceneSpellPolicy {
    val supported: Set<String> get()=CanonicalSpellPolicy.residentialIds
    fun allowed(scene:ResidentialScene,spell:String):Boolean {
        val localLight=scene.provider in setOf(SceneProvider.INDEPENDENT_MATTER,SceneProvider.NATIVE_MATTER,SceneProvider.HUE)
        val light=localLight||scene.steps.all{it.resource.startsWith("light.")}
        val tv=!localLight&&scene.steps.all{it.resource.startsWith("media_player.")}
        return when(CanonicalSpellPolicy.find(spell)?.residentialAction){
            CanonicalResidentialAction.LIGHT_ON->light&&scene.steps.all{it.on}
            CanonicalResidentialAction.LIGHT_OFF->light&&scene.steps.none{it.on}
            CanonicalResidentialAction.TV_ON->tv&&scene.steps.all{it.on}
            else->false
        }
    }
}
class ArmedSceneSpell(private val scene:ResidentialScene,private val start:Long) {
    private var consumed=false
    @Synchronized fun revoke(){consumed=true}
    @Synchronized fun accept(event:VoiceLightEvent,now:Long,wall:Long,authorized:Boolean,active:Boolean):Boolean {
        if(consumed||!authorized||!active||!scene.valid()||scene.spellId==null||!SceneSpellPolicy.allowed(scene,scene.spellId)||event.spellId!=scene.spellId||
            event.source!=Source.REAL||event.id.isBlank()||event.confidence !in .95..1.0||
            now<start||now-start>=15000||event.issuedAt !in start..now||now-event.issuedAt>1500||!scene.window.permits(wall))return false
        consumed=true
        return true
    }
}

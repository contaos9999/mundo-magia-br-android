package br.com.mundomagia.domain

/** Versioned opt-in reference, not a credential or authorization. */
object PersonalResidentialAssociation {
    private val pattern=Regex("personal-v1:([0-9a-f-]{36}):([0-9a-f]{64})")
    private fun uuid(value:String)=runCatching{java.util.UUID.fromString(value).toString()==value}.getOrDefault(false)
    fun isReference(value:String?)=value?.startsWith("personal-")==true
    fun spellId(value:String?):String?=value?.let{pattern.matchEntire(it)?.groupValues?.get(1)}?.takeIf(::uuid)
    fun reference(spell:PersonalSpell):String? {
        if(!uuid(spell.id)||!uuid(spell.profileId)||!PersonalSpellRules.valid(spell,emptyList()))return null
        val fingerprint=protectedActionTarget("personal-residential-v1",spell.profileId,spell.id,spell.name,spell.first.name,spell.second.name,spell.effect.name)
        return "personal-v1:${spell.id}:$fingerprint"
    }
    fun definitionAllowed(scene:ResidentialScene):Boolean =
        scene.identified()&&scene.ownerProfileId?.let(::uuid)==true&&spellId(scene.spellId)!=null&&!scene.requiresTvShutdownConfirmation()
    fun eligible(enabled:Boolean,profile:String?,provided:List<PersonalSpell>?):List<PersonalSpell>? {
        if(!enabled)return emptyList()
        if(profile==null||provided==null||provided.any{it.profileId!=profile||reference(it)==null}||
            provided.map{it.id}.distinct().size!=provided.size||provided.any{!PersonalSpellRules.valid(it,provided)})return null
        return provided.toList()
    }
    fun matches(scene:ResidentialScene,spell:PersonalSpell,enabled:Boolean,provided:List<PersonalSpell>?):Boolean {
        val current=eligible(enabled,spell.profileId,provided)?:return false
        return definitionAllowed(scene)&&scene.valid()&&scene.ownedBy(spell.profileId)&&scene.spellId==reference(spell)&&
            current.singleOrNull{it.id==spell.id}==spell
    }
    fun matchesIntent(scene:ResidentialScene,intent:PhysicalGestureIntent,enabled:Boolean,provided:List<PersonalSpell>?):Boolean =
        intent.personalSpell?.let{matches(scene,it,enabled,provided)}?:
            (scene.spellId==intent.spellId&&SceneSpellPolicy.allowed(scene,intent.spellId))
}

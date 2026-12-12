package br.com.mundomagia.domain

data class PersonalCatalogueResult(val entries:List<PersonalSpell>,val available:Boolean)
object PersonalCatalogue{
    /** Optional provider, scoped and validated. Failure never leaks another profile or alters canonical catalogue. */
    fun compose(enabled:Boolean,profile:String?,query:String,provided:List<PersonalSpell>?):PersonalCatalogueResult{
        if(!enabled||profile==null)return PersonalCatalogueResult(emptyList(),true)
        val rows=provided?:return PersonalCatalogueResult(emptyList(),false)
        if(rows.any{it.profileId!=profile}||rows.map{it.id}.distinct().size!=rows.size||rows.any{!PersonalSpellRules.validStored(it,rows)})return PersonalCatalogueResult(emptyList(),false)
        val term=ClosedVocabulary.normalize(query.take(80))
        return PersonalCatalogueResult(rows.filter{PersonalSpellRules.valid(it,rows)&&ClosedVocabulary.normalize(it.name).contains(term)}.sortedBy{ClosedVocabulary.normalize(it.name)},true)
    }
}

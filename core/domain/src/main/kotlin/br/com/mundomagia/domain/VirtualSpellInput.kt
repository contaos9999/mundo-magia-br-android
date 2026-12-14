package br.com.mundomagia.domain

/** A one-shot answer for a local game, never an automation event. */
class VirtualSpellInput(private val profile:String,private val step:String,private val options:Set<String>,private val started:Long,private val minimum:Double){
    init{require(profile.isNotBlank()&&step.isNotBlank()&&started>=0&&minimum in .85..1.0&&options.isNotEmpty()&&options.all{SpellBook.byId(it)!=null})}
    private var closed=false
    fun close(){closed=true}
    fun accept(id:String,score:Double,now:Long,currentProfile:String,currentStep:String,active:Boolean):String?{
        if(closed)return null
        close()
        return id.takeIf{active&&currentProfile==profile&&currentStep==step&&now>=started&&now-started<12000&&score in minimum..1.0&&id in options}
    }
}
object AdventureSpellChoices{
    /** Exact canonical label only: branching descriptive choices stay explicit buttons. */
    fun options(node:AdventureNode):Map<String,Int>{
        val choices=node.choices.mapIndexedNotNull{i,c->SpellBook.entries.singleOrNull{it.name==c.label}?.id?.takeIf{CanonicalSpellPolicy.find(it)?.storyEffectAllowed==true}?.let{it to i}}
        return choices.groupBy{it.first}.filterValues{it.size==1}.mapValues{it.value.single().second}
    }
}

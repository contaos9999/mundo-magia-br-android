package br.com.mundomagia.domain

import java.security.MessageDigest
import java.util.Base64

/** Finite, editorial content only. No user text, profile, recordings or recognition results. */
object NarrationContent {
    fun guide(spell:SpellEntry):String=spell.name+". Treino virtual: "+CatalogueGuides.entries.getValue(spell.id).joinToString(", depois "){
        when(it){
            LabGesture.UP->"cima";LabGesture.DOWN->"baixo";LabGesture.RIGHT->"direita";LabGesture.LEFT->"esquerda"
            LabGesture.CIRCLE->"círculo";LabGesture.ZIGZAG->"zigue-zague"
        }
    }
    fun spell(spell:SpellEntry)=spell.name+". "+CanonicalSpellEffects.description(spell.id)
    fun spellPrompt(spell:SpellEntry)=SpeechPrompt("spell:"+spell.id,spell(spell))
    fun guidePrompt(spell:SpellEntry)=SpeechPrompt("guide:"+spell.id,guide(spell))
    fun key(text:String)=MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
    fun texts():Map<String,String>{
        val rows=linkedMapOf<String,String>()
        fun add(id:String,text:String){require(text.length in 1..500&&text.none{it.isISOControl()}&&rows.put(id,text)==null)}
        for(spell in SpellBook.entries){add("spell:"+spell.id,spell(spell));add("guide:"+spell.id,guide(spell))}
        for(lesson in SchoolBook.allLessons){
            val guidance=checkNotNull(SchoolStudyContent.guidance(lesson.id))
            add("school:"+lesson.id+":story",lesson.story.take(500))
            add("school:"+lesson.id+":guide",guidance)
            add("school:"+lesson.id+":question",(lesson.question+". "+lesson.options.joinToString(". ")).take(500))
            add("school:"+lesson.id+":review",(lesson.title+". "+lesson.options[lesson.answer]+". "+guidance).take(500))
        }
        for(story in AdventureBook.stories)for(node in story.nodes)add("adventure:"+story.id+":"+node.id,node.text)
        for(kind in MiniGameKind.entries)for(i in 0..2){
            val game=MiniGame(kind,i)
            val text=if(kind==MiniGameKind.MEMORY)"Memorize: "+game.sequence().map{checkNotNull(SpellBook.byId(it)).name}.joinToString(" · ") else game.question()
            add("game:"+kind.name+":"+i,text)
        }
        for(gesture in LabGesture.entries)add("tutor:"+gesture.name,LocalTutor.guidance(gesture))
        return rows
    }
}
object ExportNarration {
    @JvmStatic fun main(args:Array<String>){
        require(args.size==1)
        val output=java.io.File(args[0])
        output.parentFile?.mkdirs()
        output.writeText(NarrationContent.texts().entries.joinToString("\n",postfix="\n"){(id,text)->
            id+"\t"+NarrationContent.key(text)+"\t"+Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))
        })
    }
}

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
    /**
     * The texts of the four first stories as they were recorded. The stories were rewritten and are read by the voice of the phone;
     * the recordings stay in the inventory because the private package has one clip for each of these rows.
     */
    private val recordedStories=linkedMapOf(
        "adventure:garden-bridge:start" to "Escolha seu caminho na escola imaginária.",
        "adventure:garden-bridge:bridge" to "A ponte de papel está rasgada.",
        "adventure:garden-bridge:garden" to "O jardim precisa de água.",
        "adventure:garden-bridge:finish" to "O caminho foi restaurado. Confirme o escudo imaginário.",
        "adventure:garden-bridge:end" to "Aventura concluída no mundo imaginário.",
        "adventure:garden-bridge:end_alt" to "Aurora celebra a conquista no jardim de papel.",
        "adventure:library:start" to "Aurora ouviu um sussurro atrás de uma estante. Escolha um caminho.",
        "adventure:library:shelf" to "Um livro imaginário está alto demais.",
        "adventure:library:map" to "O mapa indica um objeto oculto.",
        "adventure:library:door" to "Uma porta fictícia bloqueia a sala.",
        "adventure:library:end" to "A biblioteca foi descoberta. Aurora agradece sua ajuda.",
        "adventure:library:end_alt" to "Aurora encontra uma coleção de mapas e ajuda a organizá-la.",
        "adventure:observatory:start" to "O observatório imaginário precisa de luz. Você prefere a escada ou o jardim?",
        "adventure:observatory:stairs" to "A escada está escura.",
        "adventure:observatory:garden" to "Uma poça de papel precisa ser congelada.",
        "adventure:observatory:star" to "Uma estrela de papel rasgou.",
        "adventure:observatory:end" to "O céu de papel voltou a brilhar.",
        "adventure:observatory:end_alt" to "Uma constelação imaginária homenageia a jornada.",
        "adventure:river:start" to "Um rio de papel separa a escola do jardim.",
        "adventure:river:bridge" to "A ponte está partida.",
        "adventure:river:boat" to "A balsa imaginária está distante.",
        "adventure:river:shield" to "Uma chuva de estrelas de papel aproxima-se.",
        "adventure:river:end" to "Você chegou ao jardim, sem acionar nenhum equipamento real.",
        "adventure:river:end_alt" to "Os viajantes agradecem a proteção e compartilham histórias no jardim.")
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
        for((id,text) in recordedStories)add(id,text)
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

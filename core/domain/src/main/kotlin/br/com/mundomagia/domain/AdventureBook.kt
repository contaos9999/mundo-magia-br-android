package br.com.mundomagia.domain

data class AdventureChoice(val label:String,val next:String?,val feedback:String)
data class AdventureNode(val id:String,val text:String,val choices:List<AdventureChoice>,val complete:Boolean=false)
data class AdventureStory(val id:String,val title:String,val start:String,val nodes:List<AdventureNode>){
    init{
        require(nodes.map{it.id}.toSet().size==nodes.size&&nodes.any{it.id==start})
        require(nodes.all{n->(n.complete&&n.choices.isEmpty())||(!n.complete&&n.choices.isNotEmpty()&&n.choices.all{c->c.next==null||nodes.any{it.id==c.next}})})
    }
    fun node(id:String)=nodes.singleOrNull{it.id==id}
}
data class AdventureSave(val version:Int,val story:String,val node:String,val paused:Boolean)
class AdventureRun(val story:AdventureStory,save:AdventureSave?=null){
    init{require(save==null||(save.version==1&&save.story==story.id&&story.node(save.node)!=null))}
    var node=story.node(save?.node?:story.start)!!;private set
    var paused=save?.paused?:false;private set
    fun pause(value:Boolean){paused=value}
    fun choose(index:Int):String{
        if(paused||node.complete)return "Aventura pausada ou concluída."
        val choice=node.choices.getOrNull(index)?:return "Escolha inválida."
        val spell=SpellBook.entries.singleOrNull{it.name==choice.label}
        if(spell!=null&&CanonicalSpellPolicy.find(spell.id)?.storyEffectAllowed!=true)
            return "Este encantamento está disponível apenas para identificação e estudo."
        choice.next?.let{node=story.node(it)!!};return choice.feedback
    }
    fun save()=AdventureSave(1,story.id,node.id,paused)
}
object AdventureBook{
    private fun c(label:String,next:String?,feedback:String="Caminho atualizado.")=AdventureChoice(label,next,feedback)
    private fun n(id:String,text:String,vararg choices:AdventureChoice)=AdventureNode(id,text,choices.toList())
    private fun end(text:String)=AdventureNode("end",text,emptyList(),true)
    val stories=listOf(
        AdventureStory("garden-bridge","O jardim e a ponte","start",listOf(
            n("start","Escolha seu caminho na escola imaginária.",c("Ponte de papel","bridge"),c("Jardim imaginário","garden")),
            n("bridge","A ponte de papel está rasgada.",c("Reparo","finish"),c("Nox",null,"Tente reparar a ponte.")),
            n("garden","O jardim precisa de água.",c("Aguamenti","finish"),c("Accio",null,"Tente conjurar água.")),
            n("finish","O caminho foi restaurado. Confirme o escudo imaginário.",c("Protego","end"),c("Nox",null,"Escolha o escudo."),c("Protego e celebrar com Aurora","end_alt")),
            end("Aventura concluída no mundo imaginário."),AdventureNode("end_alt","Aurora celebra a conquista no jardim de papel.",emptyList(),true))),
        AdventureStory("library","Biblioteca dos ecos","start",listOf(
            n("start","Aurora ouviu um sussurro atrás de uma estante. Escolha um caminho.",c("Explorar a estante","shelf"),c("Investigar o mapa","map")),
            n("shelf","Um livro imaginário está alto demais.",c("Accio","door"),c("Nox",null,"Tente um feitiço para convocar.")),
            n("map","O mapa indica um objeto oculto.",c("Revelio","door"),c("Protego",null,"Tente revelar o objeto.")),
            n("door","Uma porta fictícia bloqueia a sala.",c("Alohomora","end"),c("Reparo",null,"A porta não está quebrada."),c("Alohomora e catalogar os livros","end_alt")),
            end("A biblioteca foi descoberta. Aurora agradece sua ajuda."),AdventureNode("end_alt","Aurora encontra uma coleção de mapas e ajuda a organizá-la.",emptyList(),true))),
        AdventureStory("observatory","Observatório de estrelas de papel","start",listOf(
            n("start","O observatório imaginário precisa de luz. Você prefere a escada ou o jardim?",c("Escada","stairs"),c("Jardim","garden")),
            n("stairs","A escada está escura.",c("Lumos","star"),c("Nox",null,"Escolha a luz fictícia.")),
            n("garden","Uma poça de papel precisa ser congelada.",c("Glacius","star"),c("Depulso",null,"Escolha o feitiço de congelamento.")),
            n("star","Uma estrela de papel rasgou.",c("Reparo","end"),c("Accio",null,"A estrela precisa ser restaurada."),c("Reparo e desenhar uma constelação","end_alt")),
            end("O céu de papel voltou a brilhar."),AdventureNode("end_alt","Uma constelação imaginária homenageia a jornada.",emptyList(),true))),
        AdventureStory("river","Rio imaginário e a ponte","start",listOf(
            n("start","Um rio de papel separa a escola do jardim.",c("Ponte","bridge"),c("Balsa de papel","boat")),
            n("bridge","A ponte está partida.",c("Reparo","shield"),c("Lumos",null,"Escolha a restauração.")),
            n("boat","A balsa imaginária está distante.",c("Accio","shield"),c("Nox",null,"Escolha convocar o objeto.")),
            n("shield","Uma chuva de estrelas de papel aproxima-se.",c("Protego","end"),c("Aguamenti",null,"Escolha um escudo fictício."),c("Protego e ajudar os viajantes","end_alt")),
            end("Você chegou ao jardim, sem acionar nenhum equipamento real."),AdventureNode("end_alt","Os viajantes agradecem a proteção e compartilham histórias no jardim.",emptyList(),true)))
    )
}

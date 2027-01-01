package br.com.mundomagia.domain

data class AdventureChoice(val label:String,val next:String?,val feedback:String)
/** [lit] says that the great spell of the story already changed the scene. */
data class AdventureNode(val id:String,val text:String,val choices:List<AdventureChoice>,val complete:Boolean=false,val lit:Boolean=false)
data class AdventureStory(val id:String,val title:String,val start:String,val nodes:List<AdventureNode>,val line:String=""){
    init{
        require(nodes.map{it.id}.toSet().size==nodes.size&&nodes.any{it.id==start})
        require(nodes.all{n->(n.complete&&n.choices.isEmpty())||(!n.complete&&n.choices.isNotEmpty()&&n.choices.all{c->c.next==null||nodes.any{it.id==c.next}})})
    }
    fun node(id:String)=nodes.singleOrNull{it.id==id}
    /** The answers in the order shown, always the same for one question, so that the right one is not always the first. */
    fun shown(node:AdventureNode):List<Int>{
        val order=node.choices.indices.toList()
        return if(node.choices.all{it.next!=null})order else order.shuffled(kotlin.random.Random((id+":"+node.id).hashCode()))
    }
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
private class Step(val id:String,val text:String,val right:String,val wrong:List<Pair<String,String>>)
private fun step(id:String,text:String,right:String,vararg wrong:Pair<String,String>)=Step(id,text,right,wrong.toList())

/**
 * Sixteen original stories with the same shape: two ways in, a discovery, the great spell that changes the scene and two endings.
 * The names of the nodes never change, because the saved progress keeps them.
 */
object AdventureBook{
    private fun tale(id:String,title:String,line:String,start:String,ways:Pair<String,String>,first:Step,second:Step,deep:Step?,great:Step,
        after:String,endings:Pair<String,String>,end:String,other:String):AdventureStory{
        fun Step.node(next:String)=AdventureNode(this.id,text,listOf(AdventureChoice(right,next,"Muito bem!"))+wrong.map{AdventureChoice(it.first,null,it.second)})
        return AdventureStory(id,title,"start",listOfNotNull(
            AdventureNode("start",start,listOf(AdventureChoice(ways.first,first.id,""),AdventureChoice(ways.second,second.id,""))),
            first.node(deep?.id?:great.id),second.node(deep?.id?:great.id),deep?.node(great.id),great.node("after"),
            AdventureNode("after",after,listOf(AdventureChoice(endings.first,"end",""),AdventureChoice(endings.second,"end_alt","")),lit=true),
            AdventureNode("end",end,emptyList(),complete=true,lit=true),AdventureNode("end_alt",other,emptyList(),complete=true,lit=true)),line)
    }
    val stories=listOf(
        tale("garden-bridge","O jardim e a ponte","A ponte caiu e o jardim dormiu.",
            "É noite. Do outro lado do rio o castelo brilha, mas a ponte caiu e o jardim dormiu. A coruja Aurora pousa ao seu lado. Por onde vocês vão?",
            "Pelo caminho das pedras" to "Pelo canteiro das flores",
            step("bridge","As pedras somem no escuro. Uma lanterna velha espera por uma faísca.","Lumos","Nox" to "Assim fica mais escuro. Chame a luz!","Accio" to "A lanterna já está aqui. Ela quer brilhar."),
            step("garden","As flores baixaram a cabeça. Elas estão com muita sede.","Aguamenti","Incendio" to "Fogo não! As flores querem água.","Accio" to "Não falta nada para puxar. Falta água."),
            null,
            step("finish","Chegamos ao rio. A ponte está partida bem no meio, e as pedras tremem na margem.","Reparo","Protego" to "O escudo protege, mas não conserta.","Depulso" to "Empurrar quebra ainda mais. Conserte!"),
            "As pedras voam e se encaixam! As lanternas acendem e mil flores abrem de uma vez. O que vocês fazem agora?",
            "Atravessar até o castelo" to "Ficar e cuidar do jardim",
            "Você atravessa a ponte nova. As janelas do castelo piscam, uma por uma, como se dissessem: que bom que você voltou!",
            "Você e a Aurora plantam uma semente de estrela. De manhã, o jardim inteiro está cantando baixinho."),
        tale("library","Biblioteca dos ecos","Um livro sussurra atrás da estante.",
            "A biblioteca está vazia e escura. Alguém sussurra o seu nome atrás das estantes. Aurora arregala os olhos. O que vocês seguem?",
            "O sussurro na estante" to "O mapa aberto na mesa",
            step("shelf","Um livrinho azul acena lá do alto. Ele quer descer até você.","Accio","Nox" to "No escuro ele não te acha. Chame o livro!","Glacius" to "Brrr! Ele só quer vir para perto."),
            step("map","O mapa está em branco, mas a tinta mexe embaixo do papel. Há um segredo escondido.","Revelio","Protego" to "Ninguém está atacando. O mapa esconde algo.","Reparo" to "O papel está inteiro. Descubra o segredo!"),
            step("whisper","O eco faz uma charada: tenho folhas e não sou árvore, conto histórias e não tenho boca. Quem sou eu?","Um livro","Uma árvore" to "Árvore tem folhas, mas não conta histórias.","Um rio" to "O rio canta, mas não tem folhas."),
            step("door","No fundo da sala há uma porta sem chave. A luz passa por baixo dela.","Alohomora","Reparo" to "A porta não está quebrada, só trancada.","Lumos" to "Já há luz do outro lado. Abra a porta!"),
            "A porta abre e uma luz dourada enche a sala. Todos os livros acordam e saem voando! O que vocês fazem?",
            "Entrar na luz" to "Voar com os livros",
            "Atrás da porta mora a primeira história do mundo. Ela deixa você escrever uma linha.",
            "Um livro enorme leva você nas costas. Do alto, a biblioteca parece um céu cheio de páginas."),
        tale("observatory","O observatório das estrelas","Uma estrela caiu do céu.",
            "A cúpula do observatório está quase fechada. Uma estrelinha caiu e brilha fraquinha no chão. Como vocês vão ajudar?",
            "Subir a escada do telescópio" to "Andar pelo mapa do chão",
            step("stairs","A escada está escura e os degraus mudam de lugar quando ninguém olha.","Lumos Maxima","Nox" to "Aí é que não se vê nada! Acenda tudo.","Reducio" to "Degraus pequenos são piores. Faça luz."),
            step("garden","Os círculos do chão estão cobertos de água. Dá para atravessar se ela virar gelo.","Glacius","Aguamenti" to "Mais água não! Congele a que já está aí.","Depulso" to "A água volta. Transforme em gelo."),
            step("lens","O telescópio pergunta: o que aparece mais quando tudo escurece?","As estrelas","O arco-íris" to "O arco-íris precisa do sol.","A sombra" to "Sem luz nenhuma a sombra some também."),
            step("star","A estrelinha quer voltar para casa, mas não sabe voar sozinha.","Wingardium Leviosa","Descendo" to "Isso faz descer. Ela quer subir!","Finite Incantatem" to "Não apague a estrela. Faça flutuar."),
            "A estrela sobe girando, a cúpula se abre e o céu inteiro entra na sala! Qual vai ser o seu desejo?",
            "Dar um nome à constelação" to "Dançar com as estrelas",
            "A constelação ganha o nome que você escolheu. Toda noite ela vai piscar duas vezes para você.",
            "As estrelas descem e dançam em volta de vocês. Aurora gira tanto que fica tonta e ri."),
        tale("river","A travessia do rio","Chove estrela em cima do barco.",
            "Um barquinho com lanterna espera no rio. Lá na frente está o castelo. A água está quieta demais. Como vocês começam?",
            "Soltar o barco preso" to "Chamar o remo perdido",
            step("bridge","O barco está preso numa corda cheia de nós, e um nó puxa o outro.","Finite Incantatem","Incendio" to "Fogo perto do barco, não! Desfaça o encanto.","Engorgio" to "Nós maiores são piores. Desfaça!"),
            step("boat","O remo foi passear e boia longe da margem.","Accio","Ascendio" to "Isso leva você para cima. Chame o remo.","Nox" to "No escuro ele se perde mais. Chame!"),
            step("fish","Um peixe velho pergunta: o que corre a noite toda e nunca cansa as pernas?","O rio","O vento" to "O vento voa. Este aqui corre deitado.","O gato" to "O gato dorme. Olhe para baixo do barco."),
            step("shield","O céu se rasga e começa a chover estrelas! Elas caem bem em cima do barco.","Protego","Aguamenti" to "Água não segura estrela. Faça um escudo!","Accio" to "Não chame mais estrelas! Proteja o barco."),
            "Um escudo dourado cobre o barco. As estrelas batem nele e viram barquinhos de luz. Para onde vocês vão?",
            "Seguir até o castelo" to "Recolher as estrelas",
            "O barco encosta no cais. Os sinos tocam e alguém já deixou chocolate quente para vocês dois.",
            "Você devolve as estrelas ao céu, uma por uma. A menorzinha pede para ficar no seu bolso só até amanhã."),
        tale("egg","O ovo do dragão de cristal","Alguém bate do lado de dentro.",
            "No fundo de uma caverna, um ovo azul treme dentro do ninho. Toc, toc! Alguém bate do lado de dentro. Por onde vocês chegam?",
            "Pela gruta gelada" to "Pelo corredor de cristais",
            step("ice","O gelo cobre o ninho e o ovo está com frio. Ele precisa de um calorzinho.","Incendio","Glacius" to "Mais frio não! Aqueça o ninho.","Nox" to "O escuro não esquenta. Faça uma chama."),
            step("crystals","Os cristais apagaram e ninguém acha o caminho até o ninho.","Lumos","Reducio" to "Diminuir os cristais não ilumina.","Accio" to "O caminho não vem até você. Ilumine!"),
            step("song","O ovo escuta e espera. O que acalma um filhote que está com medo?","Uma canção baixinha","Um grito" to "Gritos assustam. Tente algo suave.","Um tambor" to "Muito barulho! Ele se encolheu."),
            step("hatch","A casca está dura demais e o filhote não consegue sair. Abra só um pouquinho, com carinho.","Alohomora","Depulso" to "Com força machuca. Abra com jeito.","Glacius" to "Assim a casca fica mais dura."),
            "Crac! Um dragãozinho verde estica as asas e olha direto para você. O que você faz primeiro?",
            "Ensinar a voar" to "Dar um nome e um abraço",
            "Ele cai três vezes. Na quarta, sobe até o teto e acende todos os cristais da caverna.",
            "Ele repete o próprio nome baixinho, encosta a cabeça na sua mão e dorme ali mesmo."),
        tale("lake","O lago congelado","Há um coração de luz dentro do gelo.",
            "O lago virou gelo e as luzes do céu dançam verdes. Lá no meio há um cervo de gelo, parado como uma estátua. Como vocês chegam perto?",
            "Deslizando pelo gelo" to "Seguindo as pegadas",
            step("slide","Você escorrega rápido demais! O gelo fino está logo ali.","Arresto Momentum","Depulso" to "Isso empurra mais! Você precisa parar.","Ascendio" to "Cuidado, você vai cair. Pare devagar."),
            step("tracks","As pegadas somem debaixo da neve. Alguém passou por aqui.","Revelio","Aguamenti" to "A água vira gelo. Revele as pegadas!","Protego" to "Não há perigo. Procure as pegadas."),
            step("heart","Uma luz bate devagar no peito do cervo. De que ele precisa para acordar?","De uma lembrança feliz","De uma pedra" to "Pedra é fria. Ele precisa de calor no coração.","De mais neve" to "Ele já tem neve demais."),
            step("stag","Pense na sua lembrança mais feliz e diga bem alto as palavras de luz.","Expecto Patronum","Incendio" to "Fogo derrete o cervo! Use a sua lembrança.","Nox" to "Não apague essa luz. Faça crescer."),
            "O gelo brilha e o cervo de luz levanta a cabeça! Faíscas giram em volta dele. Ele se abaixa para você.",
            "Subir nas costas do cervo" to "Pedir que ele guarde o lago",
            "Vocês correm sobre o lago sem tocar o chão. Atrás de cada passo nasce uma flor de gelo.",
            "O cervo promete cuidar de quem passar por aqui. Nas noites frias, procure uma luz branca entre as árvores."),
        tale("clock","O relógio que parou","Faz um minuto que a hora não passa.",
            "O grande relógio do castelo parou à meia-noite. Lá fora a neve está parada no ar! Uma engrenagem caiu no chão. O que vocês olham primeiro?",
            "As engrenagens do alto" to "O pêndulo enorme",
            step("gears","As engrenagens estão presas em teias de ferrugem. Nada se mexe.","Finite Incantatem","Glacius" to "Gelo prende mais ainda. Solte tudo!","Descendo" to "Nada de derrubar. Desfaça o que prende."),
            step("pendulum","O pêndulo está leve como um balão e foi parar no teto.","Descendo","Ascendio" to "Ele já está alto demais!","Engorgio" to "Maior ele não desce. Traga para baixo."),
            step("riddle","O relógio sussurra: tenho dois ponteiros e nenhum dedo. O que eu aponto?","As horas","O norte" to "Quem aponta o norte é a bússola.","As estrelas" to "Quem aponta as estrelas é o telescópio."),
            step("wheel","Falta a última peça. A engrenagem do chão está rachada e precisa voltar a ser inteira.","Reparo","Accio" to "Ela já está aqui. Falta consertar.","Reducio" to "Pequena ela não encaixa. Conserte!"),
            "Tic... tac! A luz dourada atravessa o mostrador e tudo gira outra vez. O relógio oferece um minuto só seu.",
            "Guardar o minuto" to "Dar o minuto de presente",
            "O minuto cabe numa caixinha. Um dia, quando você quiser que algo demore mais, é só abrir.",
            "Você dá o minuto para Aurora. Ela usa tudo num abraço de um minuto inteiro."),
        tale("train","O trem da meia-noite","Ele só para para quem acende a estação.",
            "O último trem está na plataforma, apagado e sem fumaça. Meia-noite está chegando. Por onde vocês começam?",
            "Pela caldeira fria" to "Pela plataforma vazia",
            step("boiler","A caldeira está gelada. Sem fogo o trem não acorda.","Incendio","Aguamenti" to "Água no fogo apaga! Acenda a caldeira.","Glacius" to "Mais gelada ainda! Precisa de calor."),
            step("bags","As malas dos viajantes ficaram do outro lado dos trilhos.","Accio","Depulso" to "Assim elas vão mais longe. Chame!","Nox" to "Apagar não ajuda. Traga as malas."),
            step("ticket","O maquinista pede a senha: o que anda na linha e nunca sai dela?","O trem","O peixe" to "O peixe nada onde quer.","A nuvem" to "A nuvem não tem linha."),
            step("lamps","Falta só uma coisa: acender todas as luzes da estação ao mesmo tempo!","Lumos Maxima","Nox" to "Assim fica tudo apagado. Ao contrário!","Protego" to "O trem não é perigoso. Ilumine!"),
            "Uóóó! O farol acende, a fumaça vira estrelas e a porta se abre. Onde vocês querem ir?",
            "Até a cidade das nuvens" to "Dar a volta no castelo",
            "O trem sobe por trilhos de luar. Lá em cima as casas são de algodão e a chuva cai para o lado.",
            "Da janela você vê todas as luzes do castelo. Em cada janela alguém acena para você."),
        tale("forest","A floresta que sussurra","A árvore mais velha tem um segredo.",
            "As árvores falam baixinho quando vocês passam. Cogumelos azuis acendem no chão. Por qual lado vocês entram?",
            "Pelo túnel de galhos" to "Pela trilha dos cogumelos",
            step("branches","Os galhos fecharam a passagem. Eles só querem um pouco de espaço.","Depulso","Incendio" to "Nunca fogo na floresta! Afaste com cuidado.","Engorgio" to "Galhos maiores fecham mais."),
            step("mushrooms","Um cogumelo pequenino ficou preso debaixo de uma folha gigante.","Reducio","Engorgio" to "A folha já é grande! Faça diminuir.","Nox" to "Apagar não ajuda o cogumelo."),
            step("whisper","As folhas perguntam: quem tem braços, mas não abraça, e tem pés que não andam?","A árvore","A coruja" to "Aurora tem asas e anda muito bem!","O vento" to "O vento não tem pés nem braços."),
            step("face","Alguém muito antigo dorme no tronco maior. Mostre quem está escondido.","Revelio","Protego" to "Não é um inimigo. Descubra quem é.","Glacius" to "Frio não acorda ninguém. Revele!"),
            "Dois olhos dourados se abrem no tronco! A árvore sorri e as folhas acendem. Ela tem um presente.",
            "Ouvir a história mais antiga" to "Plantar uma sementinha",
            "Ela conta como o castelo nasceu de uma pedra só. Agora você também guarda esse segredo.",
            "A semente cresce em um minuto e dá uma flor que canta. A floresta inteira aprende a música."),
        tale("ship","O navio no fundo do lago","As luzes do convés nunca se apagaram.",
            "Dentro de uma bolha de ar, vocês descem até o fundo do lago. Um navio antigo descansa na areia. Por onde vocês vão?",
            "Pelo jardim de corais" to "Pela corrente forte",
            step("coral","Um peixinho prendeu a cauda entre dois corais.","Wingardium Leviosa","Descendo" to "Para baixo aperta mais. Levante com jeito.","Incendio" to "Fogo não acende na água!"),
            step("current","A corrente puxa a bolha para longe. Segure firme!","Arresto Momentum","Ascendio" to "Se subir, você perde o navio. Pare a bolha.","Depulso" to "Isso empurra para mais longe!"),
            step("bell","O sino do navio pergunta: quanto mais se tira de mim, maior eu fico. O que eu sou?","Um buraco","Uma âncora" to "Âncora não cresce. Pense de novo.","Uma onda" to "A onda passa. Pense em algo vazio."),
            step("lights","O navio está triste e escuro. Acorde a luz do sol aqui no fundo!","Lumos Solem","Nox" to "Mais escuro não! Chame o sol.","Glacius" to "Assim a bolha congela. Chame a luz."),
            "As janelas acendem, e os peixes dançam em volta do mastro! O navio está acordado. E agora?",
            "Abrir o baú do capitão" to "Dançar com os peixes",
            "No baú há uma concha. Quem encosta o ouvido escuta a própria risada.",
            "Um cardume faz uma coroa na sua cabeça. Você é, por hoje, a realeza do lago."),
        tale("potion","A aula de poções","Tem um cheiro verde no ar.",
            "O caldeirão solta uma fumaça verde muito esquisita. A poção de hoje é a da Alegria, mas algo saiu errado. O que vocês conferem?",
            "Os frascos da estante" to "O fogo do caldeirão",
            step("jars","O pó de risada está no frasco do alto, longe da sua mão.","Accio","Depulso" to "Cuidado com os vidros! Chame o frasco.","Engorgio" to "Maior ele cai. Chame com calma."),
            step("fire","O fogo está alto demais e a poção borbulha como um vulcão.","Aguamenti","Incendio" to "Mais fogo não! Acalme com água.","Ascendio" to "Isso não abaixa o fogo."),
            step("recipe","A receita diz: mexa para o lado em que o sol nasce. Que lado é esse?","O leste","O oeste" to "No oeste o sol se põe.","O chão" to "O sol não nasce embaixo da mesa."),
            step("smoke","Agora desfaça o feitiço errado que deixou a poção com cheiro de meia.","Finite Incantatem","Engorgio" to "Imagine esse cheiro maior! Desfaça.","Protego" to "O escudo não tira o cheiro. Desfaça!"),
            "Puf! A fumaça verde some e uma estrela sobe do caldeirão, com fitas de luz. A poção ficou pronta!",
            "Provar uma gotinha" to "Dividir com a turma",
            "Você ri tanto que sai uma bolha de sabão em forma de coração. Aurora tenta pegar e ri também.",
            "A escola inteira dá risada ao mesmo tempo. Dizem que até os quadros riram."),
        tale("stairs","As escadas que mudam","Elas gostam de brincar de esconder.",
            "As escadas do castelo mudam de lugar quando querem. A porta lá em cima só aparece para quem é esperto. Como vocês começam?",
            "Conversar com os quadros" to "Pular para a escada torta",
            step("paintings","Um quadro está dormindo atrás de um pano. Ele sabe o caminho.","Revelio","Nox" to "Ele já dorme! Descubra o quadro.","Glacius" to "Coitado, vai pegar frio."),
            step("crooked","A escada se mexe bem na hora do pulo! Faça ela esperar.","Arresto Momentum","Engorgio" to "Uma escada maior corre mais!","Accio" to "Não puxe uma escada! Faça parar."),
            step("steps","O quadro pergunta: o que sobe e desce sem sair do lugar?","A escada","O gato" to "O gato sai do lugar, sim!","A pena" to "A pena voa para longe."),
            step("hidden","A porta está no alto, mas não há degraus. Peça que o caminho escondido apareça.","Dissendium","Descendo" to "Você quer subir! Abra o caminho.","Reducio" to "Não diminua nada. Abra a passagem."),
            "Degrau por degrau, uma escada de pedra se monta na sua frente e a porta se ilumina! O que há lá dentro?",
            "Entrar sem fazer barulho" to "Bater e esperar",
            "É a sala dos brinquedos perdidos. O seu favorito de quando era bebê estava lá, esperando.",
            "A porta adora boa educação. Ela se abre e vira a sua passagem secreta para sempre."),
        tale("forge","A forja do gigante","O gigante de pedra perdeu o fogo do coração.",
            "Dentro da montanha corre um rio de fogo. Um gigante de pedra está sentado, apagado, perto da bigorna. Como vocês chegam até ele?",
            "Pela ponte de lava" to "Pelo túnel das faíscas",
            step("lava","O chão está quente demais para pisar. Esfrie o caminho!","Glacius","Incendio" to "Mais quente ainda! Esfrie.","Lumos" to "Aqui já tem luz. Falta frio."),
            step("sparks","Faíscas pulam para todo lado. Vocês precisam de proteção.","Protego","Accio" to "Não chame as faíscas! Proteja-se.","Ascendio" to "Em cima há mais faíscas."),
            step("hammer","O martelo fala: o gigante só trabalha para quem sabe dizer uma palavra gentil. Qual é?","Por favor","Anda logo" to "Ele fecha os olhos mais forte. Seja gentil.","Nada" to "O gigante espera. Diga uma palavra bonita."),
            step("heart","Há um buraquinho frio no peito dele. Acenda o fogo de novo.","Incendio","Aguamenti" to "Água apaga! Ele precisa de fogo.","Nox" to "Ele já está apagado. Acenda!"),
            "Os olhos do gigante se acendem e ele sorri! No mesmo instante bate o martelo e nasce uma estrela de metal.",
            "Levar a estrela para casa" to "Ajudar a fazer outra",
            "A estrela é quentinha e cabe na mão. Ela brilha quando alguém diz por favor.",
            "Você segura o martelo junto com ele. A sua estrela sai um pouco torta, e o gigante diz que é a mais bonita."),
        tale("greenhouse","A estufa da meia-noite","A flor só abre uma vez por ano.",
            "A estufa de vidro brilha com a lua. No vaso maior dorme a Flor da Meia-Noite. Ela só abre uma vez por ano, e é hoje! Por onde vocês começam?",
            "Pelas mudas pequenas" to "Pelas trepadeiras teimosas",
            step("seedlings","As mudinhas estão secas e pedem um gole.","Aguamenti","Incendio" to "Não! Elas querem água fresca.","Depulso" to "Assim caem dos vasos. Dê água."),
            step("vines","As trepadeiras cobriram o vidro e a lua não entra.","Descendo","Engorgio" to "Se crescerem, tampam tudo! Abaixe.","Glacius" to "Congeladas elas continuam lá em cima."),
            step("moon","A flor pergunta: quem nasce grande, fica fininha e depois cresce de novo?","A lua","A vela" to "A vela não cresce de novo.","A gota" to "A gota cai e some."),
            step("bloom","O botão está pequeno e com vergonha. Ajude a flor a crescer.","Engorgio","Reducio" to "Ela já se acha pequena. Faça crescer!","Nox" to "Ela gosta da luz da lua. Faça crescer!"),
            "As pétalas se abrem, uma por uma, e soltam pó de estrela! O perfume parece a sua comida favorita.",
            "Guardar uma pétala" to "Cantar para a flor",
            "A pétala vira marcador de livro. Quem lê com ela nunca perde a página.",
            "A flor canta junto. Este ano ela resolve ficar aberta até o sol nascer, só por sua causa."),
        tale("lighthouse","O farol na tempestade","Há um barco perdido no mar.",
            "O vento uiva e os raios riscam o céu. O farol apagou, e um barquinho está perdido entre as ondas! O que vocês fazem primeiro?",
            "Proteger o barquinho" to "Afastar a tempestade",
            step("boat","Uma onda enorme vai cair em cima do barco!","Protego Totalum","Aguamenti" to "Já tem água demais! Proteja o barco.","Engorgio" to "Uma onda maior não! Faça um escudo."),
            step("storm","As nuvens estão em cima do farol. Empurre para longe!","Depulso","Accio" to "Não chame as nuvens! Empurre.","Nox" to "Já está bem escuro. Empurre as nuvens."),
            step("keeper","A guardiã do farol grita: o que brilha de noite para ninguém se perder?","O farol","O relâmpago" to "O relâmpago some num piscar.","O vaga-lume" to "É lindo, mas pequeno demais para o mar."),
            step("light","A lâmpada do farol precisa da luz mais forte que você conhece!","Lumos Maxima","Nox" to "O barco ainda precisa ver. Acenda!","Glacius" to "Gelo não ilumina o mar."),
            "O farol acende! Dois braços de luz varrem o mar, a chuva para e o barquinho vê o caminho.",
            "Receber o barco na praia" to "Subir ao alto do farol",
            "Do barco desce uma família de focas marinheiras. Elas batem palmas e deixam uma pérola para você.",
            "Lá de cima o mar parece um céu ao contrário. A guardiã diz que esta noite o farol é seu."),
        tale("mirror","O espelho dos dois mundos","Do outro lado alguém também procura você.",
            "No fim do corredor há um espelho enorme e rachado. Do outro lado alguém acena. Será você? Como vocês se aproximam?",
            "Acendendo as velas" to "Limpando a poeira",
            step("candles","As velas do corredor estão apagadas e o espelho não enxerga vocês.","Incendio","Nox" to "Elas já estão apagadas. Acenda!","Aguamenti" to "Vela molhada não acende."),
            step("dust","Uma nuvem de poeira cobre o vidro. Mande embora!","Depulso","Engorgio" to "Mais poeira? Atchim! Mande embora.","Glacius" to "A poeira congelou. Tente empurrar."),
            step("same","O reflexo pergunta: o que você tem que só você pode dar a alguém?","O meu sorriso","O meu sapato" to "Sapato qualquer pessoa pode dar.","A minha sombra" to "A sombra não se solta de você."),
            step("crack","O vidro está rachado bem no meio. Junte os dois mundos.","Reparo","Depulso" to "Cuidado, ele quebra de vez! Conserte.","Reducio" to "Pequeno, ninguém passa. Conserte."),
            "As rachaduras somem e o espelho vira um redemoinho de cores! Uma mão de luz aparece do outro lado.",
            "Dar a mão e atravessar" to "Trocar um segredo",
            "Do outro lado tudo é igual, só que as corujas andam e as pessoas voam. Aurora acha muito engraçado.",
            "Você conta um segredo, e o reflexo conta outro. Agora existem dois amigos que nunca vão esquecer."),
    )
}

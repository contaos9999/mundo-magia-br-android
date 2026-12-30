package br.com.mundomagia.domain

data class SchoolLesson(val id:String,val year:Int,val title:String,val story:String,val question:String,val options:List<String>,val answer:Int,val medal:String)
data class SchoolProgress(val completed:Set<String>,val companionLevel:Int,val medals:List<String>,val nextLesson:SchoolLesson?)
object SchoolBook {
    const val rulesVersion=1
    val lessons=listOf(
        SchoolLesson("year1-light",1,"Primeira luz","A pequena coruja Aurora encontrou uma trilha escura na biblioteca. Ajude-a escolhendo um feitiço fictício de luz.","Qual é o feitiço de luz?",listOf("Nox","Lumos","Accio"),1,"Aprendiz da luz"),
        SchoolLesson("year2-books",2,"Biblioteca flutuante","Livros leves aguardam uma demonstração de levitação na sala virtual.","Qual encantamento faz objetos levitarem na ficção?",listOf("Wingardium Leviosa","Reparo","Protego"),0,"Guardião dos livros"),
        SchoolLesson("year3-repair",3,"O mapa partido","Aurora trouxe um mapa de papel partido. Na aventura virtual, escolha como restaurá-lo.","Qual feitiço é associado à reparação de objetos?",listOf("Accio","Aguamenti","Reparo"),2,"Cartógrafo"),
        SchoolLesson("year4-defense",4,"Escudo da amizade","Uma chuva de estrelas de papel atravessa o cenário virtual. Escolha a defesa.","Qual feitiço conjura um escudo fictício?",listOf("Protego","Lumos","Nox"),0,"Escudo da amizade"),
        SchoolLesson("year5-flowers",5,"Jardim de papel","O jardim imaginário de Aurora precisa de água.","Qual feitiço conjura água?",listOf("Depulso","Aguamenti","Reparo"),1,"Jardineiro mágico"),
        SchoolLesson("year6-objects",6,"O objeto perdido","Uma chave de papel desapareceu no cenário fictício; recupere-a sem controlar objetos reais.","Qual feitiço convoca objetos na ficção?",listOf("Nox","Protego","Accio"),2,"Explorador"),
        SchoolLesson("year7-final",7,"Exame final","Ao encerrar a aventura, desligue a luz imaginária da biblioteca.","Qual feitiço apaga a luz fictícia da varinha?",listOf("Nox","Lumos","Reparo"),0,"Mestre da biblioteca")
    )
    // Preserve the seven legacy IDs and their historical prerequisites; advanced track adds credits.
    val advanced=listOf(
        SchoolLesson("advanced-1-light",1,"O farol de Aurora","O farol de papel de Aurora já cumpriu sua missão. Na maquete virtual, encontre a palavra que encerra a luz.","Escolha a palavra que apaga uma luz imaginária.",listOf("Nox","Lumos","Accio"),0,"O farol de Aurora"),
        SchoolLesson("advanced-1-safety",1,"Sala de treino","Uma etiqueta na sala mostra que o cenário virtual e os equipamentos da casa são separados. Aurora pede que você identifique a regra antes de qualquer efeito físico.","Qual é a regra de segurança antes de usar uma lâmpada real?",listOf("Ignorar o ambiente","Autorização do responsável","Qualquer gesto pode ligar"),1,"Sala de treino"),
        SchoolLesson("advanced-1-exam",1,"Exame da luz","Duas lanternas desenhadas alternam claridade e sombra. Escolha o par de palavras correspondente.","Qual dupla representa luz e escuridão na ficção?",listOf("Reparo e Accio","Protego e Reparo","Lumos e Nox"),2,"Exame da luz"),
        SchoolLesson("advanced-2-books",2,"Estante suspensa","Uma estante ilustrada tem livros no alto. O desafio pede que um livro imaginário volte para baixo.","Qual palavra representa fazer um objeto descer?",listOf("Descendo","Accio","Nox"),0,"Estante suspensa"),
        SchoolLesson("advanced-2-objects",2,"Organização da sala","Um marcador de página virtual ficou do outro lado da mesa. Aurora quer encontrá-lo na narrativa.","Qual feitiço convoca um objeto na ficção?",listOf("Episkey","Accio","Protego"),1,"Organização da sala"),
        SchoolLesson("advanced-2-exam",2,"Exame dos objetos","A maquete apresenta um livro, uma gota e uma porta. Escolha o objetivo do encantamento de levitação.","Qual é o objetivo de Wingardium Leviosa?",listOf("Abrir uma porta real","Criar água","Levitar objetos na ficção"),2,"Exame dos objetos"),
        SchoolLesson("advanced-3-repair",3,"Oficina do papel","Na oficina imaginária, um envelope de papel aparece rasgado. Ajude Aurora a escolher como restaurá-lo.","Qual feitiço restaura objetos na ficção?",listOf("Reparo","Aguamenti","Protego"),0,"Oficina do papel"),
        SchoolLesson("advanced-3-map",3,"Mapa escondido","O mapa da aventura contém um objeto oculto que só aparece depois de uma escolha correta.","Qual feitiço revela objetos ocultos?",listOf("Protego","Revelio","Nox"),1,"Mapa escondido"),
        SchoolLesson("advanced-3-exam",3,"Exame de restauração","O caminho de volta à biblioteca desapareceu porque a ilustração do mapa se rasgou.","O mapa fictício rasgou. Qual escolha resolve a missão?",listOf("Accio","Nox","Reparo"),2,"Exame de restauração"),
        SchoolLesson("advanced-4-shield",4,"Escudo da biblioteca","Estrelas de papel atravessam a biblioteca desenhada. Aurora procura uma proteção fictícia.","Qual feitiço cria um escudo fictício?",listOf("Protego","Lumos","Reparo"),0,"Escudo da biblioteca"),
        SchoolLesson("advanced-4-choices",4,"Duelo com respeito","Durante o treino na tela, uma tentativa não é reconhecida. Aurora continua ao seu lado e oferece outra oportunidade.","Se o jogo não reconhecer sua tentativa, o que fazer?",listOf("Perder todo o progresso","Tentar novamente com calma","Forçar ação física"),1,"Duelo com respeito"),
        SchoolLesson("advanced-4-exam",4,"Exame de proteção","Dois aprendizes virtuais entram em uma arena com turnos alternados. Escolha a atitude adequada.","Qual ação é apropriada em um duelo virtual?",listOf("Acionar equipamentos da casa","Ignorar a parada","Respeitar turnos e regras"),2,"Exame de proteção"),
        SchoolLesson("advanced-5-flowers",5,"Horta imaginária","O canteiro ilustrado tem uma poça. Escolha a palavra que congela a água na cena fictícia.","Qual feitiço congela objetos na ficção?",listOf("Glacius","Reparo","Nox"),0,"Horta imaginária"),
        SchoolLesson("advanced-5-water",5,"Chuva de papel","Uma nuvem de papel aparece no jardim virtual. Aurora propõe um desafio sobre água na narrativa.","Qual feitiço conjura água na ficção?",listOf("Accio","Aguamenti","Protego"),1,"Chuva de papel"),
        SchoolLesson("advanced-5-exam",5,"Exame do jardim","O desenho do jardim tem um canal vazio. Complete a cena com a escolha que conjura água.","Qual feitiço conjura água no canal virtual?",listOf("Obliviate","Nox","Aguamenti"),2,"Exame do jardim"),
        SchoolLesson("advanced-6-paths",6,"Caminho do explorador","Uma caixa de papel bloqueia uma passagem desenhada. Aurora procura a palavra associada a afastar objetos.","Qual palavra afasta objetos na narrativa?",listOf("Depulso","Lumos","Reparo"),0,"Caminho do explorador"),
        SchoolLesson("advanced-6-doors",6,"Porta da aventura","A aventura apresenta uma porta ilustrada com uma fechadura fictícia. Escolha a descrição correspondente.","Qual feitiço abre fechaduras na ficção?",listOf("Reparo","Alohomora","Nox"),1,"Porta da aventura"),
        SchoolLesson("advanced-6-exam",6,"Exame de exploração","O mapa virtual apresenta uma trilha pela ponte e outra pelo jardim. Ambas permitem continuar a história.","Se uma aventura oferece duas rotas, como prosseguir?",listOf("Controlar a casa automaticamente","Ignorar os objetivos","Escolher uma rota e resolver o desafio"),2,"Exame de exploração"),
        SchoolLesson("advanced-7-recall",7,"Memórias da escola","Aurora revisita a memória de uma criatura protetora em uma página ilustrada da escola.","Qual feitiço é associado à proteção de um Patrono na ficção?",listOf("Expecto Patronum","Aguamenti","Reparo"),0,"Memórias da escola"),
        SchoolLesson("advanced-7-review",7,"Revisão responsável","Um dispositivo autorizado deixou de responder durante uma demonstração. A tela mostra que o resultado está incerto.","O que fazer ao perder uma conexão real?",listOf("Ignorar a segurança","Não repetir automaticamente o comando","Repetir até funcionar"),1,"Revisão responsável"),
        SchoolLesson("advanced-7-exam",7,"Exame final avançado","Na última página, Aurora compara uma animação de luz com uma lâmpada conectada. São resultados de naturezas diferentes.","Qual é a diferença entre efeito virtual e real?",listOf("São sempre iguais","O resultado virtual autoriza qualquer aparelho","Virtual não comprova atuação física"),2,"Exame final avançado")
    )
    val allLessons=lessons+advanced
    fun prerequisites(lesson:SchoolLesson):List<SchoolLesson> = if(lesson.id.startsWith("advanced-")) lessons.filter{it.year<=lesson.year}+advanced.takeWhile{it.id!=lesson.id}.filter{it.year<=lesson.year} else lessons.filter{it.year<lesson.year}
    /** The four places of a year in the order they open. */
    fun yearLessons(year:Int):List<SchoolLesson> = allLessons.filter{it.year==year}
    fun open(lesson:SchoolLesson,completed:Set<String>):Boolean = lesson.id !in completed&&prerequisites(lesson).all{it.id in completed}
    fun valid(completed:Set<String>):Boolean {
        if(completed.any{id->allLessons.none{it.id==id}})return false
        return allLessons.filter{it.id in completed}.all{lesson->prerequisites(lesson).all{it.id in completed}}
    }
    fun progress(completed:Set<String>):SchoolProgress {
        require(valid(completed))
        return SchoolProgress(completed.toSet(),1+completed.size/2,allLessons.filter{it.id in completed}.map{it.medal},allLessons.firstOrNull{it.id !in completed&&prerequisites(it).all{p->p.id in completed}})
    }
    fun correct(lessonId:String,choice:Int,completed:Set<String>):Boolean {
        if(!valid(completed))return false
        val lesson=allLessons.firstOrNull{it.id==lessonId}?:return false
        return lesson.id !in completed&&prerequisites(lesson).all{it.id in completed}&&choice==lesson.answer
    }
    fun feedback(lessonId:String,choice:Int,completed:Set<String>):String {
        val lesson=allLessons.firstOrNull{it.id==lessonId}?:return "Lição desconhecida."
        return when{
            !valid(completed)->"Progresso incompatível; nenhuma avaliação realizada."
            lesson.id in completed->"Lição já concluída; nenhum crédito adicional."
            prerequisites(lesson).any{it.id !in completed}->"Conclua os anos anteriores."
            choice !in lesson.options.indices->"Escolha uma resposta."
            choice!=lesson.answer->"Ainda não. Consulte o livro e tente novamente; seu progresso permanece."
            else->"Resposta correta. Crédito disponível para registro."
        }
    }
}

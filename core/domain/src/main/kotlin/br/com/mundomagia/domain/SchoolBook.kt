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
        SchoolLesson("year5-flowers",5,"Jardim de papel","O jardim imaginário de Aurora precisa de flores.","Qual feitiço conjura flores?",listOf("Depulso","Orchideous","Reparo"),1,"Jardineiro mágico"),
        SchoolLesson("year6-objects",6,"O objeto perdido","Uma chave de papel desapareceu no cenário fictício; recupere-a sem controlar objetos reais.","Qual feitiço convoca objetos na ficção?",listOf("Nox","Protego","Accio"),2,"Explorador"),
        SchoolLesson("year7-final",7,"Exame final","Ao encerrar a aventura, desligue a luz imaginária da biblioteca.","Qual feitiço apaga a luz fictícia da varinha?",listOf("Nox","Lumos","Reparo"),0,"Mestre da biblioteca")
    )
    fun valid(completed:Set<String>):Boolean {
        if(completed.any{id->lessons.none{it.id==id}})return false
        return lessons.filter{it.id in completed}.all{lesson->lessons.filter{it.year<lesson.year}.all{it.id in completed}}
    }
    fun progress(completed:Set<String>):SchoolProgress {
        require(valid(completed))
        return SchoolProgress(completed.toSet(),1+completed.size/2,lessons.filter{it.id in completed}.map{it.medal},lessons.firstOrNull{it.id !in completed})
    }
    fun correct(lessonId:String,choice:Int,completed:Set<String>):Boolean {
        if(!valid(completed))return false
        val lesson=lessons.firstOrNull{it.id==lessonId}?:return false
        return lesson.id !in completed&&lessons.filter{it.year<lesson.year}.all{it.id in completed}&&choice==lesson.answer
    }
    fun feedback(lessonId:String,choice:Int,completed:Set<String>):String {
        val lesson=lessons.firstOrNull{it.id==lessonId}?:return "Lição desconhecida."
        return when{
            !valid(completed)->"Progresso incompatível; nenhuma avaliação realizada."
            lesson.id in completed->"Lição já concluída; nenhum crédito adicional."
            lessons.any{it.year<lesson.year&&it.id !in completed}->"Conclua os anos anteriores."
            choice !in lesson.options.indices->"Escolha uma resposta."
            choice!=lesson.answer->"Ainda não. Consulte o livro e tente novamente; seu progresso permanece."
            else->"Resposta correta. Crédito disponível para registro."
        }
    }
}

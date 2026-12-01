package br.com.mundomagia.domain

/** Editorial guidance only; does not award credits, change answers or authorize devices. */
object SchoolStudyContent {
    val guides:Map<String,String> = mapOf(
        "year1-light" to "Compare as palavras de luz e escuridão. Identifique a que ilumina o cenário fictício.",
        "year2-books" to "Distinga levitação de reparação e proteção. O desafio usa apenas objetos desenhados.",
        "year3-repair" to "Observe o rasgo do mapa. Procure no livro o feitiço associado a restaurar objetos na ficção.",
        "year4-defense" to "Escolha proteção, não ataque. Um escudo virtual é uma forma de defesa no jogo.",
        "year5-flowers" to "Associe cada palavra à sua descrição. Escolha aquela relacionada a flores.",
        "year6-objects" to "A chave desenhada está longe. Diferencie convocar, proteger e apagar.",
        "year7-final" to "Relembre o par de feitiços de luz. Encerrar a iluminação virtual não desliga uma lâmpada real.",
        "advanced-1-light" to "Compare Lumos e Nox no livro; ambos têm papéis distintos na história.",
        "advanced-1-safety" to "Um jogo nunca concede autorização real. O responsável precisa permitir a operação separadamente.",
        "advanced-1-exam" to "Revise o significado das palavras, sem precisar executar nenhum gesto.",
        "advanced-2-books" to "Diferencie mover para baixo de convocar ou apagar a luz.",
        "advanced-2-objects" to "Procure a palavra associada a trazer um objeto na ficção.",
        "advanced-2-exam" to "Recorde a função narrativa do encantamento; nada precisa ser movido de verdade.",
        "advanced-3-repair" to "Distingua restaurar de criar água ou endurecer algo na ficção.",
        "advanced-3-map" to "Consulte o verbete relacionado a revelar escrita invisível.",
        "advanced-3-exam" to "Identifique o problema antes de escolher uma resposta. O objetivo é restaurar, não convocar.",
        "advanced-4-shield" to "Defender significa proteger o personagem no cenário do jogo.",
        "advanced-4-choices" to "Erros fazem parte do aprendizado. Faça uma pausa e tente novamente, sem forçar o equipamento.",
        "advanced-4-exam" to "Respeite o turno do outro jogador e as regras de parada.",
        "advanced-5-flowers" to "Relacione o nome do feitiço ao efeito descrito no catálogo.",
        "advanced-5-water" to "Diferencie a criação fictícia de água de convocação e proteção.",
        "advanced-5-exam" to "Revise as lições sobre flores; não utilize aparelhos ou água de verdade.",
        "advanced-6-paths" to "Diferencie afastar, iluminar e restaurar na ficção.",
        "advanced-6-doors" to "O verbete é narrativo. Não autoriza abrir fechaduras reais.",
        "advanced-6-exam" to "Escolha uma rota, leia seu objetivo e resolva o desafio correspondente.",
        "advanced-7-recall" to "Consulte a descrição do Patrono na ficção, sem atribuir poderes físicos à palavra.",
        "advanced-7-review" to "Não repita comandos automaticamente. Uma conexão perdida exige nova verificação e autorização.",
        "advanced-7-exam" to "Um resultado virtual não prova que um dispositivo físico atuou. Os testes e autorizações são separados."
    )
    fun guidance(lessonId:String):String? = guides[lessonId]
}

package br.com.mundomagia.app
import br.com.mundomagia.domain.*

/** Says what each device answered. Part of a scene is never told as the whole scene. */
internal object ResidentialSceneSummary{
    fun format(report:SceneExecution,expected:Int):String{
        require(expected in 1..6&&report.remaining>=0&&report.steps.size+report.remaining==expected)
        val confirmed=report.steps.count{it.result.result==HomeResult.CONFIRMED}
        if(confirmed==expected)return "Pronto! A cena funcionou."
        val heading=if(confirmed>0)"Só uma parte da cena funcionou: $confirmed de $expected." else "A cena não funcionou."
        val told=report.steps.map{
            HomeSentences.deviceName(it.step.resource)+": "+when(it.result.result){
                HomeResult.CONFIRMED->"funcionou."
                HomeResult.UNAVAILABLE->"não respondeu."
                HomeResult.BLOCKED->"o pedido foi parado."
                HomeResult.UNSUPPORTED->"não aceita este pedido."
                HomeResult.REQUESTED_UNCONFIRMED->"não sei se mudou. Olhe de perto."
            }
        }
        val rest=when(report.remaining){0->null;1->"1 aparelho ficou sem pedido.";else->"${report.remaining} aparelhos ficaram sem pedido."}
        return (listOf(heading)+told+listOfNotNull(rest)).joinToString("\n")
    }
}

package br.com.mundomagia.app
import br.com.mundomagia.domain.*

/** Keep partial confirmation distinct from complete scene execution. */
internal object ResidentialSceneSummary{
    fun format(report:SceneExecution,expected:Int):String{
        require(expected in 1..6&&report.remaining>=0&&report.steps.size+report.remaining==expected)
        val confirmed=report.steps.count{it.result.result==HomeResult.CONFIRMED}
        val heading=when{
            confirmed==expected->"Cena confirmada"
            confirmed>0->"Cena parcialmente confirmada"
            else->"Cena não confirmada"
        }
        return heading+" ("+confirmed+"/"+expected+") | "+report.steps.joinToString("; "){
            it.step.resource+": "+when(it.result.result){
                HomeResult.CONFIRMED->"estado confirmado"
                HomeResult.UNAVAILABLE->"indisponível"
                HomeResult.BLOCKED->"bloqueado"
                HomeResult.UNSUPPORTED->"não suportado"
                HomeResult.REQUESTED_UNCONFIRMED->"pedido sem confirmação"
            }
        }+" | Não iniciadas: "+report.remaining
    }
}

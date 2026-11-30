package br.com.mundomagia.domain

data class LabeledScore(val expected:LabGesture?,val predicted:String?,val confidence:Double)
data class CalibrationMetrics(val correct:Int,val positives:Int,val falseAccepts:Int,val negatives:Int,val wrongClass:Int)
data class ThresholdModel(val version:Int,val threshold:Double){
    init{require(version>=0&&threshold.isFinite()&&threshold in 0.85..0.99)}
}
data class ModelProposal(val model:ThresholdModel,val baseline:CalibrationMetrics,val validation:CalibrationMetrics)
object AdaptiveThreshold {
    val baseline=ThresholdModel(0,0.85)
    fun metrics(samples:List<LabeledScore>,threshold:Double):CalibrationMetrics{
        require(samples.size<=1200&&samples.all{it.confidence.isFinite()&&it.confidence in 0.0..1.0})
        val accepted=samples.map{ s->s to s.predicted?.takeIf{s.confidence>=threshold}}
        return CalibrationMetrics(accepted.count{(s,p)->s.expected!=null&&p==s.expected.id},samples.count{it.expected!=null},
            accepted.count{(s,p)->s.expected==null&&p!=null},samples.count{it.expected==null},
            accepted.count{(s,p)->s.expected!=null&&p!=null&&p!=s.expected.id})
    }
    // Optimize on training only; validation is a separate one-shot acceptance check.
    // A higher threshold can only reject more candidates, never create new physical actions.
    fun propose(current:ThresholdModel,training:List<LabeledScore>,validation:List<LabeledScore>):ModelProposal? {
        fun sufficient(s:List<LabeledScore>)=s.size in 12..1200&&s.count{it.expected==null}>=6&&LabGesture.entries.all{g->s.any{it.expected==g}}&&
            s.all{it.confidence.isFinite()&&it.confidence in 0.0..1.0&&(it.predicted==null||LabGesture.entries.any{g->g.id==it.predicted})}
        if(!sufficient(training)||!sufficient(validation)||current.version==Int.MAX_VALUE)return null
        val before=metrics(training,current.threshold)
        val threshold=(85..99).map{it/100.0}.filter{it>current.threshold}.firstOrNull{v->
            val m=metrics(training,v);m.correct>=before.correct&&m.wrongClass<=before.wrongClass&&m.falseAccepts<before.falseAccepts
        }?:return null
        val base=metrics(validation,baseline.threshold)
        val prior=metrics(validation,current.threshold)
        val next=metrics(validation,threshold)
        if(next.correct<base.correct||next.correct<prior.correct||next.wrongClass>prior.wrongClass||next.falseAccepts>=prior.falseAccepts)return null
        return ModelProposal(ThresholdModel(current.version+1,threshold),base,next)
    }
}

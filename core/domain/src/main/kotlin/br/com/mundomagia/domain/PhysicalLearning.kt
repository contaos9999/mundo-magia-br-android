package br.com.mundomagia.domain
import kotlin.math.*

data class ImuFeature(val values:List<Double>){
    init{require(values.size==96&&values.all{it.isFinite()&&it in -1.0..1.0})}
}
class IndexedImuCapture{
    private val samples=mutableListOf<ImuSample>()
    private var next:Int?=null
    private var invalid=false
    private var finished=false
    fun invalidate(){invalid=true;samples.clear()}
    private fun unsaturated(s:ImuSample)=listOf(s.gx,s.gy,s.gz,s.ax,s.ay,s.az).all{it in -32767..32766}
    fun append(packet:CasterReport.Imu,allContacts:Boolean){
        if(invalid||finished)return
        // The wire format is signed 16-bit. At either rail the actual motion is
        // indeterminate; normalizing a clipped value would make it look valid.
        if(!allContacts||packet.firstIndex !in 0..65535||packet.samples.isEmpty()||samples.size+packet.samples.size>512||
            (next!=null&&next!=packet.firstIndex)||packet.samples.any{!unsaturated(it)}){invalidate();return}
        samples.addAll(packet.samples);next=(packet.firstIndex+packet.samples.size) and 65535
    }
    fun count()=samples.size
    fun finish():ImuFeature?{
        if(finished)return null
        finished=true
        if(invalid||samples.size !in 24..512){samples.clear();return null}
        fun channels(s:ImuSample)=listOf(s.gx,s.gy,s.gz,s.ax,s.ay,s.az).map{it.toDouble()}
        val data=samples.map(::channels)
        samples.clear()
        val initial=(0..5).map{i->data.take(4).map{it[i]}.average()}
        val centered=data.map{v->v.mapIndexed{i,x->x-initial[i]}}
        val scale=centered.flatten().maxOf{abs(it)}
        // Raw sensor units are deliberately not interpreted as degrees/seconds or acceleration.
        if(scale<32||!scale.isFinite())return null
        val result=(0..15).flatMap{i->
            val index=i*(centered.size-1)/15.0;val lo=index.toInt();val hi=(lo+1).coerceAtMost(centered.lastIndex);val f=index-lo
            (0..5).map{c->((centered[lo][c]*(1-f)+centered[hi][c]*f)/scale).coerceIn(-1.0,1.0)}
        }
        return ImuFeature(result)
    }
}
data class PhysicalExample(val label:LabGesture?,val feature:ImuFeature)
data class PhysicalTemplateModel(val version:Int,val templates:Map<LabGesture,ImuFeature>){
    init{require(version>0&&templates.keys==LabGesture.entries.toSet())}
}
object PhysicalTemplateLearning{
    private fun distance(a:ImuFeature,b:ImuFeature)=a.values.zip(b.values).map{(x,y)->abs(x-y)}.average()
    fun classify(m:PhysicalTemplateModel,f:ImuFeature):LabGesture?{
        val r=m.templates.map{(g,v)->g to distance(v,f)}.sortedBy{it.second}
        return r.first().first.takeIf{r[0].second<=.12&&r[1].second-r[0].second>=.04}
    }
    fun propose(previous:PhysicalTemplateModel?,training:List<PhysicalExample>,validation:List<PhysicalExample>):PhysicalTemplateModel?{
        fun adequate(s:List<PhysicalExample>)=s.size in 18..120&&s.count{it.label==null}>=6&&LabGesture.entries.all{g->s.count{it.label==g}>=2}
        if(!adequate(training)||!adequate(validation)||previous?.version==Int.MAX_VALUE)return null
        // Reject exact feature reuse across sets, including duplicates within a set.
        val a=training.map{it.feature};val b=validation.map{it.feature}
        if(a.toSet().size!=a.size||b.toSet().size!=b.size||a.toSet().intersect(b.toSet()).isNotEmpty())return null
        val templates=LabGesture.entries.associateWith{g->
            val rows=training.filter{it.label==g}
            ImuFeature((0..95).map{i->rows.map{it.feature.values[i]}.average()})
        }
        val model=PhysicalTemplateModel((previous?.version?:0)+1,templates)
        if(validation.any{classify(model,it.feature)!=it.label})return null
        // Acceptance is diagnostic only; no certified physical baseline or production route.
        if(previous!=null&&validation.count{classify(model,it.feature)==it.label}<validation.count{classify(previous,it.feature)==it.label})return null
        return model
    }
}

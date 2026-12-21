package br.com.mundomagia.app
import android.content.Context
import br.com.mundomagia.domain.*
import java.util.UUID

/** Stores only a versioned confidence threshold; no raw trajectories or audio. */
class PersonalThresholdStore(context:Context,profile:String){
    private val id=UUID.fromString(profile).toString()
    private val prefs=context.applicationContext.getSharedPreferences("threshold_model_"+id,Context.MODE_PRIVATE)
    private val portable=PortableExperienceStore(context)
    private fun read(prefix:String)=runCatching{
        ThresholdModel(prefs.getInt(prefix+"version",0),Double.fromBits(prefs.getLong(prefix+"threshold",0.85.toBits())))
    }.getOrElse{AdaptiveThreshold.baseline}
    private fun imported()=portable.read("threshold/$id")?.let(PortableExperienceCodec::threshold)
    private fun localPresent()=prefs.contains("active_version")||prefs.contains("active_threshold")
    fun current()=if(localPresent())read("active_")else runCatching{imported()?.first?:AdaptiveThreshold.baseline}.getOrElse{ThresholdModel(0,.99)}
    internal fun explicitPortable():String?{
        if(!localPresent())return null
        fun exact(prefix:String):ThresholdModel{
            require(prefs.contains(prefix+"version")&&prefs.contains(prefix+"threshold"))
            return ThresholdModel(prefs.getInt(prefix+"version",0),Double.fromBits(prefs.getLong(prefix+"threshold",0L)))
        }
        val active=exact("active_")
        val previous=if(prefs.contains("previous_version")||prefs.contains("previous_threshold"))exact("previous_") else null
        return PortableExperienceCodec.threshold(active,previous).also{PortableExperienceCodec.threshold(it)}
    }
    fun apply(proposal:ModelProposal):Boolean{
        val current=current()
        val model=proposal.model
        if(model.version!=current.version+1||model.threshold<=current.threshold)return false
        return prefs.edit().putInt("previous_version",current.version).putLong("previous_threshold",current.threshold.toBits())
            .putInt("active_version",model.version).putLong("active_threshold",model.threshold.toBits()).commit()
    }
    fun rollback():Boolean{
        val prior=if(localPresent())read("previous_")else runCatching{imported()?.second?:AdaptiveThreshold.baseline}.getOrElse{return false}
        return prefs.edit().putInt("active_version",prior.version).putLong("active_threshold",prior.threshold.toBits())
            .remove("previous_version").remove("previous_threshold").commit()
    }
}

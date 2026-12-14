package br.com.mundomagia.domain
import java.time.*
import kotlin.math.abs

/** Limited local schedule. No catch-up after the window, no replay, no TV/outlet/HVAC. */
data class LightingSchedule(val scene:ResidentialScene,val minute:Int,val days:Set<Int>,val createdWall:Long,val createdMono:Long,val boot:Int){
    val expires get()=createdWall+7*24*60*60*1000L
    fun valid():Boolean=scene.valid()&&!PersonalResidentialAssociation.isReference(scene.spellId)&&scene.provider in setOf(SceneProvider.HA,SceneProvider.HUE,SceneProvider.MATTER_HA)&&
        scene.steps.size==1&&(scene.provider==SceneProvider.HUE||scene.steps.single().resource.startsWith("light."))&&
        minute in 0..1439&&days.isNotEmpty()&&days.all{it in 1..7}&&createdWall>0&&createdWall<Long.MAX_VALUE-7*24*60*60*1000L&&createdMono>=0&&boot>=0
    fun live(wall:Long,mono:Long,currentBoot:Int):Boolean=valid()&&currentBoot==boot&&wall in createdWall until expires&&mono>=createdMono&&
        abs((wall-createdWall)-(mono-createdMono))<=120000
    fun due(wall:Long,mono:Long,currentBoot:Int,lastClaim:Long):Long? {
        if(!live(wall,mono,currentBoot)||!scene.window.permits(wall))return null
        val zone=ZoneId.of(scene.window.zone);val current=Instant.ofEpochMilli(wall).atZone(zone)
        for(date in listOf(current.toLocalDate(),current.toLocalDate().minusDays(1))){
            if(date.dayOfWeek.value !in days)continue
            val local=date.atStartOfDay().plusMinutes(minute.toLong())
            val offsets=zone.rules.getValidOffsets(local)
            if(offsets.size!=1)continue // skip ambiguous/missing DST occurrence
            val due=local.toInstant(offsets.single()).toEpochMilli()
            if(due>createdWall&&due>lastClaim&&wall>=due&&wall-due<20*60000L&&scene.window.permits(due))return due
        }
        return null
    }
}

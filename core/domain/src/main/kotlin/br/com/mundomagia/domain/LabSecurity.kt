package br.com.mundomagia.domain

enum class LabAction { SUBSCRIBE, BATTERY, FIRMWARE, IMU_START, IMU_STOP, BOX_STATUS, LED_PROBE, LED_CLEAR, VIBRATION, SPELL_EFFECT, HOME, VOLUME }
class LabSecurity {
    private var epoch=0L
    private var device:CasterKind?=null
    private var grantedAt:Long?=null
    private var lastEffect:Long?=null
    fun bind(kind:CasterKind?):Long { epoch++;device=kind;revoke();return epoch }
    fun token()=epoch
    fun revoke(){grantedAt=null;lastEffect=null}
    fun grant(token:Long,pinVerified:Boolean,now:Long):Boolean {
        if(token!=epoch || device==null || !pinVerified || now<0)return false
        grantedAt=now;lastEffect=null;return true
    }
    fun active(now:Long):Boolean {
        val start=grantedAt?:return false
        return now>=start && now-start<300_000
    }
    fun allow(action:LabAction,source:Source,now:Long,subscribed:Boolean):Boolean {
        val kind=device?:return false
        if(source!=Source.REAL || !active(now))return false
        if(action==LabAction.HOME || action==LabAction.VOLUME)return false
        if(action !in setOf(LabAction.SUBSCRIBE,LabAction.BATTERY) && !subscribed)return false
        if(action in setOf(LabAction.IMU_START,LabAction.IMU_STOP,LabAction.VIBRATION,LabAction.SPELL_EFFECT) && kind!=CasterKind.WAND)return false
        if(action==LabAction.BOX_STATUS && kind!=CasterKind.BOX)return false
        if(action in setOf(LabAction.LED_PROBE,LabAction.VIBRATION,LabAction.SPELL_EFFECT)){
            val previous=lastEffect
            if(previous!=null && (now<previous || now-previous<2500))return false
            lastEffect=now
        }
        return true
    }
}
object PinRules {
    fun valid(pin:CharArray)=pin.size==6 && pin.all { it in '0'..'9' }
    fun blocked(now:Long,until:Long,last:Long)=now<last || now<until
    fun lockout(failures:Int)=if(failures>=5)60_000L else 0L
    fun blockedMonotonic(now:Long,last:Long,until:Long,boot:Int,lastBoot:Int):Boolean {
        if(now<0||last<0||until<=last)return true
        if(boot>=0&&lastBoot>=0){
            if(boot!=lastBoot)return now<lockout(5)
            if(now<last)return true
        }else if(now<last)return now<lockout(5)
        return now<until
    }
}

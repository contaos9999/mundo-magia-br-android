package br.com.mundomagia.domain

import kotlin.math.*

/** Diagnostic orientation only. Inputs must be verified rad/s and acceleration in g. */
object ImuSensorFusion {
    data class Attitude(val w:Double,val x:Double,val y:Double,val z:Double) {
        operator fun times(b:Attitude)=Attitude(w*b.w-x*b.x-y*b.y-z*b.z,w*b.x+x*b.w+y*b.z-z*b.y,w*b.y-x*b.z+y*b.w+z*b.x,w*b.z+x*b.y-y*b.x+z*b.w)
        fun unit():Attitude { val n=sqrt(w*w+x*x+y*y+z*z); return Attitude(w/n,x/n,y/n,z/n) }
        fun inverse()=Attitude(w,-x,-y,-z)
        fun rotate(v:Vector3):Vector3 { val r=this*Attitude(0.0,v.x,v.y,v.z)*inverse();return Vector3(r.x,r.y,r.z) }
    }
    data class Frame(val t:Long,val orientation:Attitude,val gravityCorrection:Boolean)
    private fun cross(a:Vector3,b:Vector3)=Vector3(a.y*b.z-a.z*b.y,a.z*b.x-a.x*b.z,a.x*b.y-a.y*b.x)
    private fun dot(a:Vector3,b:Vector3)=a.x*b.x+a.y*b.y+a.z*b.z
    private fun unit(a:Vector3)=Vector3(a.x/a.norm(),a.y/a.norm(),a.z/a.norm())
    /** Relative yaw is unobservable from gravity; no position or authorization is produced. */
    fun estimate(profile:String,source:Source,calibration:MotionCalibration,samples:List<MotionSample>):List<Frame>? {
        if(!calibration.valid()||calibration.profile!=profile||calibration.source!=source||samples.size !in 2..2400)return null
        if(samples.any{it.t<0||!it.gyro.finite()||!it.accel.finite()||it.gyro.norm()>35||it.accel.norm()>16})return null
        if(samples.zipWithNext().any{(a,b)->b.t-a.t !in 5..100 || abs((b.t-a.t)-calibration.intervalMs)>calibration.intervalMs*.35})return null
        if(samples.last().t-samples.first().t>10000)return null
        if((samples.first().accel-calibration.gravity).norm()>.15||(samples.first().gyro-calibration.bias).norm()>.1)return null
        val g=unit(calibration.gravity);val up=Vector3(0.0,0.0,1.0);val axis=cross(g,up)
        var q=if(dot(g,up)<-.999999) Attitude(0.0,1.0,0.0,0.0) else Attitude(1+dot(g,up),axis.x,axis.y,axis.z).unit()
        val result=mutableListOf(Frame(samples.first().t,q,false))
        for(i in 1 until samples.size){
            val s=samples[i];val dt=(s.t-samples[i-1].t)/1000.0
            val measured=s.gyro-calibration.bias
            val correction=s.accel.norm() in .9..1.1
            val e=if(correction)cross(unit(s.accel),q.inverse().rotate(up)) else Vector3(0.0,0.0,0.0)
            val omega=Vector3(measured.x+e.x*.8,measured.y+e.y*.8,measured.z+e.z*.8)
            val angle=omega.norm()*dt
            if(angle>1e-12){val k=sin(angle/2)/omega.norm();q=(q*Attitude(cos(angle/2),omega.x*k,omega.y*k,omega.z*k)).unit()}
            result.add(Frame(s.t,q,correction))
        }
        return result
    }
}

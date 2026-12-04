package br.com.mundomagia.domain

/** Wall-clock and monotonic freshness for a prevalidated trust snapshot. */
class MatterTrustWindow(private val wall:Long,private val elapsed:Long,private val certificateEnd:Long){
    init{require(wall>=0&&elapsed>=0&&certificateEnd>wall)}
    fun isCurrent(nowWall:Long,nowElapsed:Long):Boolean{
        if(nowWall<wall||nowElapsed<elapsed||nowWall>=certificateEnd)return false
        val wallAge=nowWall-wall
        val elapsedAge=nowElapsed-elapsed
        return wallAge<=300_000L&&elapsedAge<=300_000L&&kotlin.math.abs(wallAge-elapsedAge)<=30_000L
    }
}

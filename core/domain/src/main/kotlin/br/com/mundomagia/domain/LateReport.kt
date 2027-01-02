package br.com.mundomagia.domain

/** Lamps and televisions tell their new state a moment after the order. Only the reading is repeated, never the order. */
object LateReport {
    const val LOOKS=5
    const val WAIT_MS=400L
    fun pause(){try{Thread.sleep(WAIT_MS)}catch(_:InterruptedException){Thread.currentThread().interrupt()}}
    /** The last state read; null when the permission ended, before or during a reading. */
    inline fun <T> look(active:()->Boolean,pause:()->Unit,read:()->T,done:(T)->Boolean):T? {
        var last:T?=null
        for(n in 1..LOOKS){
            if(!active())return null
            val seen=read()
            if(!active())return null
            last=seen
            if(done(seen)||n==LOOKS)break
            pause()
        }
        return last
    }
}

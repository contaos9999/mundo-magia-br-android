package br.com.mundomagia.domain

/** App-local gain limit, never a system-volume change or a physical-device authorization. */
object AudioSafetyPolicy {
    const val MAX_PERCENT = 35
    const val DEFAULT_PERCENT = MAX_PERCENT
    fun validCeiling(percent:Int):Boolean = percent in 0..MAX_PERCENT
    fun allowedPercent(ceiling:Int,requested:Int):Int =
        if(validCeiling(ceiling)&&requested in 0..100)minOf(ceiling,requested) else 0
    fun gain(ceiling:Int,requested:Int=100):Float = allowedPercent(ceiling,requested)/100f
}

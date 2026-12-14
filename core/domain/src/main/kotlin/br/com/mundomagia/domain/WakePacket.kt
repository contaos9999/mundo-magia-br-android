package br.com.mundomagia.domain

object WakePacket {
    fun build(mac:String):ByteArray?{
        if(!mac.matches(Regex("[0-9a-fA-F]{2}(:[0-9a-fA-F]{2}){5}")))return null
        val address=mac.split(":").map{it.toInt(16).toByte()}.toByteArray()
        if(address.all{it==0.toByte()}||(address[0].toInt() and 1)!=0)return null
        return ByteArray(102){i->if(i<6)0xff.toByte() else address[(i-6)%6]}
    }
    fun broadcast(local:ByteArray,target:ByteArray,prefix:Int):ByteArray?{
        if(local.size!=4||target.size!=4||prefix !in 16..30)return null
        fun number(a:ByteArray)=a.fold(0L){acc,b->(acc shl 8) or (b.toLong() and 255)}
        val mask=(0xffffffffL shl (32-prefix)) and 0xffffffffL
        val l=number(local);val t=number(target);val network=l and mask
        val b=network or (mask xor 0xffffffffL)
        if(t and mask!=network||t==network||t==b||t==l)return null
        return ByteArray(4){i->(b shr (24-i*8)).toByte()}
    }
}

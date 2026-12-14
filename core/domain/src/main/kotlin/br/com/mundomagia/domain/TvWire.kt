package br.com.mundomagia.domain

import java.nio.ByteBuffer
import java.security.SecureRandom
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class TvFrame(val life1:Int,val life2:Int,val turn:Int,val result:Int){
    init{require(life1 in 0..100&&life2 in 0..100&&turn in 0..20&&result in 0..3)}
    companion object{
        fun from(s:DuelState?)=if(s==null)TvFrame(100,100,0,0) else TvFrame(s.first.life,s.second.life,s.turn,when(s.outcome){null->0;DuelOutcome.FIRST_WINS->1;DuelOutcome.SECOND_WINS->2;DuelOutcome.DRAW->3})
    }
}
object TvWire {
    private val random=SecureRandom()
    fun randomBytes(n:Int)=ByteArray(n).also(random::nextBytes)
    fun keyText(key:ByteArray)=key.joinToString(""){"%02x".format(it.toInt() and 255)}
    fun parseKey(text:String):ByteArray?=text.trim().takeIf{it.matches(Regex("[0-9a-fA-F]{32}"))}?.chunked(2)?.map{it.toInt(16).toByte()}?.toByteArray()
    fun privateIp(text:String):String?{
        val parts=text.trim().split(".")
        if(parts.size!=4||parts.any{!it.matches(Regex("0|[1-9][0-9]{0,2}"))})return null
        val a=parts.map{it.toInt()};if(a.any{it !in 0..255})return null
        return text.trim().takeIf{a[0]==10||a[0]==192&&a[1]==168||a[0]==172&&a[1] in 16..31}
    }
    private fun hmac(key:ByteArray,bytes:ByteArray)=Mac.getInstance("HmacSHA256").apply{init(SecretKeySpec(key,"HmacSHA256"))}.doFinal(bytes)
    fun proof(key:ByteArray,challenge:ByteArray):ByteArray{require(key.size==16&&challenge.size==16);return hmac(key,"MMB-TV-1-proof".toByteArray()+challenge)}
    fun validProof(key:ByteArray,challenge:ByteArray,received:ByteArray)=MessageDigest.isEqual(proof(key,challenge),received)
    fun sessionKey(key:ByteArray,challenge:ByteArray)=hmac(key,"MMB-TV-1-frame".toByteArray()+challenge)
    const val FRAME_BYTES=40
    fun seal(key:ByteArray,seq:Long,frame:TvFrame):ByteArray{
        require(key.size==32&&seq>=0)
        val header=ByteBuffer.allocate(8).putLong(seq).array()+randomBytes(12)
        val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,header.copyOfRange(8,20)));c.updateAAD(header)
        return header+c.doFinal(byteArrayOf(frame.life1.toByte(),frame.life2.toByte(),frame.turn.toByte(),frame.result.toByte()))
    }
    fun open(key:ByteArray,expected:Long,packet:ByteArray):TvFrame{
        require(packet.size==40&&ByteBuffer.wrap(packet).long==expected&&expected>=0)
        val header=packet.copyOfRange(0,20)
        val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,header.copyOfRange(8,20)));c.updateAAD(header)
        val v=c.doFinal(packet,20,20).map{it.toInt() and 255}
        return TvFrame(v[0],v[1],v[2],v[3])
    }
}

package br.com.mundomagia.domain

import java.io.*
import java.math.BigInteger
import java.security.MessageDigest

/** Minimal bounded protobuf subset for Polo v2 and Android TV Remote v2. Protocol fields, not a general protobuf API. */
object AtvProtocol {
    private const val MAX=65536
    private fun varint(value:Long):ByteArray{
        require(value>=0);var v=value;val out=ByteArrayOutputStream()
        while(v>=128){out.write(((v and 127) or 128).toInt());v=v ushr 7};out.write(v.toInt());return out.toByteArray()
    }
    private fun readVarint(input:InputStream):Long{
        var result=0L
        repeat(5){i->val b=input.read();if(b<0)throw EOFException()
            result=result or ((b and 127).toLong() shl (7*i))
            if(b and 128==0){require(result<=0xffffffffL);return result}
        };error("varint")
    }
    fun number(field:Int,value:Int)=varint(field.toLong()*8)+varint(value.toLong())
    fun bytes(field:Int,value:ByteArray):ByteArray{
        require(field in 1..2048&&value.size<=MAX);return varint(field.toLong()*8+2)+varint(value.size.toLong())+value
    }
    fun string(field:Int,value:String)=bytes(field,value.toByteArray(Charsets.UTF_8))
    data class Field(val tag:Int,val value:Long?,val data:ByteArray?)
    fun decode(data:ByteArray):List<Field>{
        require(data.size<=MAX);val input=ByteArrayInputStream(data);val out=mutableListOf<Field>()
        fun exact(n:Int):ByteArray{require(n>=0&&n<=input.available());return ByteArray(n).also{if(n>0)require(input.read(it)==n)}}
        while(input.available()>0){
            require(out.size<256)
            val key=readVarint(input);val tag=(key ushr 3).toInt();require(tag>0)
            out.add(when((key and 7).toInt()){
                0->Field(tag,readVarint(input),null)
                2->Field(tag,null,exact(readVarint(input).toInt()))
                1->Field(tag,null,exact(8))
                5->Field(tag,null,exact(4))
                else->error("wire")
            })
        };return out
    }
    fun value(fields:List<Field>,tag:Int):Long?=fields.singleOrNull{it.tag==tag}?.value
    fun child(fields:List<Field>,tag:Int):ByteArray?=fields.singleOrNull{it.tag==tag}?.data
    fun frame(input:InputStream):ByteArray{
        val n=readVarint(input);require(n in 1..MAX.toLong())
        val data=ByteArray(n.toInt());DataInputStream(input).readFully(data);return data
    }
    fun send(output:OutputStream,data:ByteArray){
        require(data.size in 1..MAX);output.write(varint(data.size.toLong()));output.write(data);output.flush()
    }
    fun pairing(field:Int,body:ByteArray)=number(1,2)+number(2,200)+bytes(field,body)
    fun ack(data:ByteArray,expected:Int):ByteArray{
        val fields=decode(data)
        require(value(fields,1)==2L&&value(fields,2)==200L)
        return child(fields,expected)?:error("unexpected pairing response")
    }
    fun request()=pairing(10,string(1,"atvremote")+string(2,"Mundo Magia BR"))
    private fun hexEncoding()=number(1,3)+number(2,6)
    fun options()=pairing(20,bytes(1,hexEncoding())+number(3,1))
    fun config()=pairing(30,bytes(1,hexEncoding())+number(2,1))
    fun compatibleOptions(raw:ByteArray):Boolean=decode(raw).filter{it.tag==2}.any{f->
        f.data?.let{val fields=decode(it);value(fields,1)==3L&&value(fields,2)==6L}==true
    }
    fun secret(clientN:BigInteger,clientE:BigInteger,serverN:BigInteger,serverE:BigInteger,code:String):ByteArray?{
        if(!code.matches(Regex("[0-9a-fA-F]{6}")))return null
        val h=MessageDigest.getInstance("SHA-256")
        for(n in listOf(clientN,clientE,serverN,serverE)){
            if(n.signum()<=0)return null
            val b=n.toByteArray();h.update(if(b.size>1&&b[0]==0.toByte())b.copyOfRange(1,b.size) else b)
        }
        h.update(byteArrayOf(code.substring(2,4).toInt(16).toByte(),code.substring(4,6).toInt(16).toByte()))
        val hash=h.digest()
        return hash.takeIf{it[0].toInt() and 255==code.substring(0,2).toInt(16)}
    }
    const val FEATURES=35 // ping, key, power; no microphone, IME or volume.
    fun configuration(features:Int)=bytes(1,number(1,features)+bytes(2,number(3,1)+string(4,"1")+string(5,"br.com.mundomagia.app")+string(6,"1.0")))
    fun active(features:Int)=bytes(2,number(1,features))
    fun pong(id:Int)=bytes(9,number(1,id))
    fun power(wake:Boolean)=bytes(10,number(1,if(wake)224 else 223)+number(2,3))
}

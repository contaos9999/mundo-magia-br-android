package br.com.mundomagia.domain

import java.math.BigInteger

/** Stores the last accepted full direct CRL per issuer, not per device or URL. */
object MatterRevocationLedger {
    data class Record(val issuerKeyId:String,val proof:DirectMatterCrl.Proof)
    const val CLOCK_KEY="mmb/crl-clock"
    fun key(issuerKeyId:String):String {
        require(issuerKeyId.matches(Regex("[0-9a-f]{40}")))
        return "mmb/crl/$issuerKeyId"
    }
    fun encode(stamp:DirectMatterCrl.Stamp):String {
        require(stamp.number.signum()>=0&&stamp.number.bitLength()<=160)
        require(stamp.thisUpdate>=0&&stamp.nextUpdate>stamp.thisUpdate)
        require(stamp.digest.matches(Regex("[0-9a-f]{64}")))
        return "1|${stamp.number}|${stamp.thisUpdate}|${stamp.nextUpdate}|${stamp.digest}"
    }
    fun decode(value:String):DirectMatterCrl.Stamp {
        require(value.length<=150)
        val parts=value.split('|')
        require(parts.size==5&&parts[0]=="1")
        val stamp=DirectMatterCrl.Stamp(BigInteger(parts[1]),parts[2].toLong(),parts[3].toLong(),parts[4])
        require(encode(stamp)==value)
        return stamp
    }
    /** Call under a storage transaction; persist every returned entry atomically before use.
     * Invalid/stale records and clock regression fail closed. No deletion on failure.
     */
    fun updates(records:List<Record>,now:Long,read:(String)->String?):Map<String,String>{
        require(records.size in 1..2&&records.map{it.issuerKeyId}.distinct().size==records.size&&now>=0)
        val lastWall=read(CLOCK_KEY)?.let{value->value.toLong().also{require(it>=0&&it.toString()==value)}}
        require(lastWall==null||now>=lastWall)
        val result=linkedMapOf(CLOCK_KEY to now.toString())
        for((id,proof) in records){
            val k=key(id)
            require(proof.fresh(now))
            val next=proof.stamp
            val prior=read(k)?.let(::decode)
            if(prior!=null){
                require(next.number>=prior.number&&next.thisUpdate>=prior.thisUpdate)
                if(next.number==prior.number)require(next==prior)
            }
            result[k]=encode(next)
        }
        return result
    }
}

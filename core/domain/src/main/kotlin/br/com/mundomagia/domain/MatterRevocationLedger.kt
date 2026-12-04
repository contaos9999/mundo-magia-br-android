package br.com.mundomagia.domain

import java.math.BigInteger

/** Stores the last accepted full direct CRL per issuer, not per device or URL. */
object MatterRevocationLedger {
    data class Record(val issuerKeyId:String,val proof:DirectMatterCrl.Proof)
    const val MAX_CANDIDATES=4
    private const val MAX_RECORDS=2*MAX_CANDIDATES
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
    /** A shared PAA can occur in several candidate chains, but never with conflicting proof. */
    fun coherentRecords(records:List<Record>):List<Record>{
        require(records.size in 1..MAX_RECORDS)
        val unique=linkedMapOf<String,Record>()
        for(record in records){
            require(record.issuerKeyId==record.proof.issuerKeyId)
            key(record.issuerKeyId)
            val previous=unique.putIfAbsent(record.issuerKeyId,record)
            if(previous!=null)require(previous.proof.issuerDigest==record.proof.issuerDigest&&previous.proof.stamp==record.proof.stamp)
        }
        return unique.values.toList()
    }
    /** Call under a storage transaction; persist every returned entry atomically before use.
     * Invalid/stale records and clock regression fail closed. No deletion on failure.
     */
    fun updates(records:List<Record>,now:Long,read:(String)->String?):Map<String,String>{
        require(records.size in 1..MAX_RECORDS&&records.map{it.issuerKeyId}.distinct().size==records.size&&now>=0)
        val lastWall=read(CLOCK_KEY)?.let{value->value.toLong().also{require(it>=0&&it.toString()==value)}}
        require(lastWall==null||now>=lastWall)
        val result=linkedMapOf(CLOCK_KEY to now.toString())
        for((id,proof) in records){
            require(id==proof.issuerKeyId)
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

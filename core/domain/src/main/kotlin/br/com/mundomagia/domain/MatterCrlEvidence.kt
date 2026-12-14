package br.com.mundomagia.domain

/** A signature-verified CRL stamp, bound to the actual signing certificate. */
sealed interface MatterCrlEvidence {
    val stamp:DirectMatterCrl.Stamp
    val issuerDigest:String
    val issuerKeyId:String
    fun fresh(now:Long):Boolean=now>=stamp.thisUpdate&&now<stamp.nextUpdate
}

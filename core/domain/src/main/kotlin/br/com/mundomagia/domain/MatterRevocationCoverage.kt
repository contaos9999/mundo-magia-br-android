package br.com.mundomagia.domain

import java.security.cert.X509Certificate

/** Coverage is bound to an authority; the ledger records each actual signer independently. */
class MatterRevocationCoverage private constructor(private val direct:DirectMatterCrl.Proof,private val indirect:IndirectMatterCrl.Proof?){
    val authorityDigest=direct.issuerDigest
    fun fresh(now:Long)=direct.fresh(now)&&(indirect?.fresh(now)!=false)
    fun covers(target:X509Certificate,now:Long)=fresh(now)&&(indirect?.covers(target,now)?: (target.getExtensionValue("2.5.29.31")==null))
    fun contains(target:X509Certificate)=direct.contains(target.serialNumber)||(indirect?.contains(target.serialNumber)==true)
    fun records()=listOfNotNull(direct,indirect).map{MatterRevocationLedger.Record(it.issuerKeyId,it)}
    companion object{
        fun direct(proof:DirectMatterCrl.Proof)=MatterRevocationCoverage(proof,null)
        fun delegated(direct:DirectMatterCrl.Proof,proof:IndirectMatterCrl.Proof):MatterRevocationCoverage{
            require(proof.boundTo(direct))
            return MatterRevocationCoverage(direct,proof)
        }
    }
}

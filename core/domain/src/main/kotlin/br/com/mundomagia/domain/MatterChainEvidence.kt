package br.com.mundomagia.domain

import java.security.cert.X509Certificate
import java.util.Date

/** An in-memory, bounded review of one exact PAA/PAI pair. The caller must obtain
 * root and point approval from an authenticated production DCL source, and commit
 * each CRL high-water stamp before exposing this object to the native controller.
 * Does not verify Matter challenge, nonce or CD; native attestation remains mandatory.
 */
class MatterChainEvidence private constructor(
    private val paa:X509Certificate, private val pai:X509Certificate,
    private val paaProof:MatterRevocationCoverage, private val paiProof:MatterRevocationCoverage,
    private val vendor:Int, private val product:Int,
    private val observedWall:Long, private val observedElapsed:Long
){
    private val rootId=DirectMatterCrl.subjectKeyId(paa)
    private val paiBytes=pai.encoded.clone()
    private fun current(wall:Long,elapsed:Long):Boolean=runCatching{
        require(wall>=observedWall&&elapsed>=observedElapsed)
        val wallAge=wall-observedWall;val elapsedAge=elapsed-observedElapsed
        require(wallAge<=MAX_AGE&&elapsedAge<=MAX_AGE&&kotlin.math.abs(wallAge-elapsedAge)<=CLOCK_TOLERANCE)
        paa.checkValidity(Date(wall));pai.checkValidity(Date(wall))
        paaProof.covers(pai,wall)&&paiProof.fresh(wall)&&!paaProof.contains(pai)
    }.getOrDefault(false)
    fun rootFor(skid:ByteArray,wall:Long,elapsed:Long):ByteArray?{
        if(skid.size!=20||!current(wall,elapsed))return null
        val hex=skid.joinToString(""){"%02x".format(it.toInt() and 255)}
        return paa.encoded.clone().takeIf{hex==rootId}
    }
    fun checkDevice(dacDer:ByteArray,paiDer:ByteArray,wall:Long,elapsed:Long):Boolean=runCatching{
        require(current(wall,elapsed)&&paiBytes.contentEquals(paiDer))
        val dac=DirectMatterCrl.certificate(dacDer)
        requireRole(dac,Role.DAC,wall)
        require(DirectMatterCrl.matterId(dac,false)==vendor&&DirectMatterCrl.matterId(dac,true)==product)
        require(paiProof.covers(dac,wall))
        signedBy(dac,pai)
        !paiProof.contains(dac)
    }.getOrDefault(false)
    private enum class Role{PAA,PAI,DAC}
    companion object {
        private const val MAX_AGE=300_000L
        private const val CLOCK_TOLERANCE=30_000L
        private const val SIG="1.2.840.10045.4.3.2"
        private val critical=setOf("2.5.29.19","2.5.29.15","2.5.29.14","2.5.29.35")
        private fun requireRole(cert:X509Certificate,role:Role,wall:Long){
            cert.checkValidity(Date(wall))
            require(cert.serialNumber.signum()>0&&cert.sigAlgOID==SIG)
            require(DirectMatterCrl.isP256(cert))
            require(cert.criticalExtensionOIDs.orEmpty().containsAll(setOf("2.5.29.19","2.5.29.15")))
            require(cert.criticalExtensionOIDs.orEmpty().all{it in critical})
            val use=requireNotNull(cert.keyUsage)
            when(role){
                Role.PAA->require(cert.basicConstraints==1||cert.basicConstraints==Int.MAX_VALUE)
                Role.PAI->require(cert.basicConstraints==0)
                Role.DAC->require(cert.basicConstraints<0)
            }
            if(role==Role.DAC)require(use.getOrNull(0)==true&&use.getOrNull(5)!=true&&use.getOrNull(6)!=true)
            else require(use.getOrNull(5)==true&&use.getOrNull(6)==true)
            DirectMatterCrl.subjectKeyId(cert)
        }
        private fun signedBy(cert:X509Certificate,issuer:X509Certificate){
            require(cert.issuerX500Principal==issuer.subjectX500Principal)
            require(DirectMatterCrl.authorityKeyId(cert)==DirectMatterCrl.subjectKeyId(issuer))
            cert.verify(issuer.publicKey)
        }
        fun fromReviewedDirectChain(paa:X509Certificate,pai:X509Certificate,
            paaProof:DirectMatterCrl.Proof,paiProof:DirectMatterCrl.Proof,
            vendor:Int,product:Int,observedWall:Long,observedElapsed:Long):MatterChainEvidence =
            requireNotNull(reviewedDirectChainOrNull(paa,pai,paaProof,paiProof,vendor,product,observedWall,observedElapsed))

        /** Null only for a structurally verified chain with an explicitly revoked PAI.
         * This lets callers persist the signed revocation before denying the device.
         */
        fun reviewedDirectChainOrNull(paa:X509Certificate,pai:X509Certificate,
            paaProof:DirectMatterCrl.Proof,paiProof:DirectMatterCrl.Proof,
            vendor:Int,product:Int,observedWall:Long,observedElapsed:Long):MatterChainEvidence? =
            reviewedChainOrNull(paa,pai,MatterRevocationCoverage.direct(paaProof),MatterRevocationCoverage.direct(paiProof),vendor,product,observedWall,observedElapsed)

        fun reviewedChainOrNull(paa:X509Certificate,pai:X509Certificate,
            paaProof:MatterRevocationCoverage,paiProof:MatterRevocationCoverage,
            vendor:Int,product:Int,observedWall:Long,observedElapsed:Long):MatterChainEvidence?{
            require(vendor in 1..65535&&product in 1..65535&&observedWall>=0&&observedElapsed>=0)
            requireRole(paa,Role.PAA,observedWall);requireRole(pai,Role.PAI,observedWall)
            require(paa.issuerX500Principal==paa.subjectX500Principal);paa.verify(paa.publicKey)
            if(paa.getExtensionValue("2.5.29.35")!=null)require(DirectMatterCrl.authorityKeyId(paa)==DirectMatterCrl.subjectKeyId(paa))
            require(DirectMatterCrl.matterId(paa,false) in listOf(null,vendor)&&DirectMatterCrl.matterId(paa,true)==null)
            require(DirectMatterCrl.matterId(pai,false)==vendor&&DirectMatterCrl.matterId(pai,true) in listOf(null,product))
            signedBy(pai,paa)
            require(paaProof.authorityDigest==DirectMatterCrl.digest(paa.encoded)&&paiProof.authorityDigest==DirectMatterCrl.digest(pai.encoded))
            require(paaProof.covers(pai,observedWall)&&paiProof.fresh(observedWall))
            if(paaProof.contains(pai))return null
            return MatterChainEvidence(paa,pai,paaProof,paiProof,vendor,product,observedWall,observedElapsed)
        }
    }
}

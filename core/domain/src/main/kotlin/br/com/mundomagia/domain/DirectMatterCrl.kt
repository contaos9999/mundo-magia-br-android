package br.com.mundomagia.domain

import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.cert.X509CRL
import java.security.interfaces.ECPublicKey
import java.security.AlgorithmParameters
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.util.Date

/** Local verification of a complete, unpartitioned direct CRL. Not device attestation.
 * The caller must establish issuer identity and DCL distribution coverage independently.
 */
object DirectMatterCrl {
    private const val SKID="2.5.29.14"
    private const val AKID="2.5.29.35"
    private const val NUMBER="2.5.29.20"
    private const val IDP="2.5.29.28"
    private const val DELTA="2.5.29.27"
    private const val CERT_ISSUER="2.5.29.29"
    private const val FRESHEST="2.5.29.46"
    private const val ECDSA_SHA256="1.2.840.10045.4.3.2"
    private const val MAX_BYTES=4*1024*1024
    private val p256:ECParameterSpec by lazy {
        AlgorithmParameters.getInstance("EC").apply{init(ECGenParameterSpec("secp256r1"))}
            .getParameterSpec(ECParameterSpec::class.java)
    }
    data class Stamp(val number:BigInteger,val thisUpdate:Long,val nextUpdate:Long,val digest:String)
    class Proof internal constructor(val stamp:Stamp,val issuerDigest:String,val issuerKeyId:String,private val revoked:Set<BigInteger>){
        fun contains(serial:BigInteger)=serial in revoked
        fun fresh(now:Long)=now>=stamp.thisUpdate&&now<stamp.nextUpdate
        fun serials():Set<BigInteger> = revoked.toSet()
    }
    // Minimal strict DER reader for extension values. No indefinite or nonminimal lengths.
    private class Der(private val bytes:ByteArray){
        private var at=0
        fun read(tag:Int):ByteArray{
            require(at+2<=bytes.size && bytes[at++].toInt() and 255==tag)
            val first=bytes[at++].toInt() and 255
            val length=if(first<128)first else{
                val count=first and 127
                require(count in 1..3 && at+count<=bytes.size && bytes[at].toInt()!=0)
                var size=0
                repeat(count){size=(size shl 8) or (bytes[at++].toInt() and 255)}
                require(size>=128);size
            }
            require(length<=bytes.size-at)
            return bytes.copyOfRange(at,at+length).also{at+=length}
        }
        fun done(){require(at==bytes.size)}
        fun more()=at<bytes.size
        fun peek()=bytes[at].toInt() and 255
    }
    private fun unwrap(bytes:ByteArray,tag:Int):ByteArray=Der(bytes).let{r->r.read(tag).also{r.done()}}
    private fun ext(value:ByteArray?,tag:Int):ByteArray=unwrap(unwrap(requireNotNull(value),4),tag)
    private fun integer(raw:ByteArray):BigInteger{
        require(raw.isNotEmpty()&&raw.size<=21&&raw[0].toInt() and 128==0)
        require(raw.size==1||raw[0].toInt()!=0||raw[1].toInt() and 128!=0)
        return BigInteger(raw)
    }
    fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
    fun subjectKeyId(cert:X509Certificate):String=ext(cert.getExtensionValue(SKID),4).also{require(it.size==20)}.joinToString(""){"%02x".format(it.toInt() and 255)}
    fun authorityKeyId(cert:X509Certificate):String=unwrap(ext(cert.getExtensionValue(AKID),48),128).also{require(it.size==20)}.joinToString(""){"%02x".format(it.toInt() and 255)}
    /** Only explicit Matter VID/PID attributes; legacy CN encoding remains unsupported. */
    fun matterId(cert:X509Certificate,product:Boolean):Int?{
        val oid=byteArrayOf(0x2b,6,1,4,1,0x82.toByte(),0xa2.toByte(),0x7c,2,if(product)2 else 1)
        val names=Der(unwrap(cert.subjectX500Principal.encoded,48))
        var found:Int?=null
        while(names.more()){
            val set=Der(names.read(49))
            while(set.more()){
                val attr=Der(set.read(48))
                val id=attr.read(6)
                val tag=attr.peek();val value=attr.read(tag);attr.done()
                if(id.contentEquals(oid)){
                    require(found==null&&tag in listOf(12,19)&&value.size==4)
                    val hex=value.toString(Charsets.US_ASCII)
                    require(hex.matches(Regex("[0-9A-Fa-f]{4}")))
                    found=hex.toInt(16)
                }
            }
        }
        return found
    }
    fun isP256(cert:X509Certificate):Boolean{
        val params=(cert.publicKey as? ECPublicKey)?.params?:return false
        return params.curve==p256.curve&&params.generator==p256.generator&&params.order==p256.order&&params.cofactor==p256.cofactor
    }
    fun certificate(der:ByteArray):X509Certificate{
        require(der.size in 1..8192)
        val input=ByteArrayInputStream(der)
        val cert=CertificateFactory.getInstance("X.509").generateCertificate(input) as X509Certificate
        require(input.available()==0&&cert.encoded.contentEquals(der))
        return cert
    }
    fun verify(raw:ByteArray,issuer:X509Certificate,now:Long,previous:Stamp?=null):Proof{
        require(raw.size in 1..MAX_BYTES&&now>=0)
        issuer.checkValidity(Date(now))
        val key=issuer.publicKey as? ECPublicKey?:error("Unsupported issuer key")
        require(isP256(issuer))
        require(issuer.basicConstraints>=0&&issuer.keyUsage?.getOrNull(6)==true)
        val skid=ext(issuer.getExtensionValue(SKID),4)
        require(skid.size==20)
        val input=ByteArrayInputStream(raw)
        val crl=CertificateFactory.getInstance("X.509").generateCRL(input) as X509CRL
        require(input.available()==0&&crl.encoded.contentEquals(raw)&&crl.version==2)
        require(crl.issuerX500Principal==issuer.subjectX500Principal&&crl.sigAlgOID==ECDSA_SHA256)
        require(ext(crl.getExtensionValue(AKID),48).let{seq->unwrap(seq,128)}.contentEquals(skid))
        crl.verify(key)
        // Do not interpret indirect, partitioned or delta lists as full coverage.
        require(listOf(IDP,DELTA,FRESHEST).all{crl.getExtensionValue(it)==null})
        require(crl.criticalExtensionOIDs.orEmpty().all{it==AKID||it==NUMBER})
        val last=crl.thisUpdate.time
        val end=requireNotNull(crl.nextUpdate).time
        require(last<=now&&now<end&&last<end)
        val stamp=Stamp(integer(ext(crl.getExtensionValue(NUMBER),2)),last,end,
            digest(raw))
        // A previous stamp must come from a trusted, durable high-water mark for the same issuer.
        if(previous!=null){
            require(stamp.number>=previous.number&&stamp.thisUpdate>=previous.thisUpdate)
            if(stamp.number==previous.number)require(stamp==previous)
        }
        val revoked=mutableSetOf<BigInteger>()
        for(entry in crl.revokedCertificates.orEmpty()){
            require(entry.serialNumber.signum()>0&&entry.revocationDate.time<=now)
            require(entry.certificateIssuer==null&&entry.getExtensionValue(CERT_ISSUER)==null&&entry.criticalExtensionOIDs.orEmpty().isEmpty())
            require(entry.revocationReason!=java.security.cert.CRLReason.REMOVE_FROM_CRL)
            require(revoked.add(entry.serialNumber))
        }
        return Proof(stamp,digest(issuer.encoded),subjectKeyId(issuer),revoked.toSet())
    }
}

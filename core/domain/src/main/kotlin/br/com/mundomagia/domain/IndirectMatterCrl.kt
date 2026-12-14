package br.com.mundomagia.domain

import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.cert.X509CRL
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Date
import javax.security.auth.x500.X500Principal

/** Complete, unpartitioned, single-authority delegated CRL subset.
 * The authenticated DCL must separately bind both exact distribution points.
 * No missing signer-revocation evidence, delta lists, or reason partitions are accepted.
 */
object IndirectMatterCrl {
    private const val DP="2.5.29.31"
    private const val IDP="2.5.29.28"
    private const val AKID="2.5.29.35"
    private const val NUM="2.5.29.20"
    private const val SIG="1.2.840.10045.4.3.2"
    private class Der(private val data:ByteArray){
        private var p=0
        fun more()=p<data.size
        fun peek():Int{require(more());return data[p].toInt() and 255}
        fun read(tag:Int):ByteArray{
            require(peek()==tag&&p+2<=data.size);p++
            val first=data[p++].toInt() and 255
            val n=if(first<128)first else{
                val c=first and 127;require(c in 1..3&&p+c<=data.size&&data[p]!=0.toByte())
                var len=0;repeat(c){len=(len shl 8) or (data[p++].toInt() and 255)};require(len>=128);len
            }
            require(n<=data.size-p);return data.copyOfRange(p,p+n).also{p+=n}
        }
        fun done(){require(!more())}
    }
    private fun one(raw:ByteArray,tag:Int)=Der(raw).let{r->r.read(tag).also{r.done()}}
    private fun ext(raw:ByteArray?,tag:Int)=one(one(requireNotNull(raw),4),tag)
    private fun der(tag:Int,value:ByteArray):ByteArray{
        val n=value.size
        val len=when{n<128->byteArrayOf(n.toByte());n<256->byteArrayOf(0x81.toByte(),n.toByte());else->{require(n<=65535);byteArrayOf(0x82.toByte(),(n shr 8).toByte(),n.toByte())}}
        return byteArrayOf(tag.toByte())+len+value
    }
    private fun integer(v:ByteArray):BigInteger{
        require(v.isNotEmpty()&&v.size<=21&&v[0].toInt() and 128==0)
        require(v.size==1||v[0]!=0.toByte()||v[1].toInt() and 128!=0)
        return BigInteger(v).also{require(it.bitLength()<=160)}
    }
    private fun pointName(url:String):ByteArray{
        require(url.length in 1..2048&&url.all{it in '!'..'~'})
        return der(0xa0,der(0xa0,der(0x86,url.toByteArray(Charsets.US_ASCII))))
    }
    private fun matchesPoint(cert:X509Certificate,url:String,signer:X500Principal?):Boolean{
        val full=pointName(url)+(signer?.let{der(0xa2,der(0xa4,it.encoded))}?:byteArrayOf())
        return cert.getExtensionValue(DP)?.contentEquals(der(4,der(48,der(48,full))))==true
    }
    private fun certificateRole(cert:X509Certificate,now:Long){
        cert.checkValidity(Date(now));require(now<cert.notAfter.time&&cert.serialNumber.signum()>0&&cert.sigAlgOID==SIG&&DirectMatterCrl.isP256(cert))
        val critical=cert.criticalExtensionOIDs.orEmpty()
        require(critical.containsAll(setOf("2.5.29.19","2.5.29.15"))&&critical.all{it in setOf("2.5.29.19","2.5.29.15","2.5.29.14",AKID,DP)})
        DirectMatterCrl.subjectKeyId(cert)
    }
    private fun issued(cert:X509Certificate,authority:X509Certificate){
        require(cert.issuerX500Principal.encoded.contentEquals(authority.subjectX500Principal.encoded))
        require(DirectMatterCrl.authorityKeyId(cert)==DirectMatterCrl.subjectKeyId(authority));cert.verify(authority.publicKey)
    }
    private fun time(reader:Der):Long{
        val tag=reader.peek();require(tag==23||tag==24)
        val text=reader.read(tag).toString(Charsets.US_ASCII)
        require(text.matches(if(tag==23)Regex("[0-9]{12}Z") else Regex("[0-9]{14}Z")))
        val value=if(tag==23){(if(text.take(2).toInt()<50)"20" else "19")+text}else text
        return LocalDateTime.parse(value,DateTimeFormatter.ofPattern("uuuuMMddHHmmss'Z'").withResolverStyle(ResolverStyle.STRICT)).toInstant(ZoneOffset.UTC).toEpochMilli()
    }
    private fun revoked(crl:X509CRL,authority:X509Certificate,signer:X509Certificate,now:Long):Set<BigInteger>{
        val tbs=Der(one(crl.tbsCertList,48));require(integer(tbs.read(2))==BigInteger.ONE)
        tbs.read(48);require(tbs.read(48).contentEquals(one(signer.subjectX500Principal.encoded,48)))
        require(time(tbs)==crl.thisUpdate.time&&time(tbs)==crl.nextUpdate.time)
        var issuer=signer.subjectX500Principal
        val seen=mutableSetOf<Pair<X500Principal,BigInteger>>();val serials=mutableSetOf<BigInteger>()
        if(tbs.peek()==48){
            val entries=Der(tbs.read(48))
            while(entries.more()){
                val entry=Der(entries.read(48));val serial=integer(entry.read(2));require(serial.signum()>0&&time(entry)<=now)
                if(entry.more()){
                    val extensions=Der(entry.read(48));val oids=mutableSetOf<String>()
                    while(extensions.more()){
                        val e=Der(extensions.read(48));val oid=e.read(6).joinToString(""){"%02x".format(it.toInt() and 255)}
                        require(oids.add(oid));val critical=if(e.peek()==1){require(e.read(1).contentEquals(byteArrayOf(-1)));true}else false
                        val value=e.read(4);e.done()
                        when(oid){
                            "551d1d"->{require(critical);issuer=X500Principal(one(one(value,48),0xa4))}
                            "551d15"->{require(!critical);val reason=integer(one(value,10));require(reason.toInt() in setOf(0,1,2,3,4,5,6,9,10)&&reason.bitLength()<=4)}
                            else->require(!critical)
                        }
                    }
                }
                entry.done();require(issuer.encoded.contentEquals(authority.subjectX500Principal.encoded)||issuer.encoded.contentEquals(signer.subjectX500Principal.encoded))
                require(seen.add(issuer to serial));if(issuer.encoded.contentEquals(authority.subjectX500Principal.encoded))serials.add(serial)
            }
        }
        tbs.read(0xa0);tbs.done();return serials.toSet()
    }
    class Proof internal constructor(override val stamp:DirectMatterCrl.Stamp,override val issuerDigest:String,override val issuerKeyId:String,
        private val authority:X509Certificate,private val signer:X509Certificate,private val direct:DirectMatterCrl.Proof,
        private val url:String,private val caOnly:Boolean,private val serials:Set<BigInteger>):MatterCrlEvidence{
        val authorityDigest=DirectMatterCrl.digest(authority.encoded)
        internal fun boundTo(proof:DirectMatterCrl.Proof)=direct.issuerDigest==proof.issuerDigest&&direct.issuerKeyId==proof.issuerKeyId&&direct.stamp==proof.stamp
        override fun fresh(now:Long)=super.fresh(now)&&direct.fresh(now)&&runCatching{certificateRole(authority,now);certificateRole(signer,now);true}.getOrDefault(false)
        fun covers(target:X509Certificate,now:Long):Boolean=runCatching{
            require(fresh(now)&&target.serialNumber!=signer.serialNumber&&((target.basicConstraints>=0)==caOnly))
            certificateRole(target,now);issued(target,authority);matchesPoint(target,url,signer.subjectX500Principal)
        }.getOrDefault(false)
        fun contains(serial:BigInteger)=direct.contains(serial)||serial in serials
    }
    fun verify(raw:ByteArray,authority:X509Certificate,signer:X509Certificate,direct:DirectMatterCrl.Proof,directUrl:String,url:String,caOnly:Boolean,now:Long):Proof{
        require(raw.size in 1..4*1024*1024&&now>=0&&url!=directUrl)
        certificateRole(authority,now);certificateRole(signer,now);issued(signer,authority)
        require(authority.basicConstraints>=0&&authority.keyUsage?.getOrNull(5)==true&&signer.basicConstraints<0&&signer.keyUsage?.getOrNull(6)==true&&signer.keyUsage?.getOrNull(5)!=true)
        require(authority.subjectX500Principal!=signer.subjectX500Principal&&DirectMatterCrl.subjectKeyId(authority)!=DirectMatterCrl.subjectKeyId(signer))
        require(direct.issuerDigest==DirectMatterCrl.digest(authority.encoded)&&direct.issuerKeyId==DirectMatterCrl.subjectKeyId(authority)&&direct.fresh(now)&&!direct.contains(signer.serialNumber)&&matchesPoint(signer,directUrl,null))
        val input=ByteArrayInputStream(raw);val crl=CertificateFactory.getInstance("X.509").generateCRL(input) as X509CRL
        require(input.available()==0&&crl.encoded.contentEquals(raw)&&crl.version==2&&crl.issuerX500Principal.encoded.contentEquals(signer.subjectX500Principal.encoded)&&crl.sigAlgOID==SIG)
        val keyId=one(ext(crl.getExtensionValue(AKID),48),128).joinToString(""){"%02x".format(it.toInt() and 255)}
        require(keyId==DirectMatterCrl.subjectKeyId(signer));crl.verify(signer.publicKey)
        require(crl.getExtensionValue("2.5.29.27")==null&&crl.getExtensionValue("2.5.29.46")==null)
        require(crl.criticalExtensionOIDs.orEmpty().contains(IDP)&&crl.criticalExtensionOIDs.orEmpty().all{it in setOf(IDP,AKID,NUM)})
        val idp=Der(ext(crl.getExtensionValue(IDP),48));require(der(0xa0,idp.read(0xa0)).contentEquals(pointName(url)))
        if(idp.peek() in setOf(0x81,0x82)){require(idp.read(if(caOnly)0x82 else 0x81).contentEquals(byteArrayOf(-1)))}
        require(idp.read(0x84).contentEquals(byteArrayOf(-1)));idp.done()
        val start=crl.thisUpdate.time;val end=requireNotNull(crl.nextUpdate).time;require(start<=now&&now<end)
        val stamp=DirectMatterCrl.Stamp(integer(ext(crl.getExtensionValue(NUM),2)),start,end,DirectMatterCrl.digest(raw))
        return Proof(stamp,DirectMatterCrl.digest(signer.encoded),keyId,authority,signer,direct,url,caOnly,revoked(crl,authority,signer,now))
    }
}

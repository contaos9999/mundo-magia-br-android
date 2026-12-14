package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import br.com.mundomagia.domain.DirectMatterCrl
import br.com.mundomagia.domain.IndirectMatterCrl
import br.com.mundomagia.domain.MatterRevocationCoverage
import br.com.mundomagia.domain.MatterChainEvidence
import br.com.mundomagia.domain.MatterCrlPointIdentity
import br.com.mundomagia.domain.MatterRevocationLedger
import br.com.mundomagia.domain.MatterTrustWindow
import chip.devicecontroller.AttestationTrustStoreDelegate
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Proxy
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Date
import java.util.concurrent.TimeUnit
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Production DCL read-only preflight. TLS authenticates the official API endpoint;
 * this is not an independently verified consensus proof of the distributed ledger.
 * Exact direct CRLs and a complete delegated subset with independently reviewed
 * signer-revocation evidence are supported. Incomplete points still fail closed.
 */
internal object MatterProductionTrust {
    private const val DCL="on.dcl.csa-iot.org"
    private const val CD_SKID="97e469d0c50414c26fc701f77e947739098df6a5"
    private const val CD_ROOT_SHA="cab05eaef4acbf0eedd635f9144465e07f42179c6933e45f07bdc7ff23804ca5"
    private const val MAX_BYTES=4*1024*1024
    private const val MAX_TOTAL=16*1024*1024
    private val crlHosts=setOf("crl.matter.webpki.net","www.gstatic.com","pki.strongkey.com",
        "crl.snowballtech.com","certs.prod.security.irobotapi.com","crl.matter.edgelock2go.com",
        "download.schneider-electric.com","crl.midea.com","matter-pki.coolkit.cc","eds.st.com","www.amebaiot.com.cn")
    private fun normalizeSkid(value:String):String=value.replace(":","").lowercase().also{require(it.matches(Regex("[0-9a-f]{40}")))}
    private fun pem(value:String):X509Certificate{
        require(value.length<=8192)
        val match=Regex("""\s*-----BEGIN CERTIFICATE-----([A-Za-z0-9+/=\r\n\t ]+)-----END CERTIFICATE-----\s*""").matchEntire(value)?:error("Invalid certificate envelope")
        val raw=Base64.getDecoder().decode(match.groupValues[1].replace(Regex("[\\r\\n\\t ]"),""))
        return DirectMatterCrl.certificate(raw)
    }
    internal fun publicV4(address:Inet4Address):Boolean{
        val b=address.address.map{it.toInt() and 255}
        val a=b[0];val c=b[1];val d=b[2]
        return a in 1..223&&a !in setOf(10,127)&&
            !(a==100&&c in 64..127)&&!(a==169&&c==254)&&!(a==172&&c in 16..31)&&
            !(a==192&&(c==168||c==0||c==88&&d==99))&&
            !(a==198&&(c==18||c==19||c==51&&d==100))&&!(a==203&&c==0&&d==113)&&
            !address.isAnyLocalAddress&&!address.isLoopbackAddress&&!address.isLinkLocalAddress&&!address.isSiteLocalAddress&&!address.isMulticastAddress
    }
    private fun url(value:String,hosts:Set<String>):HttpUrl{
        require(value.length in 1..2048)
        val parsed=value.toHttpUrl()
        require(parsed.isHttps&&parsed.host in hosts&&parsed.port==443&&parsed.username.isEmpty()&&parsed.password.isEmpty()&&parsed.fragment==null)
        return parsed
    }
    private class Transport(private val active:()->Boolean){
        private var total=0
        private val beganElapsed=SystemClock.elapsedRealtime()
        private val beganWall=System.currentTimeMillis()
        private val deadline=beganElapsed+120_000
        private val client=OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).cache(null).callTimeout(15,TimeUnit.SECONDS)
            .connectTimeout(8,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS)
            .dns(object:Dns{
                override fun lookup(hostname:String):List<InetAddress>{
                    val resolved=Dns.SYSTEM.lookup(hostname)
                    val ipv4=resolved.filterIsInstance<Inet4Address>()
                    require(ipv4.isNotEmpty()&&ipv4.all(::publicV4))
                    return ipv4
                }
            }).build()
        fun checkActive(){
            val elapsed=SystemClock.elapsedRealtime()-beganElapsed
            val wall=System.currentTimeMillis()-beganWall
            check(active()&&elapsed in 0..120_000&&wall>=0&&kotlin.math.abs(wall-elapsed)<=30_000&&SystemClock.elapsedRealtime()<deadline)
        }
        fun read(target:HttpUrl):ByteArray{
            checkActive()
            val request=Request.Builder().url(target).header("Accept","application/json, application/pkix-crl, application/octet-stream")
                .header("Cache-Control","no-cache").get().build()
            return client.newCall(request).execute().use{response->
                checkActive();require(response.code==200)
                if(target.host==DCL){
                    val server=requireNotNull(response.headers.getDate("Date")).time
                    require(kotlin.math.abs(server-System.currentTimeMillis())<=120_000)
                }
                val body=requireNotNull(response.body);require(body.contentLength()<=MAX_BYTES)
                body.byteStream().use{stream->
                    val out=ByteArrayOutputStream();val buffer=ByteArray(16384)
                    while(true){
                        checkActive()
                        val n=stream.read(buffer)
                        if(n<0)break
                        total+=n
                        require(out.size()+n<=MAX_BYTES&&total<=MAX_TOTAL)
                        out.write(buffer,0,n)
                    }
                    checkActive();out.toByteArray()
                }
            }
        }
        fun dcl(vararg segments:String,cursor:String?=null):JSONObject{
            val builder="https://$DCL".toHttpUrl().newBuilder().addPathSegments("dcl/pki")
            segments.forEach{builder.addPathSegment(it)}
            if(cursor!=null)builder.addQueryParameter("pagination.key",cursor)
            return JSONObject(read(builder.build()).toString(Charsets.UTF_8))
        }
        fun close(){client.dispatcher.cancelAll();client.connectionPool.evictAll()}
    }
    private fun page(t:Transport,path:List<String>,outer:String?,field:String,limit:Int):List<JSONObject>{
        val rows=mutableListOf<JSONObject>();val seen=mutableSetOf<String>();var cursor:String?=null
        repeat(100){
            val response=t.dcl(*path.toTypedArray(),cursor=cursor)
            val container=if(outer==null)response else response.getJSONObject(outer)
            val values=container.getJSONArray(field)
            require(rows.size+values.length()<=limit)
            for(i in 0 until values.length())rows.add(values.getJSONObject(i))
            val pagination=response.optJSONObject("pagination")?:container.optJSONObject("pagination")
            cursor=pagination?.optString("next_key","")?.takeUnless{it.isBlank()||it=="null"}
            if(cursor==null)return rows
            require(cursor!!.length<=2048&&seen.add(cursor!!))
        }
        error("Incomplete DCL pagination")
    }
    private fun approved(t:Transport,identity:JSONObject,now:Long):X509Certificate{
        val subject=identity.getString("subject");val skid=identity.getString("subjectKeyId")
        require(subject.length<=4096)
        val subjectDer=Base64.getDecoder().decode(subject)
        val id=normalizeSkid(skid)
        val certs=t.dcl("certificates",subject,skid).getJSONObject("approvedCertificates").getJSONArray("certs")
        require(certs.length() in 1..16)
        val valid=mutableListOf<X509Certificate>()
        for(i in 0 until certs.length()){
            val cert=pem(certs.getJSONObject(i).getString("pemCert"))
            require(cert.subjectX500Principal.encoded.contentEquals(subjectDer)&&DirectMatterCrl.subjectKeyId(cert)==id)
            if(runCatching{cert.checkValidity(Date(now));true}.getOrDefault(false))valid.add(cert)
        }
        return valid.distinctBy{DirectMatterCrl.digest(it.encoded)}.single()
    }
    private fun pointSigner(r:JSONObject,issuer:X509Certificate,isPaa:Boolean,vendor:Int,product:Int):X509Certificate{
        val id=DirectMatterCrl.subjectKeyId(issuer)
        require(normalizeSkid(r.getString("issuerSubjectKeyID"))==id)
        require(r.getBoolean("isPAA")==isPaa&&r.getInt("revocationType")==1&&r.getInt("schemaVersion")==0)
        require(MatterCrlPointIdentity.matches(isPaa,DirectMatterCrl.matterId(issuer,false),
            DirectMatterCrl.matterId(issuer,true),r.getInt("vid"),r.getInt("pid"),vendor,product))
        require(r.getString("dataDigest").isEmpty()&&r.getInt("dataDigestType")==0&&r.getString("dataFileSize")=="0")
        val signer=pem(r.getString("crlSignerCertificate"))
        val delegation=r.getString("crlSignerDelegator")
        if(signer.encoded.contentEquals(issuer.encoded)){
            require(delegation.isEmpty())
        }else{
            if(delegation.isNotEmpty())require(pem(delegation).encoded.contentEquals(issuer.encoded))
            require(DirectMatterCrl.subjectKeyId(signer)!=id&&DirectMatterCrl.authorityKeyId(signer)==id&&
                signer.issuerX500Principal.encoded.contentEquals(issuer.subjectX500Principal.encoded))
            require(DirectMatterCrl.matterId(signer,false) in listOf(null,r.getInt("vid"))&&
                DirectMatterCrl.matterId(signer,true) in listOf(null,r.getInt("pid")))
        }
        url(r.getString("dataURL"),crlHosts)
        return signer
    }
    internal fun directPoint(rows:List<JSONObject>,issuer:X509Certificate,isPaa:Boolean,vendor:Int,product:Int):JSONObject{
        val id=DirectMatterCrl.subjectKeyId(issuer)
        val r=rows.filter{normalizeSkid(it.getString("issuerSubjectKeyID"))==id}.single()
        require(pointSigner(r,issuer,isPaa,vendor,product).encoded.contentEquals(issuer.encoded))
        return r
    }
    internal data class ReviewedPoints(val direct:JSONObject,val delegated:Pair<JSONObject,X509Certificate>?)
    /** Require all rows for an exact authority: one full direct list and optionally
     * one separately signed indirect list. A delegated-only, ambiguous or partitioned
     * inventory cannot prove the signer's own nonrevocation. */
    internal fun reviewedPoints(rows:List<JSONObject>,issuer:X509Certificate,isPaa:Boolean,vendor:Int,product:Int):ReviewedPoints{
        val id=DirectMatterCrl.subjectKeyId(issuer)
        val same=rows.filter{normalizeSkid(it.getString("issuerSubjectKeyID"))==id}
        require(same.size in 1..2)
        val checked=same.map{it to pointSigner(it,issuer,isPaa,vendor,product)}
        val direct=checked.filter{it.second.encoded.contentEquals(issuer.encoded)}.single().first
        val delegated=checked.filterNot{it.second.encoded.contentEquals(issuer.encoded)}.singleOrNull()
        require(same.size==1||delegated!=null)
        if(delegated!=null)require(direct.getString("dataURL")!=delegated.first.getString("dataURL"))
        return ReviewedPoints(direct,delegated)
    }
    class Session internal constructor(private val chains:List<MatterChainEvidence>,private val cdKeys:List<ByteArray>,
        private val window:MatterTrustWindow,private val authorized:()->Boolean):AttestationTrustStoreDelegate{
        private fun active():Boolean=authorized()&&window.isCurrent(System.currentTimeMillis(),SystemClock.elapsedRealtime())
        val chainCount:Int get()=if(active())chains.size else 0
        fun cdTrustKeys():List<ByteArray> {
            check(active())
            return cdKeys.map{it.clone()}
        }
        override fun getProductAttestationAuthorityCert(skid:ByteArray):ByteArray?{
            if(!active())return null
            val wall=System.currentTimeMillis();val elapsed=SystemClock.elapsedRealtime()
            val roots=chains.mapNotNull{it.rootFor(skid,wall,elapsed)}.distinctBy{DirectMatterCrl.digest(it)}
            return roots.singleOrNull().takeIf{active()}
        }
        override fun hasCurrentRevocationEvidence(dac:ByteArray,pai:ByteArray):Boolean{
            if(!active())return false
            val wall=System.currentTimeMillis();val elapsed=SystemClock.elapsedRealtime()
            return chains.any{it.checkDevice(dac,pai,wall,elapsed)}&&active()
        }
    }
    /** Collect a bounded set of candidate PAIs for the QR VID/PID, not a device-provided trust anchor. */
    fun load(context:Context,vendor:Int,product:Int,authorized:()->Boolean):Session?{
        if(vendor !in 1..0xFFEF||product !in 1..65535||!authorized())return null
        val t=Transport(authorized)
        try{
            val roots=page(t,listOf("root-certificates"),"approvedRootCertificates","certs",4096)
            val rows=page(t,listOf("revocation-points"),null,"PkiRevocationDistributionPoint",4096)
            val now=System.currentTimeMillis()
            val cdIdentity=roots.filter{normalizeSkid(it.getString("subjectKeyId"))==CD_SKID}.single()
            val cdRoot=approved(t,cdIdentity,now)
            require(DirectMatterCrl.digest(cdRoot.encoded)==CD_ROOT_SHA)
            cdRoot.verify(cdRoot.publicKey)
            val cdRows=page(t,listOf("child-certificates",cdIdentity.getString("subject"),cdIdentity.getString("subjectKeyId")),"childCertificates","certIds",32)
            val cdKeys=cdRows.map{identity->
                val cert=approved(t,identity,now)
                require(cert.issuerX500Principal==cdRoot.subjectX500Principal&&DirectMatterCrl.authorityKeyId(cert)==CD_SKID)
                require(cert.sigAlgOID=="1.2.840.10045.4.3.2"&&DirectMatterCrl.isP256(cert)&&cert.keyUsage?.getOrNull(0)==true)
                cert.verify(cdRoot.publicKey)
                cert.encoded
            }.distinctBy{DirectMatterCrl.digest(it)}
            require(cdKeys.isNotEmpty())
            val cdCertificates=cdKeys.map{DirectMatterCrl.certificate(it)}+cdRoot
            val cdExpiry=cdCertificates.minOf{it.notAfter.time}
            require(cdExpiry>now+300_000)
            val eligible=rows.filter{!it.getBoolean("isPAA")&&it.getInt("vid")==vendor&&it.getInt("pid") in setOf(0,product)&&
                runCatching{url(it.getString("dataURL"),crlHosts);true}.getOrDefault(false)}
            val groups=eligible.groupBy{normalizeSkid(it.getString("issuerSubjectKeyID"))}
            require(groups.size in 1..MatterRevocationLedger.MAX_CANDIDATES&&eligible.size<=2*MatterRevocationLedger.MAX_CANDIDATES)
            val storage=MatterFabricStorage(context,"matter_revocation_v1")
            data class CachedProof(val certificateDigest:String,val locations:List<String>,val proof:MatterRevocationCoverage)
            data class Candidate(val root:X509Certificate,val pai:X509Certificate,
                val rootProof:MatterRevocationCoverage,val paiProof:MatterRevocationCoverage)
            val verifiedRoots=mutableMapOf<String,X509Certificate>()
            val verifiedProofs=mutableMapOf<String,CachedProof>()
            fun proofFor(issuer:X509Certificate,isPaa:Boolean):MatterRevocationCoverage{
                t.checkActive()
                val id=DirectMatterCrl.subjectKeyId(issuer)
                val digest=DirectMatterCrl.digest(issuer.encoded)
                val points=reviewedPoints(rows,issuer,isPaa,vendor,product)
                val directUrl=points.direct.getString("dataURL")
                val delegated=points.delegated
                val locations=listOfNotNull(directUrl,delegated?.first?.getString("dataURL"))
                val existing=verifiedProofs[id]
                if(existing!=null){
                    require(existing.certificateDigest==digest&&existing.locations==locations&&existing.proof.fresh(System.currentTimeMillis()))
                    return existing.proof
                }
                val raw=t.read(url(directUrl,crlHosts))
                t.checkActive()
                val direct=DirectMatterCrl.verify(raw,issuer,System.currentTimeMillis())
                val proof=if(delegated==null)MatterRevocationCoverage.direct(direct) else{
                    val delegatedUrl=delegated.first.getString("dataURL")
                    val location=url(delegatedUrl,crlHosts)
                    require(location.toString()==delegatedUrl&&url(directUrl,crlHosts).toString()==directUrl)
                    val indirectRaw=t.read(location)
                    t.checkActive()
                    MatterRevocationCoverage.delegated(direct,IndirectMatterCrl.verify(indirectRaw,issuer,delegated.second,
                        direct,directUrl,delegatedUrl,isPaa,System.currentTimeMillis()))
                }
                verifiedProofs[id]=CachedProof(digest,locations,proof)
                return proof
            }
            val candidates=groups.map{(id,group)->
                t.checkActive()
                // A direct authority or an explicit DCL delegator is mandatory.
                // No authority inferred from an unauthenticated endpoint or name.
                val pai=group.mapNotNull{candidate->
                    val delegation=candidate.getString("crlSignerDelegator")
                    val cert=pem(if(delegation.isEmpty())candidate.getString("crlSignerCertificate") else delegation)
                    cert.takeIf{DirectMatterCrl.subjectKeyId(it)==id}
                }.distinctBy{DirectMatterCrl.digest(it.encoded)}.single()
                val rootId=DirectMatterCrl.authorityKeyId(pai)
                require(rootId!=CD_SKID)
                val root=verifiedRoots.getOrPut(rootId){
                    approved(t,roots.filter{normalizeSkid(it.getString("subjectKeyId"))==rootId}.single(),System.currentTimeMillis())
                }
                Candidate(root,pai,proofFor(root,true),proofFor(pai,false))
            }
            t.checkActive()
            val wall=System.currentTimeMillis();val elapsed=SystemClock.elapsedRealtime()
            require(wall>=now&&wall-now<=120_000)
            cdCertificates.forEach{it.checkValidity(Date(wall))}
            val window=MatterTrustWindow(wall,elapsed,cdExpiry)
            // All candidates share one observation time. Any malformed or incomplete chain aborts.
            // A correctly signed CRL revoking a PAI is still durably recorded, but its chain is excluded.
            val chains=candidates.mapNotNull{c->
                MatterChainEvidence.reviewedChainOrNull(c.root,c.pai,c.rootProof,c.paiProof,vendor,product,wall,elapsed)
            }
            val records=MatterRevocationLedger.coherentRecords(candidates.flatMap{c->
                c.rootProof.records()+c.paiProof.records()
            })
            t.checkActive()
            check(storage.recordRevocationEvidence(records,wall))
            t.checkActive()
            return if(chains.isNotEmpty()&&storage.healthy()&&window.isCurrent(System.currentTimeMillis(),SystemClock.elapsedRealtime()))
                Session(chains,cdKeys,window,authorized) else null
        }catch(_:Exception){return null}
        finally{t.close()}
    }
}

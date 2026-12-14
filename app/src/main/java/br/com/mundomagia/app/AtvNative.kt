package br.com.mundomagia.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import br.com.mundomagia.domain.*
import java.net.*
import java.security.*
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.*
import kotlinx.coroutines.*

enum class AtvAction{ READ, SLEEP, WAKE }
enum class AtvResult{ BLOCKED, UNAVAILABLE, ON, OFF, REQUEST_UNCONFIRMED, STATE_CONFIRMED }
object AtvNative {
    private fun alias(target:NativeTvEndpoint)="mmb-atv-v2-"+MessageDigest.getInstance("SHA-256").digest((target.ip+":"+target.fingerprint).toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun store()=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
    internal fun key(target:NativeTvEndpoint,create:Boolean):KeyStore.PrivateKeyEntry{
        val name=alias(target);val ks=store()
        if(!ks.containsAlias(name)){
            require(create)
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA,"AndroidKeyStore").apply{
                initialize(KeyGenParameterSpec.Builder(name,KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(2048).setDigests(KeyProperties.DIGEST_NONE,KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA384,KeyProperties.DIGEST_SHA512)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setCertificateSubject(javax.security.auth.x500.X500Principal("CN=Mundo Magia BR")).build())
            }.generateKeyPair()
        }
        return store().getEntry(name,null) as KeyStore.PrivateKeyEntry
    }
    internal fun clientContext(trust:PinnedTvTrust,entry:KeyStore.PrivateKeyEntry):SSLContext{
        val chain=entry.certificateChain.map{it as X509Certificate}.toTypedArray()
        val manager=object:X509ExtendedKeyManager(){
            override fun getClientAliases(keyType:String?,issuers:Array<out Principal>?):Array<String>?=if(keyType?.startsWith("RSA")==true)arrayOf("local") else null
            override fun chooseClientAlias(keyType:Array<out String>?,issuers:Array<out Principal>?,socket:Socket?):String?=if(keyType?.any{it.startsWith("RSA")}==true)"local" else null
            override fun getServerAliases(keyType:String?,issuers:Array<out Principal>?):Array<String>?=null
            override fun chooseServerAlias(keyType:String?,issuers:Array<out Principal>?,socket:Socket?):String?=null
            override fun getCertificateChain(alias:String?):Array<X509Certificate>?=if(alias=="local")chain else null
            override fun getPrivateKey(alias:String?):PrivateKey?=if(alias=="local")entry.privateKey else null
        }
        return trust.context(arrayOf<KeyManager>(manager))
    }
    private fun socket(target:NativeTvEndpoint,trust:PinnedTvTrust,entry:KeyStore.PrivateKeyEntry,port:Int):SSLSocket{
        require(PinnedTvTrust.matches(target,trust.certificate))
        val ssl=clientContext(trust,entry)
        val raw=Socket(Proxy.NO_PROXY)
        try{
            raw.connect(InetSocketAddress(target.ip,port),5000)
            val s=ssl.socketFactory.createSocket(raw,target.ip,port,true) as SSLSocket
            s.soTimeout=5000;s.startHandshake()
            require(trust.exactLeaf(s.session)){"Server leaf changed"}
            return s
        }catch(e:Exception){raw.close();throw e}
    }
    private fun paired(context:Context)=context.getSharedPreferences("atv-paired",Context.MODE_PRIVATE)
    fun revoke(context:Context,target:NativeTvEndpoint,authorized:Boolean):Boolean{
        if(!authorized||target.brand!=NativeTvBrand.ANDROID_TV)return false
        val name=alias(target);val legacy=name.replace("mmb-atv-v2-","mmb-atv-")
        if(!paired(context).edit().remove(name).remove(legacy).commit())return false
        val ks=store();ks.deleteEntry(name);ks.deleteEntry(legacy)
        return !ks.containsAlias(name)&&!ks.containsAlias(legacy)
    }
    internal suspend fun pair(context:Context,target:NativeTvEndpoint,trust:PinnedTvTrust,pinVerified:Boolean,active:()->Boolean,code:suspend ()->String):Boolean=withContext(Dispatchers.IO){
        if(!pinVerified||!active()||target.brand!=NativeTvBrand.ANDROID_TV)return@withContext false
        try{
            val entry=key(target,true)
            socket(target,trust,entry,6467).use{s->
                fun send(b:ByteArray){check(active());AtvProtocol.send(s.outputStream,b)}
                fun read(expected:Int):ByteArray{check(active());return AtvProtocol.ack(AtvProtocol.frame(s.inputStream),expected)}
                send(AtvProtocol.request());read(11)
                send(AtvProtocol.options());require(AtvProtocol.compatibleOptions(read(20)))
                send(AtvProtocol.config());read(31)
                val entered=withTimeout(60000){code()}
                check(active())
                val client=entry.certificate.publicKey as RSAPublicKey
                val server=(s.session.peerCertificates.first() as X509Certificate).publicKey as RSAPublicKey
                val secret=AtvProtocol.secret(client.modulus,client.publicExponent,server.modulus,server.publicExponent,entered)?:return@withContext false
                try{send(AtvProtocol.pairing(40,AtvProtocol.bytes(1,secret)));read(41)}finally{secret.fill(0)}
                check(active())
                val saved=paired(context).edit().putBoolean(alias(target),true).commit()
                if(!active()){revoke(context,target,true);false}else saved
            }
        }catch(e:CancellationException){throw e}catch(_:Exception){false}
    }
    internal fun operate(context:Context,target:NativeTvEndpoint,trust:PinnedTvTrust,action:AtvAction,pinVerified:Boolean,active:()->Boolean):AtvResult{
        if(target.brand!=NativeTvBrand.ANDROID_TV||!pinVerified||!active()||!paired(context).getBoolean(alias(target),false))return AtvResult.BLOCKED
        var sent=false
        try{
            socket(target,trust,key(target,false),6466).use{s->
                var configured=false;var setActive=false;var flags=0
                val end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(12)
                fun send(data:ByteArray){check(active());AtvProtocol.send(s.outputStream,data)}
                while(active()&&System.nanoTime()<end){
                    val fields=AtvProtocol.decode(AtvProtocol.frame(s.inputStream))
                    if(AtvProtocol.child(fields,3)!=null)break
                    val config=AtvProtocol.child(fields,1)
                    val activeRequest=AtvProtocol.child(fields,2)
                    val ping=AtvProtocol.child(fields,8)
                    val start=AtvProtocol.child(fields,40)
                    when{
                        config!=null&&!configured->{
                            val supported=AtvProtocol.value(AtvProtocol.decode(config),1)?:break
                            flags=supported.toInt() and AtvProtocol.FEATURES
                            configured=true;send(AtvProtocol.configuration(flags))
                        }
                        activeRequest!=null&&configured&&!setActive->{setActive=true;send(AtvProtocol.active(flags))}
                        ping!=null->{val id=AtvProtocol.value(AtvProtocol.decode(ping),1)?:break;require(id in 0..Int.MAX_VALUE.toLong());send(AtvProtocol.pong(id.toInt()))}
                        start!=null&&configured&&setActive->{
                            check(active())
                            // proto3 false may be absent; an explicit RemoteStart message means off when absent.
                            val value=AtvProtocol.value(AtvProtocol.decode(start),1)?:0
                            require(value in 0..1);val on=value==1L
                            if(action==AtvAction.READ)return if(on)AtvResult.ON else AtvResult.OFF
                            val wanted=action==AtvAction.WAKE
                            if(on==wanted)return AtvResult.STATE_CONFIRMED
                            if(sent)continue
                            if(flags and 34!=34)return AtvResult.BLOCKED
                            sent=true;send(AtvProtocol.power(wanted))
                        }
                    }
                }
            }
        }catch(_:Exception){}
        return if(sent)AtvResult.REQUEST_UNCONFIRMED else AtvResult.UNAVAILABLE
    }
}

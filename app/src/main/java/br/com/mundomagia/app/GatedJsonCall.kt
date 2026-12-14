package br.com.mundomagia.app

import okhttp3.*
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** One bounded exchange. Enqueue is ordered with revocation; bytes already
 * accepted by the network may have an effect. No confirmation after revocation. */
internal object GatedJsonCall {
    internal data class Payload(val code:Int,val body:String)
    fun execute(client:OkHttpClient, request:Request, active:()->Boolean,
                gate:RequestGate, maxBytes:Int):Payload {
        require(maxBytes in 1..65536)
        fun permitted()=active()&&gate.allowed()
        check(permitted())
        val sent=AtomicBoolean(false)
        val guardedClient=client.newBuilder()
            .addNetworkInterceptor { chain ->
                if(!permitted()||!sent.compareAndSet(false,true))throw IOException("Request not authorized")
                chain.proceed(chain.request())
            }.build()
        val call=guardedClient.newCall(request)
        val done=CountDownLatch(1)
        val result=AtomicReference<Result<Payload>?>(null)
        val watch=gate.watch{call.cancel();done.countDown()}
        try {
            check(watch!=null)
            val callback=object:Callback {
                override fun onFailure(call:Call,e:IOException){
                    result.set(Result.failure(e));done.countDown()
                }
                override fun onResponse(call:Call,response:Response){
                    try{
                        response.use{r->
                            check(permitted())
                            val body=if(r.isSuccessful){
                                val source=checkNotNull(r.body).source()
                                require(!source.request(maxBytes.toLong()+1))
                                source.readUtf8()
                            }else ""
                            check(permitted())
                            result.set(Result.success(Payload(r.code,body)))
                        }
                    }catch(e:Exception){result.set(Result.failure(e))}
                    finally{done.countDown()}
                }
            }
            check(gate.dispatch{if(!permitted())false else{call.enqueue(callback);true}})
            while(permitted()&&!done.await(100,TimeUnit.MILLISECONDS)){}
            check(permitted())
            return checkNotNull(result.get()).getOrThrow()
        }catch(e:InterruptedException){Thread.currentThread().interrupt();throw e}
        finally{call.cancel();watch?.close()}
    }
}

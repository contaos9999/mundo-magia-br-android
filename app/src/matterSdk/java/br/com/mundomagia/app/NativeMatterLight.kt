package br.com.mundomagia.app

import chip.devicecontroller.ChipDeviceController
import chip.devicecontroller.GetConnectedDeviceCallbackJni.GetConnectedDeviceCallback
import chip.devicecontroller.InvokeCallback
import chip.devicecontroller.ReportCallback
import chip.devicecontroller.model.ChipAttributePath
import chip.devicecontroller.model.ChipEventPath
import chip.devicecontroller.model.InvokeElement
import chip.devicecontroller.model.NodeState
import matter.tlv.AnonymousTag
import matter.tlv.ContextSpecificTag
import matter.tlv.TlvReader
import matter.tlv.TlvWriter
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Direct CASE interactions with already commissioned lights. One operation at a time.
 * No generic cluster writes, toggle, automatic retry or commands from untrusted discovery.
 */
internal object NativeMatterLight {
    enum class Action{READ,ON,OFF,LEVEL}
    enum class State{DENIED,UNAVAILABLE,REPORTED,ACKNOWLEDGED,UNCERTAIN}
    data class Result(val state:State,val on:Boolean?=null,val level:Int?=null)
    private val busy=AtomicBoolean(false)
    fun idle()=!busy.get()
    private val releases=Executors.newSingleThreadExecutor{task->Thread(task,"mmb-matter-release").apply{isDaemon=true}}
    private val lightTypes=setOf(0x0100uL,0x0101uL,0x010CuL,0x010DuL)

    internal fun isLight(raw:ByteArray):Boolean=runCatching{
        require(raw.size in 1..4096)
        val reader=TlvReader(raw);reader.enterArray(AnonymousTag)
        var count=0
        while(!reader.isEndOfContainer()){
            require(++count<=8)
            reader.enterStructure(AnonymousTag)
            require(reader.getULong(ContextSpecificTag(0)) in lightTypes)
            require(reader.getUInt(ContextSpecificTag(1))>0u)
            require(reader.isEndOfContainer());reader.exitContainer()
        }
        reader.exitContainer();count>0&&reader.isEndOfTlv()
    }.getOrDefault(false)

    internal fun levelPayload(level:Int):ByteArray{
        require(level in 1..254)
        return TlvWriter().startStructure(AnonymousTag).put(ContextSpecificTag(0),level.toUByte())
            .put(ContextSpecificTag(1),0.toUShort()).put(ContextSpecificTag(2),0.toUByte())
            .put(ContextSpecificTag(3),0.toUByte()).endStructure().getEncoded()
    }
    private fun <T> waitFor(f:CompletableFuture<T>,allowed:()->Boolean,seconds:Long=8):T?{
        val start=System.nanoTime();val budget=TimeUnit.SECONDS.toNanos(seconds)
        while(allowed()&&System.nanoTime()-start<budget){
            try{return f.get(100,TimeUnit.MILLISECONDS).takeIf{allowed()}}
            catch(_:TimeoutException){}
            catch(_:Exception){return null}
        }
        return null
    }
    private class Lease(val controller:ChipDeviceController,val pointer:Long){
        private var pending=0;private var closed=false;private var released=false
        private val releaseResult=CompletableFuture<Boolean>()
        @Synchronized fun start(){check(!closed);pending++}
        @Synchronized fun done(){check(pending>0);pending--;releaseIfReady()}
        @Synchronized fun close(){closed=true;releaseIfReady()}
        fun closeAndAwait(allowed:()->Boolean){
            close()
            // Never wait under the lease monitor or JNI callback. A timed-out release keeps busy.
            waitFor(releaseResult,allowed,2)
        }
        private fun releaseIfReady(){
            if(!closed||pending!=0||released)return
            released=true
            // JNI callbacks may run under the SDK stack lock; release on another thread.
            releases.execute{
                val ok=runCatching{controller.releaseConnectedDevicePointer(pointer);true}.getOrDefault(false)
                if(ok)busy.set(false)
                releaseResult.complete(ok)
            }
        }
    }
    private fun connect(controller:ChipDeviceController,node:Long,allowed:()->Boolean):Lease?{
        val f=CompletableFuture<Lease?>()
        try{
            controller.getConnectedDevicePointer(node,object:GetConnectedDeviceCallback{
                override fun onDeviceConnected(devicePointer:Long){
                    if(devicePointer==0L){f.complete(null);busy.set(false);return}
                    val lease=Lease(controller,devicePointer)
                    if(!f.complete(lease))lease.close()
                }
                override fun onConnectionFailure(nodeId:Long,error:Exception){f.complete(null);busy.set(false)}
            })
        }catch(_:Exception){return null} // Submission state unknown: do not start another operation.
        val lease=waitFor(f,allowed)
        if(lease==null){if(!f.complete(null))f.getNow(null)?.close()}
        return lease
    }
    private fun read(lease:Lease,endpoint:Int,cluster:Long,attribute:Long,allowed:()->Boolean):ByteArray?{
        if(!allowed())return null
        val result=AtomicReference<ByteArray?>(null);val failed=AtomicBoolean(false);val terminal=AtomicBoolean(false)
        val done=CompletableFuture<Boolean>();lease.start()
        try{
            lease.controller.readPath(object:ReportCallback{
                override fun onError(attributePath:ChipAttributePath?,eventPath:ChipEventPath?,e:Exception){failed.set(true)}
                override fun onReport(nodeState:NodeState){
                    val state=nodeState.getEndpointState(endpoint)?.getClusterState(cluster)
                    if(state?.attributeStatuses?.containsKey(attribute)==true){failed.set(true);return}
                    val raw=state?.getAttributeState(attribute)?.tlv?:return
                    if(raw.size !in 1..4096){failed.set(true);return}
                    val prior=result.get()
                    if(prior==null){if(!result.compareAndSet(null,raw.clone()))failed.set(true)}else if(!prior.contentEquals(raw))failed.set(true)
                }
                override fun onDone(){if(terminal.compareAndSet(false,true)){lease.done();done.complete(!failed.get())}}
            },lease.pointer,listOf(ChipAttributePath.newInstance(endpoint,cluster,attribute)),emptyList(),true,5000)
        }catch(_:Exception){return null}
        return if(waitFor(done,allowed)==true)result.get() else null
    }
    private fun onOff(lease:Lease,endpoint:Int,allowed:()->Boolean):Boolean?=runCatching{
        val r=TlvReader(read(lease,endpoint,6,0,allowed)?:return null)
        val value=r.getBool(AnonymousTag);require(r.isEndOfTlv());value
    }.getOrNull()
    private fun level(lease:Lease,endpoint:Int,allowed:()->Boolean):Int?=runCatching{
        val r=TlvReader(read(lease,endpoint,8,0,allowed)?:return null)
        val value=r.getUByte(AnonymousTag).toInt();require(r.isEndOfTlv()&&value in 0..254);value
    }.getOrNull()
    private fun invoke(lease:Lease,endpoint:Int,cluster:Long,command:Long,tlv:ByteArray,allowed:()->Boolean):Boolean{
        if(!allowed())return false
        val response=AtomicBoolean(false);val failed=AtomicBoolean(false);val terminal=AtomicBoolean(false)
        val done=CompletableFuture<Boolean>();lease.start()
        try{
            lease.controller.invoke(object:InvokeCallback{
                override fun onError(e:Exception){failed.set(true)}
                override fun onResponse(element:InvokeElement,successCode:Long){
                    if(successCode!=0L||element.endpointId?.id!=endpoint.toLong()||element.clusterId.id!=cluster||element.commandId.id!=command||!response.compareAndSet(false,true))failed.set(true)
                }
                override fun onDone(){if(terminal.compareAndSet(false,true)){lease.done();done.complete(response.get()&&!failed.get())}}
            },lease.pointer,InvokeElement.newInstance(endpoint,cluster,command,tlv,null),0,5000)
        }catch(_:Exception){return false}
        return waitFor(done,allowed)==true
    }
    fun execute(controller:ChipDeviceController,node:Long,endpoint:Int,action:Action,desired:Int?,allowed:()->Boolean):Result{
        if(node<=0||endpoint !in 1..65534||(action==Action.LEVEL&&desired !in 1..254)||(action!=Action.LEVEL&&desired!=null)||!allowed()||!busy.compareAndSet(false,true))return Result(State.DENIED)
        val lease=connect(controller,node,allowed)?:return Result(State.UNAVAILABLE)
        try{
            val descriptor=read(lease,endpoint,29,0,allowed)?:return Result(State.UNAVAILABLE)
            if(!isLight(descriptor)||!allowed())return Result(State.DENIED)
            val before=onOff(lease,endpoint,allowed)?:return Result(State.UNAVAILABLE)
            if(action==Action.READ)return if(allowed())Result(State.REPORTED,before) else Result(State.DENIED)
            if(action==Action.LEVEL&&level(lease,endpoint,allowed)==null)return Result(State.UNAVAILABLE)
            if(!allowed())return Result(State.DENIED)
            val sent=when(action){
                Action.ON->invoke(lease,endpoint,6,1,byteArrayOf(0x15,0x18),allowed)
                Action.OFF->invoke(lease,endpoint,6,0,byteArrayOf(0x15,0x18),allowed)
                Action.LEVEL->invoke(lease,endpoint,8,4,levelPayload(checkNotNull(desired)),allowed)
                Action.READ->false
            }
            if(!sent||!allowed())return Result(State.UNCERTAIN)
            val after=onOff(lease,endpoint,allowed)?:return Result(State.UNCERTAIN)
            val actual=if(action==Action.LEVEL)level(lease,endpoint,allowed) else null
            val matches=if(action==Action.LEVEL)after&&actual==desired else after==(action==Action.ON)
            return if(matches&&allowed())Result(State.ACKNOWLEDGED,after,actual) else Result(State.UNCERTAIN)
        }finally{lease.closeAndAwait(allowed)}
    }
}

package br.com.mundomagia.app

import chip.devicecontroller.ChipDeviceController
import br.com.mundomagia.domain.LateReport
import br.com.mundomagia.domain.NativeMatterSceneAdmission
import br.com.mundomagia.domain.NativeMatterSceneTarget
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
    // A late terminal callback must never clear a newer operation's ownership.
    private val owner=AtomicReference<Any?>(null)
    fun idle()=owner.get()==null
    private fun release(token:Any){owner.compareAndSet(token,null)}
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
    private class Lease(val controller:ChipDeviceController,val pointer:Long,private val token:Any){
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
                if(ok)release(token)
                releaseResult.complete(ok)
            }
        }
    }
    private class SceneSubmission(val target:NativeMatterSceneTarget,val gate:NativeMatterSceneAdmission){
        fun submit(operation:NativeMatterSceneAdmission.Operation,send:()->Unit):Boolean =
            ChipDeviceController.withMmbSceneAdmission(gate.monitor,{gate.admit(target,operation)},Runnable{send()})
    }
    private fun submit(scene:SceneSubmission?,operation:NativeMatterSceneAdmission.Operation,send:()->Unit):Boolean{
        if(scene==null){send();return true}
        return scene.submit(operation,send)
    }
    private fun connect(controller:ChipDeviceController,node:Long,allowed:()->Boolean,scene:SceneSubmission?,token:Any):Lease?{
        val f=CompletableFuture<Lease?>()
        val admitted=try{
            submit(scene,NativeMatterSceneAdmission.Operation.CONNECT){
            controller.getConnectedDevicePointer(node,object:GetConnectedDeviceCallback{
                override fun onDeviceConnected(devicePointer:Long){
                    if(devicePointer==0L){if(f.complete(null)||f.getNow(null)==null)release(token);return}
                    val lease=Lease(controller,devicePointer,token)
                    if(!f.complete(lease))lease.close()
                }
                override fun onConnectionFailure(nodeId:Long,error:Exception){if(f.complete(null)||f.getNow(null)==null)release(token)}
            })
            }
        }catch(_:Exception){return null} catch(_:LinkageError){return null} // Unknown submission: remain exclusive.
        if(!admitted){
            if(f.complete(null))release(token) else f.getNow(null)?.close()
            return null
        }
        val lease=waitFor(f,allowed)
        if(lease==null){if(!f.complete(null))f.getNow(null)?.close()}
        return lease
    }
    private fun read(lease:Lease,endpoint:Int,cluster:Long,attribute:Long,allowed:()->Boolean,scene:SceneSubmission?):ByteArray?{
        if(!allowed())return null
        val result=AtomicReference<ByteArray?>(null);val failed=AtomicBoolean(false);val terminal=AtomicBoolean(false)
        val done=CompletableFuture<Boolean>();lease.start()
        val admitted=try{
            val operation=when{
                cluster==29L&&attribute==0L->NativeMatterSceneAdmission.Operation.DESCRIPTOR
                cluster==6L&&attribute==0L->NativeMatterSceneAdmission.Operation.STATE
                scene==null->NativeMatterSceneAdmission.Operation.STATE
                else->{lease.done();return null}
            }
            submit(scene,operation){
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
            }
        }catch(_:Exception){return null} catch(_:LinkageError){return null}
        if(!admitted){
            if(terminal.compareAndSet(false,true))lease.done()
            return null
        }
        return if(waitFor(done,allowed)==true)result.get() else null
    }
    private fun onOff(lease:Lease,endpoint:Int,allowed:()->Boolean,scene:SceneSubmission?):Boolean?=runCatching{
        val r=TlvReader(read(lease,endpoint,6,0,allowed,scene)?:return null)
        val value=r.getBool(AnonymousTag);require(r.isEndOfTlv());value
    }.getOrNull()
    private fun level(lease:Lease,endpoint:Int,allowed:()->Boolean):Int?=runCatching{
        val r=TlvReader(read(lease,endpoint,8,0,allowed,null)?:return null)
        val value=r.getUByte(AnonymousTag).toInt();require(r.isEndOfTlv()&&value in 0..254);value
    }.getOrNull()
    private fun invoke(lease:Lease,endpoint:Int,cluster:Long,command:Long,tlv:ByteArray,allowed:()->Boolean,scene:SceneSubmission?):Boolean{
        if(!allowed())return false
        val response=AtomicBoolean(false);val failed=AtomicBoolean(false);val terminal=AtomicBoolean(false)
        val done=CompletableFuture<Boolean>();lease.start()
        val admitted=try{
            val operation=when{
                cluster==6L&&command==1L->NativeMatterSceneAdmission.Operation.ON
                cluster==6L&&command==0L->NativeMatterSceneAdmission.Operation.OFF
                scene==null->NativeMatterSceneAdmission.Operation.ON
                else->{lease.done();return false}
            }
            submit(scene,operation){
            lease.controller.invoke(object:InvokeCallback{
                override fun onError(e:Exception){failed.set(true)}
                override fun onResponse(element:InvokeElement,successCode:Long){
                    if(successCode!=0L||element.endpointId?.id!=endpoint.toLong()||element.clusterId.id!=cluster||element.commandId.id!=command||!response.compareAndSet(false,true))failed.set(true)
                }
                override fun onDone(){if(terminal.compareAndSet(false,true)){lease.done();done.complete(response.get()&&!failed.get())}}
            },lease.pointer,InvokeElement.newInstance(endpoint,cluster,command,tlv,null),0,5000)
            }
        }catch(_:Exception){return false} catch(_:LinkageError){return false}
        if(!admitted){
            if(terminal.compareAndSet(false,true))lease.done()
            return false
        }
        return waitFor(done,allowed)==true
    }
    fun execute(controller:ChipDeviceController,node:Long,endpoint:Int,action:Action,desired:Int?,allowed:()->Boolean):Result =
        executeBound(controller,node,endpoint,action,desired,allowed,null)

    fun executeScene(controller:ChipDeviceController,target:NativeMatterSceneTarget,action:Action,
        gate:NativeMatterSceneAdmission,allowed:()->Boolean):Result{
        if(action !in setOf(Action.READ,Action.ON,Action.OFF)||!gate.allowed(target)||!allowed()||
            runCatching{NativeMatterSceneTarget.fabricReference(controller.compressedFabricId)}.getOrNull()!=target.fabric)return Result(State.DENIED)
        return executeBound(controller,target.node,target.endpoint,action,null,{allowed()&&gate.allowed(target)},SceneSubmission(target,gate))
    }

    private fun executeBound(controller:ChipDeviceController,node:Long,endpoint:Int,action:Action,desired:Int?,
        allowed:()->Boolean,scene:SceneSubmission?):Result{
        if(node<=0||endpoint !in 1..65534||(action==Action.LEVEL&&desired !in 1..254)||(action!=Action.LEVEL&&desired!=null)||!allowed())return Result(State.DENIED)
        val token=Any()
        if(!owner.compareAndSet(null,token))return Result(State.DENIED)
        val lease=connect(controller,node,allowed,scene,token)?:return Result(State.UNAVAILABLE)
        try{
            val descriptor=read(lease,endpoint,29,0,allowed,scene)?:return Result(State.UNAVAILABLE)
            if(!isLight(descriptor)||!allowed())return Result(State.DENIED)
            val before=onOff(lease,endpoint,allowed,scene)?:return Result(State.UNAVAILABLE)
            if(action==Action.READ)return if(allowed())Result(State.REPORTED,before) else Result(State.DENIED)
            if(action==Action.LEVEL&&level(lease,endpoint,allowed)==null)return Result(State.UNAVAILABLE)
            if(!allowed())return Result(State.DENIED)
            val sent=when(action){
                Action.ON->invoke(lease,endpoint,6,1,byteArrayOf(0x15,0x18),allowed,scene)
                Action.OFF->invoke(lease,endpoint,6,0,byteArrayOf(0x15,0x18),allowed,scene)
                Action.LEVEL->invoke(lease,endpoint,8,4,levelPayload(checkNotNull(desired)),allowed,null)
                Action.READ->false
            }
            if(!sent||!allowed())return Result(State.UNCERTAIN)
            fun matches(seen:Pair<Boolean?,Int?>)=if(action==Action.LEVEL)seen.first==true&&seen.second==desired else seen.first==(action==Action.ON)
            val seen=LateReport.look(allowed,LateReport::pause,{onOff(lease,endpoint,allowed,scene) to if(action==Action.LEVEL)level(lease,endpoint,allowed) else null},::matches)
                ?:return Result(State.UNCERTAIN)
            return if(matches(seen))Result(State.ACKNOWLEDGED,seen.first,seen.second) else Result(State.UNCERTAIN)
        }finally{lease.closeAndAwait(allowed)}
    }
}

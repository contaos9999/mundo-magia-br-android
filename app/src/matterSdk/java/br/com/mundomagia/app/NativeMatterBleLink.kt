package br.com.mundomagia.app

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.ParcelUuid
import android.os.SystemClock
import br.com.mundomagia.domain.MatterProvisioningInput
import chip.platform.BleCallback
import chip.platform.BleManager
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Explicit, single-attempt GATT connection. The advertisement is only a candidate;
 * PASE and production attestation remain the responsibility of the controller. */
@SuppressLint("MissingPermission")
internal class NativeMatterBleLink private constructor(
    val gatt:BluetoothGatt,val connectionId:Int,private val manager:BleManager,
    private val accepting:AtomicBoolean,private val faulted:AtomicBoolean,
){
    fun healthy()=!faulted.get()
    fun readyToSubmit()=runCatching{
        healthy()&&accepting.get()&&manager.getConnection(connectionId)===gatt
    }.getOrDefault(false)
    fun close():Boolean {
        accepting.set(false)
        // Independently attempt every cleanup step, including after a permission loss.
        val detached=runCatching{
            if(manager.getConnection(connectionId)===gatt)manager.removeConnection(connectionId)
            true
        }.getOrDefault(false)
        val callback=runCatching{manager.setBleCallback(null);true}.getOrDefault(false)
        runCatching{gatt.disconnect()}
        val closed=runCatching{gatt.close();true}.getOrDefault(false)
        return detached&&callback&&closed
    }
    companion object{
        private val service=ParcelUuid(UUID.fromString("0000fff6-0000-1000-8000-00805f9b34fb"))
        fun hasPermissions(context:Context)=listOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT)
            .all{context.checkSelfPermission(it)==PackageManager.PERMISSION_GRANTED}
        fun available(context:Context)=runCatching{
            hasPermissions(context)&&context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled==true
        }.getOrDefault(false)

        private fun select(context:Context,discriminator:Int,vendor:Int,product:Int,allowed:()->Boolean):BluetoothDevice?{
            if(!allowed()||!available(context))return null
            val scanner=context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner?:return null
            val gate=Any();val accepting=AtomicBoolean(true);val failed=AtomicBoolean(false)
            val matches=mutableSetOf<BluetoothDevice>()
            val callback=object:ScanCallback(){
                override fun onScanResult(callbackType:Int,result:ScanResult){
                    if(!accepting.get()||!allowed())return
                    val data=result.scanRecord?.getServiceData(service)?:return
                    if(!MatterProvisioningInput.matchingAdvertisement(data,discriminator,vendor,product))return
                    synchronized(gate){
                        if(accepting.get()&&allowed()){
                            matches.add(result.device)
                            if(matches.size>1)failed.set(true)
                        }
                    }
                }
                override fun onScanFailed(errorCode:Int){failed.set(true)}
            }
            val filter=ScanFilter.Builder().setServiceData(service,
                byteArrayOf(0,discriminator.toByte(),(discriminator shr 8).toByte())).build()
            var stopped=false;var started=false
            try{
                if(!allowed())return null
                started=true
                scanner.startScan(listOf(filter),ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),callback)
                val deadline=SystemClock.elapsedRealtime()+5_000L
                while(allowed()&&!failed.get()&&SystemClock.elapsedRealtime()<deadline)Thread.sleep(50)
            }catch(_:Exception){failed.set(true)}
            finally{
                accepting.set(false)
                if(started)stopped=runCatching{scanner.stopScan(callback);true}.getOrDefault(false)
            }
            return synchronized(gate){matches.singleOrNull().takeIf{stopped&&!failed.get()&&allowed()&&available(context)}}
        }

        fun open(context:Context,manager:BleManager,discriminator:Int,vendor:Int,product:Int,allowed:()->Boolean):NativeMatterBleLink?{
            if(!allowed()||!available(context))return null
            val device=try{select(context,discriminator,vendor,product,allowed)}catch(_:Exception){null}?:return null
            val accepting=AtomicBoolean(true);val attached=AtomicBoolean(false);val faulted=AtomicBoolean(false)
            val phase=AtomicInteger(0)
            val ref=AtomicReference<BluetoothGatt?>(null)
            val ready=CompletableFuture<Boolean>()
            val wrapped=manager.callback
            fun owns(g:BluetoothGatt):Boolean {
                ref.compareAndSet(null,g)
                return ref.get()===g
            }
            fun live(g:BluetoothGatt)=accepting.get()&&owns(g)&&allowed()&&available(context)
            fun fail(){faulted.set(true);phase.set(-1);ready.complete(false)}
            fun forward(block:()->Unit){if(runCatching{block();true}.getOrDefault(false).not())fail()}
            val callback=object:BluetoothGattCallback(){
                override fun onConnectionStateChange(g:BluetoothGatt,status:Int,newState:Int){
                    if(!owns(g)||!accepting.get())return
                    if(attached.get()){
                        // Forward disconnect for native cleanup even if permission was revoked.
                        if(newState==BluetoothProfile.STATE_DISCONNECTED||allowed())
                            forward{wrapped.onConnectionStateChange(g,status,newState)}
                        return
                    }
                    if(!live(g)||status!=BluetoothGatt.GATT_SUCCESS||newState!=BluetoothProfile.STATE_CONNECTED||
                        !phase.compareAndSet(0,1)){fail();return}
                    if(!runCatching{g.discoverServices()}.getOrDefault(false))fail()
                }
                override fun onServicesDiscovered(g:BluetoothGatt,status:Int){
                    if(!live(g)||status!=BluetoothGatt.GATT_SUCCESS||!phase.compareAndSet(1,2)||
                        g.getService(service.uuid)==null){fail();return}
                    if(!runCatching{g.requestMtu(247)}.getOrDefault(false))fail()
                }
                override fun onMtuChanged(g:BluetoothGatt,mtu:Int,status:Int){
                    if(!live(g)||status!=BluetoothGatt.GATT_SUCCESS||mtu<23||!phase.compareAndSet(2,3)){fail();return}
                    ready.complete(true)
                }
                @Deprecated("Android before 13; the wrapped callback still needs it") @Suppress("DEPRECATION")
                override fun onCharacteristicChanged(g:BluetoothGatt,c:BluetoothGattCharacteristic){
                    if(attached.get()&&live(g))forward{wrapped.onCharacteristicChanged(g,c)}
                }
                @Deprecated("Android before 13; the wrapped callback still needs it") @Suppress("DEPRECATION")
                override fun onCharacteristicRead(g:BluetoothGatt,c:BluetoothGattCharacteristic,status:Int){
                    if(attached.get()&&live(g))forward{wrapped.onCharacteristicRead(g,c,status)}
                }
                override fun onCharacteristicWrite(g:BluetoothGatt,c:BluetoothGattCharacteristic,status:Int){
                    if(attached.get()&&live(g))forward{wrapped.onCharacteristicWrite(g,c,status)}
                }
                override fun onDescriptorWrite(g:BluetoothGatt,d:BluetoothGattDescriptor,status:Int){
                    if(attached.get()&&live(g))forward{wrapped.onDescriptorWrite(g,d,status)}
                }
                @Deprecated("Android before 13; the wrapped callback still needs it") @Suppress("DEPRECATION")
                override fun onDescriptorRead(g:BluetoothGatt,d:BluetoothGattDescriptor,status:Int){
                    if(attached.get()&&live(g))forward{wrapped.onDescriptorRead(g,d,status)}
                }
            }
            var conn=0;var transferred=false
            try{
                if(!allowed())return null
                val gatt=device.connectGatt(context.applicationContext,false,callback,BluetoothDevice.TRANSPORT_LE)?:return null
                if(!owns(gatt)){gatt.close();return null}
                val deadline=SystemClock.elapsedRealtime()+15_000L
                var ok=false
                while(allowed()&&available(context)&&SystemClock.elapsedRealtime()<deadline){
                    try{ok=ready.get(100,TimeUnit.MILLISECONDS);break}catch(_:TimeoutException){}
                }
                if(!ok||faulted.get()||phase.get()!=3||!allowed()||!available(context))return null
                conn=manager.addConnection(gatt)
                if(conn<=0)return null
                val id=conn
                manager.setBleCallback(object:BleCallback{
                    override fun onCloseBleComplete(connId:Int){if(connId==id)accepting.set(false)}
                    override fun onNotifyChipConnectionClosed(connId:Int){
                        if(connId==id){accepting.set(false);runCatching{gatt.close()}}
                    }
                })
                attached.set(true)
                if(faulted.get()||!allowed()||!available(context))return null
                transferred=true
                return NativeMatterBleLink(gatt,conn,manager,accepting,faulted)
            }catch(_:Exception){return null}
            finally{
                if(!transferred){
                    accepting.set(false)
                    val g=ref.get()
                    if(conn>0)runCatching{if(manager.getConnection(conn)===g)manager.removeConnection(conn);manager.setBleCallback(null)}
                    runCatching{g?.disconnect()}
                    runCatching{g?.close()}
                }
            }
        }
    }
}

package br.com.mundomagia.domain
import kotlin.test.*
import org.junit.Test
import kotlin.coroutines.*
private fun runBlocking(block:suspend ()->Unit){var result:Result<Unit>?=null;block.startCoroutine(object:Continuation<Unit>{override val context=EmptyCoroutineContext;override fun resumeWith(value:Result<Unit>){result=value}});checkNotNull(result).getOrThrow()}
class NativeLightPolicyTest{
    @Test fun explicitOnceNoUnsupportedLevelAndNoPhysicalClaim()=runBlocking{
        val port=object:NativeLightPort{
            var writes=0;var available=true;var state=NativeLightState(true,127,true)
            override suspend fun read(id:String)=state.takeIf{available}
            override suspend fun send(id:String,command:NativeLightCommand,level:Int?):Boolean{writes++;return true}
        }
        suspend fun act(cmd:NativeLightCommand,level:Int?=null,pin:Boolean=true,consent:Boolean=true)=NativeLightPolicy.execute(port,"light",cmd,level,pin,consent){true}.first
        assertEquals(NativeLightResult.BLOCKED,act(NativeLightCommand.OFF,pin=false))
        assertEquals(NativeLightResult.BLOCKED,act(NativeLightCommand.OFF,consent=false))
        assertEquals(NativeLightResult.BLOCKED,act(NativeLightCommand.LEVEL,255))
        port.state=NativeLightState(false,127,true)
        assertEquals(NativeLightResult.BLOCKED,act(NativeLightCommand.LEVEL,127))
        assertEquals(0,port.writes)
        assertEquals(NativeLightResult.COMMAND_ACKNOWLEDGED,act(NativeLightCommand.ON))
        assertEquals(1,port.writes)
        port.available=false
        assertEquals(NativeLightResult.UNAVAILABLE,act(NativeLightCommand.OFF))
        assertEquals(1,port.writes)
    }
}

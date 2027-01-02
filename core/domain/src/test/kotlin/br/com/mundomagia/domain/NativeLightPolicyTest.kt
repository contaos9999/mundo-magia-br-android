package br.com.mundomagia.domain
import kotlin.test.*
import org.junit.Test
import kotlin.coroutines.*
private fun runBlocking(block:suspend ()->Unit){var ended:Result<Unit>?=null;block.startCoroutine(object:Continuation<Unit>{override val context=EmptyCoroutineContext;override fun resumeWith(result:Result<Unit>){ended=result}});checkNotNull(ended).getOrThrow()}
class NativeLightPolicyTest{
    @Test fun explicitOnceNoUnsupportedLevelAndNoPhysicalClaim()=runBlocking{
        val port=object:NativeLightPort{
            var writes=0;var available=true;var state=NativeLightState(true,127,true)
            override suspend fun read(id:String)=state.takeIf{available}
            override suspend fun send(id:String,command:NativeLightCommand,level:Int?):Boolean{writes++;return true}
        }
        val authority=ProtectedSessionAuthority{100L}
        suspend fun act(cmd:NativeLightCommand,level:Int?=null,consent:Boolean=true):NativeLightResult{
            val grant=authority.issue(authority.generation(),NativeLightPolicy.scope(cmd),NativeLightPolicy.target("light",cmd,level),consent)
            return try{NativeLightPolicy.execute(port,"light",cmd,level,authority,grant).first}finally{authority.revoke(grant)}
        }
        assertEquals(NativeLightResult.BLOCKED,act(NativeLightCommand.OFF,consent=false))
        assertEquals(NativeLightResult.BLOCKED,act(NativeLightCommand.OFF,consent=false))
        assertEquals(NativeLightResult.BLOCKED,act(NativeLightCommand.LEVEL,255))
        port.state=NativeLightState(false,127,true)
        assertEquals(NativeLightResult.BLOCKED,act(NativeLightCommand.LEVEL,127))
        assertEquals(0,port.writes)
        assertEquals(NativeLightResult.REQUEST_UNCONFIRMED,act(NativeLightCommand.ON))
        assertEquals(1,port.writes)
        port.available=false
        assertEquals(NativeLightResult.UNAVAILABLE,act(NativeLightCommand.OFF))
        assertEquals(1,port.writes)
    }

    @Test fun aLateStateIsReadAgainAndTheOrderIsSentOnce()=runBlocking{
        var reads=0;var writes=0;var waits=0
        val port=object:NativeLightPort{
            override suspend fun read(id:String)=NativeLightState(++reads>3,127,true)
            override suspend fun send(id:String,command:NativeLightCommand,level:Int?):Boolean{writes++;return true}
        }
        val authority=ProtectedSessionAuthority{100L};val cmd=NativeLightCommand.ON
        val grant=authority.issue(authority.generation(),NativeLightPolicy.scope(cmd),NativeLightPolicy.target("light",cmd,null),true)
        assertEquals(NativeLightResult.COMMAND_ACKNOWLEDGED,NativeLightPolicy.execute(port,"light",cmd,null,authority,grant){waits++}.first)
        assertEquals(1,writes);assertEquals(4,reads);assertEquals(2,waits)
    }

    @Test fun centralGrantBindsDeviceCommandLevelAndCannotBeReplayed()=runBlocking{
        var now=100L
        val authority=ProtectedSessionAuthority{now}
        var reads=0;var writes=0
        val port=object:NativeLightPort{
            override suspend fun read(id:String):NativeLightState{reads++;return NativeLightState(true,127,true)}
            override suspend fun send(id:String,command:NativeLightCommand,level:Int?):Boolean{writes++;return true}
        }
        val target=NativeLightPolicy.target("light-a",NativeLightCommand.LEVEL,127)
        val g=assertNotNull(authority.issue(authority.generation(),ProtectedScope.GOOGLE_HOME_LIGHT_WRITE,target,true,true,10))
        suspend fun act(id:String,command:NativeLightCommand,level:Int?,grant:ProtectedSessionAuthority.Grant?)=
            NativeLightPolicy.execute(port,id,command,level,authority,grant).first
        assertEquals(NativeLightResult.BLOCKED,act("light-a",NativeLightCommand.LEVEL,127,null))
        assertEquals(NativeLightResult.BLOCKED,act("light-b",NativeLightCommand.LEVEL,127,g))
        assertEquals(NativeLightResult.BLOCKED,act("light-a",NativeLightCommand.LEVEL,128,g))
        assertEquals(NativeLightResult.BLOCKED,act("light-a",NativeLightCommand.OFF,null,g))
        assertEquals(NativeLightResult.BLOCKED,act("light-a",NativeLightCommand.READ,null,g))
        assertEquals(0,reads);assertEquals(0,writes)
        assertEquals(NativeLightResult.COMMAND_ACKNOWLEDGED,act("light-a",NativeLightCommand.LEVEL,127,g))
        assertEquals(NativeLightResult.BLOCKED,act("light-a",NativeLightCommand.LEVEL,127,g))
        assertEquals(2,reads);assertEquals(1,writes)
        authority.revoke(g)
        val expired=assertNotNull(authority.issue(authority.generation(),ProtectedScope.GOOGLE_HOME_LIGHT_WRITE,target,true,true,10))
        now=110
        assertEquals(NativeLightResult.BLOCKED,act("light-a",NativeLightCommand.LEVEL,127,expired))
        assertEquals(1,writes)
    }
    @Test fun revokeDuringReadOrSendDoesNotClaimSuccessOrSendAnotherRequest()=runBlocking{
        val authority=ProtectedSessionAuthority{100L}
        val cmd=NativeLightCommand.OFF
        fun issue()=assertNotNull(authority.issue(authority.generation(),NativeLightPolicy.scope(cmd),NativeLightPolicy.target("light",cmd,null),true,true))
        var writes=0
        val readRevoked=object:NativeLightPort{
            override suspend fun read(id:String):NativeLightState?{authority.revokeAll();return NativeLightState(true,127,true)}
            override suspend fun send(id:String,command:NativeLightCommand,level:Int?):Boolean{writes++;return true}
        }
        assertEquals(NativeLightResult.BLOCKED,NativeLightPolicy.execute(readRevoked,"light",cmd,null,authority,issue()).first)
        assertEquals(0,writes)
        var reads=0
        val sendRevoked=object:NativeLightPort{
            override suspend fun read(id:String):NativeLightState{reads++;return NativeLightState(true,127,true)}
            override suspend fun send(id:String,command:NativeLightCommand,level:Int?):Boolean{writes++;authority.bindProfile("changed");return true}
        }
        assertEquals(NativeLightResult.REQUEST_UNCONFIRMED,NativeLightPolicy.execute(sendRevoked,"light",cmd,null,authority,issue()).first)
        assertEquals(1,writes);assertEquals(1,reads)
    }
}

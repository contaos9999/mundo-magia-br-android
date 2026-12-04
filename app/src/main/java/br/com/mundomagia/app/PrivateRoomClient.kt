package br.com.mundomagia.app
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit
import java.security.SecureRandom
import br.com.mundomagia.domain.*

internal class PrivateRoom(
    val endpoint: HttpUrl, val room: String, val token: String, val role: Int,
    val invite: String?, val rankingKey: String? = null,
) {
    override fun toString()="PrivateRoom(redacted)"
}
internal class RoomUnavailable : IOException()

internal data class RoomStanding(val played: Int, val points: Int, val position: Int?)

internal data class PrivateRoomState(val joined:Boolean,val turn:Int,val life:List<Int>,val shield:List<Boolean>,val outcome:String?)
internal object PrivateRoomClient{
    private val secret=Regex("[0-9a-f]{64}")
    private val client=OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(8,TimeUnit.SECONDS).build()
    private fun transport(gate:RequestGate)=PrivateRoomTransport(client,gate)
    fun connect(base: HttpUrl, key: String, room: String?, rankingKey: String? = null,gate:RequestGate,active: () -> Boolean) =
        transport(gate).connect(base, key, room, rankingKey, active)
    fun standing(base: HttpUrl, rankingKey: String,gate:RequestGate,active: () -> Boolean) = transport(gate).standing(base, rankingKey, active)
    fun state(room:PrivateRoom,turn:Int?,move:String?,gate:RequestGate,active:()->Boolean)=transport(gate).state(room,turn,move,active)
    fun leave(room:PrivateRoom,gate:RequestGate,active:()->Boolean)=transport(gate).leave(room,active)
    fun endpoint(raw:String):HttpUrl?=runCatching{
        val url=raw.trim().toHttpUrlOrNull()?:return null
        url.takeIf{it.isHttps&&it.username.isEmpty()&&it.password.isEmpty()&&it.encodedPath=="/"&&it.query==null&&it.fragment==null&&it.port in listOf(443,8443)}
    }.getOrNull()
    fun validSecret(value:String)=secret.matches(value)
}
/** Scope, endpoint, initial invitation, and resulting room are bound separately
 * from transport TLS. The central context is captured once, never refreshed silently. */
internal class RemoteRoomGate(
    authority:ProtectedSessionAuthority,
    grant:ProtectedSessionAuthority.Grant,
    private val access:ProtectedScope,
    private val base:HttpUrl,
    private val initialRoom:String?,
    rankingKey:String?,
    context:SecurityContext?,
):RequestGate{
    private val rankingHash=rankingKey?.let{protectedActionTarget(it)}
    private val bound=if(access==ProtectedScope.REMOTE_RANKING)protectedActionTarget(base.toString(),"ranking")
        else protectedActionTarget(base.toString(),initialRoom.orEmpty(),if(rankingKey==null)"unranked" else "ranked")
    private val central=HomeRequestGate(authority,grant,access,bound,context)
    private var connecting=false
    private var roomId:String?=null
    private var tokenHash:String?=null
    override fun allowed()=central.allowed()
    override fun dispatch(enqueue:()->Boolean)=central.dispatch(enqueue)
    override fun watch(cancel:()->Unit)=central.watch(cancel)
    @Synchronized fun permit(origin:HttpUrl,operation:String,key:String,data:JSONObject):Boolean{
        if(origin!=base||!allowed())return false
        if(operation=="ranking")return rankingHash!=null&&protectedActionTarget(key)==rankingHash&&
            (access==ProtectedScope.REMOTE_RANKING||access==ProtectedScope.REMOTE_ROOM&&roomId!=null)
        if(access!=ProtectedScope.REMOTE_ROOM)return false
        if(operation=="create"||operation=="join"){
            if(connecting||roomId!=null||operation!=(if(initialRoom==null)"create" else "join"))return false
            if(data.optString("room","")!=initialRoom.orEmpty())return false
            val supplied=if(data.has("rankingKey"))protectedActionTarget(data.getString("rankingKey")) else null
            if(supplied!=rankingHash)return false
            connecting=true
            return true
        }
        return operation in setOf("state","move","leave")&&roomId!=null&&
            data.optString("room")==roomId&&protectedActionTarget(key)==tokenHash
    }
    @Synchronized fun attach(room:PrivateRoom):Boolean{
        if(!allowed()||!connecting||roomId!=null||room.endpoint!=base||
            (initialRoom!=null&&room.room!=initialRoom))return false
        roomId=room.room;tokenHash=protectedActionTarget(room.token)
        return true
    }
}

/** Production uses platform TLS; isolated tests may supply fixture TLS. All requests require a gate. */
internal class PrivateRoomTransport(private val client:OkHttpClient,private val gate:RequestGate){
    private fun validSecret(value:String)=PrivateRoomClient.validSecret(value)
    private fun request(base:HttpUrl,op:String,key:String,data:JSONObject,active:()->Boolean):JSONObject{
        require(active()&&base.isHttps&&validSecret(key)&&op in setOf("create","join","state","move","leave","ranking"))
        if(gate is RemoteRoomGate)check(gate.permit(base,op,key,data))
        val url=base.newBuilder().addPathSegments("v1/"+op).build()
        val request=Request.Builder().url(url).header("Authorization","Bearer "+key).header("Connection","close")
            .post(data.toString().toRequestBody("application/json".toMediaType())).build()
        check(active())
        try {
            val result=GatedJsonCall.execute(client,request,active,gate,4096)
            check(active()&&gate.allowed())
            if(result.code in setOf(502,503,504))throw RoomUnavailable()
            require(result.code==200)
            return JSONObject(result.body)
        } catch (e: javax.net.ssl.SSLException) {
            throw e
        } catch (_: IOException) {
            check(active())
            throw RoomUnavailable()
        }
    }
    fun connect(base: HttpUrl, key: String, room: String?, rankingKey: String? = null, active: () -> Boolean): PrivateRoom {
        require(room == null || validSecret(room))
        require(rankingKey == null || validSecret(rankingKey))
        val body = JSONObject()
        if (room != null) body.put("room", room)
        if (rankingKey != null) body.put("rankingKey", rankingKey)
        val response = request(base, if (room == null) "create" else "join", key, body, active)
        val id=response.getString("room");val token=response.getString("token");val role=response.getInt("role")
        val invite=if(role==0)response.getString("invite") else null
        require(validSecret(id)&&validSecret(token)&&(invite==null||validSecret(invite))&&role==(if(room==null)0 else 1)&&(room==null||room==id))
        val connected=PrivateRoom(base,id,token,role,invite,rankingKey)
        if(gate is RemoteRoomGate)check(gate.attach(connected))
        return connected
    }
    fun state(room:PrivateRoom,turn:Int?,move:String?,active:()->Boolean):PrivateRoomState{
        val body=JSONObject().put("room",room.room)
        if(move!=null){
            require(turn!=null&&turn in 0..19&&turn%2==room.role&&move in setOf("ATTACK","DEFEND","REST"))
            val event=ByteArray(32).also{SecureRandom().nextBytes(it)}.joinToString(""){"%02x".format(it.toInt() and 255)}
            body.put("turn",turn).put("event",event).put("move",move)
        }
        val r=request(room.endpoint,if(move==null)"state" else "move",room.token,body,active)
        require(r.getString("room")==room.room&&r.getInt("role")==room.role)
        val t=r.getInt("turn");val a=r.getJSONArray("life");val lives=listOf(a.getInt(0),a.getInt(1))
        val outcome=if(r.isNull("outcome"))null else r.getString("outcome")
        require(t in 0..20&&a.length()==2&&lives.all{it in 0..100}&&(outcome==null||outcome in setOf("FIRST_WINS","SECOND_WINS","DRAW")))
        val shields=r.getJSONArray("shield")
        require(shields.length()==2&&shields.get(0) is Boolean&&shields.get(1) is Boolean)
        val shield=listOf(shields.getBoolean(0),shields.getBoolean(1))
        val joined=r.getBoolean("joined")
        require(joined||(t==0&&lives==listOf(100,100)&&shield==listOf(false,false)&&outcome==null))
        val expected=when{lives[0]==0->"SECOND_WINS";lives[1]==0->"FIRST_WINS";t==20->when{lives[0]>lives[1]->"FIRST_WINS";lives[0]<lives[1]->"SECOND_WINS";else->"DRAW"};else->null}
        require(outcome==expected&&(move==null||t==checkNotNull(turn)+1))
        return PrivateRoomState(joined,t,lives,shield,outcome)
    }
    fun standing(base: HttpUrl, rankingKey: String, active: () -> Boolean): RoomStanding {
        val reply = request(base, "ranking", rankingKey, JSONObject(), active)
        require(reply.keys().asSequence().toSet() == setOf("played", "points", "position"))
        val played = reply.get("played") as? Int ?: error("Invalid match count")
        val points = reply.get("points") as? Int ?: error("Invalid point total")
        val position = if (reply.isNull("position")) null else reply.get("position") as? Int ?: error("Invalid position")
        require(played >= 0 && points.toLong() in 0L..(played.toLong() * 3))
        require(if (played == 0) position == null else position != null && position in 1..500)
        return RoomStanding(played, points, position)
    }
    fun leave(room:PrivateRoom,active:()->Boolean)=request(room.endpoint,"leave",room.token,JSONObject().put("room",room.room),active).getBoolean("closed")
}


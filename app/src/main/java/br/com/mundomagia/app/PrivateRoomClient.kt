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

internal class PrivateRoom(val endpoint:HttpUrl,val room:String,val token:String,val role:Int,val invite:String?){
    override fun toString()="PrivateRoom(redacted)"
}
internal class RoomUnavailable : IOException()

internal data class PrivateRoomState(val joined:Boolean,val turn:Int,val life:List<Int>,val shield:List<Boolean>,val outcome:String?)
internal object PrivateRoomClient{
    private val secret=Regex("[0-9a-f]{64}")
    private val transport=PrivateRoomTransport(OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(8,TimeUnit.SECONDS).build())
    fun connect(base:HttpUrl,key:String,room:String?,active:()->Boolean)=transport.connect(base,key,room,active)
    fun state(room:PrivateRoom,turn:Int?,move:String?,active:()->Boolean)=transport.state(room,turn,move,active)
    fun leave(room:PrivateRoom,active:()->Boolean)=transport.leave(room,active)
    fun endpoint(raw:String):HttpUrl?=runCatching{
        val url=raw.trim().toHttpUrlOrNull()?:return null
        url.takeIf{it.isHttps&&it.username.isEmpty()&&it.password.isEmpty()&&it.encodedPath=="/"&&it.query==null&&it.fragment==null&&it.port in listOf(443,8443)}
    }.getOrNull()
    fun validSecret(value:String)=secret.matches(value)
}
/** The only production instance uses platform TLS; tests may supply an isolated fixture client. */
internal class PrivateRoomTransport(private val client:OkHttpClient){
    private fun validSecret(value:String)=PrivateRoomClient.validSecret(value)
    private fun request(base:HttpUrl,op:String,key:String,data:JSONObject,active:()->Boolean):JSONObject{
        require(active()&&validSecret(key)&&op in setOf("create","join","state","move","leave"))
        val url=base.newBuilder().addPathSegments("v1/"+op).build()
        val call=client.newCall(Request.Builder().url(url).header("Authorization","Bearer "+key).header("Connection","close")
            .post(data.toString().toRequestBody("application/json".toMediaType())).build())
        check(active())
        try {
            call.execute().use { response ->
                check(active())
                if (response.code in setOf(502, 503, 504)) throw RoomUnavailable()
                require(response.code == 200)
                val source = checkNotNull(response.body).source()
                require(!source.request(4097))
                return JSONObject(source.readUtf8())
            }
        } catch (e: javax.net.ssl.SSLException) {
            throw e
        } catch (_: IOException) {
            check(active())
            throw RoomUnavailable()
        }
    }
    fun connect(base:HttpUrl,key:String,room:String?,active:()->Boolean):PrivateRoom{
        require(room==null||validSecret(room))
        val response=request(base,if(room==null)"create" else "join",key,if(room==null)JSONObject() else JSONObject().put("room",room),active)
        val id=response.getString("room");val token=response.getString("token");val role=response.getInt("role")
        val invite=if(role==0)response.getString("invite") else null
        require(validSecret(id)&&validSecret(token)&&(invite==null||validSecret(invite))&&role==(if(room==null)0 else 1)&&(room==null||room==id))
        return PrivateRoom(base,id,token,role,invite)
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
    fun leave(room:PrivateRoom,active:()->Boolean)=request(room.endpoint,"leave",room.token,JSONObject().put("room",room.room),active).getBoolean("closed")
}

internal object PrivateRoomAuthorization{
    fun connect(vault:ParentPinVault,pin:CharArray,base:HttpUrl,key:String,room:String?,active:()->Boolean,
                transport:PrivateRoomTransport?=null):PrivateRoom{
        try{
            check(active()&&vault.verify(pin)&&active())
            return if(transport==null)PrivateRoomClient.connect(base,key,room,active)else transport.connect(base,key,room,active)
        }finally{pin.fill('\u0000')}
    }
}

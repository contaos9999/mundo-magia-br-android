package br.com.mundomagia.app
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.net.Proxy
import java.util.concurrent.TimeUnit
import java.security.SecureRandom

internal data class PrivateRoom(val endpoint:HttpUrl,val room:String,val token:String,val role:Int,val invite:String?)
internal data class PrivateRoomState(val joined:Boolean,val turn:Int,val life:List<Int>,val outcome:String?)
internal object PrivateRoomClient{
    private val client=OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(8,TimeUnit.SECONDS).build()
    private val secret=Regex("[0-9a-f]{64}")
    fun endpoint(raw:String):HttpUrl?=runCatching{
        val url=raw.trim().toHttpUrlOrNull()?:return null
        url.takeIf{it.isHttps&&it.username.isEmpty()&&it.password.isEmpty()&&it.encodedPath=="/"&&it.query==null&&it.fragment==null&&it.port in listOf(443,8443)}
    }.getOrNull()
    fun validSecret(value:String)=secret.matches(value)
    private fun request(base:HttpUrl,op:String,key:String,data:JSONObject,active:()->Boolean):JSONObject{
        require(active()&&validSecret(key)&&op in setOf("create","join","state","move","leave"))
        val url=base.newBuilder().addPathSegments("v1/"+op).build()
        val call=client.newCall(Request.Builder().url(url).header("Authorization","Bearer "+key)
            .post(data.toString().toRequestBody("application/json".toMediaType())).build())
        check(active())
        call.execute().use{response->
            require(active()&&response.code==200)
            val source=checkNotNull(response.body).source()
            require(!source.request(4097))
            return JSONObject(source.readUtf8())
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
        return PrivateRoomState(r.getBoolean("joined"),t,lives,outcome)
    }
    fun leave(room:PrivateRoom,active:()->Boolean)=request(room.endpoint,"leave",room.token,JSONObject().put("room",room.room),active).getBoolean("closed")
}

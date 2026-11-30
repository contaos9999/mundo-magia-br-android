package br.com.mundomagia.app

import androidx.room.withTransaction
import br.com.mundomagia.domain.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class BackupData(val profiles:List<ProfileRow>,val attempts:List<PracticeRow>,val favorites:List<FavoriteRow>)

object LocalBackup {
    private fun validId(value:String)=runCatching{UUID.fromString(value).toString()==value}.getOrDefault(false)
    private fun validate(data:BackupData) {
        require(data.profiles.size<=100 && data.attempts.size<=10000 && data.favorites.size<=5200)
        val ids=data.profiles.map{it.id}.toSet()
        require(ids.size==data.profiles.size && data.profiles.all{validId(it.id)&&ProfileRules.normalizeNickname(it.nickname)==it.nickname&&ProfileRules.validHandedness(it.handedness)})
        require(data.attempts.map{it.id}.toSet().size==data.attempts.size&&data.attempts.all{
            validId(it.id)&&it.profileId in ids&&it.simulated&&it.createdAt>=0&&LabGesture.entries.any{g->g.id==it.gestureId}
        })
        require(data.favorites.map{it.profileId to it.spellId}.toSet().size==data.favorites.size&&data.favorites.all{it.profileId in ids&&SpellBook.byId(it.spellId)!=null})
    }
    private fun encode(data:BackupData):ByteArray {
        validate(data)
        fun arr(rows:List<JSONObject>)=JSONArray().apply{rows.forEach{put(it)}}
        return JSONObject().apply{
            put("schema",1)
            put("profiles",arr(data.profiles.map{JSONObject().put("id",it.id).put("nickname",it.nickname).put("handedness",it.handedness)}))
            put("attempts",arr(data.attempts.map{JSONObject().put("id",it.id).put("profileId",it.profileId).put("gestureId",it.gestureId).put("accepted",it.accepted).put("simulated",it.simulated).put("createdAt",it.createdAt)}))
            put("favorites",arr(data.favorites.map{JSONObject().put("profileId",it.profileId).put("spellId",it.spellId)}))
        }.toString().toByteArray(Charsets.UTF_8)
    }
    private fun decode(bytes:ByteArray):BackupData {
        val root=JSONObject(bytes.toString(Charsets.UTF_8))
        require(root.getInt("schema")==1&&root.keys().asSequence().toSet()==setOf("schema","profiles","attempts","favorites"))
        fun <T> list(name:String,max:Int,read:(JSONObject)->T):List<T>{
            val a=root.getJSONArray(name);require(a.length()<=max)
            return (0 until a.length()).map{read(a.getJSONObject(it))}
        }
        val data=BackupData(
            list("profiles",100){ProfileRow(it.getString("id"),it.getString("nickname"),it.getString("handedness"))},
            list("attempts",10000){PracticeRow(it.getString("id"),it.getString("profileId"),it.getString("gestureId"),it.getBoolean("accepted"),it.getBoolean("simulated"),it.getLong("createdAt"))},
            list("favorites",5200){FavoriteRow(it.getString("profileId"),it.getString("spellId"))}
        )
        validate(data);return data
    }
    suspend fun export(db:LocalDatabase,password:CharArray):ByteArray {
        val data=db.withTransaction{val dao=db.dao();BackupData(dao.profiles(),dao.allAttempts(),dao.allFavorites())}
        val plain=encode(data)
        return try{BackupCipher.encrypt(plain,password)}finally{plain.fill(0)}
    }
    /** Explicit merge: never overwrites a profile or progress. A collision aborts the whole import. */
    suspend fun restore(db:LocalDatabase,file:ByteArray,password:CharArray):Int {
        val plain=BackupCipher.decrypt(file,password)
        val data=try{decode(plain)}finally{plain.fill(0)}
        db.withTransaction {
            val dao=db.dao()
            require(data.profiles.none{row->dao.profiles().any{it.id==row.id}}){"Perfil já existe"}
            data.profiles.forEach{dao.createProfile(it)}
            data.attempts.forEach{dao.recordAttempt(it)}
            data.favorites.forEach{check(dao.addFavorite(it)!=-1L)}
        }
        return data.profiles.size
    }
}

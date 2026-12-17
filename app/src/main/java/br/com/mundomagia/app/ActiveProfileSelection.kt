package br.com.mundomagia.app

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

/** Local UI selection only. Never stores a PIN, authorization or grant. */
internal class ActiveProfileSelection(private val preferences:SharedPreferences) {
    constructor(context:Context):this(context.applicationContext.getSharedPreferences("active_profile_selection",Context.MODE_PRIVATE))

    suspend fun restore(db:LocalDatabase):String? {
        val id=preferences.getString(KEY,null)?:return null
        if(!valid(id))return null
        return id.takeIf{candidate->db.dao().profiles().any{it.id==candidate}}
    }

    fun save(id:String?) {
        require(id==null||valid(id))
        preferences.edit().apply{if(id==null)remove(KEY)else putString(KEY,id)}.apply()
    }

    private fun valid(id:String)=runCatching{UUID.fromString(id).toString()==id}.getOrDefault(false)
    private companion object { const val KEY="profile_id" }
}

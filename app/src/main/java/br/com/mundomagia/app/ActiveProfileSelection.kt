package br.com.mundomagia.app

import androidx.core.content.edit
import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

/** Local UI selection only. Never stores a PIN, authorization or grant. */
internal class ActiveProfileSelection(private val preferences:SharedPreferences,private val context:Context?=null) {
    constructor(context:Context):this(context.applicationContext.getSharedPreferences("active_profile_selection",Context.MODE_PRIVATE),context.applicationContext)

    suspend fun restore(db:LocalDatabase):String? {
        val id=if(preferences.contains(KEY)||preferences.getBoolean("selection_explicit",false))
            preferences.getString(KEY,null)
        else context?.let{PortableExperienceStore(it).read("active")?.takeUnless{value->value=="-"}}
        if(id==null)return null
        if(!valid(id))return null
        return id.takeIf{candidate->db.dao().profiles().any{it.id==candidate}}
    }

    fun save(id:String?) {
        require(id==null||valid(id))
        preferences.edit{putBoolean("selection_explicit",true);if(id==null)remove(KEY)else putString(KEY,id)}
    }

    private fun valid(id:String)=runCatching{UUID.fromString(id).toString()==id}.getOrDefault(false)
    private companion object { const val KEY="profile_id" }
}

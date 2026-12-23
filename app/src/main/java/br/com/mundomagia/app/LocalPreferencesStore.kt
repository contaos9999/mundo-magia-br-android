package br.com.mundomagia.app

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import br.com.mundomagia.domain.*
import kotlinx.coroutines.flow.first
import java.util.UUID

private val Context.localPreferences by preferencesDataStore(name = "local_preferences")

/** Only non-sensitive settings. No PIN, MAC, credentials or audio. */
class LocalPreferencesStore internal constructor(private val store:DataStore<Preferences>, private val context:Context?=null) {
    constructor(context:Context):this(context.applicationContext.localPreferences,context.applicationContext)
    private val schema=intPreferencesKey("schema_version")
    private val sound=booleanPreferencesKey("sound")
    private val sensitivity=stringPreferencesKey("sensitivity")
    private val reducedMotion=booleanPreferencesKey("reduced_motion")
    private val narration=booleanPreferencesKey("narration_sound")
    private val spell=booleanPreferencesKey("spell_sound")
    private fun decode(p:Preferences)=PreferencesSchema.decode(p[schema],p[sound],p[sensitivity],p[reducedMotion],p[narration],p[spell])
    internal suspend fun explicitLocal():LocalPreferences? {
        val p=store.data.first()
        return if(listOf(schema,sound,sensitivity,reducedMotion,narration,spell).any{p.asMap().containsKey(it)})decode(p) else null
    }
    suspend fun read():LocalPreferences=explicitLocal()?:context?.let{PortableExperienceStore(it).read("global")?.let(PortableExperienceCodec::global)}?:LocalPreferences()
    suspend fun readSceneEditorSettings():SceneEditorSettingsDelivery=SceneEditorSettingsDelivery(read())
    suspend fun save(value:LocalPreferences) {
        store.edit { p ->
            decode(p)
            p[schema]=PreferencesSchema.VERSION; p[sound]=value.sound; p[sensitivity]=value.sensitivity.name
            p[reducedMotion]=value.reducedMotion; p[narration]=value.narrationSound; p[spell]=value.spellSound
        }
    }
}

/** Private non-sensitive, profile-keyed settings. No pairing token, address or physical authorization. */
class ProfilePracticeStore internal constructor(private val store:DataStore<Preferences>){
    constructor(context:Context):this(context.applicationContext.localPreferences)
    private fun prefix(id:String):String{
        require(UUID.fromString(id).toString()==id)
        return "practice_"+id+"_"
    }
    private fun decode(p:Preferences,id:String):ProfilePracticePreferences{
        val key=prefix(id)
        return ProfilePracticeSchema.decode(p[intPreferencesKey(key+"schema")],p[stringPreferencesKey(key+"mode")],p[stringPreferencesKey(key+"sensitivity")],p[booleanPreferencesKey(key+"sound")])
    }
    suspend fun read(id:String)=decode(store.data.first(),id)
    suspend fun save(id:String,value:ProfilePracticePreferences){
        val key=prefix(id)
        store.edit{p->
            decode(p,id) // Preserve unknown schema; never silently overwrite it.
            p[intPreferencesKey(key+"schema")]=ProfilePracticeSchema.VERSION
            p[stringPreferencesKey(key+"mode")]=value.modality.name
            p[stringPreferencesKey(key+"sensitivity")]=value.sensitivity.name
            p[booleanPreferencesKey(key+"sound")]=value.sound
        }
    }
}

package br.com.mundomagia.app

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import br.com.mundomagia.domain.*
import kotlinx.coroutines.flow.first

private val Context.localPreferences by preferencesDataStore(name = "local_preferences")

/** Only non-sensitive settings. No PIN, MAC, credentials or audio. */
class LocalPreferencesStore internal constructor(private val store:DataStore<Preferences>) {
    constructor(context:Context):this(context.applicationContext.localPreferences)
    private val schema=intPreferencesKey("schema_version")
    private val sound=booleanPreferencesKey("sound")
    private val sensitivity=stringPreferencesKey("sensitivity")
    private val reducedMotion=booleanPreferencesKey("reduced_motion")
    private fun decode(p:Preferences)=PreferencesSchema.decode(p[schema],p[sound],p[sensitivity],p[reducedMotion])
    suspend fun read():LocalPreferences=decode(store.data.first())
    suspend fun save(value:LocalPreferences) {
        store.edit { p ->
            decode(p)
            p[schema]=PreferencesSchema.VERSION; p[sound]=value.sound; p[sensitivity]=value.sensitivity.name
            p[reducedMotion]=value.reducedMotion
        }
    }
}

package br.com.mundomagia.app

import android.content.Context
import android.util.AtomicFile
import br.com.mundomagia.domain.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.util.UUID

/** Portable presentation state only. No PIN, raw samples, keys, peer identifiers,
 * device addresses, physical scenes, grants, session tokens or media bytes. */
internal object PortableExperienceCodec {
    private const val TYPE="MMBR-EXPERIENCE"
    const val MAX_BYTES=256*1024
    private fun bit(value:Boolean)=if(value)"1" else "0"
    private fun bool(value:String):Boolean{require(value=="0"||value=="1");return value=="1"}
    fun global(value:LocalPreferences)=listOf(bit(value.sound),value.sensitivity.name,bit(value.reducedMotion),bit(value.narrationSound),bit(value.spellSound)).joinToString("|")
    fun global(raw:String):LocalPreferences{
        val p=raw.split('|');require(p.size==5)
        return LocalPreferences(bool(p[0]),Sensitivity.valueOf(p[1]),bool(p[2]),bool(p[3]),bool(p[4]))
    }
    fun threshold(active:ThresholdModel,previous:ThresholdModel?)=
        "${active.version},${active.threshold}|${previous?.let{"${it.version},${it.threshold}"}?:"-"}"
    fun threshold(raw:String):Pair<ThresholdModel,ThresholdModel?>{
        val p=raw.split('|');require(p.size==2)
        fun model(s:String):ThresholdModel{val parts=s.split(',');require(parts.size==2);return ThresholdModel(parts[0].toInt(),parts[1].toDouble())}
        val a=model(p[0]);val b=p[1].takeUnless{it=="-"}?.let(::model)
        require(b==null||(a.version>b.version&&a.threshold>b.threshold))
        require(threshold(a,b)==raw)
        return a to b
    }
    // Backups made before the animal existed have four fields, and a profile that did not choose still writes four.
    fun media(value:OpenCasterMediaPreferences.Value)=listOfNotNull(bit(value.spellVideos),value.patronusMode.name,value.patronusKey?:"-",bit(value.mishapVideos),value.animal?.id).joinToString("|")
    fun media(raw:String):OpenCasterMediaPreferences.Value{
        val p=raw.split('|');require(p.size in 4..5)
        return OpenCasterMediaPreferences.Value(bool(p[0]),OpenCasterMediaPreferences.PatronusMode.valueOf(p[1]),p[2].takeUnless{it=="-"},bool(p[3]),p.getOrNull(4)?.let(PatronusAnimal::byId))
    }
    fun scenes(values:List<VirtualScene>):String{
        require(values.size<=20&&values.map{it.name}.distinct().size==values.size)
        return JSONArray().apply{values.sortedBy{it.name}.forEach{put(VirtualSceneCodec.encode(it))}}.toString()
    }
    fun scenes(raw:String):List<VirtualScene>{
        val a=JSONArray(raw);require(a.length()<=20)
        return (0 until a.length()).map{require(a.get(it) is String);VirtualSceneCodec.decode(a.getString(it))}.also{
            require(it.map{scene->scene.name}.distinct().size==it.size&&scenes(it)==raw)
        }
    }
    fun lanSnapshot(matches:Int,points:Int,otherPoints:Int):String {
        require(matches in 1..500&&points in 0..3*matches&&otherPoints in 0..3*matches&&points+otherPoints in 2*matches..3*matches)
        return "$matches:$points:$otherPoints"
    }
    /** Distinct archive snapshots, not additive scores, never fed to LanRankingVault. */
    fun lan(raw:String):List<String>{
        val a=JSONArray(raw);require(a.length()<=32)
        return (0 until a.length()).map{
            require(a.get(it) is String)
            val s=a.getString(it);val p=s.split(':');require(p.size==3)
            require(lanSnapshot(p[0].toInt(),p[1].toInt(),p[2].toInt())==s);s
        }.also{require(it==it.distinct().sorted()&&lan(it)==raw)}
    }
    fun lan(values:List<String>):String=JSONArray().apply{values.distinct().sorted().forEach{put(it)}}.toString()
    private fun uuid(id:String)=runCatching{UUID.fromString(id).toString()==id}.getOrDefault(false)
    fun profileOf(key:String):String?=key.substringAfter('/',"").takeIf{it.isNotEmpty()}
    fun validate(values:Map<String,String>,profiles:Set<String>?=null){
        require(values.size<=503)
        values.forEach{(key,raw)->
            require(key.length<=64&&raw.length<=100000)
            val id=profileOf(key)
            if(id!=null)require(uuid(id)&&(profiles==null||id in profiles))
            when{
                key=="global"->require(global(global(raw))==raw)
                key=="active"->require(raw=="-"||(uuid(raw)&&(profiles==null||raw in profiles)))
                key=="scenes"->scenes(raw)
                id!=null&&key=="threshold/$id"->threshold(raw)
                id!=null&&key=="journey/$id"->require(AdventureBook.stories.any{it.id==raw})
                id!=null&&key=="media/$id"->require(media(media(raw))==raw)
                id!=null&&key=="lan/$id"->lan(raw)
                else->error("Campo portátil desconhecido")
            }
        }
    }
    fun encode(values:Map<String,String>):ByteArray{
        validate(values)
        val json=JSONObject().put("type",TYPE).put("version",1)
            .put("values",JSONObject().apply{values.toSortedMap().forEach{(k,v)->put(k,v)}})
        return json.toString().toByteArray(Charsets.UTF_8).also{require(it.size<=MAX_BYTES)}
    }
    fun decode(bytes:ByteArray):Map<String,String>{
        require(bytes.size in 1..MAX_BYTES)
        val root=JSONObject(Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString())
        require(root.keys().asSequence().toSet()==setOf("type","version","values")&&root.get("type")==TYPE&&root.get("version")==1)
        val obj=root.getJSONObject("values")
        val values=obj.keys().asSequence().associateWith{require(obj.get(it) is String);obj.getString(it)}
        validate(values)
        require(encode(values).contentEquals(bytes)){"Arquivo portátil não canônico"}
        return values
    }
    /** Current explicit settings win; divergent entries abort the entire portable import. */
    fun merge(existing:Map<String,String>,local:Map<String,String>,incoming:Map<String,String>):Map<String,String>{
        val out=existing.toMutableMap()
        incoming.forEach{(k,v)->
            if(k.startsWith("lan/")){
                val snapshots=(existing[k]?.let(::lan).orEmpty()+lan(v)).distinct().sorted()
                require(snapshots.size<=32);out[k]=lan(snapshots)
            }else{
                val effective=local[k]?:existing[k]
                require(effective==null||effective==v){"Preferência existente divergente"}
                out[k]=v
            }
        }
        validate(out)
        return out
    }
}

/** Import one atomic, non-sensitive overlay. Native stores remain untouched.
 * An explicit local edit always takes precedence; missing values use the imported overlay. */
internal class PortableExperienceStore(context:Context){
    private val file=File(context.applicationContext.noBackupFilesDir,"portable_experience_v1.json")
    fun all():Map<String,String> = synchronized(lock){
        cache[file.absolutePath]?.let{return@synchronized it}
        val atomic=AtomicFile(file)
        val value=try{atomic.openRead().use{input->
            val out=java.io.ByteArrayOutputStream()
            val buffer=ByteArray(4096)
            while(true){val n=input.read(buffer);if(n<0)break;require(out.size()+n<=PortableExperienceCodec.MAX_BYTES);out.write(buffer,0,n)}
            PortableExperienceCodec.decode(out.toByteArray())
        }}catch(e:FileNotFoundException){
            // A failed read of an existing file is not treated as absence.
            if(file.exists()||File(file.path+".bak").exists()||File(file.path+".new").exists())throw e
            emptyMap()
        }
        value.toMap().also{cache[file.absolutePath]=it}
    }
    fun read(key:String)=all()[key]
    fun importMissing(local:Map<String,String>,incoming:Map<String,String>,profiles:Set<String>,allowed:()->Boolean):Int=synchronized(lock){
        check(allowed())
        PortableExperienceCodec.validate(incoming,profiles)
        val prior=all()
        val next=PortableExperienceCodec.merge(prior,local,incoming)
        PortableExperienceCodec.validate(next,profiles)
        if(next==prior)return@synchronized incoming.size
        val bytes=PortableExperienceCodec.encode(next)
        val atomic=AtomicFile(file)
        val stream=atomic.startWrite()
        try{
            stream.write(bytes)
            check(allowed())
        }catch(e:Exception){atomic.failWrite(stream);bytes.fill(0);throw e}
        try{
            atomic.finishWrite(stream)
            check(atomic.openRead().use{it.readBytes()}.contentEquals(bytes)){"Gravação portátil não confirmada"}
            cache[file.absolutePath]=next.toMap()
            incoming.size
        }finally{bytes.fill(0)}
    }
    companion object{
        private val lock=Any()
        private val cache=mutableMapOf<String,Map<String,String>>()
    }
}

/** App-level optional media adapter: a local explicit selection overrides imported presentation settings. */
internal class ExperienceMediaPreferences(context:Context){
    private val native=OpenCasterMediaPreferences(File(context.noBackupFilesDir,"opencaster_media_preferences_v1"))
    private val portable=PortableExperienceStore(context)
    fun read(profileId:String?):OpenCasterMediaPreferences.Value{
        if(profileId==null)return OpenCasterMediaPreferences.Value(spellVideos=false)
        return runCatching{native.readStored(profileId)?:portable.read("media/$profileId")?.let(PortableExperienceCodec::media)?:OpenCasterMediaPreferences.Value()}
            .getOrDefault(OpenCasterMediaPreferences.Value(spellVideos=false))
    }
    fun save(profileId:String,value:OpenCasterMediaPreferences.Value,stillAllowed:()->Boolean={true})=native.save(profileId,value,stillAllowed)
    fun explicitLocal(profileId:String)=native.readStored(profileId)
}

internal object PortableExperienceArchive{
    private fun activeLocal(context:Context):String?{
        val p=context.getSharedPreferences("active_profile_selection",Context.MODE_PRIVATE)
        return if(p.contains("profile_id"))p.getString("profile_id",null) else if(p.getBoolean("selection_explicit",false))"-" else null
    }
    private suspend fun explicit(context:Context,ids:Set<String>):Map<String,String>{
        val out=mutableMapOf<String,String>()
        LocalPreferencesStore(context).explicitLocal()?.let{out["global"]=PortableExperienceCodec.global(it)}
        activeLocal(context)?.let{require(it=="-"||it in ids);out["active"]=it}
        val scenePrefs=context.getSharedPreferences("virtual_scenes_v1",Context.MODE_PRIVATE)
        if(scenePrefs.contains("scenes")){
            val list=checkNotNull(scenePrefs.getStringSet("scenes",null)).map(VirtualSceneCodec::decode)
            out["scenes"]=PortableExperienceCodec.scenes(list)
        }
        val media=ExperienceMediaPreferences(context)
        ids.forEach{id->
            PersonalThresholdStore(context,id).explicitPortable()?.let{out["threshold/$id"]=it}
            val journal=context.getSharedPreferences("journey_"+id,Context.MODE_PRIVATE)
            if(journal.contains("last_story"))out["journey/$id"]=checkNotNull(journal.getString("last_story",null))
            media.explicitLocal(id)?.let{out["media/$id"]=PortableExperienceCodec.media(it)}
        }
        PortableExperienceCodec.validate(out,ids)
        return out
    }
    suspend fun export(context:Context,db:LocalDatabase,password:CharArray,allowed:()->Boolean):ByteArray{
        check(allowed())
        val ids=db.dao().profiles().map{it.id}.toSet()
        val out=PortableExperienceStore(context).all().toMutableMap()
        out.putAll(explicit(context,ids))
        ids.forEach{id->
            check(allowed())
            val scores=LanRankingVault(context,id).standings()
            if(scores.isNotEmpty()){
                val snapshot=PortableExperienceCodec.lanSnapshot(scores.sumOf{it.matches},scores.sumOf{it.points},scores.sumOf{it.peerPoints})
                val key="lan/$id"
                out[key]=PortableExperienceCodec.lan(out[key]?.let(PortableExperienceCodec::lan).orEmpty()+snapshot)
            }
        }
        PortableExperienceCodec.validate(out,ids)
        val bytes=PortableExperienceCodec.encode(out)
        val encrypted=try{BackupCipher.encrypt(bytes,password)}finally{bytes.fill(0)}
        if(!allowed()){encrypted.fill(0);error("Contexto revogado")}
        return encrypted
    }
    suspend fun restore(context:Context,db:LocalDatabase,file:ByteArray,password:CharArray,allowed:()->Boolean):Int{
        check(allowed())
        val bytes=BackupCipher.decrypt(file,password)
        val incoming=try{PortableExperienceCodec.decode(bytes)}finally{bytes.fill(0)}
        val ids=db.dao().profiles().map{it.id}.toSet()
        val local=explicit(context,ids)
        check(allowed())
        return PortableExperienceStore(context).importMissing(local,incoming,ids,allowed)
    }
}

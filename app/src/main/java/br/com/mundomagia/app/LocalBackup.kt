package br.com.mundomagia.app

import br.com.mundomagia.domain.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class BackupData(val profiles:List<ProfileRow>,val attempts:List<PracticeRow>,val favorites:List<FavoriteRow>,val school:List<SchoolCreditRow>,val duels:List<DuelResultRow>,val adventures:List<AdventureProgressRow>,val games:List<MiniGameProgressRow>,val spells:List<PersonalSpellRow>,val practicePreferences:List<ProfilePracticeRow>,val deeds:List<HouseDeedRow> = emptyList())

object LocalBackup {
    private const val LIMIT=10_000
    private fun permits(authority:ProtectedSessionAuthority,security:SecurityContext?,delivery:ProfileContextDelivery?) =
        delivery?.matches(security,security?.profileId,allowGlobal=true)==true&&
        authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY
    /** A fresh local context is required after the external document picker returns. */
    suspend fun exportAuthorized(db:LocalDatabase,password:CharArray,authority:ProtectedSessionAuthority,security:SecurityContext?,
        delivery:ProfileContextDelivery?=ProfileSnapshots.context(authority,security)):ByteArray?{
        if(!permits(authority,security,delivery))return null
        val encrypted=export(db,password)
        if(!permits(authority,security,delivery)){encrypted.fill(0);return null}
        return encrypted
    }
    suspend fun restoreAuthorized(db:LocalDatabase,file:ByteArray,password:CharArray,authority:ProtectedSessionAuthority,security:SecurityContext?,
        delivery:ProfileContextDelivery?=ProfileSnapshots.context(authority,security),recoverMissing:Boolean=false):Int?{
        if(!permits(authority,security,delivery))return null
        return try{restoreChecked(db,file,password,recoverMissing){permits(authority,security,delivery)}}catch(_:RevokedBackup){null}
    }
    private class RevokedBackup:IllegalStateException()

    private fun validId(value:String)=runCatching{UUID.fromString(value).toString()==value}.getOrDefault(false)
    /** [file] limits only what fits in one copy; what already lives on the phone may be larger. */
    private fun validate(data:BackupData,file:Boolean=true) {
        require(data.profiles.size<=100 && (!file||data.attempts.size<=LIMIT) && data.favorites.size<=100*(CanonicalSpell62.SIZE+CanonicalSpell62.retiredIds.size) && data.school.size<=2800 && (!file||data.duels.size<=LIMIT))
        require(data.adventures.size<=100*AdventureBook.stories.size && (!file||data.deeds.size<=LIMIT) && data.games.size<=300 && data.spells.size<=3000)
        val ids=data.profiles.map{it.id}.toSet()
        require(data.practicePreferences.size<=100&&data.practicePreferences.map{it.profileId}.distinct().size==data.practicePreferences.size)
        require(data.practicePreferences.all{it.profileId in ids})
        data.practicePreferences.forEach{ProfilePracticeRepository.checked(it)}
        require(data.spells.all{it.profileId in ids}&&PersonalSpellStore.validRows(data.spells))
        require(ids.size==data.profiles.size && data.profiles.all{validId(it.id)&&ProfileRules.normalizeNickname(it.nickname)==it.nickname&&ProfileRules.validHandedness(it.handedness)&&validProfileHouse(it.house)})
        require(data.attempts.map{it.id}.toSet().size==data.attempts.size&&data.attempts.all{
            validId(it.id)&&it.profileId in ids&&it.createdAt>=0&&LabGesture.entries.any{g->g.id==it.gestureId}
        })
        require(data.favorites.map{it.profileId to it.spellId}.toSet().size==data.favorites.size&&data.favorites.all{it.profileId in ids&&Catalogue62Migration.validStoredId(it.spellId)})
        require(data.school.map{it.profileId to it.lessonId}.toSet().size==data.school.size&&data.school.all{it.profileId in ids&&it.rulesVersion==SchoolBook.rulesVersion&&it.completedAt>=0})
        require(data.school.groupBy{it.profileId}.values.all{rows->SchoolBook.valid(rows.map{it.lessonId}.toSet())})
        require(data.adventures.map{it.profileId to it.story}.distinct().size==data.adventures.size&&data.adventures.all{it.profileId in ids})
        data.adventures.forEach{AdventureProgress.checked(it)}
        require(data.deeds.map{it.profileId to it.deed}.toSet().size==data.deeds.size&&data.deeds.all{it.profileId in ids})
        data.deeds.forEach{DeedRecord(it.deed,it.day)}
        require(data.games.map{it.profileId to it.kind}.distinct().size==data.games.size)
        require(data.games.all{it.profileId in ids && it.rounds in 0..3 && MiniGameKind.entries.any{k->k.name==it.kind}})
        require(data.games.groupBy{it.profileId}.values.all{rows->
            val progress=rows.associate{MiniGameKind.valueOf(it.kind) to it.rounds}
            rows.all{MiniGame.unlocked(MiniGameKind.valueOf(it.kind),progress)}
        })
        require(data.duels.map{it.matchId}.toSet().size==data.duels.size&&data.duels.all{validId(it.matchId)&&it.firstId in ids&&(it.secondId in ids||it.secondId=="virtual-bot")&&it.firstId!=it.secondId&&it.completedAt>=0&&DuelOutcome.entries.any{o->o.name==it.outcome}})
    }
    private fun encode(data:BackupData):ByteArray {
        validate(data)
        fun arr(rows:List<JSONObject>)=JSONArray().apply{rows.forEach{put(it)}}
        return JSONObject().apply{
            put("schema",11)
            put("profiles",arr(data.profiles.map{JSONObject().put("id",it.id).put("nickname",it.nickname).put("handedness",it.handedness).put("house",it.house)}))
            put("attempts",arr(data.attempts.map{JSONObject().put("id",it.id).put("profileId",it.profileId).put("gestureId",it.gestureId).put("accepted",it.accepted).put("simulated",it.simulated).put("createdAt",it.createdAt)}))
            put("favorites",arr(data.favorites.map{JSONObject().put("profileId",it.profileId).put("spellId",it.spellId)}))
            put("school",arr(data.school.map{JSONObject().put("profileId",it.profileId).put("lessonId",it.lessonId).put("rulesVersion",it.rulesVersion).put("completedAt",it.completedAt)}))
            put("adventures",arr(data.adventures.map{JSONObject().put("profileId",it.profileId).put("story",it.story).put("version",it.version).put("node",it.node).put("paused",it.paused)}))
            put("deeds",arr(data.deeds.map{JSONObject().put("profileId",it.profileId).put("deed",it.deed).put("day",it.day)}))
            put("games",arr(data.games.map{JSONObject().put("profileId",it.profileId).put("kind",it.kind).put("rounds",it.rounds).put("paused",it.paused)}))
            put("spells",arr(data.spells.map{JSONObject().put("id",it.id).put("profileId",it.profileId).put("name",it.name).put("normalizedName",it.normalizedName).put("firstGesture",it.firstGesture).put("secondGesture",it.secondGesture).put("effect",it.effect)}))
            put("practicePreferences",arr(data.practicePreferences.map{JSONObject().put("profileId",it.profileId).put("version",ProfilePracticeSchema.VERSION).put("modality",it.modality).put("sensitivity",it.sensitivity).put("sound",it.sound)}))
            put("duels",arr(data.duels.map{JSONObject().put("matchId",it.matchId).put("firstId",it.firstId).put("secondId",it.secondId).put("outcome",it.outcome).put("completedAt",it.completedAt)}))
        }.toString().toByteArray(Charsets.UTF_8)
    }
    /** Years of practice must not stop the copy: only the oldest misses and matches are left out, never a profile or a spell. */
    private fun encodeWithinFile(data:BackupData):ByteArray {
        var kept=data
        while(true){
            val plain=encode(kept)
            if(plain.size<=BackupCipher.MAX_PAYLOAD||(kept.attempts.isEmpty()&&kept.duels.isEmpty()))return plain
            plain.fill(0)
            kept=if(kept.attempts.size>=kept.duels.size)kept.copy(attempts=kept.attempts.take(kept.attempts.size*4/5)) else kept.copy(duels=kept.duels.take(kept.duels.size*4/5))
        }
    }
    /** Reject coercion and unexpected nested data before opening the import transaction. */
    private fun fields(row:JSONObject,strings:Set<String>,ints:Set<String> = emptySet(),
        longs:Set<String> = emptySet(),booleans:Set<String> = emptySet()){
        require(row.keys().asSequence().toSet()==strings+ints+longs+booleans)
        require(strings.all{row.get(it) is String})
        require(ints.all{row.get(it) is Int})
        require(longs.all{val value=row.get(it);value is Int||value is Long})
        require(booleans.all{row.get(it) is Boolean})
    }
    private fun decode(bytes:ByteArray):BackupData {
        val text=Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        val root=JSONObject(text)
        require(root.get("schema") is Int)
        val version=root.getInt("schema");require(version in 1..11)
        val keys=setOf("schema","profiles","attempts","favorites")+(if(version>=2)setOf("school") else emptySet())+(if(version>=3)setOf("duels") else emptySet())+(if(version>=4)setOf("adventures") else emptySet())+(if(version>=5)setOf("games") else emptySet())+(if(version>=6)setOf("spells") else emptySet())+(if(version>=7)setOf("practicePreferences") else emptySet())+(if(version>=11)setOf("deeds") else emptySet())
        require(root.keys().asSequence().toSet()==keys)
        fun <T> list(name:String,max:Int,read:(JSONObject)->T):List<T>{
            val a=root.getJSONArray(name);require(a.length()<=max)
            return (0 until a.length()).map{read(a.getJSONObject(it))}
        }
        val data=BackupData(
            list("profiles",100){fields(it,setOf("id","nickname","handedness")+(if(version>=10)setOf("house") else emptySet()));ProfileRow(it.getString("id"),it.getString("nickname"),it.getString("handedness"),if(version>=10)it.getString("house") else "")},
            list("attempts",10000){fields(it,setOf("id","profileId","gestureId"),longs=setOf("createdAt"),booleans=setOf("accepted","simulated"));PracticeRow(it.getString("id"),it.getString("profileId"),it.getString("gestureId"),it.getBoolean("accepted"),it.getBoolean("simulated"),it.getLong("createdAt"))},
            list("favorites",100*(CanonicalSpell62.SIZE+CanonicalSpell62.retiredIds.size)){fields(it,setOf("profileId","spellId"));FavoriteRow(it.getString("profileId"),it.getString("spellId"))},
            if(version>=2)list("school",2800){fields(it,setOf("profileId","lessonId"),ints=setOf("rulesVersion"),longs=setOf("completedAt"));SchoolCreditRow(it.getString("profileId"),it.getString("lessonId"),it.getInt("rulesVersion"),it.getLong("completedAt"))} else emptyList(),
            if(version>=3)list("duels",10000){fields(it,setOf("matchId","firstId","secondId","outcome"),longs=setOf("completedAt"));DuelResultRow(it.getString("matchId"),it.getString("firstId"),it.getString("secondId"),it.getString("outcome"),it.getLong("completedAt"))} else emptyList(),
            if(version>=4)list("adventures",100*AdventureBook.stories.size){fields(it,setOf("profileId","story","node"),ints=setOf("version"),booleans=setOf("paused"));AdventureProgressRow(it.getString("profileId"),it.getString("story"),it.getInt("version"),it.getString("node"),it.getBoolean("paused"))} else emptyList(),
            if(version>=5)list("games",300){fields(it,setOf("profileId","kind"),ints=setOf("rounds"),booleans=setOf("paused"));MiniGameProgressRow(it.getString("profileId"),it.getString("kind"),it.getInt("rounds"),it.getBoolean("paused"))} else emptyList(),
            if(version>=6)list("spells",3000){fields(it,setOf("id","profileId","name","normalizedName","firstGesture","secondGesture","effect"));PersonalSpellRow(it.getString("id"),it.getString("profileId"),it.getString("name"),it.getString("normalizedName"),it.getString("firstGesture"),it.getString("secondGesture"),it.getString("effect"))} else emptyList(),
            if(version>=7)list("practicePreferences",100){
                val legacy=version==7
                fields(it,setOf("profileId","modality","sensitivity"),ints=setOf("version"),
                    booleans=if(legacy)emptySet() else setOf("sound"))
                require(it.getInt("version")==if(legacy)1 else ProfilePracticeSchema.VERSION)
                ProfilePracticeRow(it.getString("profileId"),it.getInt("version"),it.getString("modality"),it.getString("sensitivity"),if(legacy)true else it.getBoolean("sound"))
            }else emptyList(),
            if(version>=11)list("deeds",LIMIT){fields(it,setOf("profileId","deed"),longs=setOf("day"));HouseDeedRow(it.getString("profileId"),it.getString("deed"),it.getLong("day"))} else emptyList()
        )
        validate(data);return data
    }
    suspend fun export(db:LocalDatabase,password:CharArray):ByteArray {
        val data=db.withTransaction{val dao=db.dao();BackupData(dao.profiles(),dao.attemptsForBackup(LIMIT),dao.allFavorites(),dao.allSchoolCredits(),dao.duelsForBackup(LIMIT),dao.allAdventures(),dao.allMiniGames(),dao.allPersonalSpells(),dao.allPracticePreferences(),dao.deedsForBackup(LIMIT))}
        val plain=encodeWithinFile(data)
        return try{BackupCipher.encrypt(plain,password)}finally{plain.fill(0)}
    }
    /** Explicit merge: never overwrites a profile or progress. A collision aborts the whole import. */
    suspend fun restore(db:LocalDatabase,file:ByteArray,password:CharArray,recoverMissing:Boolean=false):Int = restoreChecked(db,file,password,recoverMissing){true}
    private suspend fun restoreChecked(db:LocalDatabase,file:ByteArray,password:CharArray,recoverMissing:Boolean,authorized:()->Boolean):Int {
        if(!authorized())throw RevokedBackup()
        val plain=BackupCipher.decrypt(file,password)
        val data=try{decode(plain)}finally{plain.fill(0)}
        db.withTransaction {
            if(!authorized())throw RevokedBackup()
            val dao=db.dao()
            if(recoverMissing){
                recoverMissingRows(dao,data)
                if(!authorized())throw RevokedBackup()
                return@withTransaction
            }
            require(data.profiles.none{row->dao.profiles().any{it.id==row.id}}){"Perfil já existe"}
            data.profiles.forEach{dao.createProfile(it)}
            data.attempts.forEach{dao.recordAttempt(it)}
            data.favorites.forEach{check(dao.addFavorite(it)!=-1L)}
            data.school.forEach{dao.recordSchoolCredit(it)}
            // The portable archive preserves the match, but cannot attest to its origin.
            data.duels.forEach { dao.recordDuel(it.copy(confirmedLocally = false)) }
            data.adventures.forEach{check(dao.importLegacyAdventure(it)!=-1L)}
            data.games.forEach{dao.importMiniGame(it)}
            data.deeds.forEach{check(dao.addDeed(it)!=-1L)}
            data.spells.forEach{dao.insertPersonalSpell(it)}
            // Even a legacy backup gets an explicit default so stale DataStore cannot override imported data.
            val preferences=data.practicePreferences.associateBy{it.profileId}
            data.profiles.forEach{profile->check(dao.importPracticePreferences(preferences[profile.id]?:ProfilePracticeRepository.row(profile.id,ProfilePracticePreferences()))!=-1L)}
            if(!authorized())throw RevokedBackup()
        }
        return data.profiles.size
    }

    /** Explicit recovery mode: append missing records, reject conflicting values atomically. */
    private suspend fun recoverMissingRows(dao:LocalDao,data:BackupData){
        fun <T,K> missing(old:List<T>,incoming:List<T>,key:(T)->K,same:(T,T)->Boolean={a,b->a==b}):List<T>{
            val existing=old.associateBy(key)
            return incoming.filter{row->
                val previous=existing[key(row)]
                if(previous==null)true else {require(same(previous,row)){"Registro existente divergente"};false}
            }
        }
        val old=BackupData(dao.profiles(),dao.allAttempts(),dao.allFavorites(),dao.allSchoolCredits(),dao.allDuels(),dao.allAdventures(),dao.allMiniGames(),dao.allPersonalSpells(),dao.allPracticePreferences(),dao.allDeeds())
        val profiles=missing(old.profiles,data.profiles,{it.id})
        val attempts=missing(old.attempts,data.attempts,{it.id})
        val favorites=missing(old.favorites,data.favorites,{it.profileId to it.spellId})
        val school=missing(old.school,data.school,{it.profileId to it.lessonId})
        val duels=missing(old.duels,data.duels,{it.matchId}){a,b->a.copy(confirmedLocally=false)==b.copy(confirmedLocally=false)}.map{it.copy(confirmedLocally=false)}
        val adventures=missing(old.adventures,data.adventures,{it.profileId to it.story})
        val games=missing(old.games,data.games,{it.profileId to it.kind})
        // The day of an ending may differ between two phones; the ending itself is the same.
        val deeds=missing(old.deeds,data.deeds,{it.profileId to it.deed}){_,_->true}
        val spells=missing(old.spells,data.spells,{it.id})
        val importedPrefs=data.practicePreferences.associateBy{it.profileId}
        val incomingPrefs=data.practicePreferences+profiles.filter{it.id !in importedPrefs}.map{ProfilePracticeRepository.row(it.id,ProfilePracticePreferences())}
        val preferences=missing(old.practicePreferences,incomingPrefs,{it.profileId})
        validate(BackupData(old.profiles+profiles,old.attempts+attempts,old.favorites+favorites,old.school+school,
            old.duels+duels,old.adventures+adventures,old.games+games,old.spells+spells,old.practicePreferences+preferences,old.deeds+deeds),file=false)
        profiles.forEach{dao.createProfile(it)}
        attempts.forEach{dao.recordAttempt(it)}
        favorites.forEach{check(dao.addFavorite(it)!=-1L)}
        school.forEach{dao.recordSchoolCredit(it)}
        duels.forEach{dao.recordDuel(it)}
        adventures.forEach{check(dao.importLegacyAdventure(it)!=-1L)}
        games.forEach{dao.importMiniGame(it)}
        deeds.forEach{check(dao.addDeed(it)!=-1L)}
        spells.forEach{dao.insertPersonalSpell(it)}
        preferences.forEach{check(dao.importPracticePreferences(it)!=-1L)}
    }
}

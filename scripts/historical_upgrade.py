#!/usr/bin/env python3
"""Build instrumentation against exact historical source, leaving production source untouched."""
import argparse,json,pathlib,subprocess
ROOT=pathlib.Path(__file__).resolve().parents[1]
manifest=json.loads((ROOT/"docs/auditoria/historical_versions.json").read_text())
def emit(version,output):
    # The PIN left the app; the volume limit stays in the same file and the old password must be erased from it.
    current=version["key"]=="current"
    pin_seed="" if current else 'assertTrue(ParentPinVault(context).enroll("123456".toCharArray(),"123456".toCharArray()))'
    pin_verify='''AudioLimit(context).forgetFormerPin()
        assertTrue((context.getSharedPreferences("parent_pin_private",0).all.keys-"audio_ceiling_percent").isEmpty())
        assertFalse(java.security.KeyStore.getInstance("AndroidKeyStore").apply{load(null)}.containsAlias("mundomagia.parent.pin.hmac.v1"))
        assertEquals(AudioSafetyPolicy.DEFAULT_PERCENT,AudioLimit(context).percent())''' if current else '''assertTrue(ParentPinVault(context).enrolled())
        assertFalse(ParentPinVault(context).verify("999999".toCharArray()))
        assertTrue(ParentPinVault(context).verify("123456".toCharArray()))'''
    schema=version["schema"]
    favorite_seed='dao.addFavorite(FavoriteRow(P,"lumos"))' if schema>=3 else ""
    school_seed='dao.recordSchoolCredit(SchoolCreditRow(P,"year1-light",1,10))' if schema>=4 else ""
    favorite_verify='assertEquals(if(origin>=3)listOf("lumos") else emptyList<String>(),dao.favorites(P))' if schema>=3 else ""
    school_verify='assertEquals(if(origin>=4)listOf("year1-light") else emptyList<String>(),dao.schoolCredits(P).map{it.lessonId})' if schema>=4 else ""
    personal_seed = '''
        val custom = exampleSpell()
        assertTrue(PersonalSpellStore.save(db, custom, VERIFIEDpracticeComplete = true))
        val scene = exampleScene()
        val scenePrefs = context.getSharedPreferences("residential_scene_defs", 0)
        assertTrue(scenePrefs.edit().putStringSet("definitions", setOf(ResidentialSceneStorage.encode(scene))).commit())
    '''.replace("VERIFIED","" if current else "verifiedPin = true, ") if schema >= 8 else ""
    personal_verify = '''
        checkPersonalData(db, origin)
        if (origin >= 8) {
            val scenePrefs = context.getSharedPreferences("residential_scene_defs", 0)
            val saved = requireNotNull(scenePrefs.getStringSet("definitions", null)).single()
            assertEquals(exampleScene(), ResidentialSceneStorage.decode(saved))
        }
    ''' if schema >= 8 else ""
    personal_helpers = '''
    private fun exampleSpell() = PersonalSpell(
        "00000000-0000-4000-8000-000000000006", P, "Brilho de Teste",
        LabGesture.CIRCLE, LabGesture.ZIGZAG, PersonalEffect.STAR,
    )
    private fun exampleScene() = ResidentialScene(
        "Cena de teste", SceneProvider.HA, "https://192.168.10.50:8123",
        listOf(ResidentialStep("light.upgrade", true)),
        SceneWindow(480, 1320, "America/Bahia"), "lumos",
    )
    private suspend fun checkPersonalData(db: LocalDatabase, origin: Int) {
        val expected = if (origin >= 8) listOf(PersonalSpellStore.row(exampleSpell())) else emptyList()
        assertEquals(expected, db.dao().personalSpells(P))
        assertTrue(db.dao().personalSpells(Q).isEmpty())
    }
    ''' if schema >= 8 else ""
    practice_verify = '''
        assertTrue(dao.allPracticePreferences().isEmpty())
        val repo = ProfilePracticeRepository(db, ProfilePracticeStore(context))
        assertEquals(ProfilePracticePreferences(), repo.read(P))
        assertEquals(ProfilePracticePreferences(), repo.read(Q))
        repo.save(P, ProfilePracticePreferences(PracticeModality.VOICE, Sensitivity.VERY_STRICT))
        assertEquals(ProfilePracticePreferences(PracticeModality.VOICE, Sensitivity.VERY_STRICT), repo.read(P))
        assertEquals(ProfilePracticePreferences(), repo.read(Q))
        val currentArchive = LocalBackup.export(db, "backup-upgrade-fixture".toCharArray())
        val currentClean = Room.inMemoryDatabaseBuilder(context, LocalDatabase::class.java).build()
        try {
            assertEquals(2, LocalBackup.restore(currentClean, currentArchive, "backup-upgrade-fixture".toCharArray()))
            assertEquals(dao.allPracticePreferences(), currentClean.dao().allPracticePreferences())
        } finally { currentClean.close() }
    ''' if schema >= 9 else ""
    if schema >= 10:
        practice_verify = '''
        val repo = ProfilePracticeRepository(db, ProfilePracticeStore(context))
        if (origin >= 9) {
            assertEquals(ProfilePracticePreferences(PracticeModality.VOICE, Sensitivity.STRICT), repo.read(P))
            assertEquals(ProfilePracticePreferences(PracticeModality.TOUCH, Sensitivity.VERY_STRICT), repo.read(Q))
        } else {
            assertTrue(dao.allPracticePreferences().isEmpty())
            assertEquals(ProfilePracticePreferences(), repo.read(P))
            assertEquals(ProfilePracticePreferences(), repo.read(Q))
        }
        val second = repo.read(Q)
        val muted = ProfilePracticePreferences(PracticeModality.VOICE, Sensitivity.VERY_STRICT, sound=false)
        repo.save(P, muted)
        assertEquals(muted, repo.read(P))
        assertEquals(second, repo.read(Q))
        val currentArchive = LocalBackup.export(db, "backup-upgrade-fixture".toCharArray())
        val currentClean = Room.inMemoryDatabaseBuilder(context, LocalDatabase::class.java).build()
        try {
            assertEquals(2, LocalBackup.restore(currentClean, currentArchive, "backup-upgrade-fixture".toCharArray()))
            assertEquals(muted, ProfilePracticeRepository.checked(checkNotNull(currentClean.dao().practicePreferences(P))))
            assertEquals(second, ProfilePracticeRepository.checked(checkNotNull(currentClean.dao().practicePreferences(Q))))
        } finally { currentClean.close() }
        '''
    backup_seed = '''
        val backup = LocalBackup.export(db, "backup-upgrade-fixture".toCharArray())
        context.openFileOutput("historical-upgrade.mmb", 0).use { it.write(backup) }
    ''' if schema >= 3 else ""
    if schema >= 9:
        backup_seed = '''
        val seedRepo = ProfilePracticeRepository(db, ProfilePracticeStore(context))
        seedRepo.save(P, ProfilePracticePreferences(PracticeModality.VOICE, Sensitivity.STRICT))
        seedRepo.save(Q, ProfilePracticePreferences(PracticeModality.TOUCH, Sensitivity.VERY_STRICT))
        ''' + backup_seed
    backup_verify = ""
    if schema >= 3:
        backup_personal = "checkPersonalData(clean, origin)" if schema >= 8 else ""
        backup_school = ('assertEquals(if (origin >= 4) listOf("year1-light") else emptyList<String>(), restored.schoolCredits(P).map { it.lessonId })'
                         if schema >= 4 else "")
        backup_verify = f'''
        if (origin >= 3) {{
            val archive = context.openFileInput("historical-upgrade.mmb").use {{ it.readBytes() }}
            val clean = Room.inMemoryDatabaseBuilder(context, LocalDatabase::class.java).build()
            try {{
                assertEquals(2, LocalBackup.restore(clean, archive, "backup-upgrade-fixture".toCharArray()))
                val restored = clean.dao()
                assertEquals(setOf(P,Q), restored.profiles().map {{ it.id }}.toSet())
                assertEquals(listOf("lumos"), restored.favorites(P))
                assertEquals(1, restored.successes(P))
                assertEquals(1, restored.attempts(Q))
                {backup_school}
                {backup_personal}
            }} finally {{
                clean.close()
            }}
        }}
    '''
    if schema >= 10:
        backup_verify = backup_verify.replace(
            "val restored = clean.dao()", """val restored = clean.dao()
                if (origin >= 9) {
                    assertEquals(ProfilePracticePreferences(PracticeModality.VOICE, Sensitivity.STRICT),
                        ProfilePracticeRepository.checked(checkNotNull(restored.practicePreferences(P))))
                    assertEquals(ProfilePracticePreferences(PracticeModality.TOUCH, Sensitivity.VERY_STRICT),
                        ProfilePracticeRepository.checked(checkNotNull(restored.practicePreferences(Q))))
                }""")
    output.write_text(f"""package br.com.mundomagia.app
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoricalUpgradeTest{{
    private val P="00000000-0000-4000-8000-000000000001"
    private val Q="00000000-0000-4000-8000-000000000002"
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    {personal_helpers}
    @Test fun seed()=runBlocking{{
        val db=LocalDatabase.get(context);val dao=db.dao()
        assertTrue(dao.profiles().isEmpty())
        dao.createProfile(ProfileRow(P,"Perfil histórico","LEFT"))
        dao.createProfile(ProfileRow(Q,"Outro perfil","RIGHT"))
        dao.recordAttempt(PracticeRow("00000000-0000-4000-8000-000000000003",P,"lab.line.up",true,true,10))
        dao.recordAttempt(PracticeRow("00000000-0000-4000-8000-000000000004",Q,"lab.line.down",false,true,11))
        {favorite_seed}
        {school_seed}
        {personal_seed}
        {backup_seed}
        LocalPreferencesStore(context).save(LocalPreferences(false,Sensitivity.STRICT))
        {pin_seed}
        assertEquals(1,dao.successes(P))
        Unit
    }}
    @Test fun verify()=runBlocking{{
        val origin=InstrumentationRegistry.getArguments().getString("originSchema")!!.toInt()
        val db=LocalDatabase.get(context);val dao=db.dao()
        assertEquals(setOf(P,Q),dao.profiles().map{{it.id}}.toSet())
        assertEquals("LEFT",dao.profiles().single{{it.id==P}}.handedness)
        assertEquals(1,dao.attempts(P));assertEquals(1,dao.successes(P))
        assertEquals(1,dao.attempts(Q));assertEquals(0,dao.successes(Q))
        {favorite_verify}
        {school_verify}
        {personal_verify}
        {backup_verify}
        {practice_verify}
        val settings=LocalPreferencesStore(context).read()
        assertFalse(settings.sound);assertEquals(Sensitivity.STRICT,settings.sensitivity)
        {pin_verify}
        dao.recordAttempt(PracticeRow("00000000-0000-4000-8000-000000000005",P,"lab.line.up",true,true,12))
        assertEquals(2,dao.successes(P))
        Unit
    }}
}}
""")
def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("mode",choices=["versions","matrix","emit"])
    parser.add_argument("--key");parser.add_argument("--output",type=pathlib.Path)
    parser.add_argument("--current-only",action="store_true")
    args=parser.parse_args()
    pairs=[p for p in manifest["pairs"] if p["to"]=="current"] if args.current_only else manifest["pairs"]
    needed={p[k] for p in pairs for k in ("from","to")}
    if args.mode=="versions":
        for row in manifest["versions"]:
            if row["key"] in needed:print(row["key"],row["commit"],row["schema"],row["versionCode"])
    elif args.mode=="matrix":
        print(json.dumps({"include":pairs},separators=(",",":")))
    else:
        emit(next(x for x in manifest["versions"] if x["key"]==args.key),args.output)
if __name__=="__main__":main()

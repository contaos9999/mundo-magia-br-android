#!/usr/bin/env python3
"""Build instrumentation against exact historical source, leaving production source untouched."""
import argparse,json,pathlib,subprocess
ROOT=pathlib.Path(__file__).resolve().parents[1]
manifest=json.loads((ROOT/"docs/auditoria/historical_versions.json").read_text())
def emit(version,output):
    schema=version["schema"]
    favorite_seed='dao.addFavorite(FavoriteRow(P,"lumos"))' if schema>=3 else ""
    school_seed='dao.recordSchoolCredit(SchoolCreditRow(P,"year1-light",1,10))' if schema>=4 else ""
    favorite_verify='assertEquals(if(origin>=3)listOf("lumos") else emptyList<String>(),dao.favorites(P))' if schema>=3 else ""
    school_verify='assertEquals(if(origin>=4)listOf("year1-light") else emptyList<String>(),dao.schoolCredits(P).map{it.lessonId})' if schema>=4 else ""
    output.write_text(f"""package br.com.mundomagia.app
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
    @Test fun seed()=runBlocking{{
        val db=LocalDatabase.get(context);val dao=db.dao()
        assertTrue(dao.profiles().isEmpty())
        dao.createProfile(ProfileRow(P,"Perfil histórico","LEFT"))
        dao.createProfile(ProfileRow(Q,"Outro perfil","RIGHT"))
        dao.recordAttempt(PracticeRow("00000000-0000-4000-8000-000000000003",P,"lab.line.up",true,true,10))
        dao.recordAttempt(PracticeRow("00000000-0000-4000-8000-000000000004",Q,"lab.line.down",false,true,11))
        {favorite_seed}
        {school_seed}
        LocalPreferencesStore(context).save(LocalPreferences(false,Sensitivity.STRICT))
        assertTrue(ParentPinVault(context).enroll("123456".toCharArray(),"123456".toCharArray()))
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
        val settings=LocalPreferencesStore(context).read()
        assertFalse(settings.sound);assertEquals(Sensitivity.STRICT,settings.sensitivity)
        assertTrue(ParentPinVault(context).enrolled())
        assertFalse(ParentPinVault(context).verify("999999".toCharArray()))
        assertTrue(ParentPinVault(context).verify("123456".toCharArray()))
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
    args=parser.parse_args()
    if args.mode=="versions":
        for row in manifest["versions"]:print(row["key"],row["commit"],row["schema"],row["versionCode"])
    elif args.mode=="matrix":
        print(json.dumps({"include":manifest["pairs"]},separators=(",",":")))
    else:
        emit(next(x for x in manifest["versions"] if x["key"]==args.key),args.output)
if __name__=="__main__":main()

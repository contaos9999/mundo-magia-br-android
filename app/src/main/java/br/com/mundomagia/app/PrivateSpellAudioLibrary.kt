package br.com.mundomagia.app

import android.content.Context
import br.com.mundomagia.domain.CanonicalSpell62
import br.com.mundomagia.domain.CanonicalSpellRecord
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Import only the exact titular-approved private archive. Nothing is bundled or uploaded.
 * All writes are to app-private storage, only canonical leaf names are written.
 */
internal class PrivateSpellAudioLibrary(private val context:Context) {
    private val directory=File(context.filesDir,"spell_audio_62_v1")
    private fun sha(raw:ByteArray)=MessageDigest.getInstance("SHA-256").digest(raw).joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun readLimited(input:InputStream,max:Int):ByteArray {
        val result=ByteArrayOutputStream()
        val buffer=ByteArray(8192)
        while(true){
            val n=input.read(buffer)
            if(n<0)break
            require(n>0&&result.size()+n<=max)
            result.write(buffer,0,n)
        }
        return result.toByteArray()
    }
    private fun valid(file:File,record:CanonicalSpellRecord):Boolean =
        file.isFile&&file.length() in 4L..MAX_CLIP.toLong()&&runCatching{
            val raw=file.inputStream().use{readLimited(it,MAX_CLIP)}
            raw.copyOfRange(0,4).contentEquals(byteArrayOf(79,103,103,83))&&sha(raw)==record.audioSha256
        }.getOrDefault(false)
    fun resolve(record:CanonicalSpellRecord):File? = synchronized(INSTALL_LOCK) {
        if(CanonicalSpell62.find(record.spell.id)!=record)return@synchronized null
        File(directory,record.spell.id+".ogg").takeIf{valid(it,record)}
    }
    fun installBundled():Boolean =
        context.assets.open("private-spell-audio/catalogue62.zip").use(::install)
    fun install(input:InputStream):Boolean = synchronized(INSTALL_LOCK) { installLocked(input) }

    private fun installLocked(input:InputStream):Boolean {
        val raw=readLimited(input,MAX_ARCHIVE)
        require(sha(raw)==CanonicalSpell62.LIBRARY_SHA256){"Biblioteca diferente da versão aprovada"}
        if(CanonicalSpell62.records.all{resolve(it)!=null})return true
        val expected=CanonicalSpell62.records.associateBy{it.audioPath}
        val found=mutableSetOf<String>()
        val temp=File.createTempFile("spell_audio_",".stage",directory.parentFile).also{require(it.delete()&&it.mkdir())}
        val backup=File(directory.parentFile,"spell_audio_62_v1.previous")
        try {
            ZipInputStream(ByteArrayInputStream(raw)).use{zip->
                var entries=0
                while(true){
                    val entry=zip.nextEntry?:break
                    require(++entries<=128)
                    val record=expected[entry.name]
                    if(record!=null){
                        require(!entry.isDirectory&&found.add(entry.name))
                        val clip=readLimited(zip,MAX_CLIP)
                        require(clip.size>=4&&clip.copyOfRange(0,4).contentEquals(byteArrayOf(79,103,103,83))&&sha(clip)==record.audioSha256)
                        File(temp,record.spell.id+".ogg").writeBytes(clip)
                    }
                    zip.closeEntry()
                }
            }
            require(found==expected.keys&&CanonicalSpell62.records.all{valid(File(temp,it.spell.id+".ogg"),it)})
            // Old directory is kept until a verified new one is in place.
            if(backup.exists()&&!directory.exists())require(backup.renameTo(directory))
            if(backup.exists())require(backup.deleteRecursively())
            if(directory.exists())require(directory.renameTo(backup))
            if(!temp.renameTo(directory)){
                if(backup.exists())require(backup.renameTo(directory))
                return false
            }
            if(backup.exists())backup.deleteRecursively()
            return true
        }finally{if(temp.exists())temp.deleteRecursively()}
    }
    companion object {
        private val INSTALL_LOCK=Any()
        private const val MAX_ARCHIVE=6*1024*1024
        private const val MAX_CLIP=1024*1024
    }
}

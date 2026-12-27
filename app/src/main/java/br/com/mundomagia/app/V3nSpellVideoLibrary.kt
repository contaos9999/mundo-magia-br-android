package br.com.mundomagia.app

import android.content.Context
import br.com.mundomagia.domain.OpenCasterMediaPack
import br.com.mundomagia.domain.V3nSpellVideoCatalogue
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest

internal class V3nSpellVideoLibrary(private val context:Context) {
    private val dir=File(context.cacheDir,"v3n_spell_video")
    private fun valid(f:File,e:V3nSpellVideoCatalogue.Entry)=runCatching{
        Files.isRegularFile(f.toPath(),NOFOLLOW_LINKS)&&f.length()==e.bytes&&
        MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it.toInt() and 255)}==e.sha256
    }.getOrDefault(false)
    @Synchronized fun resolve(id:String):OpenCasterMediaPack.Media?=runCatching {
        val e=V3nSpellVideoCatalogue.find(id)?:return@runCatching null
        require(dir.isDirectory||dir.mkdirs());require(!Files.isSymbolicLink(dir.toPath()))
        val target=File(dir,e.sha256+".mp4")
        if(!valid(target,e)){
            val temp=File.createTempFile("v3n_",".mp4",dir)
            try {
                context.assets.open(e.asset).use{input->temp.outputStream().use{out->
                    val buf=ByteArray(8192);var count=0L
                    while(true){val n=input.read(buf);if(n<0)break;require(n>0&&count+n<=e.bytes);out.write(buf,0,n);count+=n}
                    require(count==e.bytes)
                }}
                require(valid(temp,e));Files.move(temp.toPath(),target.toPath(),REPLACE_EXISTING)
            }finally{temp.delete()}
        }
        require(valid(target,e))
        OpenCasterMediaPack.Media(e.asset,e.sha256,target,OpenCasterMediaPack.Kind.SPELL_VIDEO,e.spellId)
    }.getOrNull()
}

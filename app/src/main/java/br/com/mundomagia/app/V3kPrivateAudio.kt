package br.com.mundomagia.app

import android.content.Context
import br.com.mundomagia.domain.V3kAudioCatalogue
import br.com.mundomagia.domain.V3kAudioEntry
import java.io.File
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

/** Verified private bundled derivatives only; cannot resolve arbitrary paths. */
internal class V3kPrivateAudio(private val context:Context) {
    private val dir=File(context.cacheDir,"v3k_verified_audio")
    private fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun valid(file:File,entry:V3kAudioEntry)=runCatching{
        Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS)&&file.length() in 4L..1048576L&&sha(file.readBytes())==entry.sha256
    }.getOrDefault(false)
    @Synchronized fun resolve(entry:V3kAudioEntry):File?=runCatching{
        require(entry in V3kAudioCatalogue.entries)
        require(dir.isDirectory||dir.mkdirs())
        val target=File(dir,entry.sha256+".ogg")
        if(valid(target,entry))return@runCatching target
        val bytes=context.assets.open(entry.asset).use { input ->
            val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
            while(true){val n=input.read(buffer);if(n<0)break;require(n>0&&out.size()+n<=1048576);out.write(buffer,0,n)}
            out.toByteArray()
        }
        require(bytes.size>=4&&bytes.copyOfRange(0,4).contentEquals(byteArrayOf(79,103,103,83))&&sha(bytes)==entry.sha256)
        val temp=File.createTempFile("clip_",".ogg",dir)
        try{temp.writeBytes(bytes);Files.move(temp.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING);require(valid(target,entry));target}
        finally{temp.delete()}
    }.getOrNull()
}

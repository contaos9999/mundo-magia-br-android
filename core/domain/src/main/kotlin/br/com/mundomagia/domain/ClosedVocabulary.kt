package br.com.mundomagia.domain
import java.text.Normalizer
import java.util.Locale

object ClosedVocabulary {
    fun normalize(value:String)=Normalizer.normalize(value.trim().lowercase(Locale.ROOT),Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace(Regex("\\s+")," ")
    fun match(value:String,confidence:Float?):SpellEntry? {
        if(value.length>100 || confidence==null || !confidence.isFinite() || confidence !in 0.85f..1.0f)return null
        val key=normalize(value)
        return SpellBook.entries.singleOrNull{normalize(it.name)==key}
    }
}

package br.com.mundomagia.domain
import java.text.Normalizer
import java.util.Locale

object ClosedVocabulary {
    fun normalize(value:String)=Normalizer.normalize(value.trim().lowercase(Locale.ROOT),Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace(Regex("\\s+")," ")
    /** A nearby, differently transcribed hypothesis is ambiguous even when it is not a spell. */
    fun firstUnambiguous(texts: List<String>, scores: FloatArray): Pair<String, Float>? {
        val first = texts.firstOrNull()?.takeIf { it.length in 1..100 } ?: return null
        val confidence = scores.firstOrNull()?.takeIf { it in .85f..1f } ?: return null
        val key = normalize(first)
        val alternatives = texts.indices.drop(1).take(2)
        if (alternatives.any { index ->
                val score = scores.getOrNull(index) ?: return@any false
                score in 0f..1f && confidence - score < .08f &&
                    (texts[index].length > 100 || normalize(texts[index]) != key)
            }) return null
        return first to confidence
    }

    fun match(value:String,confidence:Float?):SpellEntry? {
        if(value.length>100 || confidence==null || !confidence.isFinite() || confidence !in 0.85f..1.0f)return null
        val key=normalize(value)
        return SpellBook.entries.singleOrNull{normalize(it.name)==key}
    }
}

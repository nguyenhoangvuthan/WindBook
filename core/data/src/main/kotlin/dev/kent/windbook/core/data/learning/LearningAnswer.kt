package dev.kent.windbook.core.data.learning

import org.json.JSONObject

data class LearningWord(val term:String,val meaning:String)

/**
 * One AI card answer. Version 1 (prompt v1, 0.1.9–0.1.15) has translation/grammar/idioms/context; version 2 is the
 * annotated sentence: meaning, phrase (+ipa), structure, traps, context, translation and an optional follow-up reply.
 */
data class LearningAnswer(val translation:String,val context:String,val words:List<LearningWord>,
    val grammar:String="",val idioms:String="",val meaning:String="",val phrase:String="",val ipa:String="",
    val structure:String="",val traps:String="",val reply:String="",val version:Int=1) {
    companion object {
        private const val FIELD_LIMIT=12000
        fun parse(raw:String):LearningAnswer {
            require(raw.length<=32768)
            val json=raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val root=JSONObject(json)
            fun field(name:String)=root.getString(name).also {require(it.isNotBlank() && it.length<=FIELD_LIMIT)}
            fun optional(name:String)=root.optString(name,"").also {require(it.length<=FIELD_LIMIT)}
            val list=root.getJSONArray("words");require(list.length()<=20)
            val words=(0 until list.length()).map {
                val w=list.getJSONObject(it);LearningWord(w.getString("term"),w.getString("meaning")).also {v ->require(v.term.isNotBlank() && v.term.length<=256 && v.meaning.isNotBlank() && v.meaning.length<=2048)}
            }
            return if(root.has("meaning")) LearningAnswer(translation=field("translation"),context=field("context"),words=words,
                meaning=field("meaning"),phrase=field("phrase"),ipa=optional("ipa"),structure=field("structure"),
                traps=optional("traps"),reply=optional("reply"),version=2)
            else LearningAnswer(field("translation"),field("context"),words,grammar=field("grammar"),idioms=field("idioms"))
        }
    }
}

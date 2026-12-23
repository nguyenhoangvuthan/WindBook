package dev.kent.windbook.core.data.learning

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import dev.kent.windbook.core.model.grammar.LessonStatus
import dev.kent.windbook.core.model.grammar.lessonStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class LessonProgress(val learnedAt: Long, val reviewedAt: Long?)

/**
 * Which grammar lessons were learned and reviewed, and when. The library's preference store keeps two times per lesson,
 * each written once and never changed. Backups carry every preference, and a restore adds the ones that are missing, so
 * lessons learned on two phones add up.
 */
class GrammarProgress(private val store: DataStore<Preferences>, private val clock: () -> Long = System::currentTimeMillis) {
    val lessons: Flow<Map<String, LessonProgress>> = store.data.map { prefs ->
        prefs.asMap().keys.filter { it.name.startsWith(LEARNED) }.mapNotNull { key ->
            val id = key.name.removePrefix(LEARNED)
            prefs.time(LEARNED + id)?.let { id to LessonProgress(it, prefs.time(REVIEWED + id)) }
        }.toMap()
    }

    /** Records that the exercises of [lessonId] were passed: the lesson is learned, or reviewed when a review was due. */
    suspend fun passed(lessonId: String) {
        store.edit { prefs ->
            val learned = prefs.time(LEARNED + lessonId)
            when (lessonStatus(learned, prefs.time(REVIEWED + lessonId), clock())) {
                LessonStatus.NEW -> prefs[longPreferencesKey(LEARNED + lessonId)] = clock()
                LessonStatus.REVIEW_DUE -> prefs[longPreferencesKey(REVIEWED + lessonId)] = clock()
                LessonStatus.LEARNED, LessonStatus.REVIEWED -> Unit
            }
        }
    }

    /** A typed read would crash on a value of another type, which only a damaged backup can hold. */
    private fun Preferences.time(name: String): Long? = asMap().entries.firstOrNull { it.key.name == name }?.value as? Long

    private companion object {
        const val LEARNED = "grammar_learned_"
        const val REVIEWED = "grammar_reviewed_"
    }
}

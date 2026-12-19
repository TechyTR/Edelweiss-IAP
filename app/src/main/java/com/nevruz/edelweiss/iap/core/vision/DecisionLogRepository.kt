package com.nevruz.edelweiss.iap.core.vision

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Local, user-deletable inference history. It stores decisions and scalar
 * quality/similarity measurements only: never camera frames or feature vectors.
 */
data class DecisionLogEntry(
    val id: String,
    val timestampMs: Long,
    val decision: Int,
    val leftDecision: Int,
    val rightDecision: Int,
    val leftSimilarity: Float?,
    val rightSimilarity: Float?,
    val leftQuality: Float,
    val rightQuality: Float,
    val learned: Boolean,
    val reason: String,
    val learningElapsedMs: Long? = null
)

class DecisionLogRepository(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "iap_learning_log", Context.MODE_PRIVATE
    )

    @Synchronized
    fun readAll(): List<DecisionLogEntry> {
        val array = try {
            JSONArray(preferences.getString(KEY_ENTRIES, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        val entries = mutableListOf<DecisionLogEntry>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            entries += DecisionLogEntry(
                id = item.optString("id"),
                timestampMs = item.optLong("timestampMs"),
                decision = item.optInt("decision"),
                leftDecision = item.optInt("leftDecision"),
                rightDecision = item.optInt("rightDecision"),
                leftSimilarity = item.nullableFloat("leftSimilarity"),
                rightSimilarity = item.nullableFloat("rightSimilarity"),
                leftQuality = item.optDouble("leftQuality", 0.0).toFloat(),
                rightQuality = item.optDouble("rightQuality", 0.0).toFloat(),
                learned = item.optBoolean("learned"),
                reason = item.optString("reason"),
                learningElapsedMs = if (item.isNull("learningElapsedMs")) null
                    else item.optLong("learningElapsedMs").takeIf { it > 0L }
            )
        }
        return entries.sortedByDescending { it.timestampMs }
    }

    @Synchronized
    fun add(entry: DecisionLogEntry) {
        val existing = readAll().toMutableList()
        existing.add(0, entry.copy(id = UUID.randomUUID().toString()))
        val trimmed = existing.take(MAX_ENTRIES)
        val array = JSONArray()
        trimmed.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("timestampMs", item.timestampMs)
                    .put("decision", item.decision)
                    .put("leftDecision", item.leftDecision)
                    .put("rightDecision", item.rightDecision)
                    .put("leftSimilarity", item.leftSimilarity ?: JSONObject.NULL)
                    .put("rightSimilarity", item.rightSimilarity ?: JSONObject.NULL)
                    .put("leftQuality", item.leftQuality.toDouble())
                    .put("rightQuality", item.rightQuality.toDouble())
                    .put("learned", item.learned)
                    .put("reason", item.reason)
                    .put("learningElapsedMs", item.learningElapsedMs ?: JSONObject.NULL)
            )
        }
        preferences.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }

    @Synchronized
    fun delete(id: String) {
        val array = JSONArray()
        readAll().filterNot { it.id == id }.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("timestampMs", item.timestampMs)
                    .put("decision", item.decision)
                    .put("leftDecision", item.leftDecision)
                    .put("rightDecision", item.rightDecision)
                    .put("leftSimilarity", item.leftSimilarity ?: JSONObject.NULL)
                    .put("rightSimilarity", item.rightSimilarity ?: JSONObject.NULL)
                    .put("leftQuality", item.leftQuality.toDouble())
                    .put("rightQuality", item.rightQuality.toDouble())
                    .put("learned", item.learned)
                    .put("reason", item.reason)
                    .put("learningElapsedMs", item.learningElapsedMs ?: JSONObject.NULL)
            )
        }
        preferences.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }

    @Synchronized
    fun clear() {
        preferences.edit().remove(KEY_ENTRIES).apply()
    }

    private fun JSONObject.nullableFloat(key: String): Float? {
        if (isNull(key)) return null
        val value = optDouble(key, Double.NaN)
        return value.takeIf { it.isFinite() }?.toFloat()
    }

    companion object {
        private const val KEY_ENTRIES = "entries"
        private const val MAX_ENTRIES = 250
    }
}

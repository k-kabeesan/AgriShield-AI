package com.agrishield.ai

import android.content.Context
import org.json.JSONObject

data class GuidanceEntry(
    val id: String,
    val crop: String,
    val condition: String,
    val title: String,
    val symptoms: String,
    val next: String,
    val source: String,
)

/** Caches parsed guidance content from assets so screens and PDF export avoid repeated asset I/O. */
object GuidanceRepository {
    @Volatile
    private var cachedRoot: JSONObject? = null

    private fun root(context: Context): JSONObject {
        cachedRoot?.let { return it }
        return synchronized(this) {
            cachedRoot ?: context.assets.open("content.json").bufferedReader()
                .use { JSONObject(it.readText()) }
                .also { cachedRoot = it }
        }
    }

    fun getGuidance(
        context: Context,
        crop: String,
        condition: String?,
        language: String,
    ): GuidanceEntry? {
        if (condition.isNullOrBlank()) return null
        val lang = language.takeIf { it == "si" || it == "ta" } ?: "en"
        return runCatching {
            val conditions = root(context).getJSONObject("conditions")
            val key = "$crop.$condition"
            val obj = conditions.getJSONObject(key)
            val localized = obj.getJSONObject(lang)
            GuidanceEntry(
                id = key,
                crop = crop,
                condition = condition,
                title = localized.getString("title"),
                symptoms = localized.getString("symptoms"),
                next = localized.getString("next"),
                source = obj.getString("source"),
            )
        }.getOrNull()
    }

    fun listForCrop(context: Context, crop: String, language: String): List<GuidanceEntry> {
        val lang = language.takeIf { it == "si" || it == "ta" } ?: "en"
        return runCatching {
            val conditions = root(context).getJSONObject("conditions")
            val prefix = "$crop."
            val entries = mutableListOf<GuidanceEntry>()
            val keys = conditions.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (!key.startsWith(prefix)) continue
                val condition = key.removePrefix(prefix)
                val obj = conditions.getJSONObject(key)
                val localized = obj.getJSONObject(lang)
                entries.add(
                    GuidanceEntry(
                        id = key,
                        crop = crop,
                        condition = condition,
                        title = localized.getString("title"),
                        symptoms = localized.getString("symptoms"),
                        next = localized.getString("next"),
                        source = obj.getString("source"),
                    )
                )
            }
            entries.sortedBy { if (it.condition == "healthy") 0 else 1 }
        }.getOrDefault(emptyList())
    }
}

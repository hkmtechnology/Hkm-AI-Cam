package com.hkmtech.luminaaicam.ai

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight local semantic index persisting AI captions, tags, and OCR snippets per MediaStore URI.
 */
class AiMediaIndex(context: Context) {

    data class Entry(
        val caption: String?,
        val tags: List<String>,
        val ocrText: String?
    )

    private val prefs = context.getSharedPreferences("lumina_ai_media_index", Context.MODE_PRIVATE)

    fun saveMetadata(uri: Uri, caption: String?, tags: List<String>, ocrText: String?) {
        val json = JSONObject().apply {
            if (!caption.isNullOrBlank()) put("caption", caption)
            if (!ocrText.isNullOrBlank()) put("ocr", ocrText)
            put("tags", JSONArray(tags))
        }
        prefs.edit().putString(uri.toString(), json.toString()).apply()
    }

    fun getMetadata(uri: Uri): Entry? {
        val raw = prefs.getString(uri.toString(), null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val tagsArr = obj.optJSONArray("tags")
            val tags = buildList {
                if (tagsArr != null) {
                    for (i in 0 until tagsArr.length()) {
                        add(tagsArr.optString(i))
                    }
                }
            }
            Entry(
                caption = obj.optString("caption").takeIf { it.isNotBlank() },
                tags = tags,
                ocrText = obj.optString("ocr").takeIf { it.isNotBlank() }
            )
        }.getOrNull()
    }

    fun removeMetadata(uri: Uri) {
        prefs.edit().remove(uri.toString()).apply()
    }
}

package com.astar.reina.data.provider

import com.astar.reina.domain.model.ProviderId
import com.astar.reina.domain.model.Translation

interface TranslationProvider {
    val id: ProviderId
    val maxCharsPerRequest: Int
    /** Tamaño de [text] en la unidad de [maxCharsPerRequest] (MyMemory mide bytes UTF-8). */
    fun requestSize(text: String): Int = text.length
    suspend fun translate(text: String, sourceLang: String?, targetLang: String): Result<Translation>
}

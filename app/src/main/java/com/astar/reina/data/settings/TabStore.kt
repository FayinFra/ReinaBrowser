package com.astar.reina.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

private val Context.tabsStore by preferencesDataStore(name = "tabs")

/** Pestaña guardada: dirección y título (vacíos = «Nueva pestaña»). */
data class SavedTab(val url: String, val title: String)

data class SavedTabs(val tabs: List<SavedTab>, val activeIndex: Int)

/** Pestañas abiertas, para restaurarlas al volver a abrir la app. Solo URL y título. */
class TabStore(context: Context) {
    private val store = context.applicationContext.tabsStore

    suspend fun load(): SavedTabs? = runCatching {
        val prefs = store.data.first()
        val json = prefs[TABS] ?: return null
        val array = JSONArray(json)
        val tabs = (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            SavedTab(o.optString("url"), o.optString("title"))
        }
        if (tabs.isEmpty()) null else SavedTabs(tabs, (prefs[ACTIVE] ?: 0).coerceIn(0, tabs.lastIndex))
    }.getOrNull()

    suspend fun save(saved: SavedTabs) {
        val array = JSONArray()
        saved.tabs.forEach { array.put(JSONObject().put("url", it.url).put("title", it.title)) }
        store.edit {
            it[TABS] = array.toString()
            it[ACTIVE] = saved.activeIndex
        }
    }

    private companion object {
        val TABS = stringPreferencesKey("tabs")
        val ACTIVE = intPreferencesKey("active")
    }
}

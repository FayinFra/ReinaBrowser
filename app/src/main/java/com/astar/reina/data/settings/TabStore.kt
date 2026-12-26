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

/**
 * Pestaña guardada: dirección y título (vacíos = «Nueva pestaña»), su grupo, si tiene, y la clave
 * de su miniatura en disco (null en datos anteriores a las miniaturas guardadas).
 */
data class SavedTab(val url: String, val title: String, val group: Long? = null, val thumbnailKey: String? = null)

/** Grupo guardado; [color] es ARGB (null en datos anteriores a los colores). */
data class SavedGroup(val id: Long, val name: String, val color: Int? = null)

data class SavedTabs(val tabs: List<SavedTab>, val activeIndex: Int, val groups: List<SavedGroup> = emptyList())

/** Pestañas abiertas y sus grupos, para restaurarlos al volver a abrir la app. Las miniaturas van aparte, en disco. */
class TabStore(context: Context) {
    private val store = context.applicationContext.tabsStore

    suspend fun load(): SavedTabs? = runCatching {
        val prefs = store.data.first()
        val json = prefs[TABS] ?: return null
        val groups = prefs[GROUPS]?.let { raw ->
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val name = o.optString("name")
                val color = if (o.has("color")) o.getInt("color") else null
                if (!o.has("id") || name.isBlank()) null else SavedGroup(o.getLong("id"), name, color)
            }
        }.orEmpty()
        val groupIds = groups.map { it.id }.toSet()
        val array = JSONArray(json)
        val tabs = (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val group = if (o.has("group")) o.getLong("group").takeIf { it in groupIds } else null
            SavedTab(o.optString("url"), o.optString("title"), group, o.optString("thumb").ifEmpty { null })
        }
        if (tabs.isEmpty()) null else SavedTabs(tabs, (prefs[ACTIVE] ?: 0).coerceIn(0, tabs.lastIndex), groups)
    }.getOrNull()

    suspend fun save(saved: SavedTabs) {
        val array = JSONArray()
        saved.tabs.forEach { t ->
            val o = JSONObject().put("url", t.url).put("title", t.title)
            if (t.group != null) o.put("group", t.group)
            if (t.thumbnailKey != null) o.put("thumb", t.thumbnailKey)
            array.put(o)
        }
        val groups = JSONArray()
        saved.groups.forEach { g ->
            val o = JSONObject().put("id", g.id).put("name", g.name)
            if (g.color != null) o.put("color", g.color)
            groups.put(o)
        }
        store.edit {
            it[TABS] = array.toString()
            it[ACTIVE] = saved.activeIndex
            it[GROUPS] = groups.toString()
        }
    }

    private companion object {
        val TABS = stringPreferencesKey("tabs")
        val ACTIVE = intPreferencesKey("active")
        val GROUPS = stringPreferencesKey("groups")
    }
}

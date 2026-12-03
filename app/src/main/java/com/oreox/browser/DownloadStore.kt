package com.oreox.browser

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Lightweight persistence for every file OreoX downloads, including blob/data
 * downloads that DownloadManager does not know about.
 */
object DownloadStore {

    const val STATUS_COMPLETED = "completed"
    const val STATUS_DOWNLOADING = "downloading"
    const val STATUS_FAILED = "failed"

    data class Entry(
        val id: String,
        val name: String,
        val mime: String,
        val size: Long,
        val timestamp: Long,
        val uri: String?,
        val path: String?,
        val dmId: Long?,
        val status: String,
        val sourceUrl: String?
    )

    private const val PREFS_NAME = "oreox_downloads"
    private const val KEY_ITEMS = "items"

    private lateinit var prefs: SharedPreferences
    private val lock = Any()

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences(
                PREFS_NAME,
                Context.MODE_PRIVATE
            )
        }
    }

    fun all(): List<Entry> = synchronized(lock) {
        read().sortedByDescending { it.timestamp }
    }

    fun addHttpDownload(
        dmId: Long,
        name: String,
        mime: String,
        sourceUrl: String,
        timestamp: Long = System.currentTimeMillis()
    ): Entry = synchronized(lock) {
        val entry = Entry(
            id = UUID.randomUUID().toString(),
            name = name,
            mime = mime,
            size = 0L,
            timestamp = timestamp,
            uri = null,
            path = null,
            dmId = dmId,
            status = STATUS_DOWNLOADING,
            sourceUrl = sourceUrl
        )
        val items = read()
        items.add(entry)
        write(items)
        entry
    }

    fun addCompleted(
        name: String,
        mime: String,
        size: Long,
        uri: String?,
        path: String?,
        sourceUrl: String?,
        timestamp: Long = System.currentTimeMillis()
    ): Entry = synchronized(lock) {
        val entry = Entry(
            id = UUID.randomUUID().toString(),
            name = name,
            mime = mime,
            size = size,
            timestamp = timestamp,
            uri = uri,
            path = path,
            dmId = null,
            status = STATUS_COMPLETED,
            sourceUrl = sourceUrl
        )
        val items = read()
        items.add(entry)
        write(items)
        entry
    }

    fun updateByDmId(
        dmId: Long,
        status: String,
        size: Long,
        uri: String?
    ) {
        synchronized(lock) {
            val items = read()
            var changed = false
            for (index in items.indices) {
                val entry = items[index]
                if (entry.dmId != dmId) continue
                val newSize = if (size > 0) size else entry.size
                val newUri = uri ?: entry.uri
                if (entry.status != status || entry.size != newSize || entry.uri != newUri) {
                    items[index] = entry.copy(
                        status = status,
                        size = newSize,
                        uri = newUri
                    )
                    changed = true
                }
            }
            if (changed) write(items)
        }
    }

    fun remove(id: String) {
        synchronized(lock) {
            val items = read()
            if (items.removeAll { it.id == id }) write(items)
        }
    }

    fun clear() {
        synchronized(lock) {
            prefs.edit().remove(KEY_ITEMS).apply()
        }
    }

    private fun read(): MutableList<Entry> {
        val raw = prefs.getString(KEY_ITEMS, null) ?: return mutableListOf()
        return runCatching {
            val array = JSONArray(raw)
            MutableList(array.length()) { index ->
                val json = array.getJSONObject(index)
                Entry(
                    id = json.getString("id"),
                    name = json.optString("name", "Download"),
                    mime = json.optString("mime", "application/octet-stream"),
                    size = json.optLong("size", 0L),
                    timestamp = json.optLong("timestamp", 0L),
                    uri = json.optString("uri", "").takeIf { it.isNotBlank() },
                    path = json.optString("path", "").takeIf { it.isNotBlank() },
                    dmId = json.optLong("dmId", -1L).takeIf { it >= 0L },
                    status = json.optString("status", STATUS_COMPLETED),
                    sourceUrl = json.optString("sourceUrl", "").takeIf { it.isNotBlank() }
                )
            }
        }.getOrDefault(mutableListOf())
    }

    private fun write(items: List<Entry>) {
        val array = JSONArray()
        items.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("name", entry.name)
                    put("mime", entry.mime)
                    put("size", entry.size)
                    put("timestamp", entry.timestamp)
                    put("uri", entry.uri ?: "")
                    put("path", entry.path ?: "")
                    put("dmId", entry.dmId ?: -1L)
                    put("status", entry.status)
                    put("sourceUrl", entry.sourceUrl ?: "")
                }
            )
        }
        prefs.edit().putString(KEY_ITEMS, array.toString()).apply()
    }
}

package com.waymark.meshcore.data

import android.content.Context
import com.waymark.meshcore.model.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class PersistedState(
    val messages: List<MeshMessage> = emptyList(),
    val contacts: List<Contact> = emptyList(),
    val channels: List<Channel> = emptyList(),
    val blockedKeys: Set<String> = emptySet(),
    val mutedConversations: Set<String> = emptySet(),
    val unreadCounts: Map<String, Int> = emptyMap(),
    val trips: List<TripRecord> = emptyList(),
    val preferences: AppPreferences = AppPreferences()
)

class WaymarkStorage(context: Context) {
    private val file = File(context.filesDir, "waymark_state_v1.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(): PersistedState {
        if (!file.exists()) return PersistedState()
        return try {
            json.decodeFromString<PersistedState>(file.readText())
        } catch (_: Exception) {
            PersistedState()
        }
    }

    fun save(state: PersistedState) {
        try {
            val tmp = File(file.parentFile, "waymark_state_v1.tmp")
            tmp.writeText(json.encodeToString(state))
            tmp.renameTo(file)
        } catch (_: Exception) {
        }
    }
}

package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.ChatMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What this user removed "for me" on this device (messages and cleared chats). */
data class LocalChatSnapshot(
    val hiddenMessageIds: Set<String> = emptySet(),
    val clearedAtByPeer: Map<String, Long> = emptyMap()
) {
    fun filterVisible(messages: List<ChatMessage>, peerEmail: String): List<ChatMessage> {
        val clearedAt = clearedAtByPeer[peerEmail.trim().lowercase()] ?: 0L
        return messages.filter { it.id !in hiddenMessageIds && it.timestamp > clearedAt }
    }
}

/**
 * Small on-device store for "Delete for me". Nothing here is sent to the server,
 * so the other person keeps their copy of the conversation.
 */
class LocalChatPrefs(context: Context, userId: String) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("justchat_local_$userId", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<LocalChatSnapshot> = _state.asStateFlow()

    private fun load(): LocalChatSnapshot {
        val hidden = prefs.getStringSet(KEY_HIDDEN, emptySet()).orEmpty().toSet()
        val cleared = prefs.getStringSet(KEY_CLEARED, emptySet()).orEmpty()
            .mapNotNull { entry ->
                val idx = entry.lastIndexOf('|')
                if (idx <= 0) return@mapNotNull null
                val at = entry.substring(idx + 1).toLongOrNull() ?: return@mapNotNull null
                entry.substring(0, idx) to at
            }
            .toMap()
        return LocalChatSnapshot(hidden, cleared)
    }

    fun hideMessage(messageId: String) {
        if (messageId.isBlank()) return
        val updated = _state.value.hiddenMessageIds + messageId
        prefs.edit().putStringSet(KEY_HIDDEN, updated).apply()
        _state.value = _state.value.copy(hiddenMessageIds = updated)
    }

    fun clearChat(peerEmail: String, atMillis: Long) {
        val peer = peerEmail.trim().lowercase()
        if (peer.isEmpty()) return
        val updated = _state.value.clearedAtByPeer + (peer to atMillis)
        prefs.edit()
            .putStringSet(KEY_CLEARED, updated.map { "${it.key}|${it.value}" }.toSet())
            .apply()
        _state.value = _state.value.copy(clearedAtByPeer = updated)
    }

    private companion object {
        const val KEY_HIDDEN = "hidden_message_ids"
        const val KEY_CLEARED = "cleared_chats"
    }
}

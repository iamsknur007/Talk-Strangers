package com.example.data.vault

import com.example.data.ChatLanguage
import com.example.data.ChatMessage
import com.example.data.ChatRoom
import com.example.data.ChatTopic
import com.example.data.Region
import com.example.data.SavedChatSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Repository wrapping Room SQLite + AndroidKeyStore AES-256-GCM encryption.
 */
class ChatVaultRepository(
    private val dao: ChatVaultDao,
) {
    val savedSessions: Flow<List<SavedChatSummary>> = dao.observeAllSessions()
        .map { entities ->
            entities.map { entity ->
                SavedChatSummary(
                    roomId = entity.roomId,
                    returnCode = entity.returnCode,
                    region = Region.fromRaw(entity.region),
                    language = ChatLanguage.fromRaw(entity.language),
                    topic = ChatTopic.fromRaw(entity.topic),
                    startedAtMillis = entity.startedAtMillis,
                    updatedAtMillis = entity.updatedAtMillis,
                    durationSeconds = entity.durationSeconds,
                    messageCount = entity.messageCount,
                    lastMessagePreview = SqlVaultCrypto.decrypt(entity.encryptedPreview, entity.previewIv)
                )
            }
        }
        .flowOn(Dispatchers.Default)

    fun observeSessionMessages(roomId: String): Flow<List<ChatMessage>> =
        dao.observeMessagesForSession(roomId)
            .map { list ->
                list.map { entity ->
                    val decryptedRaw = SqlVaultCrypto.decrypt(entity.encryptedBody, entity.bodyIv)
                    val (cleanText, replyQuote) = com.example.data.RitualPayloadCodec.decodeVaultBody(decryptedRaw)
                    ChatMessage(
                        id = entity.messageId,
                        roomId = entity.roomId,
                        senderId = entity.senderId,
                        isMine = entity.isMine,
                        text = cleanText,
                        kind = entity.kind,
                        createdAtMillis = entity.createdAtMillis,
                        replyTo = replyQuote
                    )
                }
            }
            .flowOn(Dispatchers.Default)

    suspend fun ensureSessionSaved(room: ChatRoom) = withContext(Dispatchers.IO) {
        val enc = SqlVaultCrypto.encrypt("Connected · Say hi!")
        dao.upsertSession(
            SavedChatSessionEntity(
                roomId = room.id,
                returnCode = room.reconnectCode,
                region = room.region,
                language = room.language,
                topic = room.topic,
                startedAtMillis = room.createdAtMillis,
                updatedAtMillis = System.currentTimeMillis(),
                durationSeconds = 0L,
                messageCount = 0,
                encryptedPreview = enc.cipherTextBase64,
                previewIv = enc.ivBase64
            )
        )
    }

    suspend fun saveEncryptedMessage(
        room: ChatRoom,
        message: ChatMessage,
        totalMessageCount: Int,
        durationSeconds: Long,
    ) = withContext(Dispatchers.IO) {
        val encodedBody = com.example.data.RitualPayloadCodec.encodeVaultBody(message.text, message.replyTo)
        val bodyEnc = SqlVaultCrypto.encrypt(encodedBody)
        val previewText = com.example.data.RitualPayloadCodec.humanPreviewFor(message.kind, message.text)
        val previewEnc = SqlVaultCrypto.encrypt(previewText.take(140))
        dao.insertMessage(
            SavedChatMessageEntity(
                messageId = message.id,
                roomId = room.id,
                senderId = message.senderId,
                isMine = message.isMine,
                kind = message.kind,
                encryptedBody = bodyEnc.cipherTextBase64,
                bodyIv = bodyEnc.ivBase64,
                createdAtMillis = message.createdAtMillis
            )
        )
        dao.updateSessionSummary(
            roomId = room.id,
            updatedAtMillis = message.createdAtMillis,
            durationSeconds = durationSeconds,
            messageCount = totalMessageCount,
            encryptedPreview = previewEnc.cipherTextBase64,
            previewIv = previewEnc.ivBase64
        )
    }

    suspend fun updateSessionDuration(
        roomId: String,
        durationSeconds: Long,
        messageCount: Int,
        lastMessageText: String,
        lastMessageKind: String = com.example.data.MessageKind.TEXT.name,
    ) = withContext(Dispatchers.IO) {
        val cleanPreview = com.example.data.RitualPayloadCodec.humanPreviewFor(lastMessageKind, lastMessageText)
        val previewEnc = SqlVaultCrypto.encrypt(
            cleanPreview.ifBlank { "Session ended" }.take(140)
        )
        dao.updateSessionSummary(
            roomId = roomId,
            updatedAtMillis = System.currentTimeMillis(),
            durationSeconds = durationSeconds,
            messageCount = messageCount,
            encryptedPreview = previewEnc.cipherTextBase64,
            previewIv = previewEnc.ivBase64
        )
    }

    suspend fun deleteSession(roomId: String) = withContext(Dispatchers.IO) {
        dao.deleteSessionById(roomId)
    }

    suspend fun shredAllSessions() = withContext(Dispatchers.IO) {
        dao.deleteAllSessions()
    }
}

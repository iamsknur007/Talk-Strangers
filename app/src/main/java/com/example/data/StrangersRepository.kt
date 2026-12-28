package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

sealed interface MatchAttemptResult {
    data class Matched(val roomId: String, val reconnectCode: String) : MatchAttemptResult
    data class Waiting(val ticketId: String, val ticketCode: String) : MatchAttemptResult
}

class StrangersRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before continuing.")

    // --- 1. Private User Profile ---
    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val docRef = db.collection("users").document(userId)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val root = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == userId && root is Exception) {
                        handleFirestoreError(root, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureProfile(
        region: Region,
        language: ChatLanguage,
        themeMode: ThemeMode,
        wallpaper: WallpaperId
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docPath = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "region" to region.name,
                    "language" to language.name,
                    "themeMode" to themeMode.name,
                    "wallpaperId" to wallpaper.name,
                    "totalChats" to 0L,
                    "blockedUids" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePreferences(
        region: Region? = null,
        language: ChatLanguage? = null,
        themeMode: ThemeMode? = null,
        wallpaper: WallpaperId? = null,
    ): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            region?.let { updates["region"] = it.name }
            language?.let { updates["language"] = it.name }
            themeMode?.let { updates["themeMode"] = it.name }
            wallpaper?.let { updates["wallpaperId"] = it.name }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun incrementTotalChats(): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            db.collection("users").document(uid).update(
                mapOf(
                    "totalChats" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun blockPeer(peerUid: String): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            val docRef = db.collection("users").document(uid)
            db.runTransaction { tx ->
                val snap = tx.get(docRef)
                val existing = (snap.get("blockedUids") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?.toMutableList()
                    ?: mutableListOf()
                if (peerUid.isNotBlank() && peerUid != uid && !existing.contains(peerUid)) {
                    if (existing.size >= 100) existing.removeAt(0)
                    existing.add(peerUid)
                }
                tx.update(
                    docRef,
                    mapOf(
                        "blockedUids" to existing,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearBlockedUsers(): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            db.collection("users").document(uid).update(
                mapOf(
                    "blockedUids" to emptyList<String>(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- 2. Real-Time Anonymous Matchmaking ---
    suspend fun findOrEnqueue(
        region: Region,
        language: ChatLanguage,
        topic: ChatTopic,
        blockedUids: Set<String>
    ): Result<MatchAttemptResult> {
        var currentPath = "matchmaking"
        return try {
            val uid = requireUserId()
            // Query single-field WAITING tickets (no composite index needed)
            val waitingSnap = db.collection("matchmaking")
                .whereEqualTo("status", "WAITING")
                .limit(20)
                .get()
                .await()

            val candidates = waitingSnap.documents
                .mapNotNull { doc ->
                    doc.toObject(MatchTicket::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?.takeIf { it.id.isNotBlank() && it.ownerId.isNotBlank() && it.ownerId != uid && it.ownerId !in blockedUids }
                }
                .sortedByDescending { candidate ->
                    var score = 0
                    if (candidate.region == region.name || region == Region.GLOBAL || candidate.region == Region.GLOBAL.name) score += 3
                    if (candidate.language == language.name || language == ChatLanguage.BOTH || candidate.language == ChatLanguage.BOTH.name) score += 2
                    if (candidate.topic == topic.name || topic == ChatTopic.ANY || candidate.topic == ChatTopic.ANY.name) score += 1
                    score
                }

            for (candidate in candidates) {
                val ticketRef = db.collection("matchmaking").document(candidate.id)
                val roomId = CodeGenerator.roomId()
                val reconnectCode = CodeGenerator.returnCode()
                val roomRef = db.collection("rooms").document(roomId)
                currentPath = ticketRef.path

                val claimed = try {
                    db.runTransaction { tx ->
                        val live = tx.get(ticketRef)
                        val status = live.getString("status")
                        val ownerId = live.getString("ownerId")
                        if (status != "WAITING" || ownerId.isNullOrBlank() || ownerId == uid) {
                            false
                        } else {
                            val participantUids = listOf(ownerId, uid)
                            tx.update(
                                ticketRef,
                                mapOf(
                                    "status" to "MATCHED",
                                    "roomId" to roomId,
                                    "matchedWith" to uid,
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                )
                            )
                            tx.set(
                                roomRef,
                                mapOf(
                                    "participantUids" to participantUids,
                                    "status" to "ACTIVE",
                                    "region" to candidate.region,
                                    "language" to candidate.language,
                                    "topic" to candidate.topic,
                                    "reconnectCode" to reconnectCode,
                                    "activeGame" to MiniGame.NONE.name,
                                    "gamePromptIndex" to 0L,
                                    "messageCount" to 0L,
                                    "createdAt" to FieldValue.serverTimestamp(),
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                )
                            )
                            true
                        }
                    }.await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: FirebaseFirestoreException) {
                    if (e.code == FirebaseFirestoreException.Code.ABORTED ||
                        e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                    ) {
                        false
                    } else {
                        throw e
                    }
                }

                if (claimed) {
                    return Result.success(MatchAttemptResult.Matched(roomId, reconnectCode))
                }
            }

            // No peer waiting yet — publish anonymous WAITING ticket
            val ticketRef = db.collection("matchmaking").document()
            val ticketCode = CodeGenerator.ticketCode()
            currentPath = ticketRef.path
            val payload = mapOf(
                "ownerId" to uid,
                "ticketCode" to ticketCode,
                "region" to region.name,
                "language" to language.name,
                "topic" to topic.name,
                "status" to "WAITING",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            ticketRef.set(payload).await()
            Result.success(MatchAttemptResult.Waiting(ticketRef.id, ticketCode))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentPath)
            Result.failure(e)
        }
    }

    fun observeTicket(ticketId: String): Flow<MatchTicket?> = flow {
        val docRef = db.collection("matchmaking").document(ticketId)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(MatchTicket::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val root = error.unwrapFirestoreError()
                    if (auth.currentUser != null && root is Exception) {
                        handleFirestoreError(root, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun cancelAndDeleteTicket(ticketId: String): Result<Unit> {
        val docPath = "matchmaking/$ticketId"
        return try {
            requireUserId()
            if (ticketId.isBlank()) return Result.success(Unit)
            val docRef = db.collection("matchmaking").document(ticketId)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val status = snap.getString("status")
                if (status == "WAITING") {
                    docRef.update(
                        mapOf(
                            "status" to "CANCELLED",
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                docRef.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- 3. Real-Time Chat Room & Messages ---
    fun observeRoom(roomId: String): Flow<ChatRoom?> = flow {
        val docRef = db.collection("rooms").document(roomId)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(ChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val root = error.unwrapFirestoreError()
                    if (auth.currentUser != null && root is Exception) {
                        handleFirestoreError(root, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(roomId: String, currentUserId: String): Flow<List<ChatMessage>> = flow {
        require(roomId.isNotBlank() && currentUserId.isNotBlank())
        val path = "rooms/$roomId/messages"
        emitAll(
            db.collection("rooms").document(roomId).collection("messages")
                .whereArrayContains("participantUids", currentUserId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                }
                .catch { error ->
                    val root = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == currentUserId && root is Exception) {
                        handleFirestoreError(root, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun sendMessage(
        roomId: String,
        participantUids: List<String>,
        text: String,
        kind: MessageKind = MessageKind.TEXT
    ): Result<Unit> {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > 1000) {
            return Result.failure(IllegalArgumentException("Message must be 1 to 1000 characters"))
        }
        val path = "rooms/$roomId/messages"
        return try {
            val uid = requireUserId()
            require(participantUids.size == 2 && uid in participantUids) { "Invalid room participants" }
            val msgRef = db.collection("rooms").document(roomId).collection("messages").document()
            val roomRef = db.collection("rooms").document(roomId)

            val batch = db.batch()
            batch.set(
                msgRef,
                mapOf(
                    "senderId" to uid,
                    "participantUids" to participantUids,
                    "text" to trimmed,
                    "kind" to kind.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.update(
                roomRef,
                mapOf(
                    "messageCount" to FieldValue.increment(1L),
                    "typingUid" to null,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun setTyping(roomId: String, typing: Boolean): Result<Unit> {
        val path = "rooms/$roomId"
        return try {
            val uid = requireUserId()
            db.collection("rooms").document(roomId).update(
                mapOf(
                    "typingUid" to if (typing) uid else null,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Best-effort typing indicator should never surface alarming errors after room ends
            Result.success(Unit)
        }
    }

    suspend fun updateMiniGame(roomId: String, game: MiniGame, promptIndex: Long): Result<Unit> {
        val path = "rooms/$roomId"
        return try {
            requireUserId()
            val safeIndex = promptIndex.coerceIn(0L, 500L)
            db.collection("rooms").document(roomId).update(
                mapOf(
                    "activeGame" to game.name,
                    "gamePromptIndex" to safeIndex,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun endRoom(roomId: String): Result<Unit> {
        val path = "rooms/$roomId"
        return try {
            val uid = requireUserId()
            val roomRef = db.collection("rooms").document(roomId)
            val snap = roomRef.get().await()
            if (snap.exists() && snap.getString("status") == "ACTIVE") {
                roomRef.update(
                    mapOf(
                        "status" to "ENDED",
                        "endedBy" to uid,
                        "typingUid" to null,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun wipeRoomZeroHistory(roomId: String, currentUserId: String): Result<Unit> {
        val path = "rooms/$roomId"
        return try {
            requireUserId()
            val roomRef = db.collection("rooms").document(roomId)
            val messagesSnap = roomRef.collection("messages")
                .whereArrayContains("participantUids", currentUserId)
                .get()
                .await()

            val batch = db.batch()
            for (doc in messagesSnap.documents) {
                batch.delete(doc.reference)
            }
            batch.commit().await()

            val roomSnap = roomRef.get().await()
            if (roomSnap.exists() && roomSnap.getString("status") == "ENDED") {
                roomRef.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- 4. Lost Someone? Find (Reconnect Requests) ---
    fun observeMyReconnectRequests(userId: String): Flow<List<ReconnectRequest>> = flow {
        val path = "reconnect_requests"
        emitAll(
            db.collection("reconnect_requests")
                .whereEqualTo("senderId", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ReconnectRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val root = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == userId && root is Exception) {
                        handleFirestoreError(root, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun submitReconnectRequest(rawCode: String, note: String): Result<Unit> {
        val code = CodeGenerator.normalizeCode(rawCode)
        val trimmedNote = note.trim().ifEmpty { "Hey! We disconnected earlier — hoping to continue our chat." }
        if (code.length != 6) {
            return Result.failure(IllegalArgumentException("Return Code must be 6 letters/numbers."))
        }
        if (trimmedNote.length > 200) {
            return Result.failure(IllegalArgumentException("Note must be 200 characters or fewer."))
        }
        val docRef = db.collection("reconnect_requests").document()
        return try {
            val uid = requireUserId()
            docRef.set(
                mapOf(
                    "senderId" to uid,
                    "code" to code,
                    "note" to trimmedNote,
                    "status" to "OPEN",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun closeReconnectRequest(requestId: String): Result<Unit> {
        val path = "reconnect_requests/$requestId"
        return try {
            requireUserId()
            db.collection("reconnect_requests").document(requestId).update(
                mapOf(
                    "status" to "CLOSED",
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- 5. Safety Reports ---
    suspend fun submitReport(
        roomId: String,
        reportedUid: String?,
        reason: ReportReason,
        details: String
    ): Result<Unit> {
        val docRef = db.collection("reports").document()
        return try {
            val uid = requireUserId()
            val payload = mapOf(
                "reporterId" to uid,
                "roomId" to roomId.ifBlank { "unknown_room" }.take(128),
                "reportedUid" to reportedUid?.takeIf { it.isNotBlank() }?.take(128),
                "reason" to reason.name,
                "details" to details.trim().take(400),
                "createdAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }
}

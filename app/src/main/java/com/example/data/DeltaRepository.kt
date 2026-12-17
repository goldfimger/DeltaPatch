package com.example.data

import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class DeltaRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Pengguna harus masuk dengan Google terlebih dahulu.")
        if (expectedUserId != null && uid != expectedUserId) {
            throw IllegalStateException("Sesi akun berubah; operasi ditolak.")
        }
        return uid
    }

    fun observeChannels(userId: String): Flow<List<UpdateChannel>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/channels"
        emitAll(
            db.collection("users").document(uid).collection("channels")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UpdateChannel::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePatchLogs(userId: String): Flow<List<PatchLog>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/patchLogs"
        emitAll(
            db.collection("users").document(uid).collection("patchLogs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(30)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PatchLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addOrTrackChannel(
        userId: String,
        packageName: String,
        appLabel: String,
        manifestUrl: String,
        githubRepo: String,
        autoBackground: Boolean,
        preferRootSilent: Boolean,
        installedVersionCode: Long
    ): Result<Unit> {
        var docPath = "users/$userId/channels"
        return try {
            val uid = requireUserId(userId)
            val cleanPkg = packageName.trim().take(180)
            val cleanLabel = appLabel.trim().ifBlank { cleanPkg }.take(100)
            val cleanManifest = manifestUrl.trim().take(500)
            val cleanRepo = githubRepo.trim().take(160)
            require(cleanPkg.length >= 3) { "Nama paket minimal 3 karakter" }

            val docRef = db.collection("users").document(uid).collection("channels").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "packageName" to cleanPkg,
                "appLabel" to cleanLabel,
                "manifestUrl" to cleanManifest,
                "githubRepo" to cleanRepo,
                "autoBackground" to autoBackground,
                "preferRootSilent" to preferRootSilent,
                "lastInstalledVersionCode" to installedVersionCode.coerceAtLeast(0L),
                "latestVersionCode" to installedVersionCode.coerceAtLeast(0L),
                "lastDeltaSavedBytes" to 0L,
                "status" to ChannelStatus.IDLE.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateChannelState(
        userId: String,
        channelId: String,
        status: ChannelStatus,
        latestVersionCode: Long,
        lastInstalledVersionCode: Long,
        lastDeltaSavedBytes: Long,
        autoBackground: Boolean,
        preferRootSilent: Boolean
    ): Result<Unit> {
        var docPath = "users/$userId/channels/$channelId"
        return try {
            val uid = requireUserId(userId)
            require(channelId.isNotBlank()) { "Channel ID tidak boleh kosong" }
            val docRef = db.collection("users").document(uid).collection("channels").document(channelId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to status.name,
                    "latestVersionCode" to latestVersionCode.coerceAtLeast(0L),
                    "lastInstalledVersionCode" to lastInstalledVersionCode.coerceAtLeast(0L),
                    "lastDeltaSavedBytes" to lastDeltaSavedBytes.coerceAtLeast(0L),
                    "autoBackground" to autoBackground,
                    "preferRootSilent" to preferRootSilent,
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

    suspend fun deleteChannel(userId: String, channelId: String): Result<Unit> {
        var docPath = "users/$userId/channels/$channelId"
        return try {
            val uid = requireUserId(userId)
            require(channelId.isNotBlank()) { "Channel ID tidak boleh kosong" }
            val docRef = db.collection("users").document(uid).collection("channels").document(channelId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordPatchLog(
        userId: String,
        packageName: String,
        appLabel: String,
        fromVersionCode: Long,
        toVersionCode: Long,
        deltaBytes: Long,
        fullApkBytes: Long,
        savedBytes: Long,
        installMode: InstallMode,
        outcome: PatchOutcome,
        note: String
    ): Result<Unit> {
        var docPath = "users/$userId/patchLogs"
        return try {
            val uid = requireUserId(userId)
            val cleanPkg = packageName.trim().take(180)
            require(cleanPkg.length >= 3) { "Nama paket minimal 3 karakter" }
            val docRef = db.collection("users").document(uid).collection("patchLogs").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "packageName" to cleanPkg,
                "appLabel" to appLabel.trim().ifBlank { cleanPkg }.take(100),
                "fromVersionCode" to fromVersionCode.coerceAtLeast(0L),
                "toVersionCode" to toVersionCode.coerceAtLeast(0L),
                "deltaBytes" to deltaBytes.coerceAtLeast(0L),
                "fullApkBytes" to fullApkBytes.coerceAtLeast(0L),
                "savedBytes" to savedBytes.coerceAtLeast(0L),
                "installMode" to installMode.name,
                "outcome" to outcome.name,
                "note" to note.trim().take(300),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }
}

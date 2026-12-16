package com.example.data

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Date

data class CloudPingItem(
    val id: String,
    val deviceName: String,
    val message: String,
    val createdAtMs: Long
)

data class CloudSyncSummary(
    val isSignedIn: Boolean = false,
    val userEmail: String = "",
    val syncedMemories: Int = 0,
    val syncedTasks: Int = 0,
    val syncedExpenses: Int = 0,
    val lastSyncMessage: String = "Not synced yet"
)

object CloudSyncRepository {
    private const val TAG = "CloudSyncRepository"
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _syncSummary = MutableStateFlow(CloudSyncSummary())
    val syncSummary: StateFlow<CloudSyncSummary> = _syncSummary

    private val _cloudPings = MutableStateFlow<List<CloudPingItem>>(emptyList())
    val cloudPings: StateFlow<List<CloudPingItem>> = _cloudPings

    private var pingsListener: ListenerRegistration? = null

    private fun db(context: Context): FirebaseFirestore {
        val dbId = context.getString(R.string.firestore_database_id)
        return FirebaseFirestore.getInstance(dbId)
    }

    private fun requireUserId(): String {
        return FirebaseAuth.getInstance().currentUser?.uid
            ?: throw IllegalStateException("Google Sign-In required for Cloud Brain sync")
    }

    private fun handleFirestoreError(e: Exception, op: String, path: String) {
        val fsEx = generateSequence(e as Throwable?) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        Log.w(TAG, "Firestore $op error at $path (code=${fsEx?.code}): ${e.message}")
    }

    fun attachPingsListenerIfSignedIn(context: Context) {
        val user = FirebaseAuth.getInstance().currentUser ?: run {
            detachListeners()
            return
        }
        val uid = user.uid
        if (pingsListener != null) return

        val path = "users/$uid/devicePings"
        try {
            pingsListener = db(context)
                .collection("users")
                .document(uid)
                .collection("devicePings")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(20)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        handleFirestoreError(err, "LISTEN", path)
                        return@addSnapshotListener
                    }
                    val list = snap?.documents?.mapNotNull { doc ->
                        val msg = doc.getString("message").orEmpty()
                        val dev = doc.getString("deviceName").orEmpty()
                        val ts = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        if (msg.isBlank()) null else CloudPingItem(
                            id = doc.id,
                            deviceName = dev.ifBlank { "Device" },
                            message = msg,
                            createdAtMs = ts?.toDate()?.time ?: System.currentTimeMillis()
                        )
                    }.orEmpty()
                    _cloudPings.value = list
                }
        } catch (e: Exception) {
            handleFirestoreError(e, "ATTACH_LISTENER", path)
        }
    }

    fun detachListeners() {
        try {
            pingsListener?.remove()
        } catch (_: Exception) {}
        pingsListener = null
        _cloudPings.value = emptyList()
    }

    fun pushMemoryIfSignedIn(context: Context, localId: Long, category: String, content: String) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val docId = "mem_$localId"
        val path = "users/$uid/memories/$docId"
        ioScope.launch {
            try {
                val data = mapOf(
                    "userId" to uid,
                    "category" to category.take(64).ifBlank { "General" },
                    "content" to content.take(2000),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                db(context).collection("users").document(uid)
                    .collection("memories").document(docId)
                    .set(data).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, "WRITE", path)
            }
        }
    }

    fun pushTaskIfSignedIn(context: Context, task: TaskRecordEntity) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val docId = "task_${task.id}"
        val path = "users/$uid/tasks/$docId"
        ioScope.launch {
            try {
                val safeStatus = if (task.status in listOf("PENDING", "COMPLETED", "FAILED")) task.status else "PENDING"
                val ref = db(context).collection("users").document(uid)
                    .collection("tasks").document(docId)
                val existing = ref.get().await()
                if (existing.exists()) {
                    ref.update(
                        mapOf(
                            "commandText" to task.commandText.take(1000).ifBlank { "Command" },
                            "summary" to task.summary.take(500).ifBlank { "Task" },
                            "status" to safeStatus,
                            "resultDetail" to task.resultDetail.take(2000),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    val createdTs = Timestamp(Date(task.createdAt.coerceAtMost(System.currentTimeMillis())))
                    ref.set(
                        mapOf(
                            "userId" to uid,
                            "commandText" to task.commandText.take(1000).ifBlank { "Command" },
                            "summary" to task.summary.take(500).ifBlank { "Task" },
                            "status" to safeStatus,
                            "resultDetail" to task.resultDetail.take(2000),
                            "createdAt" to createdTs,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, "WRITE", path)
            }
        }
    }

    fun pushExpenseIfSignedIn(context: Context, expense: ExpenseEntity) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val docId = "exp_${expense.id}"
        val path = "users/$uid/expenses/$docId"
        ioScope.launch {
            try {
                val createdTs = Timestamp(Date(expense.timestamp.coerceAtMost(System.currentTimeMillis())))
                val data = mapOf(
                    "userId" to uid,
                    "merchant" to expense.merchant.take(200).ifBlank { "Merchant" },
                    "amount" to expense.amount.coerceIn(0.0, 10000000.0),
                    "currency" to expense.currency.take(12).ifBlank { "INR" },
                    "category" to expense.category.take(64).ifBlank { "General" },
                    "note" to expense.note.take(1000),
                    "createdAt" to createdTs
                )
                db(context).collection("users").document(uid)
                    .collection("expenses").document(docId)
                    .set(data).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, "WRITE", path)
            }
        }
    }

    suspend fun sendCrossDevicePing(context: Context, message: String): Result<String> {
        val clean = message.trim()
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty"))
        return try {
            val uid = requireUserId()
            val pingId = "ping_${System.currentTimeMillis()}"
            val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(120).ifBlank { "Android" }
            val data = mapOf(
                "userId" to uid,
                "deviceName" to deviceName,
                "message" to clean.take(2000),
                "createdAt" to FieldValue.serverTimestamp()
            )
            db(context).collection("users").document(uid)
                .collection("devicePings").document(pingId)
                .set(data).await()
            Result.success("Cross-device note cloud mein save ho gaya, Sir!")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, "WRITE", "devicePings")
            Result.failure(e)
        }
    }

    suspend fun fullSyncAllData(context: Context): Result<CloudSyncSummary> {
        return try {
            val user = FirebaseAuth.getInstance().currentUser
                ?: return Result.failure(IllegalStateException("Please sign in with Google first"))
            val uid = user.uid
            val firestore = db(context)
            val userDoc = firestore.collection("users").document(uid)

            val localMemories = MaxRepository.getMemoriesSnapshot(context)
            localMemories.take(50).forEach { m ->
                userDoc.collection("memories").document("mem_${m.id}").set(
                    mapOf(
                        "userId" to uid,
                        "category" to m.category.take(64).ifBlank { "General" },
                        "content" to m.content.take(2000).ifBlank { "Note" },
                        "createdAt" to Timestamp(Date(m.createdAt.coerceAtMost(System.currentTimeMillis())))
                    )
                ).await()
            }

            val localTasks = MaxRepository.getTasksSnapshot(context)
            localTasks.take(50).forEach { t ->
                val status = if (t.status in listOf("PENDING", "COMPLETED", "FAILED")) t.status else "PENDING"
                userDoc.collection("tasks").document("task_${t.id}").set(
                    mapOf(
                        "userId" to uid,
                        "commandText" to t.commandText.take(1000).ifBlank { "Command" },
                        "summary" to t.summary.take(500).ifBlank { "Task" },
                        "status" to status,
                        "resultDetail" to t.resultDetail.take(2000),
                        "createdAt" to Timestamp(Date(t.createdAt.coerceAtMost(System.currentTimeMillis()))),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val localExpenses = MaxRepository.getExpensesSnapshot(context)
            localExpenses.take(50).forEach { ex ->
                userDoc.collection("expenses").document("exp_${ex.id}").set(
                    mapOf(
                        "userId" to uid,
                        "merchant" to ex.merchant.take(200).ifBlank { "Merchant" },
                        "amount" to ex.amount.coerceIn(0.0, 10000000.0),
                        "currency" to ex.currency.take(12).ifBlank { "INR" },
                        "category" to ex.category.take(64).ifBlank { "General" },
                        "note" to ex.note.take(1000),
                        "createdAt" to Timestamp(Date(ex.timestamp.coerceAtMost(System.currentTimeMillis())))
                    )
                ).await()
            }

            // Pull cloud items missing locally
            val cloudMems = userDoc.collection("memories")
                .orderBy("createdAt", Query.Direction.DESCENDING).limit(40).get().await()
            val localContents = localMemories.map { it.content.lowercase() }.toSet()
            val memoryDao = MaxDatabase.getInstance(context).memoryDao()
            for (doc in cloudMems.documents) {
                val c = doc.getString("content")?.trim().orEmpty()
                val cat = doc.getString("category")?.trim().orEmpty().ifBlank { "General" }
                if (c.isNotEmpty() && c.lowercase() !in localContents) {
                    memoryDao.insert(MemoryEntity(category = cat, content = c))
                }
            }

            attachPingsListenerIfSignedIn(context)
            val summary = CloudSyncSummary(
                isSignedIn = true,
                userEmail = user.email.orEmpty(),
                syncedMemories = maxOf(localMemories.size, cloudMems.size()),
                syncedTasks = localTasks.size,
                syncedExpenses = localExpenses.size,
                lastSyncMessage = "Cloud Brain synced ✓"
            )
            _syncSummary.value = summary
            Result.success(summary)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, "FULL_SYNC", "users")
            Result.failure(e)
        }
    }
}

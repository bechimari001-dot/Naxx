package com.example.automation

import android.content.Context
import com.example.data.MaxRepository
import com.example.data.TaskRecordEntity
import kotlinx.coroutines.runBlocking
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TaskTrackerManager {

    fun recordStart(context: Context, commandText: String): Long {
        val clean = commandText.trim()
        if (clean.isEmpty()) return -1L
        return runBlocking {
            MaxRepository.recordTaskSync(
                context = context,
                commandText = clean,
                summary = clean.take(120),
                status = "PENDING",
                resultDetail = "Executing..."
            )
        }
    }

    fun markCompleted(context: Context, taskId: Long, resultDetail: String) {
        if (taskId <= 0L) return
        MaxRepository.updateTaskStatusAsync(context, taskId, "COMPLETED", resultDetail)
    }

    fun markFailed(context: Context, taskId: Long, reason: String) {
        if (taskId <= 0L) return
        MaxRepository.updateTaskStatusAsync(context, taskId, "FAILED", reason)
    }

    fun addManualTask(context: Context, title: String): String {
        val clean = title.trim()
        if (clean.isEmpty()) return "Task ka naam batayein, Sir."
        MaxRepository.recordTaskAsync(context, clean, clean, "PENDING", "Added by Sir")
        return "Task '$clean' pending list me save ho gaya hai, Sir."
    }

    fun completeLatestOrMatchingTask(context: Context, query: String): String {
        val all = runBlocking { MaxRepository.getTasksSnapshot(context) }
        val pending = all.filter { it.status == "PENDING" }
        val match = if (query.isBlank()) {
            pending.firstOrNull()
        } else {
            pending.firstOrNull {
                it.summary.contains(query, ignoreCase = true) ||
                    it.commandText.contains(query, ignoreCase = true)
            } ?: pending.firstOrNull()
        } ?: return "Abhi koi pending task nahi bacha hai, Sir."

        MaxRepository.updateTaskStatusAsync(context, match.id, "COMPLETED", "Marked completed by Sir")
        return "'${match.summary}' complete mark kar diya hai, Sir."
    }

    fun buildRecallReport(context: Context, query: String = ""): String {
        val all = runBlocking { MaxRepository.getTasksSnapshot(context) }
        if (all.isEmpty()) {
            return "Sir, abhi tak koi task history record nahi hui hai — jo bhi bolenge main sab yaad rakhunga."
        }

        val filtered = if (query.isBlank()) {
            all
        } else {
            all.filter {
                it.commandText.contains(query, ignoreCase = true) ||
                    it.summary.contains(query, ignoreCase = true) ||
                    it.resultDetail.contains(query, ignoreCase = true)
            }.ifEmpty { all }
        }

        val latest = filtered.first()
        val completed = filtered.filter { it.status == "COMPLETED" }
        val pending = filtered.filter { it.status == "PENDING" }
        val failed = filtered.filter { it.status == "FAILED" }
        val fmt = SimpleDateFormat("hh:mm a", Locale.US)

        val sb = StringBuilder()
        sb.append("Sir, pichli baar aapne '${latest.commandText}' kaha tha (${fmt.format(Date(latest.createdAt))}, status: ${latest.status}). ")

        if (completed.isNotEmpty()) {
            sb.append("Complete hue (${completed.size}): ")
            sb.append(completed.take(3).joinToString(", ") { it.summary })
            sb.append(". ")
        }
        if (pending.isNotEmpty()) {
            sb.append("Abhi baaki (${pending.size}): ")
            sb.append(pending.take(3).joinToString(", ") { it.summary })
            sb.append(". ")
        } else {
            sb.append("Abhi koi pending kaam baaki nahi hai. ")
        }
        if (failed.isNotEmpty()) {
            sb.append("Nahi ho paye (${failed.size}): ")
            sb.append(failed.take(2).joinToString(", ") { "${it.summary} (${it.resultDetail.take(40)})" })
            sb.append(".")
        }
        return sb.toString().trim()
    }
}

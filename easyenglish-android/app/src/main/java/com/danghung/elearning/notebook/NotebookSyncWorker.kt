package com.danghung.elearning.notebook

import android.content.Context
import androidx.work.*
import com.danghung.elearning.CommonUtils
import com.danghung.elearning.api.ApiClient
import com.danghung.elearning.learning.ReviewReminder
import com.danghung.elearning.viewmodel.LoginVM
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class NotebookSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val owner = inputData.getString("owner") ?: return@withContext Result.failure()
        if (owner != ReviewReminder.currentIdentity()) return@withContext Result.success()
        val token = CommonUtils.getInstance().getPref(LoginVM.KEY_TOKEN) ?: return@withContext Result.success()
        val api = ApiClient.retrofit.create(NotebookApi::class.java)
        try {
            for (snapshot in NotebookStore.list(owner, includeDeleted = true)) {
                val item = NotebookStore.get(owner, snapshot.id) ?: continue
                if (item.deleted) {
                    if (item.deletePending && !deleteItem(api, token, owner, item.id)) return@withContext Result.retry()
                    continue
                }
                val sent = item.pending ?: continue
                if (owner != ReviewReminder.currentIdentity()) return@withContext Result.success()
                val response = api.save("Bearer $token", sent).execute()
                when {
                    response.code() == 409 -> NotebookStore.conflict(owner, item.id)
                    response.isSuccessful && response.body()?.result != null -> NotebookStore.acknowledge(owner, sent, response.body()!!.result!!)
                    response.code() == 401 || response.code() == 403 -> return@withContext Result.success()
                    response.code() in 400..499 -> { NotebookStore.conflict(owner, item.id); continue }
                    else -> return@withContext Result.retry()
                }
                if (NotebookStore.get(owner, item.id)?.deletePending == true && !deleteItem(api, token, owner, item.id)) return@withContext Result.retry()
            }
            val downloaded = api.download("Bearer $token").execute()
            if (downloaded.isSuccessful && owner == ReviewReminder.currentIdentity()) {
                NotebookStore.download(owner, downloaded.body()?.result.orEmpty().filter { it.type == "VOCABULARY" })
            }
            if (NotebookStore.list(owner, includeDeleted = true).any { it.pending != null || it.deletePending }) Result.retry() else Result.success()
        } catch (_: java.io.IOException) { Result.retry() }
    }
    private suspend fun deleteItem(api: NotebookApi, token: String, owner: String, id: String): Boolean {
        if (owner != ReviewReminder.currentIdentity()) return false
        val response = api.delete("Bearer $token", id).execute()
        val remote = response.body()?.result
        if (!response.isSuccessful || remote?.deleted != true) return false
        NotebookStore.acknowledgeDelete(owner, id, remote)
        return true
    }
    companion object {
        fun enqueue(context: Context, owner: String) {
            val work = OneTimeWorkRequestBuilder<NotebookSyncWorker>()
                .setInputData(workDataOf("owner" to owner))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(context).enqueueUniqueWork("notebook-${owner.hashCode()}", ExistingWorkPolicy.APPEND_OR_REPLACE, work)
        }
    }
}

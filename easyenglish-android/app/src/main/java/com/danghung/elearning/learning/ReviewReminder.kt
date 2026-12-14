package com.danghung.elearning.learning

import android.app.*
import android.content.Context
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.*
import com.danghung.elearning.CommonUtils
import com.danghung.elearning.api.ApiClient
import com.danghung.elearning.api.LearningApi
import com.danghung.elearning.viewmodel.LoginVM
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.time.*
import java.util.concurrent.TimeUnit

object ReviewReminder {
    private fun identity(): String = try {
        val token=CommonUtils.getInstance().getPref(LoginVM.KEY_TOKEN).orEmpty()
        val payload=String(Base64.decode(token.split('.')[1],Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING),Charsets.UTF_8)
        Gson().fromJson(payload,JsonObject::class.java).get("sub").asString
    } catch (_: Exception) { "" }
    fun currentIdentity() = identity()
    fun isEnabled(context: Context): Boolean = context.getSharedPreferences("review-reminders",Context.MODE_PRIVATE).getBoolean(identity(),false)
    fun setEnabled(context: Context, enabled: Boolean) {
        val user=identity(); if(user.isEmpty()) return
        context.getSharedPreferences("review-reminders",Context.MODE_PRIVATE).edit().putBoolean(user,enabled).apply()
        val name="vocabulary-review-${user.hashCode()}"
        val manager=WorkManager.getInstance(context)
        if(!enabled) { manager.cancelUniqueWork(name); return }
        val now=ZonedDateTime.now()
        var next=now.withHour(9).withMinute(0).withSecond(0).withNano(0)
        if(!next.isAfter(now)) next=next.plusDays(1)
        val work=PeriodicWorkRequestBuilder<VocabularyReminderWorker>(1,TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now,next).toMillis(),TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("username" to user)).build()
        manager.enqueueUniquePeriodicWork(name,ExistingPeriodicWorkPolicy.UPDATE,work)
    }
}

class VocabularyReminderWorker(context: Context, parameters: WorkerParameters) : Worker(context,parameters) {
    override fun doWork(): Result {
        if(inputData.getString("username") != ReviewReminder.currentIdentity() || !ReviewReminder.isEnabled(applicationContext)) return Result.success()
        if(!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) return Result.success()
        val token=CommonUtils.getInstance().getPref(LoginVM.KEY_TOKEN) ?: return Result.success()
        return try {
            val response=ApiClient.retrofit.create(LearningApi::class.java).summary("Bearer $token").execute()
            if(!response.isSuccessful) return if(response.code()>=500) Result.retry() else Result.success()
            val count=response.body()?.result?.due ?: 0
            if(count>0) {
                val channel="vocabulary-review"
                applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(channel,"Nhắc ôn từ vựng",NotificationManager.IMPORTANCE_DEFAULT))
                val intent=applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName) ?: return Result.success()
                val pending=PendingIntent.getActivity(applicationContext,31,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val notification=NotificationCompat.Builder(applicationContext,channel)
                    .setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle("Đến giờ ôn từ vựng")
                    .setContentText("Bạn có $count từ đến hạn. Mở Learn → Ôn từ ngắt quãng nhé.")
                    .setContentIntent(pending).setAutoCancel(true).build()
                @Suppress("MissingPermission")
                NotificationManagerCompat.from(applicationContext).notify(3101,notification)
            }
            Result.success()
        } catch (_: java.io.IOException) { Result.retry() }
        catch (_: SecurityException) { Result.success() }
    }
}

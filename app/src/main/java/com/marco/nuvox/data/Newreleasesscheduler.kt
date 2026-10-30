package com.marco.nuvox.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

// Programa (llamar una vez, típicamente desde MainActivity.onCreate) la
// corrida diaria de NewReleasesWorker. Usa un nombre único + KEEP para que
// llamar a scheduleDaily() en cada apertura de la app NO reprograme ni
// duplique el trabajo — WorkManager persiste esto entre reinicios del
// proceso/dispositivo por su cuenta.
object NewReleasesScheduler {
    private const val UNIQUE_WORK_NAME = "nuvox_daily_new_releases"

    fun scheduleDaily(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<NewReleasesWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP, // no reprograma si ya había una corrida pendiente
            request
        )

        android.util.Log.d(
            "NuvoxNewReleases",
            "Worker diario de novedades programado (o ya estaba programado), nombre único \"$UNIQUE_WORK_NAME\""
        )
    }
}
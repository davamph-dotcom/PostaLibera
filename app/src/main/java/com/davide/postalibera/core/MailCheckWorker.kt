package com.davide.postalibera.core

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.davide.postalibera.AppState
import com.davide.postalibera.data.Store
import com.davide.postalibera.provider.ProviderException
import com.davide.postalibera.provider.Providers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Controllo periodico posta con WorkManager.
 * Limiti onesti Android: intervallo minimo 15 minuti, esecuzione NON esatta
 * (Doze/batteria/restrizioni produttore possono ritardarla), serve rete.
 */
class MailCheckWorker(ctx: Context, params: WorkerParameters) :
    CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        AppState.init(applicationContext)
        val store = Store(applicationContext)
        if (!store.notificationsGlobal) return@withContext Result.success()
        val accounts = store.loadAccounts()
            .filter { !it.archived && it.notificationsEnabled }
        if (accounts.isEmpty()) return@withContext Result.success()

        var anySuccess = false
        var anyNetworkError = false
        for (account in accounts) {
            val password = store.passwordFor(account.id)
            if (password == null) {
                AppState.addLog("Controllo: credenziali mancanti per ${account.address}")
                continue
            }
            try {
                val provider = Providers.byId(account.providerId)
                val messages = provider.fetchMessages(account, password)
                anySuccess = true
                val hadBaseline = store.hasBaseline(account.id)
                val already = store.notifiedIds(account.id)
                val fresh = messages.filter { !it.seen && it.id !in already }
                if (hadBaseline && fresh.isNotEmpty()) {
                    Notifications.notifyNewMail(
                        applicationContext, account, fresh,
                        store.showNotificationContent,
                    )
                    AppState.addLog(
                        "Controllo: ${fresh.size} nuove email su ${account.address}"
                    )
                }
                // base per il futuro: tutti gli id visti ora
                store.addNotifiedIds(account.id, messages.map { it.id })
                store.saveCache(account.id, messages)
                store.saveAccount(
                    account.copy(
                        lastCheckedAt = System.currentTimeMillis(),
                        unreadCount = messages.count { !it.seen },
                    ),
                    passwordPlain = null,
                )
            } catch (e: ProviderException) {
                if (e.httpCode == 0) anyNetworkError = true
                AppState.addLog("Controllo ${account.address}: ${e.message}")
            } catch (e: Exception) {
                AppState.addLog("Controllo ${account.address}: errore ${e.message}")
            }
        }
        if (!anySuccess && anyNetworkError && runAttemptCount < 3) Result.retry()
        else Result.success()
    }

    companion object {
        private const val PERIODIC_NAME = "postalibera_controllo_periodico"
        private const val ONETIME_NAME = "postalibera_controllo_ora"

        /** (Ri)programma il controllo periodico secondo le preferenze. */
        fun schedule(ctx: Context) {
            val store = Store(ctx)
            val wm = WorkManager.getInstance(ctx)
            if (!store.notificationsGlobal) {
                wm.cancelUniqueWork(PERIODIC_NAME)
                AppState.addLog("Controllo periodico disattivato")
                return
            }
            val minutes = store.checkIntervalMinutes.coerceAtLeast(15L)
            val request = PeriodicWorkRequestBuilder<MailCheckWorker>(
                minutes, TimeUnit.MINUTES,
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            wm.enqueueUniquePeriodicWork(
                PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request,
            )
            AppState.addLog("Controllo periodico ogni ~$minutes min (WorkManager)")
        }

        fun checkNow(ctx: Context) {
            val request = OneTimeWorkRequestBuilder<MailCheckWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                ONETIME_NAME, ExistingWorkPolicy.REPLACE, request,
            )
        }
    }
}

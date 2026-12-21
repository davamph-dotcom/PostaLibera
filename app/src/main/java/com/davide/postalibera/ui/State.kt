package com.davide.postalibera.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.davide.postalibera.AppState
import com.davide.postalibera.data.MailAccount
import com.davide.postalibera.data.MailMessageSummary
import com.davide.postalibera.data.Store
import com.davide.postalibera.provider.ProviderException
import com.davide.postalibera.provider.Providers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.UUID

enum class Tab(val label: String) {
    HOME("Home"), INDIRIZZI("Indirizzi"), POSTA("Posta"), IMPOSTAZIONI("Impostazioni")
}

/** Stato UI + operazioni. Le chiamate provider girano su Dispatchers.IO,
 *  max 3 account in parallelo (rispetto dei limiti Mail.tm). */
class PostaUiState(ctx: Context) {
    val store = Store(ctx)
    var accounts by mutableStateOf(store.loadAccounts())
        private set
    var messagesByAccount by mutableStateOf<Map<String, List<MailMessageSummary>>>(
        accounts.associate { it.id to store.loadCache(it.id) }
    )
        private set
    var busy by mutableStateOf(false)
    var refreshing by mutableStateOf(false)
    var lastError by mutableStateOf<String?>(null)

    val activeAccounts: List<MailAccount> get() = accounts.filter { !it.archived }
    val allMessages: List<MailMessageSummary>
        get() = messagesByAccount.values.flatten().sortedByDescending { it.createdAt }
    val totalUnread: Int get() = allMessages.count { !it.seen }

    fun accountById(id: String?): MailAccount? = accounts.firstOrNull { it.id == id }

    fun reload() {
        accounts = store.loadAccounts()
        messagesByAccount = accounts.associate { it.id to store.loadCache(it.id) }
    }

    suspend fun createAccount(
        label: String, notes: String, desiredLocalPart: String?,
        notifications: Boolean,
    ): Result<MailAccount> = withContext(Dispatchers.IO) {
        runCatching {
            val created = Providers.mailTm.createAccount(desiredLocalPart)
            val account = MailAccount(
                id = UUID.randomUUID().toString(),
                providerId = Providers.mailTm.id,
                address = created.address,
                label = label.trim(),
                notes = notes.trim(),
                notificationsEnabled = notifications,
                providerAccountId = created.providerAccountId,
            )
            store.saveAccount(account, created.password)
            // base notifiche: niente avvisi per eventuale posta preesistente
            store.addNotifiedIds(account.id, emptyList())
            withContext(Dispatchers.Main) { reload() }
            account
        }.onFailure {
            AppState.addLog("Creazione indirizzo fallita: ${it.message}")
        }
    }

    fun updateAccount(account: MailAccount) {
        store.saveAccount(account, passwordPlain = null)
        reload()
    }

    fun deleteLocal(account: MailAccount) {
        store.deleteAccountLocal(account.id)
        AppState.addLog("Indirizzo rimosso localmente: ${account.address}")
        reload()
    }

    suspend fun deleteRemote(account: MailAccount): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val password = store.passwordFor(account.id)
                    ?: throw ProviderException("Credenziali mancanti per ${account.address}.")
                Providers.byId(account.providerId).deleteAccount(account, password)
                store.deleteAccountLocal(account.id)
                withContext(Dispatchers.Main) { reload() }
            }
        }

    /** Aggiorna la posta degli account indicati (default: tutti gli attivi).
     *  Ritorna un messaggio di esito leggibile. */
    suspend fun refresh(onlyAccountId: String? = null): String {
        val targets = accounts.filter {
            !it.archived && (onlyAccountId == null || it.id == onlyAccountId)
        }
        if (targets.isEmpty()) return "Nessun indirizzo attivo da controllare."
        refreshing = true
        lastError = null
        val errors = mutableListOf<String>()
        var ok = 0
        try {
            coroutineScope {
                val semaphore = Semaphore(3)
                targets.map { account ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val password = store.passwordFor(account.id)
                            if (password == null) {
                                synchronized(errors) {
                                    errors += "${account.address}: credenziali mancanti"
                                }
                                return@withPermit
                            }
                            try {
                                val messages = Providers.byId(account.providerId)
                                    .fetchMessages(account, password)
                                store.saveCache(account.id, messages)
                                store.saveAccount(
                                    account.copy(
                                        lastCheckedAt = System.currentTimeMillis(),
                                        unreadCount = messages.count { !it.seen },
                                    ),
                                    passwordPlain = null,
                                )
                                synchronized(errors) { ok++ }
                            } catch (e: Exception) {
                                synchronized(errors) {
                                    errors += "${account.displayName}: ${e.message}"
                                }
                                AppState.addLog("Refresh ${account.address}: ${e.message}")
                            }
                        }
                    }
                }.awaitAll()
            }
        } finally {
            refreshing = false
            reload()
        }
        return when {
            errors.isEmpty() -> "Posta aggiornata ($ok indirizzi)."
            ok > 0 -> "Aggiornati $ok indirizzi. Problemi: ${errors.joinToString("; ")}"
            else -> errors.joinToString("; ")
        }.also { if (errors.isNotEmpty()) lastError = it }
    }

    fun markSeenLocal(summary: MailMessageSummary) {
        val current = messagesByAccount[summary.accountId] ?: return
        val updated = current.map { if (it.id == summary.id) it.copy(seen = true) else it }
        store.saveCache(summary.accountId, updated)
        accountById(summary.accountId)?.let { acc ->
            store.saveAccount(
                acc.copy(unreadCount = updated.count { !it.seen }), passwordPlain = null,
            )
        }
        reload()
    }

    fun removeMessageLocal(summary: MailMessageSummary) {
        val current = messagesByAccount[summary.accountId] ?: return
        val updated = current.filter { it.id != summary.id }
        store.saveCache(summary.accountId, updated)
        accountById(summary.accountId)?.let { acc ->
            store.saveAccount(
                acc.copy(unreadCount = updated.count { !it.seen }), passwordPlain = null,
            )
        }
        reload()
    }
}

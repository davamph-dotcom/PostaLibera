package com.davide.postalibera.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.davide.postalibera.AppState
import com.davide.postalibera.core.CodeExtractor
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

/**
 * Sezioni v1.2.0 (piano UI suite, una app alla volta): niente più
 * Home/Indirizzi/Posta, menu "Cosa vuoi fare?" con una sezione alla
 * volta in testa: Caselle (prima schermata: azioni principali,
 * indirizzi, provider e ultimi messaggi della vecchia Home),
 * Messaggi (posta unificata o per indirizzo), Codici (codici trovati
 * in oggetto/anteprima dei messaggi in cache + estrazione da testo
 * incollato; nel dettaglio messaggio resta l'estrazione dal corpo
 * completo), Impostazioni (notifiche, provider, sicurezza, Le tue
 * app, Aggiornamenti, Condividi app, Info, log). Nessuna funzione
 * rimossa; Aspetto resta sull'ingranaggio flottante.
 */
enum class Tab(val label: String) {
    CASELLE("Caselle"), MESSAGGI("Messaggi"),
    CODICI("Codici"), IMPOSTAZIONI("Impostazioni")
}

/** Sezione principale: prima schermata e destinazione di Indietro. */
internal fun postaPrimaryTab(): Tab = Tab.CASELLE

/** Descrizione breve della sezione aperta, sotto "Cosa vuoi fare?". */
internal fun postaSectionHint(tab: Tab): String = when (tab) {
    Tab.CASELLE -> "Caselle: crea un indirizzo per ogni servizio, " +
        "copialo, archivialo o eliminalo; da qui controlli la posta."
    Tab.MESSAGGI -> "Messaggi: posta unificata o per singolo " +
        "indirizzo, ricerca, solo non letti, allegati e HTML sicuro."
    Tab.CODICI -> "Codici: quelli trovati in oggetto e anteprima " +
        "dei messaggi già scaricati, pronti da copiare; apri il " +
        "messaggio per cercarli nel corpo completo."
    Tab.IMPOSTAZIONI -> "Impostazioni: notifiche, provider, " +
        "sicurezza, Le tue app, aggiornamenti, Info e log copiabile."
}

/**
 * Stato sempre visibile in testa, qualunque sezione sia aperta:
 * caselle attive/archiviate, non letti, ultimo controllo, provider
 * e notifiche. Funzione pura (testabile): legge solo valori già
 * raccolti, così resta vera anche cambiando sezione.
 */
internal fun postaHeaderStatus(
    activeCount: Int,
    archivedCount: Int,
    unreadCount: Int,
    messageCount: Int,
    refreshing: Boolean,
    lastCheckedLabel: String?,
    providerLabel: String,
    notificationsOn: Boolean,
    intervalLabel: String,
): String = buildString {
    if (refreshing) append("Controllo posta in corso…\n")
    append("Caselle: $activeCount attive")
    if (archivedCount > 0) append(" · $archivedCount archiviate")
    append(" · Non letti: $unreadCount")
    append("\nMessaggi in cache: $messageCount")
    append(" · Ultimo controllo: " + (lastCheckedLabel ?: "mai"))
    append("\nProvider: $providerLabel (sola ricezione)")
    append(" · Notifiche: " +
        if (notificationsOn) "attive (ogni $intervalLabel)" else "spente")
}

/** Un codice trovato in un messaggio già in cache. */
data class PostaCodeHit(val code: String, val message: MailMessageSummary)

/**
 * Codici da oggetto + anteprima (intro) dei messaggi in cache: il
 * corpo completo non è salvato sul telefono, quindi qui non si
 * finge di cercarlo; l'estrazione dal corpo resta nel dettaglio
 * messaggio. Ordine: messaggi più recenti prima (come ricevuti),
 * stesso codice nello stesso messaggio una volta sola.
 */
internal fun postaCodesFromMessages(
    messages: List<MailMessageSummary>,
    maxHits: Int = 30,
): List<PostaCodeHit> {
    val hits = mutableListOf<PostaCodeHit>()
    for (m in messages) {
        for (code in CodeExtractor.extract(m.subject + "\n" + m.intro)) {
            if (hits.none { it.code == code && it.message.id == m.id &&
                    it.message.accountId == m.accountId }) {
                hits += PostaCodeHit(code, m)
                if (hits.size >= maxHits) return hits
            }
        }
    }
    return hits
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

    // Campi in memoria cambiando sezione (v1.2.0): vivono nello
    // stato, non nella composizione della sezione, così ricerche,
    // filtri e testo incollato restano come li hai lasciati.
    var caselleSearch by mutableStateOf("")
    var caselleFilter by mutableStateOf("attivi")
    var messaggiSearch by mutableStateOf("")
    var messaggiUnreadOnly by mutableStateOf(false)
    var codiciPasteText by mutableStateOf("")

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

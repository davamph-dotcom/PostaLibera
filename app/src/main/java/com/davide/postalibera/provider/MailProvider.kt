package com.davide.postalibera.provider

import com.davide.postalibera.data.MailAccount
import com.davide.postalibera.data.MailAttachment
import com.davide.postalibera.data.MailMessageDetail
import com.davide.postalibera.data.MailMessageSummary
import java.io.OutputStream

/** Errore provider con messaggio gia' leggibile in italiano per l'utente. */
class ProviderException(message: String, val httpCode: Int = 0) : Exception(message)

data class CreatedAccount(
    val address: String,
    val password: String,
    val providerAccountId: String?,
)

/**
 * Architettura a provider modulare: le schermate parlano solo con questa
 * interfaccia. v1 = Mail.tm. In futuro un provider con dominio personale
 * (es. Cloudflare Workers + Email Routing) implementa la stessa interfaccia
 * e si registra in [Providers] senza rifare l'interfaccia utente.
 * Tutte le funzioni sono bloccanti: chiamarle da Dispatchers.IO.
 */
interface MailProvider {
    val id: String
    val displayName: String
    /** Descrizione breve mostrata in Home/Impostazioni. */
    val description: String
    /** Link di attribuzione/info del servizio, se richiesto. */
    val attributionUrl: String?
    val canSend: Boolean

    /** Crea un nuovo indirizzo. [desiredLocalPart] opzionale (parte prima
     *  della @); se occupata/non valida solleva ProviderException. */
    fun createAccount(desiredLocalPart: String?): CreatedAccount

    fun fetchMessages(account: MailAccount, password: String): List<MailMessageSummary>

    fun fetchMessage(
        account: MailAccount, password: String, messageId: String,
        knownSummary: MailMessageSummary?,
    ): MailMessageDetail

    fun markSeen(account: MailAccount, password: String, messageId: String)

    fun deleteMessage(account: MailAccount, password: String, messageId: String)

    /** Elimina l'account lato provider (irreversibile). */
    fun deleteAccount(account: MailAccount, password: String)

    /** Scarica un allegato scrivendolo su [out]; ritorna i byte scritti. */
    fun downloadAttachment(
        account: MailAccount, password: String,
        attachment: MailAttachment, out: OutputStream,
    ): Long
}

object Providers {
    val mailTm: MailProvider = MailTmProvider()
    val all: List<MailProvider> = listOf(mailTm)
    fun byId(id: String): MailProvider = all.firstOrNull { it.id == id } ?: mailTm
}

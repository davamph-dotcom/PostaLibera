package com.davide.postalibera.provider

import com.davide.postalibera.AppState
import com.davide.postalibera.data.MailAccount
import com.davide.postalibera.data.MailAttachment
import com.davide.postalibera.data.MailMessageDetail
import com.davide.postalibera.data.MailMessageSummary
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.OutputStream
import java.security.SecureRandom
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Provider Mail.tm (https://docs.mail.tm): API REST pubbliche, nessuna
 * chiave richiesta, sola ricezione, domini condivisi. Limite dichiarato dal
 * servizio: 8 richieste/secondo per IP; qui le chiamate sono poche e
 * sequenziali per account.
 */
class MailTmProvider : MailProvider {
    override val id = "mailtm"
    override val displayName = "Mail.tm"
    override val description =
        "Indirizzi gratuiti sui domini condivisi di Mail.tm, sola ricezione."
    override val attributionUrl = "https://mail.tm"
    override val canSend = false

    private val base = "https://api.mail.tm"
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json".toMediaType()
    private val tokens = ConcurrentHashMap<String, String>()
    private val random = SecureRandom()

    // ---------- creazione ----------
    override fun createAccount(desiredLocalPart: String?): CreatedAccount {
        val domain = fetchDomain()
        val password = generatePassword()
        val custom = desiredLocalPart?.trim()?.lowercase()?.ifBlank { null }
        val attempts = if (custom != null) listOf(custom) else List(6) { generateLocalPart() }
        var lastError: ProviderException? = null
        for (local in attempts) {
            val address = "$local@$domain"
            try {
                val body = JSONObject().put("address", address).put("password", password)
                val resp = request("POST", "$base/accounts", body.toString(), token = null)
                val providerId = resp.optString("id").ifBlank { null }
                AppState.addLog("Mail.tm: creato indirizzo $address")
                return CreatedAccount(address, password, providerId)
            } catch (e: ProviderException) {
                lastError = e
                // 422 = indirizzo occupato/non valido: con nome casuale si riprova
                if (e.httpCode != 422 || custom != null) throw e
            }
        }
        throw lastError ?: ProviderException("Creazione indirizzo non riuscita, riprova.")
    }

    private fun fetchDomain(): String {
        val resp = request("GET", "$base/domains?page=1", null, token = null)
        val members = resp.optJSONArray("hydra:member") ?: resp.optJSONArray("member")
        if (members != null) {
            for (i in 0 until members.length()) {
                val d = members.optJSONObject(i)?.optString("domain").orEmpty()
                if (d.isNotBlank()) return d
            }
        }
        throw ProviderException("Mail.tm non ha restituito domini disponibili, riprova tra poco.")
    }

    // ---------- posta ----------
    override fun fetchMessages(
        account: MailAccount, password: String,
    ): List<MailMessageSummary> {
        val resp = authed(account, password) { token ->
            request("GET", "$base/messages?page=1", null, token)
        }
        val members = resp.optJSONArray("hydra:member") ?: JSONArray()
        val out = ArrayList<MailMessageSummary>()
        for (i in 0 until members.length()) {
            val o = members.optJSONObject(i) ?: continue
            out += parseSummary(account.id, o)
        }
        return out.sortedByDescending { it.createdAt }
    }

    override fun fetchMessage(
        account: MailAccount, password: String, messageId: String,
        knownSummary: MailMessageSummary?,
    ): MailMessageDetail {
        val o = authed(account, password) { token ->
            request("GET", "$base/messages/$messageId", null, token)
        }
        val summary = parseSummary(account.id, o).let {
            // il dettaglio puo' non ripetere intro/seen: integra dal noto
            it.copy(
                intro = it.intro.ifBlank { knownSummary?.intro ?: "" },
                seen = true,
                hasAttachments = it.hasAttachments || (knownSummary?.hasAttachments ?: false),
            )
        }
        val to = ArrayList<String>()
        o.optJSONArray("to")?.let { arr ->
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                val addr = t.optString("address")
                val name = t.optString("name")
                if (addr.isNotBlank()) to += if (name.isNotBlank()) "$name <$addr>" else addr
            }
        }
        val html = StringBuilder()
        o.optJSONArray("html")?.let { arr ->
            for (i in 0 until arr.length()) html.append(arr.optString(i))
        }
        val attachments = ArrayList<MailAttachment>()
        o.optJSONArray("attachments")?.let { arr ->
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                attachments += MailAttachment(
                    id = a.optString("id"),
                    filename = a.optString("filename").ifBlank { "allegato" },
                    contentType = a.optString("contentType"),
                    size = a.optLong("size"),
                    downloadUrl = a.optString("downloadUrl"),
                )
            }
        }
        return MailMessageDetail(
            summary = summary,
            toAddresses = to,
            text = o.optString("text"),
            html = html.toString(),
            attachments = attachments,
        )
    }

    override fun markSeen(account: MailAccount, password: String, messageId: String) {
        runCatching {
            authed(account, password) { token ->
                request(
                    "PATCH", "$base/messages/$messageId",
                    JSONObject().put("seen", true).toString(), token,
                    contentType = "application/merge-patch+json",
                )
            }
        }.onFailure { AppState.addLog("Mail.tm: markSeen fallito (${it.message})") }
    }

    override fun deleteMessage(account: MailAccount, password: String, messageId: String) {
        authed(account, password) { token ->
            request("DELETE", "$base/messages/$messageId", null, token)
        }
    }

    override fun deleteAccount(account: MailAccount, password: String) {
        val providerId = account.providerAccountId
            ?: login(account.address, password).second
            ?: throw ProviderException("Id account Mail.tm non noto: eliminazione remota non possibile.")
        authed(account, password) { token ->
            request("DELETE", "$base/accounts/$providerId", null, token)
        }
        tokens.remove(account.address)
        AppState.addLog("Mail.tm: account eliminato ${account.address}")
    }

    override fun downloadAttachment(
        account: MailAccount, password: String,
        attachment: MailAttachment, out: OutputStream,
    ): Long {
        val url = when {
            attachment.downloadUrl.startsWith("http") -> attachment.downloadUrl
            attachment.downloadUrl.startsWith("/") -> base + attachment.downloadUrl
            else -> throw ProviderException("Link allegato non disponibile.")
        }
        var token = tokenFor(account, password)
        repeat(2) { attempt ->
            val req = Request.Builder().url(url)
                .header("Authorization", "Bearer $token")
                .header("Accept", "*/*")
                .build()
            try {
                client.newCall(req).execute().use { resp ->
                    if (resp.code == 401 && attempt == 0) {
                        tokens.remove(account.address)
                        token = tokenFor(account, password)
                        return@repeat
                    }
                    if (!resp.isSuccessful) throw httpError(resp.code, "download allegato")
                    val body = resp.body ?: throw ProviderException("Allegato vuoto.")
                    var total = 0L
                    body.byteStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n); total += n
                        }
                    }
                    out.flush()
                    return total
                }
            } catch (e: IOException) {
                throw ProviderException("Rete non raggiungibile durante il download dell'allegato.")
            }
        }
        throw ProviderException("Download allegato non riuscito.")
    }

    // ---------- auth / http ----------
    private fun login(address: String, password: String): Pair<String, String?> {
        val body = JSONObject().put("address", address).put("password", password)
        val resp = request("POST", "$base/token", body.toString(), token = null)
        val token = resp.optString("token")
        if (token.isBlank()) throw ProviderException("Accesso a Mail.tm non riuscito per $address.")
        tokens[address] = token
        return token to resp.optString("id").ifBlank { null }
    }

    private fun tokenFor(account: MailAccount, password: String): String =
        tokens[account.address] ?: login(account.address, password).first

    /** Esegue con token; su 401 ri-autentica una volta sola. */
    private fun <T> authed(account: MailAccount, password: String, block: (String) -> T): T {
        return try {
            block(tokenFor(account, password))
        } catch (e: ProviderException) {
            if (e.httpCode != 401) throw e
            tokens.remove(account.address)
            block(login(account.address, password).first)
        }
    }

    private fun request(
        method: String, url: String, jsonBody: String?, token: String?,
        contentType: String = "application/json",
    ): JSONObject {
        val builder = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "PostaLibera/1.0 (Android)")
        if (token != null) builder.header("Authorization", "Bearer $token")
        when (method) {
            "GET" -> builder.get()
            "DELETE" -> builder.delete()
            "POST" -> builder.post((jsonBody ?: "{}").toRequestBody(jsonType))
            "PATCH" -> builder.patch(
                (jsonBody ?: "{}").toRequestBody(contentType.toMediaType())
            )
            else -> builder.method(method, jsonBody?.toRequestBody(jsonType))
        }
        try {
            client.newCall(builder.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw httpError(resp.code, method, text)
                if (text.isBlank()) return JSONObject()
                return runCatching { JSONObject(text) }.getOrElse {
                    // alcune risposte sono array JSON puri
                    JSONObject().put("hydra:member", JSONArray(text))
                }
            }
        } catch (e: IOException) {
            throw ProviderException("Rete non raggiungibile: controlla la connessione e riprova.")
        }
    }

    private fun httpError(code: Int, what: String, body: String = ""): ProviderException {
        val detail = runCatching {
            val o = JSONObject(body)
            o.optString("hydra:description").ifBlank { o.optString("message") }
                .ifBlank { o.optString("detail") }
        }.getOrDefault("")
        val msg = when (code) {
            401 -> "Credenziali rifiutate da Mail.tm (account scaduto o eliminato?)."
            404 -> "Elemento non trovato su Mail.tm (gia' eliminato?)."
            422 -> "Indirizzo non valido o gia' in uso su Mail.tm: prova un altro nome."
            429 -> "Troppe richieste a Mail.tm: aspetta qualche secondo e riprova."
            in 500..599 -> "Mail.tm ha un problema temporaneo (errore $code): riprova tra poco."
            else -> "Mail.tm ha risposto con errore $code ($what)."
        }
        AppState.addLog("Mail.tm HTTP $code $what ${detail.take(120)}")
        return ProviderException(msg, code)
    }

    // ---------- parsing / generazione ----------
    private fun parseSummary(accountId: String, o: JSONObject): MailMessageSummary {
        val from = o.optJSONObject("from")
        return MailMessageSummary(
            id = o.optString("id"),
            accountId = accountId,
            fromName = from?.optString("name").orEmpty(),
            fromAddress = from?.optString("address").orEmpty(),
            subject = o.optString("subject"),
            intro = o.optString("intro"),
            seen = o.optBoolean("seen"),
            hasAttachments = o.optBoolean("hasAttachments"),
            createdAt = parseDate(o.optString("createdAt")),
        )
    }

    private fun parseDate(s: String): Long = runCatching {
        Instant.parse(s).toEpochMilli()
    }.getOrDefault(0L)

    private fun generatePassword(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789!@#%*-_"
        return buildString { repeat(24) { append(chars[random.nextInt(chars.length)]) } }
    }

    private fun generateLocalPart(): String {
        val a = listOf(
            "luna", "sole", "vento", "fiume", "bosco", "mare", "stella", "nuvola",
            "sasso", "foglia", "onda", "campo", "monte", "lago", "neve", "alba",
        )
        val b = listOf(
            "blu", "verde", "chiaro", "calmo", "libero", "sereno", "dolce",
            "alto", "nuovo", "vivo", "puro", "lento",
        )
        return a[random.nextInt(a.size)] + "." + b[random.nextInt(b.size)] +
            (100 + random.nextInt(9900)).toString()
    }
}

package com.davide.postalibera.data

import android.content.Context
import com.davide.postalibera.ui.theme.AppPalette
import com.davide.postalibera.ui.theme.BackgroundStyle
import com.davide.postalibera.ui.theme.ThemeMode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Archivio locale PostaLibera.
 * - Account + cache riepiloghi messaggi in un JSON privato (filesDir),
 *   scrittura atomica; password salvate SOLO cifrate (Crypto/KeyStore).
 * - Preferenze (Aspetto suite, notifiche) in SharedPreferences private.
 * - Backup Android disattivato nel manifest: le credenziali non escono.
 */
class Store(ctx: Context) {
    private val appCtx = ctx.applicationContext
    private val file = File(appCtx.filesDir, "postalibera-data.json")
    private val sp = appCtx.getSharedPreferences("postalibera", Context.MODE_PRIVATE)

    // ---------- account ----------
    @Synchronized
    fun loadAccounts(): List<MailAccount> {
        val root = readRoot()
        val arr = root.optJSONArray("accounts") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            MailAccount(
                id = o.optString("id"),
                providerId = o.optString("providerId", "mailtm"),
                address = o.optString("address"),
                label = o.optString("label"),
                notes = o.optString("notes"),
                createdAt = o.optLong("createdAt"),
                archived = o.optBoolean("archived"),
                notificationsEnabled = o.optBoolean("notifications", true),
                providerAccountId = o.optString("providerAccountId").ifBlank { null },
                lastCheckedAt = o.optLong("lastCheckedAt"),
                unreadCount = o.optInt("unread"),
            )
        }.filter { it.id.isNotBlank() && it.address.isNotBlank() }
    }

    @Synchronized
    fun saveAccount(account: MailAccount, passwordPlain: String?) {
        val root = readRoot()
        val arr = root.optJSONArray("accounts") ?: JSONArray()
        val out = JSONArray()
        var replaced = false
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") == account.id) {
                out.put(accountJson(account, passwordPlain, o.optString("passwordEnc").ifBlank { null }))
                replaced = true
            } else out.put(o)
        }
        if (!replaced) out.put(accountJson(account, passwordPlain))
        root.put("accounts", out)
        writeRoot(root)
    }

    @Synchronized
    fun deleteAccountLocal(accountId: String) {
        val root = readRoot()
        val arr = root.optJSONArray("accounts") ?: JSONArray()
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") != accountId) out.put(o)
        }
        root.put("accounts", out)
        // via anche cache messaggi e id notificati di quell'account
        root.optJSONObject("cache")?.remove(accountId)
        root.optJSONObject("notified")?.remove(accountId)
        writeRoot(root)
    }

    @Synchronized
    fun passwordFor(accountId: String): String? {
        val arr = readRoot().optJSONArray("accounts") ?: return null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") == accountId) return decryptPassword(o)
        }
        return null
    }

    private fun decryptPassword(o: JSONObject): String? {
        val enc = o.optString("passwordEnc")
        if (enc.isBlank()) return null
        return Crypto.decrypt(enc)
    }

    private fun accountJson(
        a: MailAccount, passwordPlain: String?, keepEncrypted: String? = null,
    ): JSONObject {
        val o = JSONObject()
        o.put("id", a.id); o.put("providerId", a.providerId)
        o.put("address", a.address); o.put("label", a.label); o.put("notes", a.notes)
        o.put("createdAt", a.createdAt); o.put("archived", a.archived)
        o.put("notifications", a.notificationsEnabled)
        o.put("providerAccountId", a.providerAccountId ?: "")
        o.put("lastCheckedAt", a.lastCheckedAt); o.put("unread", a.unreadCount)
        when {
            !passwordPlain.isNullOrBlank() -> o.put("passwordEnc", Crypto.encrypt(passwordPlain))
            !keepEncrypted.isNullOrBlank() -> o.put("passwordEnc", keepEncrypted)
        }
        return o
    }

    // ---------- cache riepiloghi (per Home/Posta offline) ----------
    @Synchronized
    fun saveCache(accountId: String, messages: List<MailMessageSummary>) {
        val root = readRoot()
        val cache = root.optJSONObject("cache") ?: JSONObject()
        val arr = JSONArray()
        messages.take(60).forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id); put("fromName", m.fromName); put("fromAddress", m.fromAddress)
                put("subject", m.subject); put("intro", m.intro); put("seen", m.seen)
                put("hasAttachments", m.hasAttachments); put("createdAt", m.createdAt)
            })
        }
        cache.put(accountId, arr)
        root.put("cache", cache)
        writeRoot(root)
    }

    @Synchronized
    fun loadCache(accountId: String): List<MailMessageSummary> {
        val arr = readRoot().optJSONObject("cache")?.optJSONArray(accountId) ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            MailMessageSummary(
                id = o.optString("id"), accountId = accountId,
                fromName = o.optString("fromName"), fromAddress = o.optString("fromAddress"),
                subject = o.optString("subject"), intro = o.optString("intro"),
                seen = o.optBoolean("seen"), hasAttachments = o.optBoolean("hasAttachments"),
                createdAt = o.optLong("createdAt"),
            )
        }.filter { it.id.isNotBlank() }
    }

    // ---------- id messaggi gia' notificati (niente doppioni) ----------
    @Synchronized
    fun notifiedIds(accountId: String): Set<String> {
        val arr = readRoot().optJSONObject("notified")?.optJSONArray(accountId) ?: return emptySet()
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }.toSet()
    }

    @Synchronized
    fun addNotifiedIds(accountId: String, ids: Collection<String>) {
        // anche con ids vuota crea la base (primo controllo senza notifiche)
        val root = readRoot()
        val notified = root.optJSONObject("notified") ?: JSONObject()
        val merged = (notifiedIds(accountId) + ids).toList().takeLast(200)
        notified.put(accountId, JSONArray(merged))
        root.put("notified", notified)
        writeRoot(root)
    }

    /** True se per questo account non e' mai stato fatto un controllo:
     *  il primo controllo fa da base e non notifica la posta gia' presente. */
    @Synchronized
    fun hasBaseline(accountId: String): Boolean =
        readRoot().optJSONObject("notified")?.has(accountId) == true

    // ---------- preferenze ----------
    var notificationsGlobal: Boolean
        get() = sp.getBoolean("notify_global", true)
        set(v) = sp.edit().putBoolean("notify_global", v).apply()
    var checkIntervalMinutes: Long
        get() = sp.getLong("check_interval_min", 15L)
        set(v) = sp.edit().putLong("check_interval_min", v).apply()
    /** Se false (default privacy) le notifiche non mostrano oggetto/mittente. */
    var showNotificationContent: Boolean
        get() = sp.getBoolean("notify_content", false)
        set(v) = sp.edit().putBoolean("notify_content", v).apply()

    var background: BackgroundStyle
        get() = runCatching { BackgroundStyle.valueOf(sp.getString("bg", BackgroundStyle.CERCHI.name)!!) }
            .getOrDefault(BackgroundStyle.CERCHI)
        set(v) = sp.edit().putString("bg", v.name).apply()
    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(sp.getString("theme", ThemeMode.SISTEMA.name)!!) }
            .getOrDefault(ThemeMode.SISTEMA)
        set(v) = sp.edit().putString("theme", v.name).apply()
    var palette: AppPalette
        get() = runCatching { AppPalette.valueOf(sp.getString("palette", AppPalette.DYNAMIC.name)!!) }
            .getOrDefault(AppPalette.DYNAMIC)
        set(v) = sp.edit().putString("palette", v.name).apply()
    var animated: Boolean
        get() = sp.getBoolean("animated", true)
        set(v) = sp.edit().putBoolean("animated", v).apply()
    var glassIntensity: Float
        get() = sp.getFloat("glass", 0.85f)
        set(v) = sp.edit().putFloat("glass", v).apply()

    // ---------- io ----------
    private fun readRoot(): JSONObject = runCatching {
        if (file.exists()) JSONObject(file.readText()) else JSONObject()
    }.getOrDefault(JSONObject())

    private fun writeRoot(root: JSONObject) {
        val tmp = File(appCtx.filesDir, "postalibera-data.json.tmp")
        tmp.writeText(root.toString())
        if (!tmp.renameTo(file)) {
            file.writeText(root.toString()); tmp.delete()
        }
    }
}

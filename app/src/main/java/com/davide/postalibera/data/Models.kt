package com.davide.postalibera.data

/** Un indirizzo gestito in PostaLibera. La password NON sta qui in chiaro:
 *  nello store viene salvata cifrata (vedi Crypto/Store). */
data class MailAccount(
    val id: String,
    val providerId: String,
    val address: String,
    val label: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val archived: Boolean = false,
    val notificationsEnabled: Boolean = true,
    /** Id dell'account lato provider (Mail.tm), se noto. */
    val providerAccountId: String? = null,
    val lastCheckedAt: Long = 0L,
    val unreadCount: Int = 0,
) {
    val displayName: String get() = label.ifBlank { address }
}

data class MailMessageSummary(
    val id: String,
    val accountId: String,
    val fromName: String = "",
    val fromAddress: String = "",
    val subject: String = "",
    val intro: String = "",
    val seen: Boolean = false,
    val hasAttachments: Boolean = false,
    val createdAt: Long = 0L,
) {
    val fromDisplay: String
        get() = when {
            fromName.isNotBlank() && fromAddress.isNotBlank() -> "$fromName <$fromAddress>"
            fromName.isNotBlank() -> fromName
            else -> fromAddress
        }
}

data class MailAttachment(
    val id: String,
    val filename: String,
    val contentType: String = "",
    val size: Long = 0L,
    /** URL (assoluto o relativo al provider) per scaricare l'allegato. */
    val downloadUrl: String = "",
)

data class MailMessageDetail(
    val summary: MailMessageSummary,
    val toAddresses: List<String> = emptyList(),
    val text: String = "",
    val html: String = "",
    val attachments: List<MailAttachment> = emptyList(),
)

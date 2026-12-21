package com.davide.postalibera.core

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.davide.postalibera.MainActivity
import com.davide.postalibera.R
import com.davide.postalibera.data.MailAccount
import com.davide.postalibera.data.MailMessageSummary

object Notifications {
    const val CHANNEL_ID = "postalibera_posta"
    const val EXTRA_TAB = "postalibera_tab"
    const val EXTRA_ACCOUNT_ID = "postalibera_account_id"

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID, "Nuova posta",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Avvisi quando arriva posta sugli indirizzi PostaLibera"
                }
            )
        }
    }

    fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(
                ctx, Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED

    /** Notifica per nuovi messaggi di un account. Di default privacy:
     *  niente oggetto/mittente nella notifica, solo conteggio e indirizzo. */
    fun notifyNewMail(
        ctx: Context, account: MailAccount,
        newMessages: List<MailMessageSummary>, showContent: Boolean,
    ) {
        if (newMessages.isEmpty() || !canPost(ctx)) return
        ensureChannel(ctx)
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TAB, "posta")
            putExtra(EXTRA_ACCOUNT_ID, account.id)
        }
        val pending = PendingIntent.getActivity(
            ctx, account.id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = if (newMessages.size == 1) "Nuova email" else "${newMessages.size} nuove email"
        val body = if (showContent) {
            val m = newMessages.first()
            listOf(m.fromDisplay, m.subject.ifBlank { "(senza oggetto)" })
                .filter { it.isNotBlank() }.joinToString(" · ")
        } else {
            "Su ${account.displayName}"
        }
        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_EMAIL)
            .build()
        runCatching {
            NotificationManagerCompat.from(ctx).notify(account.id.hashCode(), notif)
        }
    }
}

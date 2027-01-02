package com.davide.postalibera.ui

import com.davide.postalibera.data.MailMessageSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sezioni v1.2.0 (piano UI suite): Caselle prima schermata,
 *  stato in testa onesto, codici da oggetto/anteprima in cache. */
class UiSectionsTest {

    @Test fun primarySectionIsCaselle() {
        assertEquals(Tab.CASELLE, postaPrimaryTab())
        assertEquals(
            listOf("Caselle", "Messaggi", "Codici", "Impostazioni"),
            Tab.entries.map { it.label },
        )
    }

    @Test fun everySectionHasHint() {
        Tab.entries.forEach { tab ->
            assertTrue(postaSectionHint(tab).startsWith(tab.label + ":"))
        }
    }

    @Test fun headerStatusIsHonest() {
        val s = postaHeaderStatus(
            activeCount = 3, archivedCount = 1, unreadCount = 2,
            messageCount = 9, refreshing = false,
            lastCheckedLabel = "02/01 01:30", providerLabel = "Mail.tm",
            notificationsOn = true, intervalLabel = "30 min",
        )
        assertTrue(s.contains("Caselle: 3 attive · 1 archiviate"))
        assertTrue(s.contains("Non letti: 2"))
        assertTrue(s.contains("Ultimo controllo: 02/01 01:30"))
        assertTrue(s.contains("Provider: Mail.tm (sola ricezione)"))
        assertTrue(s.contains("Notifiche: attive (ogni 30 min)"))
    }

    @Test fun headerStatusRefreshingAndNeverChecked() {
        val s = postaHeaderStatus(
            activeCount = 0, archivedCount = 0, unreadCount = 0,
            messageCount = 0, refreshing = true, lastCheckedLabel = null,
            providerLabel = "Mail.tm", notificationsOn = false,
            intervalLabel = "15 min",
        )
        assertTrue(s.startsWith("Controllo posta in corso"))
        assertTrue(s.contains("Ultimo controllo: mai"))
        assertTrue(s.contains("Notifiche: spente"))
        assertTrue(!s.contains("archiviate"))
    }

    private fun msg(
        id: String, subject: String, intro: String, createdAt: Long,
    ) = MailMessageSummary(
        id = id, accountId = "acc1", fromAddress = "noreply@esempio.it",
        subject = subject, intro = intro, createdAt = createdAt,
    )

    @Test fun codesFromSubjectAndIntroNewestFirst() {
        val hits = postaCodesFromMessages(
            listOf(
                msg("2", "Conferma", "Il tuo codice di verifica è 482913", 200),
                msg("1", "Codice 135790 per accedere", "", 100),
            )
        )
        assertEquals(listOf("482913", "135790"), hits.map { it.code })
        assertEquals("2", hits.first().message.id)
    }

    @Test fun codesDedupWithinSameMessageAndIgnoreYears() {
        val hits = postaCodesFromMessages(
            listOf(msg("1", "Codice 482913", "Ripeto: codice 482913, anno 2026", 100))
        )
        assertEquals(listOf("482913"), hits.map { it.code })
    }

    @Test fun codesEmptyWhenNoMessagesOrNoCodes() {
        assertTrue(postaCodesFromMessages(emptyList()).isEmpty())
        assertTrue(
            postaCodesFromMessages(
                listOf(msg("1", "Newsletter", "Novità della settimana", 100))
            ).isEmpty()
        )
    }
}

package com.davide.postalibera.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.davide.postalibera.AppState
import com.davide.postalibera.core.CodeExtractor
import com.davide.postalibera.data.MailAccount
import com.davide.postalibera.data.MailAttachment
import com.davide.postalibera.data.MailMessageDetail
import com.davide.postalibera.data.MailMessageSummary
import com.davide.postalibera.provider.Providers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream

/** Riga lista volutamente senza pressione a molla: scroll e lettura fermi. */
@Composable
fun MessageRow(
    state: PostaUiState, message: MailMessageSummary, onClick: () -> Unit,
) {
    val account = state.accountById(message.accountId)
    Card(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable { onClick() },
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (message.seen) Icons.Filled.MarkEmailRead
                    else Icons.Filled.MarkEmailUnread,
                    contentDescription = if (message.seen) "Letto" else "Non letto",
                    tint = if (message.seen) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    message.fromDisplay.ifBlank { "Mittente sconosciuto" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (message.seen) FontWeight.Normal else FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (message.hasAttachments) {
                    Icon(
                        Icons.Filled.AttachFile, contentDescription = "Con allegati",
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                MutedText(formatDayTime(message.createdAt))
            }
            Text(
                message.subject.ifBlank { "(senza oggetto)" },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (message.seen) FontWeight.Normal else FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (message.intro.isNotBlank()) {
                Text(
                    message.intro, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (account != null) {
                MutedText("Su ${account.displayName} · ${account.address}")
            }
        }
    }
}

/**
 * Sezione Messaggi: posta unificata o per singolo indirizzo.
 * Ricerca e "Solo non letti" vivono nello stato (in memoria
 * cambiando sezione); testa fissa con stato sopra, qui solo
 * contenuto. Chip e bottoni interi in FlowRow.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MailScreen(
    state: PostaUiState,
    filterAccountId: String?,
    onFilterChange: (String?) -> Unit,
    onOpenMessage: (MailMessageSummary) -> Unit,
    onMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val search = state.messaggiSearch
    val unreadOnly = state.messaggiUnreadOnly

    LaunchedEffect(filterAccountId) {
        // primo ingresso con filtro da notifica/indirizzi: aggiorna quel conto
        if (filterAccountId != null && state.accountById(filterAccountId)?.archived == false) {
            onMessage(state.refresh(filterAccountId))
        }
    }

    val base = if (filterAccountId == null) state.allMessages
    else state.messagesByAccount[filterAccountId].orEmpty()
    val shown = base.filter { m ->
        (!unreadOnly || !m.seen) && (search.isBlank() ||
            m.subject.contains(search, true) || m.fromDisplay.contains(search, true) ||
            m.intro.contains(search, true))
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SuiteFilterChip(
                    selected = filterAccountId == null,
                    onClick = { onFilterChange(null) },
                    label = { Text("Tutti gli indirizzi", maxLines = 1, softWrap = false) },
                )
                state.activeAccounts.forEach { account ->
                    SuiteFilterChip(
                        selected = filterAccountId == account.id,
                        onClick = { onFilterChange(account.id) },
                        label = {
                            Text(
                                account.label.ifBlank { account.address },
                                maxLines = 1, softWrap = false,
                            )
                        },
                    )
                }
            }
        }
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SuiteButton(
                    if (state.refreshing) "Aggiorno…" else "Aggiorna",
                    { scope.launch { onMessage(state.refresh(filterAccountId)) } },
                    enabled = !state.refreshing && state.activeAccounts.isNotEmpty(),
                    icon = Icons.Filled.Refresh,
                )
                SuiteFilterChip(
                    selected = unreadOnly,
                    onClick = { state.messaggiUnreadOnly = !unreadOnly },
                    label = { Text("Solo non letti", maxLines = 1, softWrap = false) },
                )
            }
            if (state.refreshing) {
                Spacer(Modifier.height(8.dp))
                CircularProgressIndicator()
            }
        }
        item {
            OutlinedTextField(
                value = search, onValueChange = { state.messaggiSearch = it },
                label = { Text("Cerca oggetto, mittente o testo") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
        }
        if (state.accounts.isEmpty()) {
            item {
                SuiteCard {
                    BodyText("Prima crea un indirizzo nella sezione Caselle: la posta ricevuta apparirà qui.")
                }
            }
        } else if (shown.isEmpty()) {
            item {
                SuiteCard {
                    BodyText(
                        "Nessun messaggio da mostrare. Tocca Aggiorna dopo esserti " +
                            "registrato con uno dei tuoi indirizzi."
                    )
                }
            }
        }
        items(shown, key = { it.accountId + it.id }) { m ->
            MessageRow(state = state, message = m, onClick = { onOpenMessage(m) })
        }
    }
}

/**
 * Sezione Codici (v1.2.0): codici trovati in oggetto e anteprima
 * dei messaggi già in cache, pronti da copiare, con il messaggio
 * di origine da aprire per l'estrazione dal corpo completo (che
 * resta nel dettaglio, come prima). In più estrazione locale da
 * testo incollato: il testo vive nello stato, resta cambiando
 * sezione e non lascia il telefono.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CodiciScreen(
    state: PostaUiState,
    onOpenMessage: (MailMessageSummary) -> Unit,
    onMessage: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hits = remember(state.allMessages) {
        postaCodesFromMessages(state.allMessages)
    }
    val pastedCodes = remember(state.codiciPasteText) {
        CodeExtractor.extract(state.codiciPasteText)
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SuiteCard {
                CardTitle("Codici dai messaggi")
                BodyText(
                    "Cercati in oggetto e anteprima dei messaggi già scaricati: " +
                        "tocca un codice per copiarlo. Se un codice è solo nel corpo " +
                        "dell'email, apri il messaggio: lì l'estrazione usa il testo completo."
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SuiteButton(
                        if (state.refreshing) "Aggiorno…" else "Controlla posta",
                        { scope.launch { onMessage(state.refresh()) } },
                        enabled = !state.refreshing &&
                            state.activeAccounts.isNotEmpty(),
                        icon = Icons.Filled.Refresh,
                    )
                }
                if (state.refreshing) CircularProgressIndicator()
                if (state.accounts.isEmpty()) {
                    MutedText(
                        "Prima crea un indirizzo nella sezione Caselle: " +
                            "i codici di conferma arriveranno qui."
                    )
                } else if (hits.isEmpty()) {
                    MutedText(
                        "Nessun codice in oggetto/anteprima dei messaggi in cache. " +
                            "Controlla la posta o apri il messaggio che aspetti."
                    )
                }
            }
        }
        items(hits, key = { it.message.accountId + it.message.id + it.code }) { hit ->
            val account = state.accountById(hit.message.accountId)
            SuiteCard {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AssistChip(
                        onClick = {
                            copyToClipboard(ctx, "Codice", hit.code)
                            onMessage("Codice copiato: ${hit.code}")
                        },
                        label = {
                            Text(
                                hit.code, fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1, softWrap = false,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.ContentCopy, contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                    SuiteOutlinedButton(
                        "Apri messaggio", { onOpenMessage(hit.message) },
                        icon = Icons.Filled.Password,
                    )
                }
                MutedText(
                    "${hit.message.fromDisplay.ifBlank { "Mittente sconosciuto" }} · " +
                        hit.message.subject.ifBlank { "(senza oggetto)" }
                )
                MutedText(
                    (account?.let { "Su ${it.displayName} · ${it.address} · " } ?: "") +
                        formatDayTime(hit.message.createdAt) +
                        if (hit.message.seen) "" else " · non letto"
                )
            }
        }
        item {
            SuiteCard {
                CardTitle("Estrai da un testo")
                BodyText(
                    "Incolla qui un messaggio o una notifica: i codici vengono " +
                        "estratti sul telefono, senza rete. Il testo resta in " +
                        "memoria cambiando sezione finché non lo svuoti."
                )
                OutlinedTextField(
                    value = state.codiciPasteText,
                    onValueChange = { state.codiciPasteText = it },
                    label = { Text("Testo da analizzare") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                )
                if (state.codiciPasteText.isNotBlank() && pastedCodes.isEmpty()) {
                    MutedText("Nessun codice riconosciuto in questo testo.")
                }
                if (pastedCodes.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pastedCodes.forEach { code ->
                            AssistChip(
                                onClick = {
                                    copyToClipboard(ctx, "Codice", code)
                                    onMessage("Codice copiato: $code")
                                },
                                label = {
                                    Text(
                                        code, fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1, softWrap = false,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                        }
                    }
                }
                if (state.codiciPasteText.isNotEmpty()) {
                    SuiteOutlinedButton(
                        "Svuota testo", { state.codiciPasteText = "" },
                        icon = Icons.Filled.Delete,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MessageDetailScreen(
    state: PostaUiState,
    summary: MailMessageSummary,
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = state.accountById(summary.accountId)
    var detail by remember(summary.id) { mutableStateOf<MailMessageDetail?>(null) }
    var error by remember(summary.id) { mutableStateOf<String?>(null) }
    var loading by remember(summary.id) { mutableStateOf(true) }
    var showHtml by remember(summary.id) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var busyAttachment by remember { mutableStateOf<String?>(null) }
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()

    LaunchedEffect(summary.id) {
        loading = true; error = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val acc = account ?: error("Indirizzo non più presente.")
                val password = state.store.passwordFor(acc.id)
                    ?: error("Credenziali mancanti per ${acc.address}.")
                val provider = Providers.byId(acc.providerId)
                val d = provider.fetchMessage(acc, password, summary.id, summary)
                provider.markSeen(acc, password, summary.id)
                d
            }
        }
        loading = false
        result.onSuccess {
            detail = it
            showHtml = it.text.isBlank() && it.html.isNotBlank()
            state.markSeenLocal(summary)
        }.onFailure {
            error = it.message ?: "Lettura messaggio non riuscita."
            AppState.addLog("Dettaglio messaggio fallito: ${it.message}")
        }
    }

    val codes = remember(detail) {
        val d = detail ?: return@remember emptyList()
        CodeExtractor.extract(
            listOf(d.summary.subject, d.text, CodeExtractor.htmlToText(d.html))
                .joinToString("\n")
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(
            PaddingValues(
                start = 16.dp, end = 16.dp,
                top = insets.calculateTopPadding() + 12.dp,
                bottom = insets.calculateBottomPadding() + 32.dp,
            )
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SuiteIconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Column {
                Text(
                    "Messaggio", style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                )
                Text(
                    account?.address ?: "", style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, softWrap = false,
                )
            }
        }

        SuiteCard {
            Text(
                summary.subject.ifBlank { "(senza oggetto)" },
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            )
            MutedText("Da: ${summary.fromDisplay}")
            detail?.toAddresses?.takeIf { it.isNotEmpty() }?.let {
                MutedText("A: ${it.joinToString(", ")}")
            }
            MutedText(formatDate(summary.createdAt))
        }

        if (loading) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator()
                Spacer(Modifier.width(12.dp))
                Text("Scarico il messaggio…")
            }
        }
        error?.let {
            SuiteCard {
                WarningText(it)
                BodyText("Anteprima salvata: ${summary.intro.ifBlank { "(nessuna)" }}")
            }
        }

        if (codes.isNotEmpty()) {
            SuiteCard {
                CardTitle("Codici trovati")
                MutedText("Tocca un codice per copiarlo subito.")
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    codes.forEach { code ->
                        AssistChip(
                            onClick = {
                                copyToClipboard(ctx, "Codice", code)
                                onMessage("Codice copiato: $code")
                            },
                            label = {
                                Text(
                                    code, fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1, softWrap = false,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.ContentCopy, contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        )
                    }
                }
            }
        }

        detail?.let { d ->
            if (d.text.isNotBlank() && d.html.isNotBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SuiteFilterChip(
                        selected = !showHtml, onClick = { showHtml = false },
                        label = { Text("Testo", maxLines = 1, softWrap = false) },
                    )
                    SuiteFilterChip(
                        selected = showHtml, onClick = { showHtml = true },
                        label = { Text("HTML sicuro", maxLines = 1, softWrap = false) },
                    )
                }
            }
            SuiteCard {
                if (showHtml && d.html.isNotBlank()) {
                    MutedText(
                        "HTML con JavaScript disattivato e contenuti remoti bloccati: " +
                            "niente pixel di tracciamento. I link si aprono nel browser."
                    )
                    SafeHtmlView(d.html)
                } else {
                    SelectionContainer {
                        Text(
                            d.text.ifBlank {
                                CodeExtractor.htmlToText(d.html)
                                    .ifBlank { "(messaggio senza testo)" }
                            },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }

            if (d.attachments.isNotEmpty()) {
                SuiteCard {
                    CardTitle("Allegati")
                    d.attachments.forEach { att ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.AttachFile, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        att.filename,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    )
                                    MutedText(
                                        listOf(att.contentType, formatSize(att.size))
                                            .filter { it.isNotBlank() }.joinToString(" · ")
                                    )
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SuiteButton(
                                    "Salva in Download",
                                    {
                                        if (account != null) {
                                            busyAttachment = att.id
                                            scope.launch {
                                                val r = saveAttachment(ctx, state, account, att)
                                                busyAttachment = null
                                                onMessage(r)
                                            }
                                        }
                                    },
                                    enabled = busyAttachment == null,
                                    icon = Icons.Filled.Download,
                                )
                                SuiteOutlinedButton(
                                    "Condividi",
                                    {
                                        if (account != null) {
                                            busyAttachment = att.id
                                            scope.launch {
                                                val r = shareAttachment(ctx, state, account, att)
                                                busyAttachment = null
                                                onMessage(r)
                                            }
                                        }
                                    },
                                    enabled = busyAttachment == null,
                                    icon = Icons.Filled.Share,
                                )
                            }
                            if (busyAttachment == att.id) CircularProgressIndicator()
                        }
                    }
                    MutedText("Apri gli allegati solo se ti fidi del mittente.")
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SuiteOutlinedButton(
                    "Copia testo",
                    {
                        copyToClipboard(
                            ctx, "Messaggio",
                            d.text.ifBlank { CodeExtractor.htmlToText(d.html) },
                        )
                        onMessage("Testo copiato")
                    },
                    icon = Icons.Filled.ContentCopy,
                )
                SuiteOutlinedButton(
                    "Elimina messaggio", { confirmDelete = true },
                    icon = Icons.Filled.Delete,
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Eliminare il messaggio?", maxLines = 1, softWrap = false) },
            text = { Text("Viene eliminato anche dal provider e non è recuperabile.") },
            confirmButton = {
                SuiteTextButton(onClick = {
                    confirmDelete = false
                    val acc = account
                    if (acc == null) {
                        onMessage("Indirizzo non più presente."); return@SuiteTextButton
                    }
                    scope.launch {
                        val r = withContext(Dispatchers.IO) {
                            runCatching {
                                val password = state.store.passwordFor(acc.id)
                                    ?: error("Credenziali mancanti.")
                                Providers.byId(acc.providerId)
                                    .deleteMessage(acc, password, summary.id)
                            }
                        }
                        r.onSuccess {
                            state.removeMessageLocal(summary)
                            onMessage("Messaggio eliminato")
                            onBack()
                        }.onFailure { onMessage(it.message ?: "Eliminazione fallita.") }
                    }
                }) {
                    Text(
                        "Elimina", color = MaterialTheme.colorScheme.error,
                        maxLines = 1, softWrap = false,
                    )
                }
            },
            dismissButton = {
                SuiteTextButton(onClick = { confirmDelete = false }) {
                    Text("Annulla", maxLines = 1, softWrap = false)
                }
            },
        )
    }
}

/** WebView sicura per HTML email: niente JS, niente rete (tracciamento
 *  bloccato), niente accesso a file; link esterni solo su tocco. */
@Composable
private fun SafeHtmlView(html: String) {
    val ctx = LocalContext.current
    val wrapped = remember(html) {
        """
        <html><head><meta name="viewport" content="width=device-width, initial-scale=1">
        <style>body{font-family:sans-serif;font-size:16px;line-height:1.45;margin:0;word-wrap:break-word}
        img{max-width:100%;height:auto} table{max-width:100%} a{color:#0b6e5d}</style></head>
        <body>$html</body></html>
        """.trimIndent()
    }
    AndroidView(
        modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 720.dp)
            .clip(RoundedCornerShape(16.dp)),
        factory = {
            WebView(it).apply {
                settings.javaScriptEnabled = false
                settings.domStorageEnabled = false
                settings.blockNetworkLoads = true
                settings.blockNetworkImage = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.loadsImagesAutomatically = false
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?, request: WebResourceRequest?,
                    ): Boolean {
                        val url = request?.url?.toString() ?: return true
                        if (url.startsWith("http://") || url.startsWith("https://") ||
                            url.startsWith("mailto:")
                        ) {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        }
                        return true
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?, request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val scheme = request?.url?.scheme ?: return null
                        return if (scheme == "http" || scheme == "https") {
                            WebResourceResponse(
                                "text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)),
                            )
                        } else null
                    }
                }
            }
        },
        update = { it.loadDataWithBaseURL(null, wrapped, "text/html", "utf-8", null) },
    )
}

private suspend fun saveAttachment(
    ctx: Context, state: PostaUiState, account: MailAccount, att: MailAttachment,
): String = withContext(Dispatchers.IO) {
    runCatching {
        val password = state.store.passwordFor(account.id)
            ?: error("Credenziali mancanti.")
        val provider = Providers.byId(account.providerId)
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, att.filename)
                if (att.contentType.isNotBlank()) put(MediaStore.Downloads.MIME_TYPE, att.contentType)
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/PostaLibera",
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = ctx.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Impossibile creare il file in Download.")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    provider.downloadAttachment(account, password, att, out)
                } ?: error("Impossibile scrivere in Download.")
                values.clear(); values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null); throw e
            }
            "Salvato in Download/PostaLibera/${att.filename}"
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "PostaLibera",
            ).apply { mkdirs() }
            val file = File(dir, att.filename)
            FileOutputStream(file).use { out ->
                provider.downloadAttachment(account, password, att, out)
            }
            "Salvato in Download/PostaLibera/${att.filename}"
        }
    }.getOrElse { it.message ?: "Download allegato fallito." }
}

private suspend fun shareAttachment(
    ctx: Context, state: PostaUiState, account: MailAccount, att: MailAttachment,
): String {
    val fileResult = withContext(Dispatchers.IO) {
        runCatching {
            val password = state.store.passwordFor(account.id)
                ?: error("Credenziali mancanti.")
            val dir = File(ctx.cacheDir, "attachments").apply { mkdirs() }
            val f = File(dir, att.filename.replace(Regex("""[/\\]"""), "_"))
            FileOutputStream(f).use { out ->
                Providers.byId(account.providerId)
                    .downloadAttachment(account, password, att, out)
            }
            f
        }
    }
    val file = fileResult.getOrElse {
        return it.message ?: "Download allegato fallito."
    }
    return runCatching {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = att.contentType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "Condividi allegato"))
        "Allegato pronto da condividere"
    }.getOrElse { it.message ?: "Condivisione fallita." }
}

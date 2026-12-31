package com.davide.postalibera.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.davide.postalibera.AppState
import com.davide.postalibera.OpenRequest
import com.davide.postalibera.data.MailAccount
import com.davide.postalibera.data.MailMessageSummary
import com.davide.postalibera.provider.Providers
import com.davide.postalibera.ui.theme.PostaLiberaTheme
import com.davide.postalibera.ui.theme.isDarkTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PostaApp(onExit: () -> Unit) {
    val ctx = LocalContext.current
    val state = remember { PostaUiState(ctx) }
    val store = state.store
    var background by remember { mutableStateOf(store.background) }
    var themeMode by remember { mutableStateOf(store.themeMode) }
    var palette by remember { mutableStateOf(store.palette) }
    var animated by remember { mutableStateOf(store.animated) }
    var glass by remember { mutableStateOf(store.glassIntensity) }
    var motionEnabled by remember { mutableStateOf(SuiteMotionPrefs.isEnabled(ctx)) }
    var motionStyle by remember { mutableStateOf(SuiteMotionPrefs.style(ctx)) }

    var tab by remember { mutableStateOf(Tab.HOME) }
    var showAppearance by remember { mutableStateOf(false) }
    // Pannello rapido (v1.1.3): pressione lunga sull'ingranaggio,
    // overlay sopra la sezione corrente, hint una tantum.
    var showQuickPanel by remember { mutableStateOf(false) }
    var quickHintSeen by remember {
        mutableStateOf(ctx.getSharedPreferences(
            SuiteMotionPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(QuickPanelLogic.HINT_KEY, false))
    }
    fun dismissQuickHint() {
        quickHintSeen = true
        ctx.getSharedPreferences(
            SuiteMotionPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(QuickPanelLogic.HINT_KEY, true).apply()
    }
    var openMessage by remember { mutableStateOf<MailMessageSummary?>(null) }
    var mailFilterAccountId by remember { mutableStateOf<String?>(null) }
    var confirmExit by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun message(text: String) { scope.launch { snackbar.showSnackbar(text) } }

    val openRequest by OpenRequest.flow.collectAsState()
    LaunchedEffect(openRequest) {
        val req = openRequest ?: return@LaunchedEffect
        if (req.first == "posta") {
            tab = Tab.POSTA
            mailFilterAccountId = req.second
            openMessage = null
            showAppearance = false
            showQuickPanel = false
        }
        OpenRequest.flow.value = null
    }

    BackHandler {
        when {
            showQuickPanel -> showQuickPanel = false
            openMessage != null -> openMessage = null
            showAppearance -> showAppearance = false
            tab != Tab.HOME -> tab = Tab.HOME
            else -> confirmExit = true
        }
    }

    PostaLiberaTheme(background, themeMode, palette, glass) {
      CompositionLocalProvider(
        // SuiteMotion in pausa durante rete/caricamento: contenuto,
        // liste e codici mai disturbati mentre Mail.tm risponde.
        LocalSuiteMotionEnabled provides
            (motionEnabled && rememberSystemAnimationsEnabled() &&
                !state.refreshing && !state.busy),
        LocalSuiteMotionStyle provides motionStyle,
      ) {
        SuiteMotionWarmUp()
        Box(Modifier.fillMaxSize()) {
            AppBackground(
                background, isDarkTheme(themeMode),
                animated && !state.refreshing && !state.busy,
            )
            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    if (openMessage == null && !showAppearance) {
                        SuiteTabBar(
                            items = Tab.entries,
                            selected = tab,
                            label = { it.label },
                            icon = { t ->
                                when (t) {
                                    Tab.HOME -> Icons.Filled.Home
                                    Tab.INDIRIZZI -> Icons.Filled.AlternateEmail
                                    Tab.POSTA -> Icons.Filled.Mail
                                    Tab.IMPOSTAZIONI -> Icons.Filled.Settings
                                }
                            },
                            badge = { t ->
                                if (t == Tab.POSTA) state.totalUnread else 0
                            },
                            onSelect = { tab = it },
                            modifier = Modifier.fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .border(
                                    1.dp, MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(28.dp),
                                ),
                        )
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                  SuiteScreenTransition(
                    when {
                        showAppearance -> 10
                        openMessage != null -> 11
                        else -> tab.ordinal
                    }
                  ) {
                    when {
                        showAppearance -> AppearanceScreen(
                            background = background,
                            onBackground = { background = it; store.background = it },
                            themeMode = themeMode,
                            onThemeMode = { themeMode = it; store.themeMode = it },
                            palette = palette,
                            onPalette = { palette = it; store.palette = it },
                            animated = animated,
                            onAnimated = { animated = it; store.animated = it },
                            glassIntensity = glass,
                            onGlassIntensity = { glass = it; store.glassIntensity = it },
                            motionEnabled = motionEnabled,
                            onMotionEnabled = { motionEnabled = it },
                            motionStyle = motionStyle,
                            onMotionStyle = { motionStyle = it },
                            onBack = { showAppearance = false },
                            onMessage = ::message,
                        )
                        openMessage != null -> MessageDetailScreen(
                            state = state,
                            summary = openMessage!!,
                            onBack = { openMessage = null },
                            onMessage = ::message,
                        )
                        tab == Tab.HOME -> HomeScreen(
                            state = state,
                            onOpenAddresses = { tab = Tab.INDIRIZZI },
                            onOpenMail = { accountId ->
                                mailFilterAccountId = accountId; tab = Tab.POSTA
                            },
                            onOpenMessage = { openMessage = it },
                            onMessage = ::message,
                        )
                        tab == Tab.INDIRIZZI -> AddressesScreen(
                            state = state,
                            onOpenMail = { accountId ->
                                mailFilterAccountId = accountId; tab = Tab.POSTA
                            },
                            onMessage = ::message,
                        )
                        tab == Tab.POSTA -> MailScreen(
                            state = state,
                            filterAccountId = mailFilterAccountId,
                            onFilterChange = { mailFilterAccountId = it },
                            onOpenMessage = { openMessage = it },
                            onMessage = ::message,
                        )
                        else -> SettingsScreen(
                            state = state,
                            onOpenAppearance = { showAppearance = true },
                            onMessage = ::message,
                        )
                    }
                  }
                }
            }
            // Ingranaggio Aspetto suite: quadrato smerigliato, in basso a
            // destra, staccato dal bordo, nessuna zona morta sotto.
            if (openMessage == null && !showAppearance) {
                Box(
                    Modifier.fillMaxSize()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(end = 18.dp, bottom = 112.dp),
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        if (!showQuickPanel &&
                            QuickPanelLogic.shouldShowHint(quickHintSeen)) {
                            Row(
                                Modifier.padding(bottom = 8.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme
                                        .surfaceContainerHigh.copy(alpha = 0.95f))
                                    .padding(start = 12.dp, end = 4.dp,
                                        top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Tieni premuto: pannello rapido",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1, softWrap = false)
                                Box(
                                    Modifier.size(32.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { dismissQuickHint() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Filled.Close,
                                        contentDescription = "Chiudi suggerimento",
                                        modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        val gearInteraction = remember { MutableInteractionSource() }
                        Box(
                            Modifier.size(64.dp)
                                .suitePressScale(gearInteraction, small = true)
                                .shadow(10.dp, RoundedCornerShape(22.dp))
                                .clip(RoundedCornerShape(22.dp))
                                .background(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.82f)
                                )
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                    RoundedCornerShape(22.dp),
                                )
                                .combinedClickable(
                                    interactionSource = gearInteraction,
                                    indication = null,
                                    onClick = { showAppearance = true },
                                    onLongClick = {
                                        dismissQuickHint()
                                        showQuickPanel = true
                                    },
                                    onLongClickLabel = "Apri pannello rapido",
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Filled.Settings, contentDescription = "Aspetto",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }
                }
            }
            // Pannello rapido sopra la sezione corrente: cambi immediati,
            // caselle/messaggi/codici e sezione intatti.
            QuickPanelSheet(
                visible = showQuickPanel && !showAppearance && openMessage == null,
                themeMode = themeMode,
                onThemeMode = { themeMode = it; store.themeMode = it },
                motionEnabled = motionEnabled,
                onMotionEnabled = {
                    motionEnabled = it
                    SuiteMotionPrefs.setEnabled(ctx, it)
                },
                motionStyle = motionStyle,
                onMotionStyle = {
                    motionStyle = it
                    SuiteMotionPrefs.setStyle(ctx, it)
                },
                background = background,
                onBackground = { background = it; store.background = it },
                onOpenAppearance = {
                    showQuickPanel = false
                    showAppearance = true
                },
                onDismiss = { showQuickPanel = false },
            )
        }
        if (confirmExit) {
            AlertDialog(
                onDismissRequest = { confirmExit = false },
                title = { Text("Uscire da PostaLibera?", maxLines = 1, softWrap = false) },
                text = { Text("Il controllo periodico delle notifiche continua in background.") },
                confirmButton = {
                    SuiteTextButton(onClick = { confirmExit = false; onExit() }) {
                        Text("Esci", maxLines = 1, softWrap = false)
                    }
                },
                dismissButton = {
                    SuiteTextButton(onClick = { confirmExit = false }) {
                        Text("Resta", maxLines = 1, softWrap = false)
                    }
                },
            )
        }
      }
    }
}

@Composable
fun ScreenHeader(title: String, subtitle: String) {
    Column {
        Text(
            title, style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
        )
        Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, softWrap = false)
    }
}

fun screenPadding(): PaddingValues = PaddingValues(
    start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp,
)

@Composable
private fun HomeScreen(
    state: PostaUiState,
    onOpenAddresses: () -> Unit,
    onOpenMail: (String?) -> Unit,
    onOpenMessage: (MailMessageSummary) -> Unit,
    onMessage: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var showCreate by remember { mutableStateOf(false) }
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = insets.calculateTopPadding() + 12.dp, bottom = 120.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenHeader("PostaLibera", "Caselle separate per la tua privacy") }
        item {
            SuiteCard {
                CardTitle("Le tue caselle")
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    StatBox("${state.activeAccounts.size}", "indirizzi attivi")
                    StatBox("${state.totalUnread}", "non letti")
                    StatBox(
                        "${state.accounts.count { it.archived }}", "archiviati",
                    )
                }
                if (state.accounts.isEmpty()) {
                    BodyText(
                        "Crea il primo indirizzo temporaneo e usalo per newsletter e " +
                            "registrazioni: la posta arriva qui, la tua casella vera resta pulita."
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuiteButton("Nuovo indirizzo", { showCreate = true }, icon = Icons.Filled.Add)
                    SuiteOutlinedButton(
                        if (state.refreshing) "Controllo…" else "Controlla posta",
                        {
                            scope.launch { onMessage(state.refresh()) }
                        },
                        enabled = !state.refreshing && state.activeAccounts.isNotEmpty(),
                        icon = Icons.Filled.Refresh,
                    )
                }
                if (state.refreshing) CircularProgressIndicator()
                state.lastError?.let { WarningText(it) }
            }
        }
        if (state.allMessages.isNotEmpty()) {
            item { CardTitle("Ultimi messaggi") }
            items(state.allMessages.take(5), key = { it.accountId + it.id }) { m ->
                MessageRow(
                    state = state, message = m,
                    onClick = { onOpenMessage(m) },
                )
            }
            item {
                SuiteOutlinedButton("Apri tutta la posta", { onOpenMail(null) }, icon = Icons.Filled.Inbox)
            }
        }
        item {
            SuiteCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Shield, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    CardTitle("Provider: ${Providers.mailTm.displayName}")
                }
                BodyText(Providers.mailTm.description)
                MutedText(
                    "Sola ricezione, domini condivisi: alcuni servizi possono bloccarli. " +
                        "Non usarli per account importanti o recupero password critico."
                )
                SuiteOutlinedButton(
                    "Visita mail.tm",
                    {
                        runCatching {
                            ctx.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://mail.tm"))
                            )
                        }
                    },
                    icon = Icons.Filled.OpenInNew,
                )
            }
        }
        item {
            SuiteCard {
                CardTitle("Come funziona")
                BodyText("1. Crea un indirizzo per ogni servizio e dagli un'etichetta.")
                BodyText("2. Registrati con quell'indirizzo: conferma e codici arrivano in Posta.")
                BodyText("3. Se arriva spam, archivia o elimina l'indirizzo: la tua email vera non è mai stata esposta.")
                SuiteOutlinedButton("Gestisci indirizzi", onOpenAddresses, icon = Icons.Filled.AlternateEmail)
            }
        }
    }
    if (showCreate) {
        CreateAccountDialog(
            state = state,
            onDismiss = { showCreate = false },
            onCreated = { account ->
                showCreate = false
                copyToClipboard(ctx, "Indirizzo PostaLibera", account.address)
                onMessage("Creato e copiato: ${account.address}")
            },
            onMessage = onMessage,
        )
    }
}

@Composable
private fun StatBox(value: String, label: String) {
    Column {
        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        MutedText(label)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddressesScreen(
    state: PostaUiState,
    onOpenMail: (String?) -> Unit,
    onMessage: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var showCreate by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("attivi") }
    var editing by remember { mutableStateOf<MailAccount?>(null) }
    var deleting by remember { mutableStateOf<MailAccount?>(null) }
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()

    val shown = state.accounts.filter { a ->
        (when (filter) {
            "attivi" -> !a.archived
            "archiviati" -> a.archived
            else -> true
        }) && (search.isBlank() ||
            a.address.contains(search, true) || a.label.contains(search, true) ||
            a.notes.contains(search, true))
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = insets.calculateTopPadding() + 12.dp, bottom = 120.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenHeader("Indirizzi", "Una casella separata per ogni servizio") }
        item {
            SuiteButton(
                "Nuovo indirizzo", { showCreate = true },
                Modifier.fillMaxWidth(), icon = Icons.Filled.Add,
            )
        }
        item {
            OutlinedTextField(
                value = search, onValueChange = { search = it },
                label = { Text("Cerca etichetta, indirizzo o note") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("attivi" to "Attivi", "archiviati" to "Archiviati", "tutti" to "Tutti")
                    .forEach { (key, label) ->
                        SuiteFilterChip(
                            selected = filter == key, onClick = { filter = key },
                            label = { Text(label, maxLines = 1, softWrap = false) },
                        )
                    }
            }
        }
        if (shown.isEmpty()) {
            item {
                SuiteCard {
                    BodyText(
                        if (state.accounts.isEmpty())
                            "Nessun indirizzo ancora: creane uno con il pulsante qui sopra."
                        else "Nessun indirizzo con questo filtro/ricerca."
                    )
                }
            }
        }
        items(shown, key = { it.id }) { account ->
            SuiteCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            account.label.ifBlank { "Senza etichetta" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            account.address, style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (account.unreadCount > 0 && !account.archived) {
                        Badge { Text(account.unreadCount.toString()) }
                        Spacer(Modifier.width(6.dp))
                    }
                    SuiteIconButton(onClick = {
                        copyToClipboard(ctx, "Indirizzo PostaLibera", account.address)
                        onMessage("Indirizzo copiato")
                    }) { Icon(Icons.Filled.ContentCopy, contentDescription = "Copia indirizzo") }
                }
                if (account.notes.isNotBlank()) MutedText(account.notes)
                MutedText(
                    "Creato il ${formatDate(account.createdAt)} · ${Providers.byId(account.providerId).displayName}" +
                        if (account.archived) " · archiviato" else ""
                )
                if (account.lastCheckedAt > 0) {
                    MutedText("Ultimo controllo: ${formatDayTime(account.lastCheckedAt)}")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!account.archived) {
                        SuiteButton("Posta", { onOpenMail(account.id) }, icon = Icons.Filled.Mail)
                    }
                    SuiteOutlinedButton("Modifica", { editing = account }, icon = Icons.Filled.Edit)
                }
                ToggleRow(
                    title = "Notifiche per questo indirizzo",
                    subtitle = if (account.archived) "Indirizzo archiviato: nessun controllo"
                    else "Controllo periodico in background",
                    checked = account.notificationsEnabled && !account.archived,
                    onCheckedChange = { on ->
                        state.updateAccount(account.copy(notificationsEnabled = on))
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuiteOutlinedButton(
                        if (account.archived) "Ripristina" else "Archivia",
                        {
                            state.updateAccount(account.copy(archived = !account.archived))
                            onMessage(
                                if (account.archived) "Indirizzo ripristinato"
                                else "Indirizzo archiviato (niente più controlli)"
                            )
                        },
                        icon = if (account.archived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                    )
                    SuiteOutlinedButton(
                        "Elimina", { deleting = account }, icon = Icons.Filled.Delete,
                    )
                }
            }
        }
    }

    if (showCreate) {
        CreateAccountDialog(
            state = state,
            onDismiss = { showCreate = false },
            onCreated = { account ->
                showCreate = false
                copyToClipboard(ctx, "Indirizzo PostaLibera", account.address)
                onMessage("Creato e copiato: ${account.address}")
            },
            onMessage = onMessage,
        )
    }
    editing?.let { account ->
        EditAccountDialog(
            account = account,
            onDismiss = { editing = null },
            onSave = { label, notes ->
                state.updateAccount(account.copy(label = label, notes = notes))
                editing = null
                onMessage("Indirizzo aggiornato")
            },
        )
    }
    deleting?.let { account ->
        DeleteAccountDialog(
            state = state, account = account,
            onDismiss = { deleting = null },
            onDone = { msg -> deleting = null; onMessage(msg) },
        )
    }
}

@Composable
fun CreateAccountDialog(
    state: PostaUiState,
    onDismiss: () -> Unit,
    onCreated: (MailAccount) -> Unit,
    onMessage: (String) -> Unit,
) {
    var label by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var custom by remember { mutableStateOf("") }
    var notifications by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Nuovo indirizzo", maxLines = 1, softWrap = false) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MutedText(
                    "Provider ${Providers.mailTm.displayName}: dominio condiviso assegnato " +
                        "dal servizio, sola ricezione."
                )
                OutlinedTextField(
                    value = label, onValueChange = { label = it },
                    label = { Text("Etichetta (es. nome del servizio)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it },
                    label = { Text("Note (facoltative)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it.lowercase().filter { c -> c.isLetterOrDigit() || c in "._-" } },
                    label = { Text("Nome personalizzato (facoltativo)") },
                    supportingText = { Text("Parte prima della @; vuoto = casuale") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                ToggleRow(
                    "Notifiche", "Avvisami quando arriva posta qui",
                    notifications, { notifications = it },
                )
                error?.let { WarningText(it) }
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Creazione su Mail.tm…")
                    }
                }
            }
        },
        confirmButton = {
            SuiteTextButton(
                enabled = !busy,
                onClick = {
                    busy = true; error = null
                    scope.launch {
                        val result = state.createAccount(
                            label, notes, custom.ifBlank { null }, notifications,
                        )
                        busy = false
                        result.onSuccess { onCreated(it) }
                            .onFailure { error = it.message ?: "Creazione non riuscita." }
                    }
                },
            ) { Text("Crea indirizzo", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            SuiteTextButton(onClick = onDismiss, enabled = !busy) {
                Text("Annulla", maxLines = 1, softWrap = false)
            }
        },
    )
}

@Composable
private fun EditAccountDialog(
    account: MailAccount,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var label by remember { mutableStateOf(account.label) }
    var notes by remember { mutableStateOf(account.notes) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Modifica indirizzo", maxLines = 1, softWrap = false) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MutedText(account.address)
                OutlinedTextField(
                    value = label, onValueChange = { label = it },
                    label = { Text("Etichetta") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it },
                    label = { Text("Note") }, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            SuiteTextButton(onClick = { onSave(label.trim(), notes.trim()) }) {
                Text("Salva", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            SuiteTextButton(onClick = onDismiss) { Text("Annulla", maxLines = 1, softWrap = false) }
        },
    )
}

@Composable
private fun DeleteAccountDialog(
    state: PostaUiState, account: MailAccount,
    onDismiss: () -> Unit, onDone: (String) -> Unit,
) {
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Eliminare l'indirizzo?", maxLines = 1, softWrap = false) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BodyText(account.address)
                MutedText(
                    "«Solo da PostaLibera» rimuove indirizzo e credenziali da questo " +
                        "telefono. «Anche dal provider» elimina l'account su Mail.tm: " +
                        "irreversibile, la posta non sarà più recuperabile."
                )
                error?.let { WarningText(it) }
                if (busy) CircularProgressIndicator()
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                SuiteTextButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            val r = state.deleteRemote(account)
                            busy = false
                            r.onSuccess { onDone("Account eliminato anche da Mail.tm") }
                                .onFailure { error = it.message }
                        }
                    },
                ) {
                    Text(
                        "Elimina anche dal provider",
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1, softWrap = false,
                    )
                }
                SuiteTextButton(
                    enabled = !busy,
                    onClick = {
                        state.deleteLocal(account)
                        onDone("Rimosso da PostaLibera")
                    },
                ) { Text("Solo da PostaLibera", maxLines = 1, softWrap = false) }
            }
        },
        dismissButton = {
            SuiteTextButton(onClick = onDismiss, enabled = !busy) {
                Text("Annulla", maxLines = 1, softWrap = false)
            }
        },
    )
}

package com.davide.postalibera.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.davide.postalibera.AppState
import com.davide.postalibera.core.MailCheckWorker
import com.davide.postalibera.core.Notifications
import com.davide.postalibera.provider.Providers
import com.davide.postalibera.ui.theme.AppPalette
import com.davide.postalibera.ui.theme.BackgroundStyle
import com.davide.postalibera.ui.theme.ThemeMode
import kotlinx.coroutines.launch

/**
 * Sezione Impostazioni: notifiche, provider, sicurezza, Le tue
 * app, Aggiornamenti, Condividi app, Info e log copiabile, come
 * prima. Testa fissa con stato sopra, qui solo contenuto.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: PostaUiState,
    onOpenAppearance: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val store = state.store
    val scope = rememberCoroutineScope()
    var notifyGlobal by remember { mutableStateOf(store.notificationsGlobal) }
    var interval by remember { mutableStateOf(store.checkIntervalMinutes) }
    var showContent by remember { mutableStateOf(store.showNotificationContent) }
    var permissionGranted by remember { mutableStateOf(Notifications.canPost(ctx)) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionGranted = granted
        onMessage(
            if (granted) "Permesso notifiche concesso"
            else "Permesso notifiche negato: niente avvisi"
        )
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
                CardTitle("Notifiche")
                ToggleRow(
                    "Controllo periodico",
                    "WorkManager in background, solo con rete. Android può ritardarlo " +
                        "(batteria/Doze): non è istantaneo.",
                    notifyGlobal,
                ) { on ->
                    notifyGlobal = on
                    store.notificationsGlobal = on
                    MailCheckWorker.schedule(ctx)
                    if (on && !permissionGranted && Build.VERSION.SDK_INT >= 33) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                Text("Ogni quanto controllare", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(15L to "15 min", 30L to "30 min", 60L to "1 ora", 180L to "3 ore")
                        .forEach { (minutes, label) ->
                            SuiteFilterChip(
                                selected = interval == minutes,
                                onClick = {
                                    interval = minutes
                                    store.checkIntervalMinutes = minutes
                                    MailCheckWorker.schedule(ctx)
                                },
                                label = { Text(label, maxLines = 1, softWrap = false) },
                            )
                        }
                }
                MutedText("15 minuti è il minimo consentito da Android per questo tipo di controllo.")
                ToggleRow(
                    "Mostra oggetto e mittente",
                    "Spento (consigliato): la notifica dice solo che c'è nuova posta.",
                    showContent,
                ) { on ->
                    showContent = on
                    store.showNotificationContent = on
                }
                if (!permissionGranted && Build.VERSION.SDK_INT >= 33) {
                    WarningText("Permesso notifiche non concesso: gli avvisi non compaiono.")
                    SuiteOutlinedButton(
                        "Concedi permesso notifiche",
                        { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        icon = Icons.Filled.Notifications,
                    )
                }
                SuiteOutlinedButton(
                    "Controlla ora",
                    { scope.launch { onMessage(state.refresh()) } },
                    enabled = !state.refreshing,
                    icon = Icons.Filled.Refresh,
                )
                MutedText(
                    "Le notifiche si attivano/disattivano anche per singolo indirizzo " +
                        "nella sezione Caselle. Gli indirizzi archiviati non vengono controllati."
                )
            }
        }
        item {
            SuiteCard {
                CardTitle("Provider")
                BodyText("Attivo: ${Providers.mailTm.displayName} — ${Providers.mailTm.description}")
                MutedText(
                    "Architettura a provider modulare: in futuro si potrà collegare un " +
                        "dominio personale (es. Cloudflare Workers) senza rifare l'app. " +
                        "Nella v1 quel provider non è ancora incluso."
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
                CardTitle("Sicurezza e privacy")
                BodyText(
                    "• Password degli indirizzi cifrate sul telefono (AES-GCM, chiave in " +
                        "Android KeyStore) e backup disattivato.\n" +
                        "• HTML delle email con JavaScript disattivato e contenuti remoti " +
                        "bloccati: niente pixel di tracciamento.\n" +
                        "• L'app parla solo con le API del provider e con i link che apri tu.\n" +
                        "• La posta vive sui server del provider: chi controlla il dominio " +
                        "non sei tu, quindi niente account importanti su questi indirizzi."
                )
            }
        }
        item {
            SuiteCard {
                CardTitle("Aspetto")
                BodyText("Sfondo, tema Chiaro/Scuro/Sistema, palette Material You e vetro, come nelle altre app della suite.")
                SuiteButton("Apri Aspetto", onOpenAppearance, icon = Icons.Filled.Settings)
            }
        }
        item { SuiteAppsCard(onMessage) }
        item { SuiteUpdateCard(onMessage) }
        item { ShareAppCard(onMessage) }
        item { InfoCard() }
        item { LogCard(onMessage) }
    }
}

private data class SuiteApp(val name: String, val pkg: String, val desc: String)

private val suiteApps = listOf(
    SuiteApp("GuidedDebloat", "com.example.guideddebloat", "Debloat guidato e trasferimento"),
    SuiteApp("All the Way Transfer", "com.davide.allthewaytransfer", "Passaggio dati Android-Android"),
    SuiteApp("VoceLibera", "com.davide.vocelibera", "Separazione voce e base"),
    SuiteApp("TrascriviLibera", "com.davide.trascrivilibera", "Trascrizione offline"),
    SuiteApp("AudioLibera", "com.davide.audiolibera", "Editor audio"),
    SuiteApp("VideoLibera", "com.davide.videolibera", "Convertitore, editor e karaoke video"),
    SuiteApp("KaraokeLibera", "com.davide.karaokelibera", "Karaoke live"),
    SuiteApp("OrariLibera", "com.davide.orarilibera", "Turni e calendario"),
    SuiteApp("PostaLibera", "com.davide.postalibera", "Caselle email separate (questa app)"),
)

@Composable
private fun SuiteAppsCard(onMessage: (String) -> Unit) {
    val ctx = LocalContext.current
    val installed = remember {
        suiteApps.associate {
            it.pkg to (ctx.packageManager.getLaunchIntentForPackage(it.pkg) != null)
        }
    }
    SuiteCard {
        CardTitle("Le tue app")
        MutedText("La suite: stesso aspetto e stesso ingranaggio in ogni app.")
        suiteApps.forEach { app ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        app.name, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, softWrap = false,
                    )
                    MutedText(app.desc)
                }
                if (app.pkg == ctx.packageName) {
                    MutedText("Sei qui")
                } else if (installed[app.pkg] == true) {
                    SuiteButton("Apri", {
                        val intent = ctx.packageManager.getLaunchIntentForPackage(app.pkg)
                        if (intent != null) ctx.startActivity(intent)
                        else onMessage("${app.name} non avviabile")
                    })
                } else {
                    MutedText("Non installata")
                }
            }
        }
    }
}

@Composable
private fun InfoCard() {
    SuiteCard {
        CardTitle("Info, limiti e licenze")
        BodyText(
            "• PostaLibera v1.2.0: interfaccia riorganizzata (piano UI suite): stato sempre visibile in testa e menu \"Cosa vuoi fare?\" con una sezione alla volta (Caselle prima schermata, Messaggi, Codici, Impostazioni); ingranaggio Aspetto flottante sopra la barra di sistema, etichette intere, ricerche/filtri/testo codici in memoria cambiando sezione. Nessuna funzione rimossa. v1.1.3: pannello rapido con pressione lunga sull'ingranaggio (tema, animazioni e sfondo al volo restando nella sezione; caselle, messaggi e codici intatti); v1.1.2 corretta la prima schermata spostata a destra all'apertura; nuova icona suite; animazioni interfaccia SuiteMotion (Fluido predefinito, Morbido/Vivace in Aspetto; liste, email e codici mai animati). Aggregatore di caselle separate per newsletter e " +
                "registrazioni, codice originale, senza pubblicità.\n" +
                "• Provider v1 Mail.tm (mail.tm): indirizzi gratuiti su domini condivisi, " +
                "sola ricezione, nessun invio. Alcuni servizi bloccano i domini " +
                "temporanei; la disponibilità dipende da Mail.tm.\n" +
                "• Notifiche: controllo WorkManager minimo 15 minuti, non esatto; " +
                "restrizioni batteria del produttore possono ritardarlo o fermarlo " +
                "se l'app viene messa in sospensione profonda.\n" +
                "• Allegati: salvataggio in Download/PostaLibera o condivisione; " +
                "aprili solo se ti fidi del mittente.\n" +
                "• Futuro: provider con dominio personale (Cloudflare Workers) " +
                "previsto dall'architettura, non incluso nella v1.\n" +
                "• Licenze: PostaLibera GPL-3.0; AndroidX/Compose/WorkManager e " +
                "OkHttp Apache-2.0. Sfondi Tech e Stile PS2 nerd disegni originali."
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogCard(onMessage: (String) -> Unit) {
    val ctx = LocalContext.current
    var logText by remember { mutableStateOf(AppState.logText()) }
    SuiteCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Log tecnico", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            SuiteOutlinedButton(
                "Copia log",
                {
                    logText = AppState.logText()
                    copyToClipboard(ctx, "PostaLibera log", logText)
                    onMessage("Log copiato")
                },
                icon = Icons.Filled.ContentCopy,
            )
        }
        Box(
            Modifier.fillMaxWidth().heightIn(max = 260.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                logText.ifBlank { "—" },
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace, fontSize = 11.sp,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SuiteOutlinedButton("Aggiorna", { logText = AppState.logText() })
            SuiteOutlinedButton("Svuota log", {
                AppState.clearLog(); logText = AppState.logText()
            })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(
    background: BackgroundStyle, onBackground: (BackgroundStyle) -> Unit,
    themeMode: ThemeMode, onThemeMode: (ThemeMode) -> Unit,
    palette: AppPalette, onPalette: (AppPalette) -> Unit,
    animated: Boolean, onAnimated: (Boolean) -> Unit,
    glassIntensity: Float, onGlassIntensity: (Float) -> Unit,
    motionEnabled: Boolean = true,
    onMotionEnabled: (Boolean) -> Unit = {},
    motionStyle: MotionStyle = MotionStyle.DEFAULT,
    onMotionStyle: (MotionStyle) -> Unit = {},
    onBack: () -> Unit, onMessage: (String) -> Unit,
) {
    val ctxForMotion = LocalContext.current
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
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
                    "Aspetto", style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                )
                Text(
                    "Sfondo, tema, colori e le tue app",
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, softWrap = false,
                )
            }
        }
        SuiteCard {
            Text("Animazioni interfaccia", style = MaterialTheme.typography.titleLarge)
            ToggleRow(
                "Movimento a molla SuiteMotion",
                "Pressione, cambio sezione e card. Liste messaggi, contenuto " +
                    "email e codici restano fermi; in pausa durante la rete.",
                motionEnabled,
            ) {
                SuiteMotionPrefs.setEnabled(ctxForMotion, it)
                onMotionEnabled(it)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MotionStyle.entries.forEach { style ->
                    SuiteFilterChip(
                        selected = motionStyle == style,
                        onClick = {
                            SuiteMotionPrefs.setStyle(ctxForMotion, style)
                            onMotionStyle(style)
                        },
                        label = { Text(style.label, maxLines = 1, softWrap = false) },
                    )
                }
            }
            MutedText(motionStyle.desc)
        }
        SuiteCard {
            CardTitle("Sfondo")
            BackgroundStyle.entries.forEach { style ->
                val selected = background == style
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .border(
                            if (selected) 2.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(20.dp),
                        )
                        .suiteClickable { onBackground(style) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BackgroundPreview(style)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            style.label, style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, softWrap = false,
                        )
                        MutedText(style.desc)
                    }
                    if (selected) Text("✓", style = MaterialTheme.typography.titleLarge)
                }
            }
            ToggleRow(
                "Animazioni sfondo", "Movimento leggero dei cerchi/prismi",
                animated, onAnimated,
            )
            Text("Intensità vetro", style = MaterialTheme.typography.titleMedium)
            Slider(
                value = glassIntensity, onValueChange = onGlassIntensity,
                valueRange = 0f..1f,
            )
        }
        SuiteCard {
            CardTitle("Tema")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThemeMode.entries.forEach { mode ->
                    SuiteFilterChip(
                        selected = themeMode == mode, onClick = { onThemeMode(mode) },
                        label = { Text(mode.label, maxLines = 1, softWrap = false) },
                    )
                }
            }
            CardTitle("Palette")
            AppPalette.entries.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .suiteClickable { onPalette(p) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(28.dp).clip(CircleShape).background(p.seed)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (p == AppPalette.DYNAMIC) "Sistema (Material You)" else p.label,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f), maxLines = 1, softWrap = false,
                    )
                    if (palette == p) Text("✓", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        SuiteAppsCard(onMessage)
        ShareAppCard(onMessage)
    }
}

@Composable
internal fun BackgroundPreview(
    style: BackgroundStyle,
    modifier: Modifier = Modifier.size(width = 72.dp, height = 52.dp),
) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                when (style) {
                    BackgroundStyle.MINIMALE -> Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.surfaceContainer,
                        )
                    )
                    BackgroundStyle.CERCHI -> Brush.linearGradient(
                        listOf(Color(0xFF1D2B64), Color(0xFF3A1C71), Color(0xFF0E4D45))
                    )
                    BackgroundStyle.TECH -> Brush.verticalGradient(
                        listOf(Color(0xFF02040F), Color(0xFF0A1B4D))
                    )
                    BackgroundStyle.PS2NERD -> Brush.radialGradient(
                        listOf(Color(0xFF12307E), Color(0xFF02040F))
                    )
                }
            )
    )
}

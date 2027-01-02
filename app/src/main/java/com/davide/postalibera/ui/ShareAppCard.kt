package com.davide.postalibera.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.davide.postalibera.AppState
import com.davide.postalibera.share.ShareAppManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Condividi PostaLibera: APK base+split via menu di sistema o Download.
 * Il QR locale delle altre app della suite non e' incluso nella v1.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShareAppCard(onMessage: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var prepared by remember { mutableStateOf<ShareAppManager.Prepared?>(null) }
    var busy by remember { mutableStateOf(false) }
    val shareInteraction = remember { MutableInteractionSource() }
    val saveInteraction = remember { MutableInteractionSource() }
    val copyInteraction = remember { MutableInteractionSource() }

    val writePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) onMessage("Permesso negato: salvataggio in Download non possibile")
    }

    LaunchedEffect(Unit) {
        prepared = withContext(Dispatchers.IO) {
            runCatching { ShareAppManager.prepare(ctx) }
                .onFailure { AppState.addLog("CondividiApp: preparazione fallita: ${it.message}") }
                .getOrNull()
        }
    }

    Card(
        Modifier.fillMaxWidth().suiteExpand(), shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Condividi PostaLibera", style = MaterialTheme.typography.titleLarge)
            val item = prepared
            if (item == null) {
                Text("Preparazione APK…", style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(
                    "PostaLibera v${item.versionName} · " +
                        "${ShareAppManager.formatSize(item.totalApkSize)} · " +
                        if (item.hasSplits) "base + ${item.splitCount} split (da installare insieme)"
                        else "APK singolo",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "SHA-256: ${item.packageSha256}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace, fontSize = 10.sp,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        modifier = Modifier.suitePressScale(shareInteraction),
                        interactionSource = shareInteraction,
                        enabled = !busy,
                        onClick = {
                            runCatching {
                                ctx.startActivity(
                                    ShareAppManager.shareChooserIntent(ctx, item))
                            }.onFailure { onMessage("Condivisione fallita: ${it.message}") }
                        },
                    ) { Text("Condividi APK", maxLines = 1, softWrap = false) }
                    OutlinedButton(
                        modifier = Modifier.suitePressScale(saveInteraction),
                        interactionSource = saveInteraction,
                        enabled = !busy,
                        onClick = {
                            if (Build.VERSION.SDK_INT <= 28 &&
                                ContextCompat.checkSelfPermission(
                                    ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                writePermLauncher.launch(
                                    Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                return@OutlinedButton
                            }
                            busy = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching { ShareAppManager.saveToDownloads(ctx, item) }
                                }
                                busy = false
                                result.onSuccess { onMessage("Salvato in $it") }
                                    .onFailure {
                                        AppState.addLog("CondividiApp: Download fallito: ${it.message}")
                                        onMessage("Salvataggio fallito: ${it.message}")
                                    }
                            }
                        },
                    ) { Text("Salva in Download", maxLines = 1, softWrap = false) }
                }
                OutlinedButton(
                    modifier = Modifier.suitePressScale(copyInteraction),
                    interactionSource = copyInteraction,
                    onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("SHA-256 PostaLibera", item.packageSha256))
                    onMessage("SHA-256 copiato")
                }) { Text("Copia SHA-256", maxLines = 1, softWrap = false) }
                Text(
                    "Il QR locale delle altre app della suite qui non c'è ancora: " +
                        "usa Condividi APK o Salva in Download.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

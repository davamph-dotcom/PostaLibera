package com.davide.postalibera.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.davide.postalibera.ui.theme.BackgroundStyle
import com.davide.postalibera.ui.theme.ThemeMode

/** Logica pura del pannello rapido (testabile JVM), come VideoLibera/CasaLibera/KaraokeLibera. */
object QuickPanelLogic {
    const val HINT_KEY = "quick_panel_hint_seen"
    const val DISMISS_DRAG_PX = 260f
    val themeOrder: List<ThemeMode> = listOf(
        ThemeMode.CHIARO, ThemeMode.SCURO, ThemeMode.SISTEMA)
    fun shouldShowHint(seen: Boolean): Boolean = !seen
    fun shouldDismissOnDrag(offsetPx: Float): Boolean =
        offsetPx > DISMISS_DRAG_PX
    fun shortBackgroundLabel(style: BackgroundStyle): String =
        when (style) {
            BackgroundStyle.MINIMALE -> "Minimale"
            BackgroundStyle.CERCHI -> "Cerchi"
            BackgroundStyle.TECH -> "Tech"
            BackgroundStyle.PS2NERD -> "PS2"
        }
}

/**
 * Pannello rapido PostaLibera (v1.1.3): pressione lunga
 * sull'ingranaggio flottante. Tema, animazioni e sfondo con effetto
 * immediato restando sulla sezione corrente: Caselle, messaggi,
 * codici e notifiche non vengono toccati (è solo un overlay
 * giù dall'impugnatura, Indietro (gestito dal chiamante).
 */
@Composable
fun QuickPanelSheet(
    visible: Boolean,
    themeMode: ThemeMode, onThemeMode: (ThemeMode) -> Unit,
    motionEnabled: Boolean, onMotionEnabled: (Boolean) -> Unit,
    motionStyle: MotionStyle, onMotionStyle: (MotionStyle) -> Unit,
    background: BackgroundStyle, onBackground: (BackgroundStyle) -> Unit,
    onOpenAppearance: () -> Unit,
    onDismiss: () -> Unit,
) {
    val motionOn = LocalSuiteMotionEnabled.current
    val tokens = rememberMotionTokens()
    var dragY by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(visible) { if (!visible) dragY = 0f }
    AnimatedVisibility(
        visible = visible,
        enter = if (motionOn) fadeIn(tokens.softSpring) else EnterTransition.None,
        exit = if (motionOn) fadeOut(tokens.softSpring) else ExitTransition.None,
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onDismiss() }
            )
            AnimatedVisibility(
                visible = visible,
                enter = if (motionOn) slideInVertically(
                    animationSpec = tokens.slideSpring,
                    initialOffsetY = { it },
                ) else EnterTransition.None,
                exit = if (motionOn) slideOutVertically(
                    animationSpec = tokens.slideSpring,
                    targetOffsetY = { it },
                ) else ExitTransition.None,
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                val bottomInset = WindowInsets.systemBars
                    .asPaddingValues().calculateBottomPadding()
                Column(
                    Modifier.fillMaxWidth()
                        .graphicsLayer { translationY = dragY.coerceAtLeast(0f) }
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(MaterialTheme.colorScheme
                            .surfaceContainerLow.copy(alpha = 0.97f))
                        .border(1.dp, MaterialTheme.colorScheme
                            .outlineVariant.copy(alpha = 0.6f),
                            RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .padding(start = 20.dp, end = 20.dp, top = 10.dp,
                            bottom = bottomInset + 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(
                        Modifier.fillMaxWidth()
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragEnd = {
                                        if (QuickPanelLogic.shouldDismissOnDrag(dragY))
                                            onDismiss()
                                        dragY = 0f
                                    },
                                    onDragCancel = { dragY = 0f },
                                ) { change, dragAmount ->
                                    change.consume()
                                    dragY = (dragY + dragAmount).coerceAtLeast(0f)
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(width = 44.dp, height = 5.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme
                                    .onSurfaceVariant.copy(alpha = 0.45f))
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("Pannello rapido",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.Start))
                        Text("Le scelte frequenti, senza entrare in Aspetto",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Start))
                    }
                    Text("Tema", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        QuickPanelLogic.themeOrder.forEach { mode ->
                            SuiteFilterChip(
                                selected = themeMode == mode,
                                onClick = { onThemeMode(mode) },
                                label = { Text(mode.label, maxLines = 1, softWrap = false) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Animazioni",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f))
                        Switch(checked = motionEnabled, onCheckedChange = onMotionEnabled)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MotionStyle.entries.forEach { style ->
                            SuiteFilterChip(
                                selected = motionStyle == style,
                                onClick = { onMotionStyle(style) },
                                enabled = motionEnabled,
                                label = { Text(style.label, maxLines = 1, softWrap = false) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Text("Sfondo", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BackgroundStyle.entries.forEach { style ->
                            val selected = background == style
                            Column(
                                Modifier.weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .border(
                                        if (selected) 2.5.dp else 1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(16.dp))
                                    .suiteClickable { onBackground(style) }
                                    .padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                BackgroundPreview(style,
                                    Modifier.fillMaxWidth().height(44.dp))
                                Text(
                                    (if (selected) "✓ " else "") +
                                        QuickPanelLogic.shortBackgroundLabel(style),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else null,
                                    maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    TextButton(
                        onClick = onOpenAppearance,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text("Apri Aspetto completo  ›",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

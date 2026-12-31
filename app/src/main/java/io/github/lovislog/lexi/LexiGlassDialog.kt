package io.github.lovislog.lexi

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/**
 * Unified Apple Liquid Glass modal dialog replacing stock Material AlertDialogs across Lexi.
 * Locks its vertical IME inset the instant [close] begins so hiding the keyboard never causes
 * the dismissing dialog to bounce around on screen.
 */
@Composable
internal fun LexiGlassDialog(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    actions: (@Composable RowScope.(close: () -> Unit) -> Unit)? = null,
    content: (@Composable ColumnScope.(close: () -> Unit) -> Unit)? = null,
) {
    var closing by remember { mutableStateOf(false) }
    val visibility = remember { MutableTransitionState(false).apply { targetState = true } }
    val dismiss by rememberUpdatedState(onDismiss)
    val glass = LocalLexiGlass.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val liveImeBottomPx = WindowInsets.ime.getBottom(density)
    var frozenImeBottomPx by remember { mutableIntStateOf(liveImeBottomPx) }
    if (!closing) {
        frozenImeBottomPx = liveImeBottomPx
    }

    fun close() {
        if (closing) return
        closing = true
        focus.clearFocus(force = true)
        keyboard?.hide()
        visibility.targetState = false
    }
    LaunchedEffect(closing, visibility.isIdle) {
        if (closing && visibility.isIdle) dismiss()
    }

    Dialog(
        onDismissRequest = ::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        SideEffect { (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f) }
        val bottomInsetDp = with(density) { frozenImeBottomPx.toDp() }
        Box(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(
                visibleState = visibility,
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(115)),
            ) {
                Box(
                    Modifier.fillMaxSize()
                        .background(glass.sheetScrim)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { close() },
                )
            }
            Box(
                Modifier.fillMaxSize().padding(bottom = bottomInsetDp),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedVisibility(
                    visibleState = visibility,
                    enter = scaleIn(
                        initialScale = 0.94f,
                        animationSpec = tween(170),
                    ) + fadeIn(tween(160)),
                    exit = scaleOut(
                        targetScale = 0.96f,
                        animationSpec = tween(115),
                    ) + fadeOut(tween(115)),
                ) {
                    LiquidGlassBackdrop(
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .widthIn(max = 420.dp)
                            .fillMaxWidth(),
                        shape = RoundedCornerShape(28.dp),
                        cornerRadius = 28.dp,
                        variant = GlassVariant.SHEET,
                        useSceneBackdrop = true,
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (!subtitle.isNullOrBlank()) {
                                    Text(
                                        subtitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (content != null) {
                                Column(
                                    Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    content(::close)
                                }
                            }
                            if (actions != null) {
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    actions(::close)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GlassPrimaryPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier.heightIn(min = 44.dp).liquidPress(interaction, pressedScale = 0.95f),
        shape = CircleShape,
        color = if (enabled) colors.primary else colors.primary.copy(alpha = 0.36f),
        contentColor = colors.onPrimary,
    ) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
internal fun GlassDangerPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val glass = LocalLexiGlass.current
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier.heightIn(min = 44.dp).liquidPress(interaction, pressedScale = 0.95f),
        shape = CircleShape,
        color = if (enabled) glass.dangerBg else glass.dangerBg.copy(alpha = 0.45f),
        contentColor = glass.dangerInk,
    ) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
internal fun GlassSecondaryPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val glass = LocalLexiGlass.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier.heightIn(min = 44.dp).liquidPress(interaction, pressedScale = 0.95f),
        shape = CircleShape,
        color = glass.insetFill,
        contentColor = colors.onSurface,
        border = BorderStroke(0.8.dp, glass.insetBorder),
    ) {
        Box(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
internal fun GlassActionOptionRow(
    title: String,
    subtitle: String? = null,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val glass = LocalLexiGlass.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth()
            .liquidPress(interaction, pressedScale = 0.965f)
            .clip(RoundedCornerShape(18.dp))
            .background(glass.insetFill)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(42.dp).background(colors.primaryContainer.copy(alpha = 0.78f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { icon() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

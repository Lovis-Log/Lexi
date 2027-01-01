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
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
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
    val glass = LocalLexiGlass.current
    val interaction = remember { MutableInteractionSource() }
    val fill = if (enabled) colors.primary else colors.primary.copy(alpha = 0.36f)
    val rim = remember(glass, enabled) {
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = if (enabled) (if (glass.isDark) 0.30f else 0.44f) else 0.10f),
                Color.Transparent,
                Color.White.copy(alpha = if (enabled) 0.16f else 0.04f),
            ),
        )
    }
    val topGlow = remember(enabled) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (enabled) 0.20f else 0.04f),
            0.55f to Color.Transparent,
            1f to Color.Black.copy(alpha = if (enabled) 0.06f else 0f),
        )
    }
    Box(
        modifier
            .heightIn(min = 42.dp)
            .liquidPress(interaction, pressedScale = 0.955f)
            .clip(CircleShape)
            .background(fill)
            .background(topGlow)
            .border(0.6.dp, rim, CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onPrimary.copy(alpha = if (enabled) 1f else 0.72f),
                maxLines = 1,
            )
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
    val fill = if (enabled) glass.dangerBg else glass.dangerBg.copy(alpha = 0.45f)
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier.heightIn(min = 42.dp).liquidPress(interaction, pressedScale = 0.955f),
        shape = CircleShape,
        color = fill,
        contentColor = glass.dangerInk,
        border = BorderStroke(0.6.dp, glass.dangerInk.copy(alpha = if (enabled) 0.22f else 0.08f)),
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
    val fill = if (glass.isDark) Color(0x20FFFFFF) else Color(0xCCFFFFFF)
    val border = if (glass.isDark) Color(0x22FFFFFF) else Color(0x181D1D1F)
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier.heightIn(min = 42.dp).liquidPress(interaction, pressedScale = 0.955f),
        shape = CircleShape,
        color = if (enabled) fill else fill.copy(alpha = 0.48f),
        contentColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.42f),
        border = BorderStroke(0.65.dp, border),
    ) {
        Box(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
internal fun GlassBarActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val glass = LocalLexiGlass.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .height(40.dp)
            .liquidPress(interaction, pressedScale = 0.95f)
            .clip(CircleShape)
            .background(if (enabled) glass.insetFill else Color.Transparent)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) tint else tint.copy(alpha = 0.36f),
            maxLines = 1,
        )
    }
}

@Composable
internal fun GlassDangerIconPill(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    standaloneBackdrop: GraphicsLayer? = null,
    standaloneOrigin: (() -> Offset)? = null,
) {
    val glass = LocalLexiGlass.current
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val iconColor = if (enabled) glass.dangerInk else colors.onSurface.copy(alpha = 0.34f)
    if (standaloneBackdrop != null) {
        val tint = if (enabled) {
            if (glass.isDark) Color(0x52C93B43) else Color(0xB8FFE5E6)
        } else {
            glass.chrome.copy(alpha = if (glass.isDark) 0.42f else 0.54f)
        }
        LiquidGlassBackdrop(
            modifier = modifier
                .size(width = 64.dp, height = 46.dp)
                .liquidPress(interaction, pressedScale = 0.93f)
                .clip(CircleShape)
                .clickable(
                    enabled = enabled,
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = onClick,
                ),
            shape = CircleShape,
            cornerRadius = 46.dp,
            variant = GlassVariant.CHROME,
            useSceneBackdrop = false,
            customBackdrop = standaloneBackdrop,
            customBackdropOrigin = standaloneOrigin,
            tintOverlay = tint,
            elevation = 4.dp,
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                TrashMark(color = iconColor, modifier = Modifier.size(20.dp))
            }
        }
    } else {
        Box(
            modifier
                .size(width = 52.dp, height = 40.dp)
                .liquidPress(interaction, pressedScale = 0.93f)
                .clip(CircleShape)
                .background(if (enabled) glass.dangerBg.copy(alpha = if (glass.isDark) 0.85f else 0.92f) else glass.insetFill)
                .clickable(
                    enabled = enabled,
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            TrashMark(color = iconColor, modifier = Modifier.size(19.dp))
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

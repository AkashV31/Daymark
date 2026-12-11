package com.daymark.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daymark.app.R
import com.daymark.app.data.TaskEntity
import com.daymark.app.ui.formatDay
import com.daymark.app.ui.formatTime
import com.daymark.app.ui.theme.LocalDaymarkDesign

@Composable
fun DaymarkMark(modifier: Modifier = Modifier, size: Dp = 36.dp) {
    Image(
        painter = painterResource(id = R.drawable.ic_daymark_mark),
        contentDescription = null,
        modifier = modifier.size(size)
    )
}

@Composable
fun HeaderIconAction(
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    icon: @Composable () -> Unit
) {
    val design = LocalDaymarkDesign.current
    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(38.dp)
            .semantics { this.contentDescription = contentDescription },
        shape = CircleShape,
        color = if (design.useHairlineBorders) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = if (design.useHairlineBorders) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null
    ) {
        Box(contentAlignment = Alignment.Center) {
            icon()
        }
    }
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    onSearch: (() -> Unit)? = null,
    onAskAi: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val design = LocalDaymarkDesign.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                HeaderIconAction(contentDescription = "Back", onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (trailing != null) trailing()
            if (onAskAi != null) {
                Spacer(Modifier.width(8.dp))
                HeaderIconAction(contentDescription = "Ask AI", onClick = onAskAi) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (onSearch != null) {
                Spacer(Modifier.width(8.dp))
                HeaderIconAction(contentDescription = "Search Daymark", onClick = onSearch) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        if (design.useHairlineBorders) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
fun SectionHeading(title: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel != null && onAction != null) {
            Text(
                actionLabel,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
fun SoftCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape? = null,
    color: Color = MaterialTheme.colorScheme.surface,
    border: Boolean? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val design = LocalDaymarkDesign.current
    val resolvedShape = shape ?: RoundedCornerShape(design.cardCorner)
    val showBorder = border ?: design.useHairlineBorders
    Surface(
        modifier = modifier.then(
            if (onClick != null) Modifier.clip(resolvedShape).clickable(onClick = onClick) else Modifier
        ),
        shape = resolvedShape,
        color = color,
        border = if (showBorder) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)) else null,
        shadowElevation = design.cardShadowElevation,
        tonalElevation = if (design.useHairlineBorders) 0.dp else 0.5.dp
    ) {
        Column(content = content)
    }
}

@Composable
fun PrimaryAction(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val design = LocalDaymarkDesign.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = 50.dp),
        shape = RoundedCornerShape(design.buttonCorner),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SecondaryAction(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val design = LocalDaymarkDesign.current
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 46.dp),
        shape = RoundedCornerShape(design.buttonCorner),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    symbol: String = "✦"
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                symbol,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.headlineSmall,
                fontSize = 22.sp
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            PrimaryAction(actionLabel, onClick = onAction)
        }
    }
}

@Composable
fun ProgressRing(progress: Float, modifier: Modifier = Modifier, label: String? = null) {
    val primary = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "ProgressRingAnimation"
    )
    Box(modifier = modifier.size(68.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(62.dp)) {
            val stroke = 4.5.dp.toPx()
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(stroke, cap = StrokeCap.Round),
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke)
            )
            drawArc(
                color = primary,
                startAngle = -90f,
                sweepAngle = 360f * animatedProgress,
                useCenter = false,
                style = Stroke(stroke, cap = StrokeCap.Round),
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke)
            )
        }
        Text(
            label ?: "${(animatedProgress * 100).toInt()}%",
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun TaskRow(
    task: TaskEntity,
    use24HourClock: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onDelete: (() -> Unit)? = null
) {
    val completed = task.status == "COMPLETED"
    val targetColor = if (completed) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.58f) else MaterialTheme.colorScheme.onSurface
    val animatedTitleColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 200),
        label = "TaskTitleColor"
    )
    val checkFill by animateColorAsState(
        targetValue = if (completed) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "TaskCheckFill"
    )
    val checkBorder by animateColorAsState(
        targetValue = if (completed) {
            MaterialTheme.colorScheme.primary
        } else if (task.priority == "CRITICAL") {
            MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
        } else {
            MaterialTheme.colorScheme.outline
        },
        animationSpec = tween(durationMillis = 180),
        label = "TaskCheckBorder"
    )
    val checkScale by animateFloatAsState(
        targetValue = if (completed) 1f else 0f,
        animationSpec = if (completed) {
            androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 500f)
        } else {
            tween(durationMillis = 140, easing = FastOutSlowInEasing)
        },
        label = "TaskCheckScale"
    )
    // A ring ripples out when a task is ticked off by the user (not when it's merely shown done).
    val view = androidx.compose.ui.platform.LocalView.current
    val ripple = remember { androidx.compose.animation.core.Animatable(1f) }
    var tickedHere by remember(task.id) { mutableStateOf(false) }
    LaunchedEffect(completed, tickedHere) {
        if (completed && tickedHere) {
            ripple.snapTo(0f)
            ripple.animateTo(1f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
            tickedHere = false
        }
    }
    val rippleColor = MaterialTheme.colorScheme.primary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 4.dp, vertical = if (compact) 7.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .drawBehind {
                    val p = ripple.value
                    if (p < 1f) {
                        drawCircle(
                            color = rippleColor.copy(alpha = (1f - p) * 0.45f),
                            radius = 11.dp.toPx() + 13.dp.toPx() * p,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx() * (1f - p) + 0.5f)
                        )
                    }
                }
                .clickable(
                    role = Role.Checkbox,
                    onClick = {
                        if (!completed) {
                            tickedHere = true
                            view.performHapticFeedback(
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                                    android.view.HapticFeedbackConstants.CONFIRM
                                } else {
                                    android.view.HapticFeedbackConstants.VIRTUAL_KEY
                                }
                            )
                        }
                        onToggle()
                    }
                )
                .semantics {
                    contentDescription = if (completed) "Mark ${task.title} not complete" else "Complete ${task.title}"
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(21.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(checkFill)
                    .border(1.5.dp, checkBorder, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (checkScale > 0.05f) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .size(14.dp)
                            .scale(checkScale)
                    )
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                task.title,
                style = MaterialTheme.typography.bodyLarge,
                color = animatedTitleColor,
                textDecoration = if (completed) TextDecoration.LineThrough else TextDecoration.None,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val metadata = buildList {
                task.dueEpochDay?.let { add(formatDay(it)) }
                task.dueMinuteOfDay?.let { add(formatTime(it, use24HourClock)) }
                task.category.takeIf { it.isNotBlank() }?.let { add(it) }
            }.joinToString(" · ")
            if (metadata.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    metadata,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        PriorityMark(task.priority)
        if (onDelete != null) {
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(34.dp)
                    .semantics { contentDescription = "Delete ${task.title}" }
            ) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun PriorityMark(priority: String) {
    if (priority == "NORMAL" || priority == "LOW") return
    val color = when (priority) {
        "CRITICAL" -> MaterialTheme.colorScheme.error
        "HIGH" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(start = 6.dp, end = 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.11f))
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(
            if (priority == "CRITICAL") "Critical" else "High",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.2.sp),
            color = color
        )
    }
}

@Composable
fun TinyPill(text: String, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) {
    Surface(
        modifier = modifier,
        color = tint.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.24f)),
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelMedium,
            color = tint
        )
    }
}

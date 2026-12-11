package com.daymark.app.ui.screens

import com.daymark.app.DaymarkApplication
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import com.daymark.app.data.AiIntegrationConfigStore
import com.daymark.app.data.AppearancePreferences
import com.daymark.app.data.DashboardConfigurationEntity
import com.daymark.app.data.DashboardWidgets
import com.daymark.app.data.DesignStyle
import com.daymark.app.data.FontChoice
import com.daymark.app.data.NotificationSoundEntity
import com.daymark.app.data.UserPreferencesEntity
import com.daymark.app.BuildConfig
import com.daymark.app.notifications.NotificationSoundCatalog
import com.daymark.app.notifications.McpBridgeService
import com.daymark.app.notifications.McpServerState
import com.daymark.app.ui.components.PrimaryAction
import com.daymark.app.ui.components.ScreenHeader
import com.daymark.app.ui.components.SectionHeading
import com.daymark.app.ui.components.SoftCard
import com.daymark.app.ui.components.TinyPill

import androidx.compose.foundation.border
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import com.daymark.app.ui.theme.InterFontFamily
import com.daymark.app.ui.theme.LocalDaymarkDesign
import com.daymark.app.ui.theme.Motion
import com.daymark.app.ui.theme.NewsreaderFontFamily
import com.daymark.app.ui.theme.FigtreeFontFamily
import com.daymark.app.ui.theme.PlusJakartaFontFamily
import com.daymark.app.ui.theme.allAccents
import com.daymark.app.ui.theme.resolveTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

private data class ModeOption(val id: String, val title: String)
private val modeOptions = listOf(
    ModeOption("LIGHT", "Light"),
    ModeOption("DARK", "Dark"),
    ModeOption("SYSTEM", "System")
)

/** Settings is a short menu; each entry opens one focused page. */
private enum class SettingsPage(val title: String, val subtitle: String, val icon: ImageVector) {
    GENERAL("General", "Your name, clock format and home screen", Icons.Rounded.Tune),
    APPEARANCE("Appearance", "Style, font, light or dark, accent colour", Icons.Rounded.Palette),
    NOTIFICATIONS("Notifications & sounds", "Reminder permissions, alarms and tones", Icons.Rounded.NotificationsActive),
    AI("AI & connected apps", "In-app assistant, companion app and MCP agents", Icons.Rounded.AutoAwesome),
    SECURITY("Security", "Which apps may use Daymark's tools", Icons.Rounded.Lock),
    DATA("Backup & data", "Export, import or reset your planner", Icons.Rounded.Backup)
}

@Composable
fun SettingsScreen(
    preferences: UserPreferencesEntity,
    appearance: AppearancePreferences = AppearancePreferences(),
    dashboard: List<DashboardConfigurationEntity>,
    sounds: List<NotificationSoundEntity>,
    notificationsEnabled: Boolean,
    exactAlarmsAllowed: Boolean,
    onBack: () -> Unit,
    onSaveName: (String) -> Unit,
    onTheme: (String) -> Unit,
    onAccent: (String) -> Unit,
    onDesignStyle: (DesignStyle) -> Unit = {},
    onFontChoice: (FontChoice) -> Unit = {},
    onToggle24HourClock: (Boolean) -> Unit,
    onToggleLoudReminders: (Boolean) -> Unit = {},
    onSound: (String) -> Unit,
    onTestSound: () -> Unit,
    onImportSound: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onDashboardChange: (DashboardConfigurationEntity) -> Unit,
    onMoveWidget: (String, Int) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onResetData: () -> Unit
) {
    var displayName by rememberSaveable(preferences.displayName) { mutableStateOf(preferences.displayName) }
    var showNotificationRationale by rememberSaveable { mutableStateOf(false) }
    var showResetConfirmation by rememberSaveable { mutableStateOf(false) }

    var pageName by rememberSaveable { mutableStateOf<String?>(null) }
    val page = pageName?.let { name -> SettingsPage.entries.firstOrNull { it.name == name } }
    BackHandler(enabled = page != null) { pageName = null }

    Column(Modifier.fillMaxSize()) {
        if (page == null) {
            ScreenHeader("Settings", "Make Daymark feel like yours", onBack = onBack)
        } else {
            ScreenHeader(page.title, page.subtitle, onBack = { pageName = null })
        }
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState != null
                (fadeIn(Motion.standardTween(200)) + slideInHorizontally(Motion.standardTween(220)) { if (forward) it / 8 else -it / 8 }) togetherWith
                    (fadeOut(Motion.fastTween(120)) + slideOutHorizontally(Motion.fastTween(160)) { if (forward) -it / 8 else it / 8 })
            },
            label = "SettingsPage"
        ) { shown ->
        if (shown == null) {
            SettingsMenu(
                preferences = preferences,
                appearance = appearance,
                notificationsEnabled = notificationsEnabled,
                onOpen = { pageName = it.name }
            )
            return@AnimatedContent
        }
        SettingsContent(
            page = shown,
            preferences = preferences,
            appearance = appearance,
            dashboard = dashboard,
            sounds = sounds,
            notificationsEnabled = notificationsEnabled,
            exactAlarmsAllowed = exactAlarmsAllowed,
            displayName = displayName,
            onDisplayNameChange = { displayName = it },
            onSaveName = { onSaveName(displayName.trim()) },
            onTheme = onTheme,
            onAccent = onAccent,
            onDesignStyle = onDesignStyle,
            onFontChoice = onFontChoice,
            onToggle24HourClock = onToggle24HourClock,
            onToggleLoudReminders = onToggleLoudReminders,
            onSound = onSound,
            onTestSound = onTestSound,
            onImportSound = onImportSound,
            onRequestPermission = { showNotificationRationale = true },
            onOpenNotificationSettings = onOpenNotificationSettings,
            onOpenExactAlarmSettings = onOpenExactAlarmSettings,
            onDashboardChange = onDashboardChange,
            onMoveWidget = onMoveWidget,
            onExportBackup = onExportBackup,
            onImportBackup = onImportBackup,
            onReset = { showResetConfirmation = true }
        )
        }
    }

    if (showNotificationRationale) {
        AlertDialog(
            onDismissRequest = { showNotificationRationale = false },
            title = { Text("Allow Daymark reminders?") },
            text = { Text("Daymark uses notifications only for reminders you schedule. Your tasks and reminder times stay on this device.") },
            confirmButton = {
                TextButton(onClick = {
                    showNotificationRationale = false
                    if (notificationsEnabled) onOpenNotificationSettings() else onRequestNotificationPermission()
                }) { Text(if (notificationsEnabled) "Notification settings" else "Continue") }
            },
            dismissButton = { TextButton(onClick = { showNotificationRationale = false }) { Text("Not now") } }
        )
    }
    if (showResetConfirmation) {
        AlertDialog(
            onDismissRequest = { showResetConfirmation = false },
            title = { Text("Reset Daymark data?") },
            text = { Text("This permanently removes local tasks, notes, courses, goals, reminders and settings. Export a backup first if you may need this information.") },
            confirmButton = {
                TextButton(onClick = { showResetConfirmation = false; onResetData() }) { Text("Reset data", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showResetConfirmation = false }) { Text("Keep my data") } }
        )
    }
}

@Composable
private fun SettingsMenu(
    preferences: UserPreferencesEntity,
    appearance: AppearancePreferences,
    notificationsEnabled: Boolean,
    onOpen: (SettingsPage) -> Unit
) {
    val context = LocalContext.current
    val aiConfig by AiIntegrationConfigStore.observe(context).collectAsState()
    val engagement by com.daymark.app.data.EngagementPreferencesStore.observe(context).collectAsState()
    val mode = modeOptions.firstOrNull { it.id == preferences.themeKey }?.title ?: "System"
    fun summary(page: SettingsPage): String = when (page) {
        SettingsPage.GENERAL -> listOfNotNull(
            preferences.displayName.takeIf { it.isNotBlank() },
            if (preferences.use24HourClock) "24-hour clock" else "12-hour clock"
        ).joinToString(" · ")
        SettingsPage.APPEARANCE -> "${appearance.designStyle.title} · $mode"
        SettingsPage.NOTIFICATIONS -> if (!notificationsEnabled) "Reminders are off" else listOfNotNull(
            "Reminders on",
            "morning brief".takeIf { engagement.morningBriefEnabled },
            "evening plan".takeIf { engagement.eveningPlanEnabled }
        ).joinToString(" · ")
        SettingsPage.AI -> listOfNotNull(
            "Companion on".takeIf { aiConfig.companionAccessEnabled },
            "MCP on".takeIf { aiConfig.mcpEnabled }
        ).joinToString(" · ").ifEmpty { "All off" }
        SettingsPage.SECURITY -> if (aiConfig.strictBridgeSecurity) "Strict security on" else "Strict security off"
        SettingsPage.DATA -> page.subtitle
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp).padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SettingsPage.entries.forEach { page ->
            val needsAttention = (page == SettingsPage.NOTIFICATIONS && !notificationsEnabled) ||
                (page == SettingsPage.SECURITY && !aiConfig.strictBridgeSecurity)
            SoftCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpen(page) }) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(38.dp).clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.11f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(page.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(page.title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            summary(page),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (needsAttention) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Text(
            "DAYMARK · Offline by design · Version ${BuildConfig.VERSION_NAME}",
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsContent(
    page: SettingsPage,
    preferences: UserPreferencesEntity,
    appearance: AppearancePreferences,
    dashboard: List<DashboardConfigurationEntity>,
    sounds: List<NotificationSoundEntity>,
    notificationsEnabled: Boolean,
    exactAlarmsAllowed: Boolean,
    displayName: String,
    onDisplayNameChange: (String) -> Unit,
    onSaveName: () -> Unit,
    onTheme: (String) -> Unit,
    onAccent: (String) -> Unit,
    onDesignStyle: (DesignStyle) -> Unit,
    onFontChoice: (FontChoice) -> Unit,
    onToggle24HourClock: (Boolean) -> Unit,
    onToggleLoudReminders: (Boolean) -> Unit,
    onSound: (String) -> Unit,
    onTestSound: () -> Unit,
    onImportSound: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onDashboardChange: (DashboardConfigurationEntity) -> Unit,
    onMoveWidget: (String, Int) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onReset: () -> Unit
) {
    val defaultDashboard = DashboardWidgets.defaults
    val widgets = (dashboard.ifEmpty { defaultDashboard }).sortedBy { it.position }
    val builtinSelected = NotificationSoundCatalog.builtIns.any { it.id == preferences.notificationSoundId }
    val design = LocalDaymarkDesign.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp).padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        when (page) {
        SettingsPage.APPEARANCE -> {
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.11f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                    }
                    Spacer(Modifier.size(11.dp))
                    Column {
                        Text("Visual style & typography", style = MaterialTheme.typography.titleMedium)
                        Text("Choose a design language, font pairing, mode, and accent.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text("VISUAL STYLE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DesignStyle.entries.forEach { style ->
                        val isSelected = appearance.designStyle == style
                        DesignStylePreviewTile(
                            style = style,
                            selected = isSelected,
                            isDark = design.isDark,
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            onClick = { onDesignStyle(style) }
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text("TYPOGRAPHY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FontChoice.entries.forEach { choice ->
                        val selected = appearance.fontChoice == choice
                        val previewFamily = when (choice) {
                            FontChoice.STYLE_DEFAULT -> resolveTypography(appearance.designStyle, FontChoice.STYLE_DEFAULT).headlineSmall.fontFamily ?: FontFamily.SansSerif
                            FontChoice.FIGTREE -> FigtreeFontFamily
                            FontChoice.PLUS_JAKARTA -> PlusJakartaFontFamily
                            FontChoice.EDITORIAL_SERIF -> NewsreaderFontFamily
                            FontChoice.INTER_STUDIO -> InterFontFamily
                            FontChoice.CLASSIC_SYSTEM -> FontFamily.SansSerif
                        }
                        val rowBg by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            animationSpec = Motion.fastTween(140),
                            label = "FontRowBg"
                        )
                        Surface(
                            onClick = { onFontChoice(choice) },
                            shape = RoundedCornerShape(12.dp),
                            color = rowBg,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        choice.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        choice.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Aa 12:30",
                                    fontFamily = previewFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text("THEME MODE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp)
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        modeOptions.forEach { mode ->
                            val selected = preferences.themeKey == mode.id
                            Surface(
                                onClick = { onTheme(mode.id) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(9.dp),
                                color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                                border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null
                            ) {
                                Text(
                                    mode.title,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text("ACCENT PALETTE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allAccents.forEach { opt ->
                        val isSelected = preferences.accentKey == opt.id
                        Surface(
                            onClick = { onAccent(opt.id) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.09f) else Color.Transparent,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(opt.previewColor.copy(alpha = 0.18f))
                                        .border(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.onSurface else opt.previewColor.copy(alpha = 0.45f),
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(opt.previewColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                Icons.Rounded.Check,
                                                contentDescription = "Selected",
                                                tint = Color.White,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    opt.name,
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.2.sp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

            }
        }

        }
        SettingsPage.NOTIFICATIONS -> {
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (notificationsEnabled) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff, contentDescription = null, tint = if (notificationsEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (notificationsEnabled) "Notifications are enabled" else "Notifications are off", style = MaterialTheme.typography.titleSmall)
                        Text(if (notificationsEnabled) "Scheduled reminders can reach you when Daymark is closed." else "Enable notifications to receive the reminders you schedule.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                OutlinedButton(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) {
                    Text(if (notificationsEnabled) "Manage notification settings" else "Enable notifications")
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Precise alarm access", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (exactAlarmsAllowed) "Exact reminder times are available on this device."
                            else "Without access, Android may deliver reminders later to protect battery life.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!exactAlarmsAllowed) {
                        TextButton(onClick = onOpenExactAlarmSettings) { Text("Review") }
                    } else {
                        TinyPill("Available", tint = MaterialTheme.colorScheme.secondary)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Loud reminders", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Use the alarm audio stream for reminders. Android’s channel and Do Not Disturb settings still apply.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.loudReminders,
                        onCheckedChange = onToggleLoudReminders
                    )
                }
            }
        }

        DailyBriefSettings(use24Hour = preferences.use24HourClock, notificationsEnabled = notificationsEnabled, onRequestPermission = onRequestPermission)

        SectionHeading("Reminder sounds")
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Choose a sound", style = MaterialTheme.typography.titleMedium)
                Text("Built-in tones are normalized for clear playback. Android’s notification channel and Do Not Disturb settings still control final volume.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                NotificationSoundCatalog.builtIns.forEach { sound ->
                    SoundRow(sound.id, sound.label, preferences.notificationSoundId == sound.id) { onSound(sound.id) }
                }
                sounds.filter { !it.isBuiltIn }.forEach { sound ->
                    SoundRow(sound.soundId, sound.name, preferences.notificationSoundId == sound.soundId) { onSound(sound.soundId) }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onImportSound, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) { Text("Import audio") }
                    Button(onClick = onTestSound, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp)); Text("Test sound")
                    }
                }
                if (!builtinSelected) Text("Your imported audio is copied into local notification storage on this device.", modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        }
        SettingsPage.AI -> AgentBridgeSettings()
        SettingsPage.SECURITY -> SecuritySettings()
        SettingsPage.GENERAL -> {
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = onDisplayNameChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Name for your greeting") },
                    placeholder = { Text("Optional") },
                    singleLine = true,
                    shape = RoundedCornerShape(15.dp)
                )
                TextButton(
                    onClick = onSaveName,
                    enabled = displayName.trim() != preferences.displayName,
                    modifier = Modifier.align(Alignment.End)
                ) { Text("Save name") }
                HorizontalDivider(Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("24-hour clock", style = MaterialTheme.typography.titleSmall)
                        Text("Show 14:30 instead of 2:30 PM", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = preferences.use24HourClock, onCheckedChange = onToggle24HourClock)
                }
            }
        }
        SectionHeading("Home screen")
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 15.dp, vertical = 7.dp)) {
                Text("Show and order the sections you use.", modifier = Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                widgets.forEachIndexed { index, item ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Switch(checked = item.isVisible, onCheckedChange = { onDashboardChange(item.copy(isVisible = it)) })
                        Text(widgetLabel(item.widgetKey), modifier = Modifier.weight(1f).padding(start = 9.dp), style = MaterialTheme.typography.bodyMedium)
                        androidx.compose.material3.IconButton(onClick = { onMoveWidget(item.widgetKey, -1) }, enabled = index > 0) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move ${widgetLabel(item.widgetKey)} up", modifier = Modifier.size(18.dp))
                        }
                        androidx.compose.material3.IconButton(onClick = { onMoveWidget(item.widgetKey, 1) }, enabled = index < widgets.lastIndex) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move ${widgetLabel(item.widgetKey)} down", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        }
        SettingsPage.DATA -> {
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Backup, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(10.dp))
                    Column {
                        Text("Your data, under your control", style = MaterialTheme.typography.titleSmall)
                        Text("Create a versioned local backup or restore from a file. Nothing is uploaded.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Button(onClick = onExportBackup, modifier = Modifier.weight(1f), shape = RoundedCornerShape(15.dp)) { Text("Export backup") }
                    OutlinedButton(onClick = onImportBackup, modifier = Modifier.weight(1f), shape = RoundedCornerShape(15.dp)) { Text("Import backup") }
                }
            }
        }

        SectionHeading("Danger zone")
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Restore, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Reset application data", style = MaterialTheme.typography.titleSmall)
                    Text("Permanently clear this device’s Daymark data.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onReset) { Text("Reset", color = MaterialTheme.colorScheme.error) }
            }
        }
        }
        }
    }
}

@Composable
private fun DailyBriefSettings(use24Hour: Boolean, notificationsEnabled: Boolean, onRequestPermission: () -> Unit) {
    val context = LocalContext.current
    val engagement by com.daymark.app.data.EngagementPreferencesStore.observe(context).collectAsState()
    fun save(transform: (com.daymark.app.data.EngagementPreferences) -> com.daymark.app.data.EngagementPreferences) {
        com.daymark.app.data.EngagementPreferencesStore.update(context) { transform(it).copy(briefOfferAnswered = true) }
        com.daymark.app.notifications.DailyBriefScheduler.sync(context)
    }
    fun pickTime(current: Int, onPicked: (Int) -> Unit) {
        android.app.TimePickerDialog(context, { _, h, m -> onPicked(h * 60 + m) }, current / 60, current % 60, use24Hour).show()
    }
    SectionHeading("Daily brief")
    SoftCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Optional, silent notifications. Nothing is sent anywhere; they're built on this phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            BriefRow(
                title = "Morning brief",
                description = "Today's tasks, events and deadlines at a glance.",
                enabled = engagement.morningBriefEnabled,
                timeLabel = com.daymark.app.ui.formatTime(engagement.morningBriefMinute, use24Hour),
                onToggle = { on ->
                    save { it.copy(morningBriefEnabled = on) }
                    if (on && !notificationsEnabled) onRequestPermission()
                },
                onPickTime = { pickTime(engagement.morningBriefMinute) { m -> save { it.copy(morningBriefMinute = m) } } }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            BriefRow(
                title = "Plan tomorrow",
                description = "An evening nudge with what's already on tomorrow.",
                enabled = engagement.eveningPlanEnabled,
                timeLabel = com.daymark.app.ui.formatTime(engagement.eveningPlanMinute, use24Hour),
                onToggle = { on ->
                    save { it.copy(eveningPlanEnabled = on) }
                    if (on && !notificationsEnabled) onRequestPermission()
                },
                onPickTime = { pickTime(engagement.eveningPlanMinute) { m -> save { it.copy(eveningPlanMinute = m) } } }
            )
        }
    }
}

@Composable
private fun BriefRow(
    title: String,
    description: String,
    enabled: Boolean,
    timeLabel: String,
    onToggle: (Boolean) -> Unit,
    onPickTime: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (enabled) {
                TextButton(onClick = onPickTime, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)) {
                    Text("At $timeLabel · change")
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = enabled, onCheckedChange = onToggle)
    }
}

@Composable
private fun SecuritySettings() {
    val context = LocalContext.current
    val config by AiIntegrationConfigStore.observe(context).collectAsState()
    SoftCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Strict security", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Only the official Daymark Companion, signed with the same key as Daymark, can use Companion app access.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.strictBridgeSecurity,
                    onCheckedChange = { strict ->
                        AiIntegrationConfigStore.update(context) { it.copy(strictBridgeSecurity = strict) }
                    }
                )
            }
            if (!config.strictBridgeSecurity) {
                Text(
                    "Strict security is off. Any app that has your bridge token can read and change your planner through Companion app access. Only share the token with apps you trust, and regenerate it if one leaks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Text(
                "Always on: every connection needs the bearer token; the MCP server rejects web pages and stays on this phone unless you allow LAN; deletes need your tap to confirm; tokens are never included in backups; other apps can't trigger reminder rescheduling.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AgentBridgeSettings() {
    val context = LocalContext.current
    val config by AiIntegrationConfigStore.observe(context).collectAsState()
    val serverStatus by McpBridgeService.serverStatus.collectAsState()
    val scope = rememberCoroutineScope()
    val localAddress = remember { McpBridgeService.localAddress() }
    var portText by rememberSaveable(config.mcpPort) { mutableStateOf(config.mcpPort.toString()) }
    var llmBaseUrl by rememberSaveable(config.llmBaseUrl) { mutableStateOf(config.llmBaseUrl) }
    var llmModelName by rememberSaveable(config.llmModelName) { mutableStateOf(config.llmModelName) }
    var showToken by rememberSaveable { mutableStateOf(false) }
    var showRegenerateConfirmation by rememberSaveable { mutableStateOf(false) }
    var statusMessage by rememberSaveable { mutableStateOf("") }
    var connectionMessage by rememberSaveable { mutableStateOf("") }
    var testingConnection by remember { mutableStateOf(false) }
    val token = config.mcpBearerToken
    val toolCount = remember { (context.applicationContext as DaymarkApplication).toolRegistry.definitions().size }
    val endpointHost = if (config.mcpAllowLan) localAddress ?: "<phone-ip>" else "127.0.0.1"

    val serverStatusText = when {
        !config.mcpEnabled -> "Stopped — the MCP bridge is disabled."
        serverStatus.state == McpServerState.RUNNING ->
            "Running — bound to ${serverStatus.boundAddress}:${serverStatus.port}."
        serverStatus.state == McpServerState.BIND_ERROR ->
            "Bind error — ${serverStatus.errorMessage ?: "the server could not start"}."
        else -> "Enabled — waiting for the MCP server to start."
    }

    SectionHeading("Companion app")
    SoftCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Companion app access", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Lets the Daymark floating companion read and change your planner. Deletes always need your tap to confirm.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.companionAccessEnabled,
                    onCheckedChange = { enabled ->
                        AiIntegrationConfigStore.update(context) { it.copy(companionAccessEnabled = enabled) }
                    }
                )
            }
            if (config.companionAccessEnabled) {
                Button(
                    onClick = { copySensitive(context, "Daymark access token", token, "Token copied. Paste it into the companion app.") },
                    enabled = token.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Copy token for companion app") }
                Text(
                    "Then open the companion, paste it under Connect Daymark and tap Test.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    SectionHeading("In-app assistant")
    SoftCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Ask AI inside Daymark", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Uses an OpenAI-compatible model. A hosted API may receive your prompts and planner data.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.localLlmEnabled,
                    onCheckedChange = { enabled ->
                        AiIntegrationConfigStore.update(context) { it.copy(localLlmEnabled = enabled) }
                    }
                )
            }
            if (config.localLlmEnabled) {
                OutlinedTextField(
                    value = llmBaseUrl,
                    onValueChange = { llmBaseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Model base URL") },
                    singleLine = true,
                    shape = RoundedCornerShape(15.dp)
                )
                OutlinedTextField(
                    value = llmModelName,
                    onValueChange = { llmModelName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Model ID") },
                    singleLine = true,
                    shape = RoundedCornerShape(15.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (!AiIntegrationConfigStore.isAllowedLlmBaseUrl(llmBaseUrl)) {
                            connectionMessage = "Use HTTPS or a loopback HTTP URL for the local server."
                        } else if (llmModelName.isBlank()) {
                            connectionMessage = "Enter the model ID exposed by the local server."
                        } else {
                            testingConnection = true
                            connectionMessage = ""
                            scope.launch {
                                connectionMessage = try {
                                    val targetModel = llmModelName.trim()
                                    val modelIds = withContext(Dispatchers.IO) { fetchLlmModelIds(llmBaseUrl.trim()) }
                                    val matched = modelIds.any { it == targetModel || it == "models/$targetModel" }
                                    if (matched) {
                                        "Connected. Model '$targetModel' is available."
                                    } else {
                                        val preview = when {
                                            modelIds.isEmpty() -> "none"
                                            modelIds.size <= 8 -> modelIds.joinToString()
                                            else -> "${modelIds.take(8).joinToString()} (+${modelIds.size - 8} more)"
                                        }
                                        "Connected, but model '$targetModel' was not listed. Available models: $preview."
                                    }
                                } catch (_: SocketTimeoutException) {
                                    "Connection timed out. Check that the model server is running."
                                } catch (error: IOException) {
                                    error.message ?: "Could not reach the local LLM server."
                                } catch (_: JSONException) {
                                    "The server returned an invalid /models response."
                                } catch (error: Exception) {
                                    error.message ?: "Could not test the local LLM connection."
                                }
                                testingConnection = false
                            }
                        }
                    },
                    enabled = !testingConnection,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (testingConnection) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(8.dp))
                    }
                    Text(if (testingConnection) "Testing…" else "Test")
                }
                Button(
                    onClick = {
                        if (!AiIntegrationConfigStore.isAllowedLlmBaseUrl(llmBaseUrl)) {
                            connectionMessage = "Use HTTPS or an HTTP URL pointing to localhost, 127.0.0.1, or ::1."
                        } else if (llmModelName.isBlank()) {
                            connectionMessage = "Enter the model ID exposed by the local server."
                        } else {
                            try {
                                AiIntegrationConfigStore.update(context) {
                                    it.copy(llmBaseUrl = llmBaseUrl.trim(), llmModelName = llmModelName.trim())
                                }
                                statusMessage = ""
                                connectionMessage = "LLM settings saved."
                            } catch (error: Exception) {
                                connectionMessage = error.message ?: "Could not save the local LLM settings."
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Save")
                }
                }
                if (connectionMessage.isNotBlank()) {
                    StatusLine(connectionMessage)
                }
            }
        }
    }

    if (config.mcpEnabled || config.localLlmEnabled || config.companionAccessEnabled) {
        SectionHeading("Access token")
        SoftCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "One secret token protects every connection. Anyone with it can use Daymark's tools, so keep it private.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = if (showToken) token else if (token.isEmpty()) "Generated when an integration is enabled" else "************************",
                    onValueChange = {},
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Bearer token") },
                    readOnly = true,
                    singleLine = true,
                    shape = RoundedCornerShape(15.dp)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { showToken = !showToken }, modifier = Modifier.weight(1f)) {
                        Text(if (showToken) "Hide token" else "Reveal token")
                    }
                    OutlinedButton(
                        onClick = { showRegenerateConfirmation = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Regenerate") }
                }
            }
        }
    }

    SectionHeading("MCP agents · advanced")
    SoftCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Local MCP server", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "For Hermes, OpenClaw or another MCP client.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = config.mcpEnabled, onCheckedChange = { turnOn ->
                    try {
                        AiIntegrationConfigStore.update(context) { it.copy(mcpEnabled = turnOn) }
                        if (turnOn) {
                            ContextCompat.startForegroundService(
                                context,
                                Intent(context, McpBridgeService::class.java)
                            )
                        } else {
                            context.stopService(Intent(context, McpBridgeService::class.java))
                        }
                        statusMessage = ""
                    } catch (error: Exception) {
                        if (turnOn) {
                            AiIntegrationConfigStore.update(context) { it.copy(mcpEnabled = false) }
                            context.stopService(Intent(context, McpBridgeService::class.java))
                        }
                        statusMessage = error.message ?: "Could not update the MCP bridge."
                    }
                })
            }
            if (config.mcpEnabled) {
                Text(
                    "The server binds to this phone only by default. Allow LAN access only on a trusted network.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Allow local network (LAN) access", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "When off, only apps on this phone can connect.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.mcpAllowLan,
                        enabled = config.mcpEnabled,
                        onCheckedChange = { allowLan ->
                            AiIntegrationConfigStore.update(context) { it.copy(mcpAllowLan = allowLan) }
                            statusMessage = ""
                        }
                    )
                }
                if (config.mcpEnabled && config.mcpAllowLan) {
                    Text(
                        "LAN mode uses plain HTTP: anyone on this network who can see the traffic can read the bearer token. Use it only on a network you trust, or keep it off and connect over USB/adb forwarding.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("MCP port") },
                    singleLine = true,
                    shape = RoundedCornerShape(15.dp)
                )
                OutlinedButton(
                    onClick = {
                        val port = portText.toIntOrNull()
                        if (port == null || port !in 1..65535) {
                            statusMessage = "Enter a port between 1 and 65535."
                        } else {
                            AiIntegrationConfigStore.update(context) { it.copy(mcpPort = port) }
                            statusMessage = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Apply port")
                }

                Text(
                    "Server status: $serverStatusText",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (serverStatus.state == McpServerState.BIND_ERROR) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (config.mcpEnabled && serverStatus.state != McpServerState.RUNNING) {
                    OutlinedButton(
                        onClick = {
                            try {
                                ContextCompat.startForegroundService(
                                    context,
                                    Intent(context, McpBridgeService::class.java).apply {
                                        action = McpBridgeService.ACTION_RESTART
                                    }
                                )
                                statusMessage = ""
                            } catch (error: Exception) {
                                statusMessage = error.message ?: "Could not start the MCP server."
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(if (serverStatus.state == McpServerState.BIND_ERROR) "Retry server" else "Start server")
                    }
                }
                Text("Endpoint: http://$endpointHost:${config.mcpPort}/mcp", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "${toolCount} tools: read and edit tasks, events, deadlines, notes, goals, projects and courses. Deletes return CONFIRMATION_REQUIRED and only run after confirm_action; your agent should ask you first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = {
                        val endpoint = "http://$endpointHost:${config.mcpPort}/mcp"
                        val agentConfig = """{"mcpServers":{"daymark":{"url":"$endpoint","headers":{"Authorization":"Bearer $token"}}}}"""
                        copySensitive(context, "Daymark MCP config", agentConfig, "Agent config copied.")
                    }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("Copy agent connection config") }
            }
            if (statusMessage.isNotBlank()) {
                Text(statusMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (showRegenerateConfirmation) {
        AlertDialog(
            onDismissRequest = { showRegenerateConfirmation = false },
            title = { Text("Regenerate integration token?") },
            text = { Text("The companion app and any MCP agents using the current token lose access until you give them the new one.") },
            confirmButton = {
                TextButton(onClick = {
                    AiIntegrationConfigStore.regenerateToken(context)
                    showToken = false
                    showRegenerateConfirmation = false
                }) { Text("Regenerate") }
            },
            dismissButton = {
                TextButton(onClick = { showRegenerateConfirmation = false }) { Text("Cancel") }
            }
        )
    }
}

private fun fetchLlmModelIds(baseUrl: String): List<String> {
    val endpoint = URL("${baseUrl.trimEnd('/')}/models")
    val connection = endpoint.openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "GET"
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        val responseCode = connection.responseCode
        val stream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
        val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (responseCode !in 200..299) {
            val serverMsg = runCatching {
                val trimmed = response.trim()
                val json = if (trimmed.startsWith("[")) JSONArray(trimmed).optJSONObject(0) else JSONObject(trimmed)
                json?.optJSONObject("error")?.optString("message")?.takeIf(String::isNotBlank)
                    ?: json?.optString("detail")?.takeIf(String::isNotBlank)
            }.getOrNull()
            throw IOException(serverMsg ?: "The local LLM server returned HTTP $responseCode.")
        }
        val trimmed = response.trim()
        val models = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val root = JSONObject(trimmed)
            root.optJSONArray("data") ?: root.optJSONArray("models")
                ?: throw JSONException("The response did not contain a models list.")
        }
        return (0 until models.length()).mapNotNull { index ->
            when (val item = models.opt(index)) {
                is JSONObject -> item.optString("id").ifBlank { item.optString("name") }.takeIf(String::isNotBlank)
                is String -> item.takeIf(String::isNotBlank)
                else -> null
            }
        }
    } finally {
        connection.disconnect()
    }
}

@Composable
private fun DesignStylePreviewTile(
    style: DesignStyle,
    selected: Boolean,
    isDark: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val previewCanvas = when (style) {
        DesignStyle.CALM_STUDIO -> if (isDark) Color(0xFF15151F) else Color(0xFFF6F6FB)
        DesignStyle.EDITORIAL_PAPER -> if (isDark) Color(0xFF161513) else Color(0xFFF7F3EB)
        DesignStyle.CRISP_MINIMAL -> if (isDark) Color(0xFF0F1014) else Color(0xFFF8F9FB)
    }
    val previewCard = when (style) {
        DesignStyle.CALM_STUDIO -> if (isDark) Color(0xFF222230) else Color(0xFFFFFFFF)
        DesignStyle.EDITORIAL_PAPER -> if (isDark) Color(0xFF211F1B) else Color(0xFFFDFBF7)
        DesignStyle.CRISP_MINIMAL -> if (isDark) Color(0xFF181920) else Color(0xFFFFFFFF)
    }
    val previewOutline = when (style) {
        DesignStyle.CALM_STUDIO -> if (isDark) Color(0xFF39394D) else Color(0xFFE3E2ED)
        DesignStyle.EDITORIAL_PAPER -> if (isDark) Color(0xFF3E3A33) else Color(0xFFDCD3C4)
        DesignStyle.CRISP_MINIMAL -> if (isDark) Color(0xFF303340) else Color(0xFFDFE3EA)
    }
    val previewInk = if (isDark) Color(0xFFF3EFE6) else Color(0xFF1F1D1A)
    val previewFont = when (style) {
        DesignStyle.CALM_STUDIO -> FigtreeFontFamily
        DesignStyle.EDITORIAL_PAPER -> NewsreaderFontFamily
        DesignStyle.CRISP_MINIMAL -> InterFontFamily
    }
    val miniCorner = when (style) {
        DesignStyle.CALM_STUDIO -> 10.dp
        DesignStyle.EDITORIAL_PAPER -> 8.dp
        DesignStyle.CRISP_MINIMAL -> 5.dp
    }

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accentColor.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accentColor else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
        )
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(previewCanvas)
                    .border(1.dp, previewOutline, RoundedCornerShape(10.dp))
                    .padding(6.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(miniCorner))
                        .background(previewCard)
                        .then(
                            if (style != DesignStyle.CALM_STUDIO) Modifier.border(1.dp, previewOutline, RoundedCornerShape(miniCorner))
                            else Modifier
                        )
                        .padding(horizontal = 7.dp, vertical = 5.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Aa",
                        fontFamily = previewFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = previewInk
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(width = 16.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 12.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(previewOutline)
                        )
                    }
                }
            }
            Spacer(Modifier.height(7.dp))
            Text(
                style.title,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) accentColor else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                when (style) {
                    DesignStyle.CALM_STUDIO -> "Soft & calm"
                    DesignStyle.EDITORIAL_PAPER -> "Warm paper"
                    DesignStyle.CRISP_MINIMAL -> "Minimal grid"
                },
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.1.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SoundRow(id: String, title: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onSelect).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (selected) TinyPill("Selected")
    }
}

private fun widgetLabel(key: String): String = when (key) {
    DashboardWidgets.TODAY_PROGRESS -> "Today’s progress"
    DashboardWidgets.NEXT_UP -> "Next up"
    DashboardWidgets.TODAY_TASKS -> "Today’s tasks"
    DashboardWidgets.DEADLINES -> "Upcoming deadlines"
    DashboardWidgets.GOALS -> "Goals"
    DashboardWidgets.COURSES -> "Learning"
    DashboardWidgets.RECENT_NOTES -> "Recent notes"
    DashboardWidgets.INSIGHTS -> "Execution insights"
    else -> key.lowercase().replace('_', ' ').replaceFirstChar { it.titlecase() }
}

/** Marks the clip sensitive so Android 13+ hides it from the clipboard preview and keyboard suggestions. */
/**
 * Copies a secret to the clipboard, marked sensitive so Android hides its preview.
 * Android 13+ already confirms copies on screen, so a toast is only shown on older versions.
 */
private fun copySensitive(context: android.content.Context, label: String, text: String, confirmation: String) {
    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(sensitiveClip(label, text))
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
        android.widget.Toast.makeText(context, confirmation, android.widget.Toast.LENGTH_SHORT).show()
    }
}

/** A one-line result under a Test button: green when it worked, red when it didn't. */
@Composable
private fun StatusLine(message: String) {
    val ok = message.startsWith("Connected") || message.endsWith("saved.")
    val partial = message.startsWith("Connected, but")
    val color = when {
        partial -> MaterialTheme.colorScheme.tertiary
        ok -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.error
    }
    Row(verticalAlignment = Alignment.Top) {
        Text(if (ok && !partial) "✓" else "!", color = color, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 8.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

private fun sensitiveClip(label: String, text: String): ClipData =
    ClipData.newPlainText(label, text).apply {
        description.extras = android.os.PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
        }
    }

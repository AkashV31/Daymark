package com.daymark.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Small, device-local switches for the ways Daymark reaches out: the optional daily briefs,
 * one-time offers and the welcome screen. Kept in SharedPreferences (not Room) so adding them
 * needs no schema migration; they are intentionally not part of backups.
 */
data class EngagementPreferences(
    val morningBriefEnabled: Boolean = false,
    val morningBriefMinute: Int = 8 * 60,
    val eveningPlanEnabled: Boolean = false,
    val eveningPlanMinute: Int = 21 * 60,
    /** The Home card offering the morning brief was answered (either way). */
    val briefOfferAnswered: Boolean = false,
    /** Monday of the last week whose recap the user dismissed. */
    val recapDismissedWeek: Long = Long.MIN_VALUE,
    val welcomeSeen: Boolean = false
)

object EngagementPreferencesStore {
    private const val PREFS = "daymark_engagement"
    private const val KEY_MORNING = "morning_brief_enabled"
    private const val KEY_MORNING_MINUTE = "morning_brief_minute"
    private const val KEY_EVENING = "evening_plan_enabled"
    private const val KEY_EVENING_MINUTE = "evening_plan_minute"
    private const val KEY_OFFER = "brief_offer_answered"
    private const val KEY_RECAP = "recap_dismissed_week"
    private const val KEY_WELCOME = "welcome_seen"

    @Volatile private var state: MutableStateFlow<EngagementPreferences>? = null

    fun observe(context: Context): StateFlow<EngagementPreferences> = flow(context).asStateFlow()

    fun snapshot(context: Context): EngagementPreferences = flow(context).value

    @Synchronized
    fun update(context: Context, transform: (EngagementPreferences) -> EngagementPreferences): EngagementPreferences {
        val current = flow(context)
        val next = transform(current.value).let {
            it.copy(
                morningBriefMinute = it.morningBriefMinute.coerceIn(0, 24 * 60 - 1),
                eveningPlanMinute = it.eveningPlanMinute.coerceIn(0, 24 * 60 - 1)
            )
        }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_MORNING, next.morningBriefEnabled)
            .putInt(KEY_MORNING_MINUTE, next.morningBriefMinute)
            .putBoolean(KEY_EVENING, next.eveningPlanEnabled)
            .putInt(KEY_EVENING_MINUTE, next.eveningPlanMinute)
            .putBoolean(KEY_OFFER, next.briefOfferAnswered)
            .putLong(KEY_RECAP, next.recapDismissedWeek)
            .putBoolean(KEY_WELCOME, next.welcomeSeen)
            .apply()
        current.value = next
        return next
    }

    @Synchronized
    private fun flow(context: Context): MutableStateFlow<EngagementPreferences> {
        state?.let { return it }
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val defaults = EngagementPreferences()
        val loaded = EngagementPreferences(
            morningBriefEnabled = prefs.getBoolean(KEY_MORNING, defaults.morningBriefEnabled),
            morningBriefMinute = prefs.getInt(KEY_MORNING_MINUTE, defaults.morningBriefMinute),
            eveningPlanEnabled = prefs.getBoolean(KEY_EVENING, defaults.eveningPlanEnabled),
            eveningPlanMinute = prefs.getInt(KEY_EVENING_MINUTE, defaults.eveningPlanMinute),
            briefOfferAnswered = prefs.getBoolean(KEY_OFFER, defaults.briefOfferAnswered),
            recapDismissedWeek = prefs.getLong(KEY_RECAP, defaults.recapDismissedWeek),
            // People updating from a build without the welcome screen have already started.
            welcomeSeen = prefs.getBoolean(KEY_WELCOME, isUpdateInstall(context))
        )
        return MutableStateFlow(loaded).also { state = it }
    }

    private fun isUpdateInstall(context: Context): Boolean = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.lastUpdateTime > info.firstInstallTime
    }.getOrDefault(false)
}

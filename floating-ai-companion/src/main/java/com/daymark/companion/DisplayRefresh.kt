package com.daymark.companion

import android.os.Build
import android.view.Window

/**
 * Some phones run apps they don't recognise at 60 Hz unless the app asks for more.
 * This asks for the fastest display mode at the current resolution, so scrolling
 * matches the rest of the system on 90/120 Hz screens. Android still lowers it to
 * save battery (e.g. battery saver), which is the right behaviour.
 */
internal object DisplayRefresh {
    fun preferHighestRate(window: Window?) {
        if (window == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val display = window.context.display ?: return
        val current = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        if (best.modeId == window.attributes.preferredDisplayModeId) return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }
}

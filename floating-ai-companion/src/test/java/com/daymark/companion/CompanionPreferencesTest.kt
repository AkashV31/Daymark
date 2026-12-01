package com.daymark.companion

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionPreferencesTest {
    @Test
    fun localModeAcceptsOnlyLoopbackUrls() {
        assertTrue(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.LOCAL,
                "http://127.0.0.1:8080/v1"
            )
        )
        assertTrue(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.LOCAL,
                "https://localhost:8443/v1"
            )
        )
        assertFalse(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.LOCAL,
                "https://api.example.com/v1"
            )
        )
        assertFalse(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.LOCAL,
                "http://192.168.1.10:8080/v1"
            )
        )
    }

    @Test
    fun apiModeRequiresHttpsForRemoteHosts() {
        assertTrue(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.API,
                "https://api.example.com/v1"
            )
        )
        assertFalse(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.API,
                "http://api.example.com/v1"
            )
        )
        assertFalse(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.API,
                "https://user:secret@api.example.com/v1"
            )
        )
    }
}

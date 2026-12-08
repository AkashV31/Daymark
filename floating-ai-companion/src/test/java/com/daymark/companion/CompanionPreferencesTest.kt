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
                "https://localhost:8443/v1/"
            )
        )
        assertTrue(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.LOCAL,
                "http://[::1]:8080/v1"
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
        assertFalse(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.LOCAL,
                "http://0.0.0.0:8080/v1"
            )
        )
    }

    @Test
    fun apiModeRequiresHttpsForRemoteHostsAndRejectsUnsafeComponents() {
        assertTrue(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.API,
                "HTTPS://api.example.com/v1"
            )
        )
        assertTrue(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.API,
                "http://127.0.0.1:8080/v1"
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
        assertFalse(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.API,
                "https://api.example.com/v1?foo=bar"
            )
        )
        assertFalse(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.API,
                "https://api.example.com/v1#frag"
            )
        )
        assertFalse(
            CompanionPreferences.isAllowedModelUrl(
                ModelMode.API,
                "ftp://api.example.com/v1"
            )
        )
    }

    @Test
    fun customProviderAuthorityMustLookLikeAPackageName() {
        assertTrue(CompanionPreferences.isValidAuthority("com.example.app.aibridge"))
        assertTrue(CompanionPreferences.isValidAuthority("org.dev_tools.bridge2"))
        assertFalse(CompanionPreferences.isValidAuthority("bridge"))
        assertFalse(CompanionPreferences.isValidAuthority("com.example/aibridge"))
        assertFalse(CompanionPreferences.isValidAuthority("content://com.example.aibridge"))
        assertFalse(CompanionPreferences.isValidAuthority(".com.example"))
    }

    @Test
    fun strictSecurityIsOnByDefault() {
        assertTrue(CompanionConfig().strictSecurity)
    }
}

package com.daymark.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiIntegrationConfigTest {
    @Test
    fun allowsLoopbackHttpAndHttpsUrls() {
        assertTrue(AiIntegrationConfigStore.isAllowedLlmBaseUrl("http://127.0.0.1:8080/v1"))
        assertTrue(AiIntegrationConfigStore.isAllowedLlmBaseUrl("http://localhost:8080/v1"))
        assertTrue(AiIntegrationConfigStore.isAllowedLlmBaseUrl("http://[::1]:8080/v1"))
        assertTrue(AiIntegrationConfigStore.isAllowedLlmBaseUrl("https://llm.example.com/v1"))
    }

    @Test
    fun rejectsNonLoopbackCleartextAndUrlsWithCredentials() {
        assertFalse(AiIntegrationConfigStore.isAllowedLlmBaseUrl("http://192.168.1.10:8080/v1"))
        assertFalse(AiIntegrationConfigStore.isAllowedLlmBaseUrl("http://llm.example.com/v1"))
        assertFalse(AiIntegrationConfigStore.isAllowedLlmBaseUrl("http://user:pass@127.0.0.1:8080/v1"))
        assertFalse(AiIntegrationConfigStore.isAllowedLlmBaseUrl("not a url"))
    }
}

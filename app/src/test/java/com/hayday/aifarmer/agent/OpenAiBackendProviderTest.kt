package com.hayday.aifarmer.agent

import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiBackendProviderTest {
    @Test fun rejectsPlainHttpBackendEndpoint() {
        try {
            OpenAiBackendProvider("http://example.invalid/analyze")
            throw AssertionError("Expected non-HTTPS endpoint to be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("HTTPS"))
        }
    }

    @Test fun rejectsEmptyBackendEndpoint() {
        try {
            OpenAiBackendProvider("")
            throw AssertionError("Expected empty endpoint to be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("HTTPS"))
        }
    }

    @Test fun acceptsHttpsEndpointWithoutMakingNetworkRequest() {
        OpenAiBackendProvider("https://backend.example.invalid/v1/analyze")
    }
}

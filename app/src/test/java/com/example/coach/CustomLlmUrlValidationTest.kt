package com.example.coach

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CustomLlmUrlValidationTest {
    @Test fun acceptsHttpsAndLoopbackCleartext() {
        assertNull(customLlmBaseUrlProblem("https://api.deepseek.com/v1"))
        assertNull(customLlmBaseUrlProblem("http://127.0.0.1:11434/v1"))
        assertNull(customLlmBaseUrlProblem("http://localhost:1234/v1"))
        assertNull(customLlmBaseUrlProblem("http://10.0.2.2:11434/v1"))
    }

    @Test fun rejectsRemoteCleartextCredentialsAndOtherSchemes() {
        assertNotNull(customLlmBaseUrlProblem("http://192.168.1.20:11434/v1"))
        assertNotNull(customLlmBaseUrlProblem("http://api.example.com/v1"))
        assertNotNull(customLlmBaseUrlProblem("https://user:secret@api.example.com/v1"))
        assertNotNull(customLlmBaseUrlProblem("ftp://api.example.com"))
        assertNotNull(customLlmBaseUrlProblem(""))
    }
}

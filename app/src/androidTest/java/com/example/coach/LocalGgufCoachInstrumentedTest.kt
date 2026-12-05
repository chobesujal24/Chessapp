package com.example.coach

import android.os.Build
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.LlmAdvancedConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class LocalGgufCoachInstrumentedTest {
    @Test fun invalidModelFailsWithoutCrashingApp() = runBlocking {
        assumeTrue(Build.SUPPORTED_64_BIT_ABIS.isNotEmpty())
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File.createTempFile("invalid", ".gguf", context.cacheDir)
        file.writeText("not a GGUF model")
        val coach = LocalGgufCoach()
        try {
            val error = runCatching {
                coach.answer(file.absolutePath, Lfm3ChessCoach().personas.first(), "Hello", LlmAdvancedConfig())
            }.exceptionOrNull()
            assertTrue(error is IllegalStateException)
            assertTrue(error?.message.orEmpty().contains("Could not load GGUF"))
        } finally {
            coach.close()
            file.delete()
        }
    }
}

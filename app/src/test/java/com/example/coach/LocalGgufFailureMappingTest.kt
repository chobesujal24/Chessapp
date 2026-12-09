package com.example.coach

import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalGgufFailureMappingTest {
    @Test fun linkageErrorsSurfaceAsUnavailableIllegalState() {
        val cause = UnsatisfiedLinkError("missing symbol")
        val mapped = localGgufFailure(cause)
        assertTrue(mapped is IllegalStateException)
        assertSame(cause, mapped.cause)
        assertTrue(mapped.message!!.contains("unavailable"))
    }

    @Test fun ordinaryExceptionsPassThroughUnchanged() {
        val original = IllegalStateException("The local model returned an empty answer")
        assertSame(original, localGgufFailure(original))
    }

    @Test fun otherErrorsAreWrappedForTheCaller() {
        val original = AssertionError("unexpected native failure")
        val mapped = localGgufFailure(original)
        assertTrue(mapped is IllegalStateException)
        assertSame(original, mapped.cause)
    }

    @Test fun onlyFatalVmErrorsAreRethrownAfterResuming() {
        assertTrue(isFatalVmError(OutOfMemoryError()))
        assertTrue(isFatalVmError(StackOverflowError()))
        assertFalse(isFatalVmError(LinkageError()))
        assertFalse(isFatalVmError(IllegalStateException("handled")))
        assertFalse(isFatalVmError(AssertionError("handled")))
    }
}

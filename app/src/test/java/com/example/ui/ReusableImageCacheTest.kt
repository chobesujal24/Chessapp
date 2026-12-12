package com.example.ui

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class ReusableImageCacheTest {
    @Test fun evictionReusesImagesStillHeldByDrawersEvenAfterAnotherKey() {
        val cache = ReusableImageCache<String, Any>()
        val first = cache.getOrLoad("icy") { Any() }!!
        cache.evictStrongReferences()
        val other = cache.getOrLoad("custom") { Any() }!!
        assertSame(first, cache.getOrLoad("icy") { fail("duplicate decode"); Any() })
        assertSame(other, cache.getOrLoad("custom") { fail("duplicate decode"); Any() })
    }

    @Test fun concurrentLoadsAreSerialized() {
        val cache = ReusableImageCache<String, Any>()
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(8)
        val count = AtomicInteger()
        try {
            val results = (0 until 8).map {
                pool.submit<Any> { start.await(); cache.getOrLoad("icy") { count.incrementAndGet(); Any() }!! }
            }
            start.countDown()
            val first = results.first().get()
            results.forEach { assertSame(first, it.get()) }
            assertEquals(1, count.get())
        } finally { pool.shutdownNow() }
    }
}

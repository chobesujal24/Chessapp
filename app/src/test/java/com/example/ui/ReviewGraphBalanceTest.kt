package com.example.ui

import org.junit.Assert.*
import org.junit.Test

class ReviewGraphBalanceTest {
    @Test fun balancedRequiresStableNearEqualityIncludingInitialPosition() {
        assertTrue(isBalancedReview(50.0, listOf(48.0, 51.0, 49.0, 52.0)))
        assertFalse(isBalancedReview(98.0, listOf(98.0, 99.0, 98.0, 99.0)))
        assertFalse(isBalancedReview(2.0, listOf(1.0, 2.0, 1.0, 2.0)))
        assertFalse(isBalancedReview(90.0, listOf(50.0, 50.0, 50.0, 50.0)))
        assertFalse(isBalancedReview(50.0, listOf(40.0, 52.0, 50.0, 50.0)))
        assertFalse(isBalancedReview(50.0, listOf(50.0, 50.0, Double.NaN, 50.0)))
        assertFalse(isBalancedReview(50.0, listOf(50.0, 50.0, 50.0)))
    }
}

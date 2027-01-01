package com.example.data.ai

import org.junit.Assert.*
import org.junit.Test
import java.util.Date

class PreviewBudgetTest {
    @Test fun previewDoesNotOverflowOrGoAboveOneHundred() {
        val budget = PreviewBudget()
        assertFalse(budget.configured)
        assertEquals(50, budget.percent(10, "free"))
        assertEquals(100, budget.percent(Long.MAX_VALUE, "plus"))
        assertEquals(20L, budget.limit("unknown"))
    }
    @Test fun weightedPlansLeaveHeadroom() {
        val budget = PreviewBudget(1000, 6, 1, 1)
        assertEquals(60L, budget.limit("free"))
        assertEquals(180L, budget.limit("plus"))
        assertEquals(360L, budget.limit("pro"))
        assertEquals(0L, PreviewBudget(5, 10).limit("free"))
    }
    @Test fun rollsAtPacificMidnight() {
        assertEquals("19691231", PlanPreview.day(Date(0)))
        assertEquals("19700101", PlanPreview.day(Date(8 * 3600000L)))
    }

    @Test fun proCountsOnlySuccessfulProjectUsageAndIncludesThinking() {
        val event = AiUsageEvent("gemini-3.1-flash-lite", "AiTutor", 1000, 300, 1400,
            transport = "FIREBASE_SDK", thoughtsTokens = 100, cachedContentTokens = 200)
        assertEquals(805000L, ProUsage.cost(event))
        assertEquals(1246000L, ProUsage.cost(event.copy(modelId = "gemini-3.5-flash-lite")))
        assertEquals(0L, ProUsage.cost(event.copy(transport = "DIRECT_REST")))
        assertEquals(0L, ProUsage.cost(event.copy(status = "FAILED")))
        assertEquals(0L, ProUsage.cost(event.copy(reusedPreviousResult = true)))
        assertEquals(0L, ProUsage.cost(event.copy(usageMetadataAvailable = false)))
    }

    @Test fun unusedDailyAndWeeklyAmountsAccumulateUnderOneMonthlyLimit() {
        val unit = ProUsage.CREDIT
        val day = ProUsage.DAY_MS
        val slot = ProUsage.SIX_HOUR_MS
        val period = 31 * day
        assertEquals(3000 * unit, ProUsage.meter(0L, 0, 0, period).unlocked)
        assertEquals(6000 * unit, ProUsage.meter(slot, 0, 0, period).unlocked)
        val dayTwo = ProUsage.meter(day, 600 * unit, 0, period)
        assertEquals(14400 * unit, dayTwo.unlocked - dayTwo.used)
        assertEquals(87000 * unit, ProUsage.meter(7 * day, 0, 0, period).unlocked)
        assertEquals(486000 * unit, ProUsage.meter(30 * day, 0, ProUsage.MONTH, period).unlocked)
        assertEquals(360000 * unit, ProUsage.meter(28 * day - slot, 0, 0, 28 * day).unlocked)
        assertEquals(395000 * unit, ProUsage.meter(0L, 0, 100000 * unit, period).total)

    }

    @Test fun annualTermKeepsItsOriginalDayAcrossFebruary() {
        val expiry = java.time.Instant.parse("2028-03-31T15:00:00Z").toEpochMilli()
        val now = java.time.Instant.parse("2028-02-01T15:00:00Z").toEpochMilli()
        val month = ProUsage.window(expiry, now)!!
        assertEquals(java.time.Instant.parse("2028-01-31T15:00:00Z").toEpochMilli(), month.start)
        assertEquals(java.time.Instant.parse("2028-02-29T15:00:00Z").toEpochMilli(), month.end)
        assertNull(ProUsage.window(expiry, expiry))
    }

    @Test fun checkoutOnlyOffersTwoPlansAndRestoresLegacyVariants() {
        assertEquals(mapOf("plus" to "knowra_plus", "pro" to "knowra_pro_ai"), com.example.data.salePlans)
        assertEquals(setOf("knowra_plus", "knowra_plus_ai", "knowra_pro", "knowra_pro_ai"),
            com.example.data.restorableProducts)
    }
}

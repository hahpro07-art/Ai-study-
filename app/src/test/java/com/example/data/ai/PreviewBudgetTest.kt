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
}

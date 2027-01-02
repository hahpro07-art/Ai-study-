package com.example.data.ai

import org.junit.Assert.*
import org.junit.Test

class StudyScopeTest {
    @Test fun onlyAcceptExplicitStudyDecision() {
        assertTrue(StudyScope.allowed(" STUDY\n"))
        for (text in listOf("", "DENY", "STUDY or DENY", "study", "STUDY\nmore", "UNKNOWN"))
            assertFalse(StudyScope.allowed(text))
    }
}

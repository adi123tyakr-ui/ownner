package com.jarvisx

import com.jarvisx.english.GrammarChecker
import org.junit.Assert.*
import org.junit.Test

class GrammarCheckerTest {
    private fun fix(s: String) = GrammarChecker.check(s).corrected

    @Test fun pastWithMarker() = assertEquals("I went to college yesterday.", fix("I am go to college yesterday"))
    @Test fun didPlusPast() = assertEquals("I did not go there.", fix("i did not went there"))
    @Test fun thirdPersonS() = assertEquals("She goes to school every day.", fix("she go to school every day"))
    @Test fun subjectVerbAgreement() = assertEquals("They are happy.", fix("they is happy"))
    @Test fun pronounI() = assertTrue(fix("yesterday i played cricket").contains(" I played"))
    @Test fun correctSentenceUnchanged() {
        val r = GrammarChecker.check("I like reading books.")
        assertEquals("I like reading books.", r.corrected); assertTrue(r.issues.isEmpty())
    }
    @Test fun issuesExplained() {
        val r = GrammarChecker.check("He don't like it")
        assertNotEquals(r.original, r.corrected); assertTrue(r.issues.all { it.explanation.isNotBlank() })
    }
    @Test fun formalRewrite() = assertFalse(GrammarChecker.toFormal("I wanna go, gonna be fun").contains("wanna"))
}

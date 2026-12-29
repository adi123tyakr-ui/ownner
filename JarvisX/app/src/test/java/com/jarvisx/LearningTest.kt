package com.jarvisx

import com.jarvisx.core.db.LearnEvent
import com.jarvisx.core.db.VocabProgress
import com.jarvisx.english.*
import com.jarvisx.ui.theme.Contrast
import com.jarvisx.ui.theme.Palettes
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class LearningTest {
    @Test fun paletteContrastMeetsWcagAA() {
        for (p in listOf(Palettes.Dark, Palettes.Light)) {
            val name = if (p.dark) "dark" else "light"
            for (bg in listOf(p.bg, p.bg2, p.card, p.elevated)) {
                for ((label, fg) in listOf("text" to p.text, "text2" to p.text2, "muted" to p.muted)) {
                    val r = Contrast.ratio(fg, bg)
                    assertTrue("$name $label on ${bg.toString(16)} = $r", r >= 4.5)
                }
            }
            for ((label, fg) in listOf("primary" to p.primary, "success" to p.success, "warning" to p.warning, "error" to p.error, "purple" to p.purple, "cyan" to p.cyan, "orange" to p.orange)) {
                assertTrue("$name $label on card", Contrast.ratio(fg, p.card) >= 4.5)
                assertTrue("$name $label on bg", Contrast.ratio(fg, p.bg) >= 4.5)
                assertTrue("$name $label on elevated", Contrast.ratio(fg, p.elevated) >= 3.0)
            }
            assertTrue("$name onPrimary", Contrast.ratio(p.onPrimary, p.primary) >= 4.5)
        }
    }

    @Test fun specColoursAreUsed() {
        assertEquals(0xFF0B1020, Palettes.Dark.bg); assertEquals(0xFFFFFFFF, Palettes.Dark.text); assertEquals(0xFF60A5FA, Palettes.Dark.primary)
        assertEquals(0xFFF6F8FC, Palettes.Light.bg); assertEquals(0xFF172033, Palettes.Light.text); assertEquals(0xFF2563EB, Palettes.Light.primary)
    }

    @Test fun answerMatching() {
        assertTrue(Answers.matches("I'm going to school.", listOf("I am going to school")))
        assertTrue(Answers.matches("  she DOESN'T like tea ", listOf("She does not like tea.")))
        assertFalse(Answers.matches("I going to school", listOf("I am going to school")))
        assertFalse(Answers.matches("", listOf("")))
    }

    @Test fun speechMatchHighlightsMissingWords() {
        val r = SpeechMatch.compare("I would like a cup of tea", "I like a cup of coffee")
        assertEquals(7, r.total)
        assertEquals(listOf("would", "tea"), r.target.filter { !it.ok }.map { it.word })
        assertEquals(listOf("coffee"), r.extra)
        assertFalse(r.allMatched)
        assertTrue(SpeechMatch.compare("Nice to meet you.", "nice to meet you").allMatched)
    }

    @Test fun spacedRepetition() {
        val today = 100L
        var v = VocabProgress("brief")
        v = Srs.review(v, true, today); assertEquals(1, v.box); assertEquals(today + Srs.intervals[1], v.due)
        v = Srs.review(v, true, today); assertEquals(2, v.box); assertTrue(Srs.learned(v))
        v = Srs.review(v, false, today); assertEquals(0, v.box); assertEquals(today, v.due)
        repeat(20) { v = Srs.review(v, true, today) }; assertEquals(Srs.intervals.lastIndex, v.box)
    }

    @Test fun streaksAndStats() {
        val t = LocalDate.of(2026, 3, 10)
        val days = setOf("2026-03-10", "2026-03-09", "2026-03-08", "2026-03-05", "2026-03-04", "2026-03-03", "2026-03-02")
        assertEquals(3, StatsCalc.streak(days, t))
        assertEquals(2, StatsCalc.streak(days - "2026-03-10", t)) // today not done yet keeps yesterday's streak
        assertEquals(0, StatsCalc.streak(setOf("2026-03-01"), t))
        assertEquals(4, StatsCalc.bestStreak(days))

        val ev = listOf(
            LearnEvent(kind = "lesson", ref = "b1", correct = 5, total = 6, xp = StatsCalc.xpFor("lesson", 5, 6, true), seconds = 120, day = "2026-03-10"),
            LearnEvent(kind = "lesson", ref = "b2", correct = 1, total = 6, xp = StatsCalc.xpFor("lesson", 1, 6, false), seconds = 60, day = "2026-03-09"),
            LearnEvent(kind = "chat", ref = "daily", correct = 3, total = 4, xp = StatsCalc.xpFor("chat", 3, 4, true), seconds = 300, day = "2026-03-10"),
        )
        val s = StatsCalc.compute(ev, emptyList(), emptyList(), t, setOf("b1"))
        assertEquals(ev.sumOf { it.xp }, s.totalXp)
        assertEquals(ev.filter { it.day == "2026-03-10" }.sumOf { it.xp }, s.todayXp)
        assertEquals(1, s.lessonsCompleted)
        assertEquals(1, s.conversationSessions)
        assertEquals(2, s.streak)
        assertEquals(7, s.week.size); assertEquals(30, s.month.size)
        assertEquals(6f / 12f, s.accuracy["lesson"]!!, 0.001f)
        assertNull(s.accuracy["listen"]) // no activity → no invented score
        // empty data → everything zero, nothing earned
        val e = StatsCalc.compute(emptyList(), emptyList(), emptyList(), t, emptySet())
        assertEquals(0, e.totalXp); assertEquals(0, e.streak); assertTrue(e.achievements.none { it.earned })
    }

    @Test fun xpIsNeverNegativeAndOnlyFromActivity() {
        assertEquals(0, StatsCalc.xpFor("lesson", 0, 0, false))
        assertTrue(StatsCalc.xpFor("lesson", 6, 6, true) > StatsCalc.xpFor("lesson", 3, 6, false))
    }

    @Test fun curriculumIntegrity() {
        assertEquals(20, Curriculum.path.size)
        assertEquals(Curriculum.path.size, Curriculum.path.map { it.id }.toSet().size)
        Level.entries.forEach { assertTrue(Curriculum.lessons(it).isNotEmpty()); assertTrue(Curriculum.speaking[it].orEmpty().isNotEmpty()) }
        val all = Curriculum.path.flatMap { it.exercises } + Curriculum.grammar.flatMap { it.practice } + Curriculum.placement
        all.forEach { e ->
            assertTrue("explain: ${e.prompt}", e.explain.isNotBlank())
            when (e) {
                is Ex.Choice -> { assertTrue(e.prompt, e.answer in e.options.indices); assertEquals(e.prompt, e.options.size, e.options.toSet().size) }
                is Ex.Listen -> assertTrue(e.audio, e.answer in e.options.indices)
                is Ex.Fill -> assertTrue(e.accepted.all { it.isNotBlank() })
                is Ex.Translate -> assertTrue(e.accepted.all { it.isNotBlank() })
                is Ex.Fix -> { assertTrue(e.accepted.isNotEmpty()); assertFalse("Fix already correct: ${e.wrong}", Answers.matches(e.wrong, e.accepted)) }
                is Ex.Arrange -> assertTrue(e.sentence.split(' ').size >= 3)
                is Ex.Match -> { assertTrue(e.pairs.size >= 3); assertEquals(e.pairs.size, e.pairs.map { it.second }.toSet().size) }
                is Ex.Speak -> assertTrue(e.sentence.isNotBlank())
            }
        }
        // first lesson is open, later ones need the previous one
        assertTrue(Curriculum.unlocked(Curriculum.path[0].id, emptySet()))
        assertFalse(Curriculum.unlocked(Curriculum.path[1].id, emptySet()))
        assertTrue(Curriculum.unlocked(Curriculum.path[1].id, setOf(Curriculum.path[0].id)))
        assertEquals(14, Curriculum.grammar.size)
        assertEquals(12, Curriculum.roleplays.size)
        assertEquals(12, Curriculum.placement.size)
        Curriculum.listening.forEach { assertTrue(it.answer in it.options.indices) }
        assertEquals(Level.Beginner, Curriculum.placementLevel(0)); assertEquals(Level.Advanced, Curriculum.placementLevel(12))
    }

    @Test fun roleplayModesResolve() {
        Curriculum.roleplays.forEach { r -> val m = Modes.of(r.id); assertEquals(r.id, m.id); assertEquals(r.opener, m.opener); assertTrue(Modes.isRoleplay(r.id)) }
        assertEquals(EnglishContent.modes.first().id, Modes.of("nope").id)
    }

    @Test fun dailyChallengeIsStablePerDay() {
        Level.entries.forEach { l ->
            val a = DailyChallenge.forDay(20000, l)
            assertEquals(8, a.size); assertEquals(a, DailyChallenge.forDay(20000, l))
            assertTrue(a.none { it is Ex.Speak })
            assertNotEquals(a, DailyChallenge.forDay(20001, l))
        }
    }

    @Test fun downloadRateText() {
        val mb = 1_048_576L
        assertEquals("", com.jarvisx.ai.DownloadText.rate(0, 100 * mb, 0))
        assertEquals("2.0 MB/s · 45 s left", com.jarvisx.ai.DownloadText.rate(10 * mb, 100 * mb, 2 * mb))
        assertEquals("1.0 MB/s · 16 min left", com.jarvisx.ai.DownloadText.rate(0, 1000 * mb, mb))
    }
}

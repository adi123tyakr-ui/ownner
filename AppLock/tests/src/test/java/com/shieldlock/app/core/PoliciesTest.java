package com.shieldlock.app.core;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import static org.junit.Assert.*;

public class PoliciesTest {

    @Test public void cooldownGrowsAndCaps() {
        for (int i = 0; i <= Policies.FREE_ATTEMPTS; i++) assertEquals(0, Policies.cooldownMs(i));
        assertEquals(30_000, Policies.cooldownMs(5));
        assertEquals(60_000, Policies.cooldownMs(6));
        assertEquals(120_000, Policies.cooldownMs(7));
        assertEquals(Policies.MAX_COOLDOWN_MS, Policies.cooldownMs(12));
        assertEquals(Policies.MAX_COOLDOWN_MS, Policies.cooldownMs(1000));
    }

    @Test public void pinRules() {
        assertNull(Policies.validatePin("4829"));
        assertNull(Policies.validatePin("482915"));
        assertNotNull(Policies.validatePin("123"));
        assertNotNull(Policies.validatePin("1234567"));
        assertNotNull(Policies.validatePin("1111"));
        assertNotNull(Policies.validatePin("1234"));
        assertNotNull(Policies.validatePin("654321"));
        assertNotNull(Policies.validatePin("12a4"));
        assertNotNull(Policies.validatePassword("short"));
        assertNull(Policies.validatePassword("long enough"));
        assertNotNull(Policies.validatePattern(Arrays.asList(0, 1, 2)));
        assertEquals("P:0142", Policies.patternToSecret(Arrays.asList(0, 1, 4, 2)));
    }

    private static Calendar at(int dow, int h, int m) {
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.JANUARY, 4 + (dow - 1), h, m, 0); // 4 Jan 2026 is a Sunday
        assertEquals(dow, c.get(Calendar.DAY_OF_WEEK));
        return c;
    }

    @Test public void schedules() {
        Policies.Schedule work = new Policies.Schedule(0x3e, 9 * 60, 18 * 60); // Mon-Fri 09-18
        assertTrue(work.activeAt(at(Calendar.MONDAY, 9, 0)));
        assertFalse(work.activeAt(at(Calendar.MONDAY, 18, 0)));
        assertFalse(work.activeAt(at(Calendar.SUNDAY, 12, 0)));
        Policies.Schedule night = new Policies.Schedule(1 << (Calendar.FRIDAY - 1), 22 * 60, 6 * 60); // Fri 22:00 -> Sat 06:00
        assertTrue(night.activeAt(at(Calendar.FRIDAY, 23, 0)));
        assertTrue(night.activeAt(at(Calendar.SATURDAY, 5, 59)));
        assertFalse(night.activeAt(at(Calendar.SATURDAY, 23, 0)));
        assertFalse(night.activeAt(at(Calendar.FRIDAY, 5, 0)));
        Policies.Schedule allDay = new Policies.Schedule(0x41, 0, 0);
        assertTrue(allDay.activeAt(at(Calendar.SATURDAY, 13, 0)));
        assertEquals("Weekends, all day", allDay.describe());
        Policies.Schedule p = Policies.Schedule.parse(work.serialize());
        assertEquals(work.serialize(), p.serialize());
        assertNull(Policies.Schedule.parse("bad"));
    }

    @Test public void relockDecisions() {
        long now = 1_000_000;
        assertFalse(Policies.needsLock(false, true, false, 0, 0, 0, 0, now));
        assertFalse("outside schedule", Policies.needsLock(true, false, false, 0, 0, 0, 0, now));
        assertFalse("trusted wifi", Policies.needsLock(true, true, true, 0, 0, 0, 0, now));
        assertTrue("never unlocked", Policies.needsLock(true, true, false, 0, 0, 0, 0, now));
        assertFalse("still inside", Policies.needsLock(true, true, false, Policies.RELOCK_ON_EXIT, 0, now - 10, 0, now));
        assertTrue("left after unlock", Policies.needsLock(true, true, false, Policies.RELOCK_ON_EXIT, 0, now - 10, now - 5, now));
        assertFalse("delay not elapsed", Policies.needsLock(true, true, false, Policies.RELOCK_AFTER_DELAY, 60_000, now - 100, now - 50, now));
        assertTrue("delay elapsed", Policies.needsLock(true, true, false, Policies.RELOCK_AFTER_DELAY, 60_000, now - 100_000, now - 70_000, now));
        assertFalse("screen-off mode", Policies.needsLock(true, true, false, Policies.RELOCK_ON_SCREEN_OFF, 0, now - 10, now - 5, now));
    }

    @Test public void riskIsPermissionBased() {
        Policies.Risk none = Policies.assessApp(Collections.<String>emptySet(), false, false, false, false, false);
        assertEquals("Low", none.level);
        assertEquals(0, none.score);
        Policies.Risk spy = Policies.assessApp(new HashSet<>(Arrays.asList("android.permission.READ_SMS", "android.permission.RECORD_AUDIO",
                "android.permission.ACCESS_BACKGROUND_LOCATION", "android.permission.READ_CALL_LOG")), false, true, false, false, true);
        assertEquals("High", spy.level);
        assertTrue(spy.reasons.size() >= 5);
        Policies.Risk sys = Policies.assessApp(new HashSet<>(Arrays.asList("android.permission.READ_SMS", "android.permission.RECORD_AUDIO")), true, false, false, false, true);
        assertTrue("system apps weighted down", sys.score < 30);
    }

    @Test public void score() {
        List<Policies.Check> c = new ArrayList<>();
        assertEquals(0, Policies.score(c));
        c.add(new Policies.Check("a", "A", 30, true, ""));
        c.add(new Policies.Check("b", "B", 10, false, ""));
        assertEquals(75, Policies.score(c));
        assertEquals("Good", Policies.scoreLabel(75));
        assertEquals("At risk", Policies.scoreLabel(10));
    }
}

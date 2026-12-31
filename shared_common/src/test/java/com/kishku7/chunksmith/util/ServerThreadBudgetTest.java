package com.kishku7.chunksmith.util;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ServerThreadBudgetTest {

    private static final long MS = 1_000_000L;
    private long now;

    @Before
    public void start() {
        ServerThreadBudget.forget();
        now = 1_000L * MS;
        ServerThreadBudget.clock = () -> now;
    }

    @After
    public void restore() {
        ServerThreadBudget.clock = System::nanoTime;
        ServerThreadBudget.forget();
    }

    private void section(String label, long millis) {
        boolean timed = ServerThreadBudget.begin();
        now += millis * MS;
        ServerThreadBudget.end(label, timed);
    }

    @Test
    public void quietBelowBothLimits() {
        ServerThreadBudget.tickStart();
        section("a", 49);
        assertNull(ServerThreadBudget.report(true));
    }

    @Test
    public void smallCallsAddUp() {
        ServerThreadBudget.tickStart();
        for (int i = 0; i < 60; i++) {
            section("check", 1);
        }
        String line = ServerThreadBudget.report(true);
        assertTrue(line, line.contains("used 60.0 ms") && line.contains("check 60.0 ms x60"));
    }

    @Test
    public void nestedSectionsCountOnce() {
        ServerThreadBudget.tickStart();
        boolean outer = ServerThreadBudget.begin();
        now += 10 * MS;
        section("inner", 45);
        ServerThreadBudget.end("outer", outer);
        String line = ServerThreadBudget.report(true);
        assertTrue(line, line.contains("used 55.0 ms") && line.contains("inner 45.0 ms x1")
                && line.contains("outer 10.0 ms x1"));
    }

    @Test
    public void aLongCycleIsReportedEvenWhenItWasNotUs() {
        ServerThreadBudget.tickStart();
        ServerThreadBudget.report(true);
        now += 2_000 * MS;
        String line = ServerThreadBudget.report(true);
        assertTrue(line, line.contains("2000 ms since") && line.contains("used 0.0 ms"));
        now += 2_000 * MS;
        assertNull(ServerThreadBudget.report(false));
    }

    @Test
    public void repeatsAreHeldBackAndCounted() {
        ServerThreadBudget.tickStart();
        section("a", 60);
        assertTrue(ServerThreadBudget.report(false) != null);
        section("a", 60);
        assertNull(ServerThreadBudget.report(false));
        now += 6_000 * MS;
        section("a", 60);
        String line = ServerThreadBudget.report(false);
        assertTrue(line, line.contains("1 similar tick(s) not logged"));
    }

    @Test
    public void otherThreadsAreIgnored() throws InterruptedException {
        ServerThreadBudget.tickStart();
        Thread other = new Thread(() -> section("elsewhere", 500));
        other.start();
        other.join();
        assertNull(ServerThreadBudget.report(false));
    }
}

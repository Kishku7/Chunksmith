/*
 * Chunksmith -- a chunk pre-generator for Minecraft.
 * Copyright (C) 2025-2026 Kishku7
 *
 * Chunksmith is a fork of Chunky (https://github.com/pop4959/Chunky)
 * by pop4959 and contributors.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */


package com.kishku7.chunksmith.worldenter;

/**
 * The wait between entering a world and the world-enter pregen starting, during which the player can cancel it.
 *
 * <p>The clock does not run from {@link #arm()}: loading a world can take longer than the whole countdown, so it
 * starts at the first {@link #secondsLeft(long)} or {@link #claimIfDue(long)} call, which is when the player can
 * actually see the screen. Whoever ends the countdown claims it, so the pregen is started or cancelled once.
 */
public final class WorldEnterCountdown {

    public static final int SECONDS = 30;

    private boolean counting;
    private long deadline;

    public synchronized void arm() {
        counting = true;
        deadline = 0L;
    }

    public synchronized boolean counting() {
        return counting;
    }

    /** Whole seconds still to wait, rounded up; 0 when not counting. */
    public synchronized int secondsLeft(final long now) {
        if (!counting) {
            return 0;
        }
        start(now);
        return (int) Math.max(0L, (deadline - now + 999L) / 1000L);
    }

    /** True exactly once, when the time has run out. */
    public synchronized boolean claimIfDue(final long now) {
        if (!counting) {
            return false;
        }
        start(now);
        return now >= deadline && claim();
    }

    /** Ends the countdown early. True if it was still running, so the caller now owns what happens next. */
    public synchronized boolean claim() {
        boolean was = counting;
        counting = false;
        return was;
    }

    private void start(final long now) {
        if (deadline == 0L) {
            deadline = now + SECONDS * 1000L;
        }
    }
}

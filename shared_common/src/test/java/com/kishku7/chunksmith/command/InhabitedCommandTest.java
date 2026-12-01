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

package com.kishku7.chunksmith.command;

import org.junit.Test;

import java.util.Optional;

import static org.junit.Assert.assertEquals;

/** {@code /cs inhabited} argument parsing (issue mod_support #55). */
public class InhabitedCommandTest {
    @Test
    public void numberSetsTheLimit() {
        assertEquals(Optional.of(Optional.of(0)), InhabitedCommand.parse("0"));
        assertEquals(Optional.of(Optional.of(600)), InhabitedCommand.parse("600"));
    }

    @Test
    public void suffixIsUnderstood() {
        assertEquals(Optional.of(Optional.of(2000)), InhabitedCommand.parse("2k"));
    }

    @Test
    public void offClearsTheLimit() {
        assertEquals(Optional.of(Optional.empty()), InhabitedCommand.parse("off"));
        assertEquals(Optional.of(Optional.empty()), InhabitedCommand.parse("OFF"));
        assertEquals(Optional.of(Optional.empty()), InhabitedCommand.parse("clear"));
    }

    @Test
    public void garbageAndNegativesAreRejected() {
        assertEquals(Optional.empty(), InhabitedCommand.parse(null));
        assertEquals(Optional.empty(), InhabitedCommand.parse("abc"));
        assertEquals(Optional.empty(), InhabitedCommand.parse("-5"));
    }
}

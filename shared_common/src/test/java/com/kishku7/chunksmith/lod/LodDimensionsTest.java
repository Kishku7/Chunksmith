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

package com.kishku7.chunksmith.lod;

import org.junit.Test;

import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LodDimensionsTest {

    @Test
    public void nothingIsExcludedByDefault() {
        assertEquals(Set.of(), LodDimensions.parse("none"));
        assertEquals(Set.of(), LodDimensions.parse(""));
        assertFalse(LodDimensions.excludes(LodDimensions.NONE, "minecraft:overworld"));
        assertFalse(LodDimensions.excludes(null, "minecraft:overworld"));
    }

    @Test
    public void shortNamesQuotesAndModDimensionsAreRead() {
        assertEquals("minecraft:the_nether,minecraft:the_end,twilightforest:twilight_forest",
                LodDimensions.normalize("\"Nether, end,twilightforest:twilight_forest\""));
        assertTrue(LodDimensions.excludes("the_end", "minecraft:the_end"));
        assertFalse(LodDimensions.excludes("the_end", "minecraft:overworld"));
    }

    @Test
    public void junkIsRefused() {
        assertNull(LodDimensions.parse("the end"));
        assertNull(LodDimensions.parse("nether,,end"));
        assertNull(LodDimensions.parse("none,end"));
        // What arrives when a quoted value has a space in it: the command splits it there.
        assertNull(LodDimensions.parse("\"the"));
        assertNull(LodDimensions.parse("\"nether,"));
        assertNull(LodDimensions.parse("nether,"));
        assertEquals(LodDimensions.NONE, LodDimensions.normalize("a:b:c"));
    }
}

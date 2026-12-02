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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class CsLodStoreGenerationTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void aStoreKeepsItsIdAndAFreshOneIsDifferent() throws IOException {
        Path dir = tmp.newFolder("store").toPath();
        long first = CsLodStoreGeneration.current(dir);
        assertNotEquals(0L, first);
        assertEquals("stable across reads", first, CsLodStoreGeneration.current(dir));
        long second = CsLodStoreGeneration.fresh(dir);
        assertNotEquals(first, second);
        assertEquals(second, CsLodStoreGeneration.current(dir));
    }

    @Test
    public void deletingTheStoreFolderIsAResetToo() throws IOException {
        Path dir = tmp.newFolder("store").toPath();
        long before = CsLodStoreGeneration.current(dir);
        Files.delete(dir.resolve("generation"));
        assertNotEquals("a recreated store must not look like the old one", before, CsLodStoreGeneration.current(dir));
    }

    @Test
    public void wipeRemovesRegionsAndChangesTheId() throws IOException {
        Path dir = tmp.newFolder("store").toPath();
        Files.write(dir.resolve("r.0.0.cslod"), new byte[8]);
        Files.write(dir.resolve("r.1.0.cslod"), new byte[8]);
        long before = CsLodStoreGeneration.current(dir);
        assertEquals(2, CsLodStoreGeneration.wipe(dir));
        assertFalse(CsLodStoreGeneration.hasRegions(dir));
        assertNotEquals(before, CsLodStoreGeneration.current(dir));
    }

    @Test
    public void aClientRecordsWhichStoreItsCacheCameFrom() throws IOException {
        Path dir = tmp.newFolder("cache").toPath();
        assertEquals(0L, CsLodStoreGeneration.recorded(dir));
        CsLodStoreGeneration.record(dir, 0xABCDEF0123456789L);
        assertEquals(0xABCDEF0123456789L, CsLodStoreGeneration.recorded(dir));
    }

    private Path world(boolean overworld, boolean legacyNether, boolean modernNether) throws IOException {
        Path root = tmp.newFolder().toPath();
        if (overworld) {
            Files.createDirectories(root.resolve("region"));
            Files.write(root.resolve("region").resolve("r.0.0.mca"), new byte[1]);
        }
        if (legacyNether) {
            Files.createDirectories(root.resolve("DIM-1").resolve("region"));
            Files.write(root.resolve("DIM-1").resolve("region").resolve("r.0.0.mca"), new byte[1]);
        }
        if (modernNether) {
            Path d = root.resolve("dimensions").resolve("minecraft").resolve("the_nether").resolve("region");
            Files.createDirectories(d);
            Files.write(d.resolve("r.0.0.mca"), new byte[1]);
        }
        return root;
    }

    private Path storeWithRegions() throws IOException {
        Path store = tmp.newFolder().toPath();
        Files.write(store.resolve("r.0.0.cslod"), new byte[8]);
        return store;
    }

    @Test
    public void aNetherWhoseChunksWereWipedMakesItsStoreAnOrphan() throws IOException {
        assertTrue(CsLodStoreGeneration.isOrphan(world(true, false, false), "minecraft_the_nether", storeWithRegions()));
    }

    @Test
    public void aNetherThatStillHasChunksInEitherLayoutIsNotAnOrphan() throws IOException {
        assertFalse(CsLodStoreGeneration.isOrphan(world(true, true, false), "minecraft_the_nether", storeWithRegions()));
        assertFalse(CsLodStoreGeneration.isOrphan(world(true, false, true), "minecraft_the_nether", storeWithRegions()));
    }

    @Test
    public void aLayoutWeDoNotUnderstandJudgesNothing() throws IOException {
        assertFalse("no overworld chunks at all: do not delete anything",
                CsLodStoreGeneration.isOrphan(world(false, false, false), "minecraft_the_nether", storeWithRegions()));
    }

    @Test
    public void anEmptyStoreIsNeverAnOrphan() throws IOException {
        assertFalse(CsLodStoreGeneration.isOrphan(world(true, false, false), "minecraft_the_nether", tmp.newFolder().toPath()));
    }
}

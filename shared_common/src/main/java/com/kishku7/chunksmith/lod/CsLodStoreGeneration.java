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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;

/**
 * The identity of one dimension's LOD store (5.0.0-alpha.5).
 *
 * <p>Until now a client could only guess that the server's store had been replaced: it compared a freshness token per
 * region, which says "this region changed" but never "everything you hold is from a store that no longer exists".
 * A Nether that was wiped and regenerated left every client holding, and having injected, terrain from the old one.
 *
 * <p>The id lives in a {@code generation} file beside the region files. It is created with the store and is gone if the
 * store folder is deleted, so deleting the folder is itself a reset: the next index carries a new id. Clients compare it
 * with the one they cached and throw the dimension away when it differs.
 */
public final class CsLodStoreGeneration {

    static final String FILE = "generation";

    private static final SecureRandom RANDOM = new SecureRandom();

    private CsLodStoreGeneration() {
    }

    /** The store's current generation, creating one if the store has none yet. Never 0. */
    public static synchronized long current(final Path dir) {
        long existing = read(dir);
        return existing != 0L ? existing : fresh(dir);
    }

    /** Gives the store a new generation and returns it. Never 0, never the previous one. */
    public static synchronized long fresh(final Path dir) {
        long previous = read(dir);
        long id;
        do {
            id = RANDOM.nextLong();
        } while (id == 0L || id == previous);
        try {
            Files.createDirectories(dir);
            Files.write(dir.resolve(FILE), Long.toHexString(id).getBytes(StandardCharsets.US_ASCII));
        } catch (IOException e) {
            // Unwritable: the id is still returned, so this session is consistent; the next one will pick another.
        }
        return id;
    }

    /** Client side: the generation of the server store this cache was filled from, or 0 when unrecorded. */
    public static long recorded(final Path dir) {
        return read(dir);
    }

    /** Client side: records which server store this cache now holds. */
    public static void record(final Path dir, final long generation) {
        try {
            Files.createDirectories(dir);
            Files.write(dir.resolve(FILE), Long.toHexString(generation).getBytes(StandardCharsets.US_ASCII));
        } catch (IOException e) {
            // Unrecorded: the next summary will mismatch and purge once more, which is safe.
        }
    }

    /** The recorded generation, or 0 when there is none or it cannot be read. */
    static long read(final Path dir) {
        try {
            Path file = dir.resolve(FILE);
            if (!Files.isRegularFile(file)) {
                return 0L;
            }
            String text = new String(Files.readAllBytes(file), StandardCharsets.US_ASCII).trim();
            return text.isEmpty() ? 0L : Long.parseUnsignedLong(text, 16);
        } catch (IOException | NumberFormatException e) {
            return 0L;
        }
    }

    /**
     * Deletes every region file of a store and gives it a new generation. The caller must have closed whatever holds the
     * files open. Returns the number of region files removed.
     */
    public static synchronized int wipe(final Path dir) {
        int removed = 0;
        if (Files.isDirectory(dir)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.cslod")) {
                for (Path file : stream) {
                    try {
                        if (Files.deleteIfExists(file)) {
                            removed++;
                        }
                    } catch (IOException e) {
                        // Left behind; the new generation still tells clients the old content is not theirs to trust.
                    }
                }
            } catch (IOException e) {
                // Nothing to enumerate.
            }
        }
        fresh(dir);
        return removed;
    }

    /** Whether the store holds any region file. */
    public static boolean hasRegions(final Path dir) {
        if (!Files.isDirectory(dir)) {
            return false;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.cslod")) {
            return stream.iterator().hasNext();
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Whether a store belongs to a world that no longer exists: it holds regions, but every place the world could keep
     * that dimension's chunks is empty, while the overworld's is not (which shows the layout was understood).
     *
     * <p>The place differs by version: {@code <root>/region} for the overworld, {@code DIM-1}/{@code DIM1} up to 1.21 and
     * {@code dimensions/<namespace>/<path>} after it (and for every other dimension). All are tried.
     *
     * @param worldRoot the world folder (the one holding {@code level.dat})
     * @param dimension the store's dimension name, e.g. {@code minecraft_the_nether}
     */
    public static boolean isOrphan(final Path worldRoot, final String dimension, final Path storeDir) {
        if (!hasRegions(storeDir)) {
            return false;
        }
        if (!worldHasChunks(worldRoot.resolve("region")) && !worldHasChunks(worldRoot.resolve("dimensions")
                .resolve("minecraft").resolve("overworld").resolve("region"))) {
            // The overworld itself is not where we expected: we do not understand this layout, so judge nothing.
            return false;
        }
        int underscore = dimension.indexOf('_');
        if (underscore <= 0) {
            return false;
        }
        String namespace = dimension.substring(0, underscore);
        String path = dimension.substring(underscore + 1);
        if (dimension.equals("minecraft_overworld")) {
            return false;
        }
        Path modern = worldRoot.resolve("dimensions").resolve(namespace).resolve(path).resolve("region");
        if (worldHasChunks(modern)) {
            return false;
        }
        if (dimension.equals("minecraft_the_nether") && worldHasChunks(worldRoot.resolve("DIM-1").resolve("region"))) {
            return false;
        }
        if (dimension.equals("minecraft_the_end") && worldHasChunks(worldRoot.resolve("DIM1").resolve("region"))) {
            return false;
        }
        return true;
    }

    private static boolean worldHasChunks(final Path regionDir) {
        if (!Files.isDirectory(regionDir)) {
            return false;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(regionDir, "*.mca")) {
            return stream.iterator().hasNext();
        } catch (IOException e) {
            return false;
        }
    }
}

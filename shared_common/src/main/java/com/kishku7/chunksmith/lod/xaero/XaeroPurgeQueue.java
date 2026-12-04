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


package com.kishku7.chunksmith.lod.xaero;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/**
 * Map-tile removals that have to wait for the map (5.0.0-alpha.8).
 *
 * <p>A client that joins a server whose store was reset learns so at the hello, which is before World Map has finished
 * opening the world. Purging right then found nothing, reported zero and never tried again, so the old terrain stayed
 * on the map for good. A purge asked for here instead waits until the map has been ready, on the same world, for a
 * short settle time. Until it has run, the dimension reports {@link #pending(String)} so nothing new is drawn only to
 * be removed again, and a marker file in the dimension's cache folder carries it over to the next session if the
 * player leaves first.
 */
final class XaeroPurgeQueue {

    /** What the queue needs from the map. */
    interface MapState {
        /** Identifies the world the map has open and is ready to be edited, or null while it is not ready. */
        String readyKey();

        /** Removes our tiles for a dimension. Returns the region files touched, or -1 when it could not run. */
        int purge(String dimension);
    }

    static final String MARKER = ".map-purge";

    private final MapState map;
    private final long settleMillis;
    private final long timeoutMillis;
    private final long pollMillis;
    private final Map<String, Object> owners = new ConcurrentHashMap<>();

    XaeroPurgeQueue(final MapState map, final long settleMillis, final long timeoutMillis, final long pollMillis) {
        this.map = map;
        this.settleMillis = settleMillis;
        this.timeoutMillis = timeoutMillis;
        this.pollMillis = pollMillis;
    }

    /** Whether a removal for this dimension is still waiting to run. */
    boolean pending(final String dimension) {
        return owners.containsKey(dimension);
    }

    /** Whether this cache folder still owes a removal from an earlier session. */
    static boolean owed(final Path dir) {
        return Files.exists(dir.resolve(MARKER));
    }

    /**
     * Asks for our tiles of a dimension to be removed as soon as the map can take it. A later request for the same
     * dimension replaces an earlier one.
     *
     * @param dimension   the CSLOD dimension directory name
     * @param dir         that dimension's cache folder, which holds the marker
     * @param sameSession false once the player has left the server this was asked on
     * @param done        told how many region files were touched, once the removal has run
     */
    void request(final String dimension, final Path dir, final BooleanSupplier sameSession, final IntConsumer done) {
        Path marker = dir.resolve(MARKER);
        try {
            Files.createDirectories(dir);
            Files.write(marker, new byte[0]);
        } catch (IOException e) {
            // Without the marker the removal still runs this session; it just cannot carry over.
        }
        Object owner = new Object();
        owners.put(dimension, owner);
        Thread worker = new Thread(() -> run(dimension, marker, owner, sameSession, done), "chunksmith-map-purge");
        worker.setDaemon(true);
        worker.start();
    }

    private void run(final String dimension, final Path marker, final Object owner, final BooleanSupplier sameSession,
                     final IntConsumer done) {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        String key = null;
        long since = 0L;
        try {
            while (System.currentTimeMillis() < deadline && owners.get(dimension) == owner && sameSession.getAsBoolean()) {
                String now = map.readyKey();
                long time = System.currentTimeMillis();
                if (now == null || !now.equals(key)) {
                    key = now;
                    since = time;
                } else if (time - since >= settleMillis) {
                    int touched = map.purge(dimension);
                    if (touched >= 0) {
                        try {
                            Files.deleteIfExists(marker);
                        } catch (IOException e) {
                            // It will run once more next session and find nothing to remove.
                        }
                        owners.remove(dimension, owner);
                        done.accept(touched);
                        return;
                    }
                    key = null;
                }
                Thread.sleep(pollMillis);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            // Gave up or left the server: the marker stays, so the next session asks again.
            owners.remove(dimension, owner);
        }
    }
}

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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Decides which undrawn regions World Map is asked for next: nearest first, a few at a time, each one given a
 * limited time and a limited number of tries. It knows nothing of World Map itself; see {@link MapView}.
 */
final class XaeroDrawQueue {

    /** What the queue needs from the map, for the layer that is open. */
    interface MapView {
        /** The regions that have a map file but no picture. */
        List<int[]> undrawn() throws Exception;

        boolean drawn(int regionX, int regionZ);

        /** Asks for one region. False when World Map will not take the request now. */
        boolean request(int regionX, int regionZ) throws Exception;
    }

    static final int IN_FLIGHT = 3;
    static final int TRIES = 3;
    static final long GIVE_UP_MILLIS = 60_000L;
    static final long RESCAN_MILLIS = 30_000L;

    private final List<int[]> queue = new ArrayList<>();
    private final Map<Region, Long> inFlight = new HashMap<>();
    private final Map<String, Integer> tries = new HashMap<>();
    private String place = "";
    private long nextScan;
    private int drawn;
    private int gaveUp;

    private record Region(int x, int z) {
    }

    /** Names the world and layer now open. Work queued for another one is dropped. */
    void open(final String openPlace) {
        if (!openPlace.equals(place)) {
            place = openPlace;
            queue.clear();
            inFlight.clear();
            nextScan = 0L;
        }
    }

    /** A region's file changed, so it may be asked for again however often it was tried before. */
    void forget(final int regionX, final int regionZ) {
        String suffix = key(regionX, regionZ);
        tries.keySet().removeIf(name -> name.endsWith(suffix));
    }

    /**
     * Settles what was asked for earlier, looks for more when idle, and asks for the nearest ones.
     *
     * @param mayRequest false to start nothing new, for instance while the game is short of memory
     * @return how many regions a fresh look queued, or 0
     */
    int step(final MapView map, final long now, final double playerX, final double playerZ, final boolean mayRequest)
            throws Exception {
        settle(map, now);
        int found = 0;
        if (queue.isEmpty() && inFlight.isEmpty() && now >= nextScan) {
            nextScan = now + RESCAN_MILLIS;
            found = scan(map, playerX, playerZ);
        }
        while (mayRequest && inFlight.size() < IN_FLIGHT && !queue.isEmpty()) {
            int[] next = queue.remove(queue.size() - 1);
            tries.merge(place + key(next[0], next[1]), 1, Integer::sum);
            if (map.request(next[0], next[1])) {
                inFlight.put(new Region(next[0], next[1]), now);
            }
        }
        return found;
    }

    private void settle(final MapView map, final long now) {
        for (Iterator<Map.Entry<Region, Long>> it = inFlight.entrySet().iterator(); it.hasNext();) {
            Map.Entry<Region, Long> entry = it.next();
            if (map.drawn(entry.getKey().x(), entry.getKey().z())) {
                drawn++;
            } else if (now - entry.getValue() > GIVE_UP_MILLIS) {
                gaveUp++;
            } else {
                continue;
            }
            it.remove();
        }
    }

    private int scan(final MapView map, final double playerX, final double playerZ) throws Exception {
        for (int[] region : map.undrawn()) {
            if (tries.getOrDefault(place + key(region[0], region[1]), 0) < TRIES) {
                queue.add(region);
            }
        }
        // Farthest first, so the nearest region is taken off the end.
        queue.sort(Comparator.<int[]>comparingDouble(r -> {
            double x = r[0] * 512.0 + 256.0 - playerX;
            double z = r[1] * 512.0 + 256.0 - playerZ;
            return x * x + z * z;
        }).reversed());
        return queue.size();
    }

    private static String key(final int regionX, final int regionZ) {
        return "|" + regionX + "_" + regionZ;
    }

    int waiting() {
        return queue.size() + inFlight.size();
    }

    int drawn() {
        return drawn;
    }

    int gaveUp() {
        return gaveUp;
    }
}

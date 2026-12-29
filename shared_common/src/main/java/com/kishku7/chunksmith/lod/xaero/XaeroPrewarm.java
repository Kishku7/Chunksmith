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

import com.kishku7.chunksmith.lod.client.CsLodClientConfig;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Asks World Map to draw the regions it has a file for but no picture of, so they are ready before the map is
 * opened. World Map on its own only loads a region when something on screen asks for it. The layer drawn is the
 * one World Map is showing: the surface, or the cave layer the player is in.
 *
 * <p>Call {@link #tick} from the game thread, and only when World Map is installed.
 */
public final class XaeroPrewarm {

    private static final Logger LOGGER = LoggerFactory.getLogger("Chunksmith");

    private static final int SURFACE_LAYER = Integer.MAX_VALUE;
    private static final int TICK_STEP = 5;
    /** Nothing new is asked for while the game uses more than this share of the memory it may use. */
    private static final double MEMORY_CEILING = 0.85;

    private static final XaeroDrawQueue QUEUE = new XaeroDrawQueue();
    private static int ticks;
    private static int reported;
    private static boolean broken;

    private XaeroPrewarm() {
    }

    public static void tick(final double playerX, final double playerZ) {
        if (broken || ++ticks % TICK_STEP != 0 || !CsLodClientConfig.mapBackgroundDraw()) {
            return;
        }
        try {
            step(playerX, playerZ);
        } catch (Exception | LinkageError e) {
            broken = true;
            LOGGER.warn("Chunksmith: background drawing of World Map regions stopped", e);
        }
    }

    /** A region file was rewritten; forget earlier failures to draw it. */
    static void changed(final int regionX, final int regionZ) {
        QUEUE.forget(regionX, regionZ);
    }

    private static void step(final double playerX, final double playerZ) throws Exception {
        Object processor = XaeroTarget.readyProcessor();
        if (processor == null) {
            return;
        }
        Object saveLoad = XaeroTarget.call(processor, "getMapSaveLoad");
        Path world = (Path) saveLoad.getClass().getMethod("getMWSubFolder", String.class, String.class, String.class)
                .invoke(saveLoad, XaeroTarget.call(processor, "getCurrentWorldId"),
                        XaeroTarget.call(processor, "getCurrentDimId"), XaeroTarget.call(processor, "getCurrentMWId"));
        if (world == null) {
            return;
        }
        int layer = (Integer) XaeroTarget.call(processor, "getCurrentCaveLayer");
        Path folder = layer == SURFACE_LAYER ? world : world.resolve("caves").resolve(Integer.toString(layer));
        Path cache = folder.resolve("cache_" + XaeroTarget.call(processor, "getGlobalVersion"));

        QUEUE.open(System.identityHashCode(processor) + ":" + cache);
        int found = QUEUE.step(view(processor, saveLoad, folder, cache, layer), System.currentTimeMillis(),
                playerX, playerZ, memoryFree());
        report(found);
    }

    private static void report(final int found) {
        if (found > 0) {
            LOGGER.info("Chunksmith: World Map has {} region(s) it has not drawn; drawing them in the background", found);
        }
        int settled = QUEUE.drawn() + QUEUE.gaveUp();
        if (settled != reported && (settled - reported >= 25 || QUEUE.waiting() == 0)) {
            reported = settled;
            LOGGER.info("Chunksmith: World Map background drawing: {} drawn, {} given up, {} waiting",
                    QUEUE.drawn(), QUEUE.gaveUp(), QUEUE.waiting());
        }
    }

    private static boolean memoryFree() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory() < runtime.maxMemory() * MEMORY_CEILING;
    }

    private static XaeroDrawQueue.MapView view(final Object processor, final Object saveLoad, final Path folder,
                                               final Path cache, final int layer) {
        return new XaeroDrawQueue.MapView() {
            @Override
            public List<int[]> undrawn() throws IOException {
                return XaeroPrewarm.undrawn(folder, cache);
            }

            @Override
            public boolean drawn(final int regionX, final int regionZ) {
                return Files.isRegularFile(cache.resolve(regionX + "_" + regionZ + ".xwmc"));
            }

            @Override
            public boolean request(final int regionX, final int regionZ) throws ReflectiveOperationException {
                return XaeroPrewarm.request(processor, saveLoad, layer, regionX, regionZ);
            }
        };
    }

    /** The regions with a map file in {@code folder} and no picture in {@code cache}. */
    static List<int[]> undrawn(final Path folder, final Path cache) throws IOException {
        List<int[]> found = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return found;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.zip")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                name = name.substring(0, name.length() - ".zip".length());
                String[] parts = name.split("_");
                if (parts.length != 2 || Files.exists(cache.resolve(name + ".xwmc"))) {
                    continue;
                }
                try {
                    found.add(new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1])});
                } catch (NumberFormatException e) {
                    LOGGER.debug("Chunksmith: not a region file: {}", file);
                }
            }
        }
        return found;
    }

    private static boolean request(final Object processor, final Object saveLoad, final int layer, final int regionX,
                                   final int regionZ) throws ReflectiveOperationException {
        Object region = XaeroTarget.call(processor, "getLeafMapRegion",
                new Class<?>[] {int.class, int.class, int.class, boolean.class}, layer, regionX, regionZ, true);
        if (region == null) {
            return false;
        }
        synchronized (region) {
            if (!Boolean.TRUE.equals(XaeroTarget.call(region, "canRequestReload_unsynced"))) {
                return false;
            }
            XaeroTarget.call(saveLoad, "requestLoad", new Class<?>[] {region.getClass(), String.class, boolean.class},
                    region, "chunksmith-draw", false);
        }
        return true;
    }
}

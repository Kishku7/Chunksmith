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

import com.kishku7.chunksmith.lod.CsLodChunk;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Puts CSLOD terrain onto Xaero's World Map by writing its region files and telling it they are there.
 *
 * <p>World Map has no API for third-party map data, so this works the way World Map itself does: a region is a
 * {@code <rx>_<rz>.zip} in the folder for the current world, dimension and multiworld, and the map loads whatever
 * it has registered. Every call below is to a public method of World Map's own classes, found by name, so
 * Chunksmith neither compiles against nor ships any of it, and a World Map that changes a name costs us the
 * feature, never the game ({@link #available()} turns false and the cause is logged once).
 *
 * <p>Tiles World Map already holds, drawn from chunks the client really loaded, are never replaced; ours fill the
 * tiles it lacks. The file format and the hooks used are described in the Xaero region codec and tile builder classes next to this one.
 */
public final class XaeroTarget {

    private static final Logger LOGGER = LoggerFactory.getLogger("Chunksmith");

    /** World Map's key for the normal (non-cave) layer. */
    private static final int SURFACE_LAYER = Integer.MAX_VALUE;

    /** What happened to one region. */
    public enum Outcome {
        /** The region file was written and World Map told about it. */
        WROTE,
        /** Every tile of ours was already on the map; nothing to do. */
        UNCHANGED,
        /** World Map is not in a state to take it (no world yet, another dimension): try again later. */
        NOT_READY,
        /** Something went wrong; see the log. */
        FAILED
    }

    private static final AtomicLong regionsWritten = new AtomicLong();
    private static final AtomicLong tilesAdded = new AtomicLong();
    private static final AtomicLong tilesKept = new AtomicLong();
    private static final AtomicInteger failures = new AtomicInteger();
    private static volatile String lastFailure = "";
    private static volatile boolean brokenLogged;
    /** The game's main thread, handed in by the loader code: its Minecraft names are only right when compiled. */
    private static volatile Executor gameThread;

    private XaeroTarget() {
    }

    // ---- availability -----------------------------------------------------------------------------------

    /** True when World Map is loaded, has a world open, and has finished looking for existing region files. */
    public static boolean available() {
        try {
            return session() != null && ready(processor());
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            noteBroken(e);
            return false;
        }
    }

    private static Object session() throws ReflectiveOperationException {
        Class<?> type = Class.forName("xaero.map.WorldMapSession");
        return type.getMethod("getCurrentSession").invoke(null);
    }

    private static Object processor() throws ReflectiveOperationException {
        Object session = session();
        return session == null ? null : call(session, "getMapProcessor");
    }

    /** World Map's processor when it can take requests, else null. */
    static Object readyProcessor() throws ReflectiveOperationException {
        Object processor = processor();
        return ready(processor) ? processor : null;
    }

    private static boolean ready(final Object processor) throws ReflectiveOperationException {
        if (processor == null) {
            return false;
        }
        Object saveLoad = call(processor, "getMapSaveLoad");
        return saveLoad != null && Boolean.TRUE.equals(call(saveLoad, "isRegionDetectionComplete"))
                && call(processor, "getCurrentWorldId") != null;
    }

    // ---- injection --------------------------------------------------------------------------------------

    /**
     * Adds a CSLOD region's chunks to the map. Safe off the game thread: the file work runs on the caller, and
     * the calls into World Map that need its main thread are queued to it and awaited.
     *
     * @param dimension the CSLOD dimension directory name, e.g. {@code minecraft_overworld}; must be the
     *                  dimension the player is in
     */
    public static Outcome inject(final Executor mainThread, final String dimension, final int regionX, final int regionZ,
                                 final List<CsLodChunk> chunks) {
        gameThread = mainThread;
        if (!supportsDimension(dimension)) {
            return Outcome.UNCHANGED;
        }
        // Old tiles of this dimension are still waiting to be removed: anything drawn now would go with them.
        if (PURGES.pending(dimension)) {
            return Outcome.NOT_READY;
        }
        // A bedrock-roofed Nether is shown by World Map through cave layers, so it gets one file per layer.
        boolean caves = "minecraft_the_nether".equals(dimension) && XaeroTileBuilder.isRoofed(chunks);
        try {
            Object processor = processor();
            if (!ready(processor)) {
                return Outcome.NOT_READY;
            }
            String xaeroDim = (String) call(processor, "getCurrentDimId");
            if (xaeroDim == null || !xaeroDim.equals(folderName(dimension))) {
                return Outcome.NOT_READY;
            }
            Object saveLoad = call(processor, "getMapSaveLoad");
            String worldId = (String) call(processor, "getCurrentWorldId");
            String mwId = (String) call(processor, "getCurrentMWId");
            Path folder = (Path) saveLoad.getClass().getMethod("getMWSubFolder", String.class, String.class, String.class)
                    .invoke(saveLoad, worldId, xaeroDim, mwId);
            if (folder == null) {
                return Outcome.NOT_READY;
            }
            if (!caves) {
                return injectLayer(folder, regionX, regionZ, chunks, XaeroRegionCodec.SURFACE_CAVE_START, SURFACE_LAYER);
            }
            Outcome overall = Outcome.UNCHANGED;
            for (int layer = NETHER_FIRST_LAYER; layer <= NETHER_LAST_LAYER; layer++) {
                Outcome one = injectLayer(folder.resolve("caves").resolve(Integer.toString(layer)), regionX, regionZ, chunks,
                        layer * 16 + NETHER_LAYER_OFFSET, layer);
                if (one == Outcome.FAILED || one == Outcome.NOT_READY) {
                    return one;
                }
                if (one == Outcome.WROTE) {
                    overall = Outcome.WROTE;
                }
            }
            return overall;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            failures.incrementAndGet();
            lastFailure = e.toString();
            noteBroken(e);
            return Outcome.FAILED;
        }
    }

    /**
     * The Nether cave layers we write. World Map's layer is the cave start shifted down four bits, and the cave start
     * is where the player is (the first solid block above their head, at most three blocks up), so the Nether's 8 bands
     * of 16 blocks (y 0 to 127) are layers 0 to 7. Each layer's tiles are drawn from the middle of its band, which is
     * close enough that a player anywhere in the band sees the right cavern; World Map redraws the part around them from
     * the real chunks as soon as they are loaded.
     */
    static final int NETHER_FIRST_LAYER = 0;
    static final int NETHER_LAST_LAYER = 7;
    static final int NETHER_LAYER_OFFSET = 8;

    /** Writes one region file into {@code folder} (a surface or one cave layer's folder) and tells World Map. */
    private static Outcome injectLayer(final Path folder, final int regionX, final int regionZ, final List<CsLodChunk> chunks,
                                       final int caveStart, final int layerKey) {
        try {
            Files.createDirectories(folder);
            Path file = folder.resolve(regionX + "_" + regionZ + ".zip");

            byte[] existing = null;
            if (Files.isRegularFile(file)) {
                try {
                    existing = XaeroRegionCodec.unzip(Files.readAllBytes(file));
                } catch (IOException e) {
                    // A file we cannot read back exactly is World Map's own or a newer format. Leave it alone.
                    LOGGER.debug("Chunksmith: not touching Xaero region {} {}: {}", regionX, regionZ, e.toString());
                    return Outcome.UNCHANGED;
                }
            }
            Path ownedFile = folder.resolve(regionX + "_" + regionZ + ".csown");
            int[] ownedBefore = existing == null ? null : readOwned(ownedFile);
            XaeroRegionWriter.Region region;
            try {
                region = XaeroRegionWriter.build(regionX, regionZ, chunks, existing, ownedBefore, caveStart);
            } catch (IOException e) {
                LOGGER.debug("Chunksmith: Xaero region {} {} could not be merged: {}", regionX, regionZ, e.toString());
                return Outcome.UNCHANGED;
            }
            if (region.unchanged()) {
                return Outcome.UNCHANGED;
            }
            Path temp = folder.resolve(regionX + "_" + regionZ + ".zip.chunksmith");
            Files.write(temp, XaeroRegionCodec.zip(region.xaeroBytes));
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            writeOwned(ownedFile, region.owned);
            regionsWritten.incrementAndGet();
            tilesAdded.addAndGet(region.tilesAdded);
            tilesKept.addAndGet(region.tilesKept);

            File fileHandle = file.toFile();
            onMainThread(() -> register(regionX, regionZ, fileHandle, layerKey));
            return Outcome.WROTE;
        } catch (LinkageError | RuntimeException | IOException e) {
            failures.incrementAndGet();
            lastFailure = e.toString();
            noteBroken(e);
            return Outcome.FAILED;
        }
    }

    /** How long World Map must stay ready on one world before tiles are removed: it re-opens it shortly after a join. */
    private static final long PURGE_SETTLE_MILLIS = 5000L;
    private static final long PURGE_TIMEOUT_MILLIS = 600_000L;
    private static final long PURGE_POLL_MILLIS = 500L;

    private static final XaeroPurgeQueue PURGES = new XaeroPurgeQueue(new XaeroPurgeQueue.MapState() {
        @Override
        public String readyKey() {
            return openWorld();
        }

        @Override
        public int purge(final String dimension) {
            return XaeroTarget.purge(dimension);
        }
    }, PURGE_SETTLE_MILLIS, PURGE_TIMEOUT_MILLIS, PURGE_POLL_MILLIS);

    /**
     * Removes the map tiles Chunksmith wrote for a dimension, leaving everything the player explored. Called when the
     * server says its LOD store was reset: those tiles describe terrain that no longer exists. World Map may still be
     * opening the world at that moment, so this waits for it; see {@link XaeroPurgeQueue}.
     *
     * @param dimension   the CSLOD dimension directory name
     * @param cacheDir    that dimension's cache folder
     * @param sameSession false once the player has left the server
     * @param done        told how many region files were touched
     */
    public static void purgeWhenReady(final Executor mainThread, final String dimension, final Path cacheDir,
                                      final BooleanSupplier sameSession, final IntConsumer done) {
        gameThread = mainThread;
        PURGES.request(dimension, cacheDir, sameSession, done);
    }

    /** Whether a removal asked for in an earlier session never got to run. */
    public static boolean purgeOwed(final Path cacheDir) {
        return XaeroPurgeQueue.owed(cacheDir);
    }

    private static String openWorld() {
        try {
            if (session() == null) {
                return null;
            }
            Object processor = processor();
            return ready(processor) ? call(processor, "getCurrentWorldId") + "|" + call(processor, "getCurrentMWId") : null;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            noteBroken(e);
            return null;
        }
    }

    /** Returns the number of region files touched, or -1 when World Map could not take the removal. */
    private static int purge(final String dimension) {
        try {
            Object processor = processor();
            if (!ready(processor)) {
                return -1;
            }
            Object saveLoad = call(processor, "getMapSaveLoad");
            String worldId = (String) call(processor, "getCurrentWorldId");
            String mwId = (String) call(processor, "getCurrentMWId");
            if (saveLoad == null || worldId == null || mwId == null) {
                return -1;
            }
            Path folder = (Path) saveLoad.getClass().getMethod("getMWSubFolder", String.class, String.class, String.class)
                    .invoke(saveLoad, worldId, folderName(dimension), mwId);
            if (folder == null) {
                return -1;
            }
            // Only the dimension World Map has loaded needs telling; any other is not in its memory.
            String current = ready(processor) ? (String) call(processor, "getCurrentDimId") : null;
            boolean loaded = current != null && current.equals(folderName(dimension));
            int touched = purgeFolder(folder, SURFACE_LAYER, loaded);
            for (int layer = NETHER_FIRST_LAYER; layer <= NETHER_LAST_LAYER; layer++) {
                touched += purgeFolder(folder.resolve("caves").resolve(Integer.toString(layer)), layer, loaded);
            }
            return touched;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            LOGGER.debug("Chunksmith: could not clear Xaero tiles for {}: {}", dimension, e.toString());
            return -1;
        }
    }

    private static int purgeFolder(final Path folder, final int layerKey, final boolean loaded) {
        if (!Files.isDirectory(folder)) {
            return 0;
        }
        int touched = 0;
        try (java.nio.file.DirectoryStream<Path> owned = Files.newDirectoryStream(folder, "*.csown")) {
            for (Path ownedFile : owned) {
                String name = ownedFile.getFileName().toString();
                String[] parts = name.substring(0, name.length() - ".csown".length()).split("_");
                if (parts.length != 2) {
                    continue;
                }
                try {
                    int regionX = Integer.parseInt(parts[0]);
                    int regionZ = Integer.parseInt(parts[1]);
                    Path file = folder.resolve(regionX + "_" + regionZ + ".zip");
                    if (Files.isRegularFile(file)) {
                        XaeroRegionWriter.Region region = XaeroRegionWriter.clearOwned(
                                XaeroRegionCodec.unzip(Files.readAllBytes(file)), readOwned(ownedFile));
                        Path temp = folder.resolve(regionX + "_" + regionZ + ".zip.chunksmith");
                        Files.write(temp, XaeroRegionCodec.zip(region.xaeroBytes));
                        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                        if (loaded) {
                            File handle = file.toFile();
                            onMainThread(() -> register(regionX, regionZ, handle, layerKey));
                        }
                        touched++;
                    }
                    Files.deleteIfExists(ownedFile);
                } catch (NumberFormatException | IOException | LinkageError e) {
                    LOGGER.debug("Chunksmith: could not clear Xaero region {}: {}", name, e.toString());
                }
            }
        } catch (IOException e) {
            LOGGER.debug("Chunksmith: could not list {}: {}", folder, e.toString());
        }
        return touched;
    }

    /** The tile hashes we recorded beside a region file, or null when there is no readable record. */
    private static int[] readOwned(final Path file) {
        try {
            if (!Files.isRegularFile(file)) {
                return null;
            }
            byte[] raw = Files.readAllBytes(file);
            if (raw.length != 4 * XaeroRegionCodec.TILES * XaeroRegionCodec.TILES) {
                return null;
            }
            int[] hashes = new int[XaeroRegionCodec.TILES * XaeroRegionCodec.TILES];
            java.nio.ByteBuffer.wrap(raw).asIntBuffer().get(hashes);
            return hashes;
        } catch (IOException e) {
            return null;
        }
    }

    private static void writeOwned(final Path file, final int[] hashes) {
        try {
            java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(hashes.length * 4);
            buffer.asIntBuffer().put(hashes);
            Files.write(file, buffer.array());
        } catch (IOException e) {
            LOGGER.debug("Chunksmith: could not record the tiles written for Xaero region {}: {}", file.getFileName(), e.toString());
        }
    }

    /**
     * Whether the surface layer is the right thing to feed in this dimension. The Nether has a bedrock roof, so a
     * top-down scan would map the ceiling, and World Map shows the Nether through its cave layers (chosen by the
     * player's height), which this does not write yet. Feeding the wrong picture is worse than none.
     */
    public static boolean supportsDimension(final String csDimension) {
        // Every dimension is tried. The Nether is decided region by region in inject(): a roofless one maps like any
        // surface, a roofed one is left to cave layers.
        return true;
    }

    /** The dimension the last pass left out of the map because it is not supported yet, or null. */
    private static volatile String skippedDimension;
    private static volatile String skippedReason = "";

    /** Records (or, with null, clears) that a dimension was left out of the map, so status can say why it shows zeros. */
    public static void noteSkipped(final String csDimension) {
        noteSkipped(csDimension, "World Map is not fed from that dimension yet");
    }

    /** As above, with the reason shown to the player. */
    public static void noteSkipped(final String csDimension, final String reason) {
        skippedDimension = csDimension;
        skippedReason = reason;
    }

    /**
     * Tells World Map the region file exists. A region it has not met is registered as a detection, which is
     * exactly what its own world-open scan does per file; one it already holds is marked outdated and queued for
     * a reload so it reads our file instead of what it has in memory.
     */
    private static void register(final int regionX, final int regionZ, final File file, final int layerKey) {
        try {
            Object processor = processor();
            if (!ready(processor)) {
                return;
            }
            Object region = call(processor, "getLeafMapRegion",
                    new Class<?>[] {int.class, int.class, int.class, boolean.class},
                    layerKey, regionX, regionZ, false);
            Object dimension = call(call(processor, "getMapWorld"), "getCurrentDimension");
            Object layer = call(call(dimension, "getLayeredMapRegions"), "getLayer",
                    new Class<?>[] {int.class}, layerKey);
            if (region == null) {
                // World Map draws from an existing picture and would not read the new file behind it.
                outdatePicture(file, (Integer) call(processor, "getGlobalVersion"));
                XaeroPrewarm.changed(regionX, regionZ);
                Object known = call(layer, "getRegionDetection", new Class<?>[] {int.class, int.class}, regionX, regionZ);
                Object complete = call(layer, "getCompleteRegionDetection", new Class<?>[] {int.class, int.class}, regionX, regionZ);
                if (known == null && complete == null) {
                    Class<?> detectionType = Class.forName("xaero.map.file.RegionDetection");
                    Constructor<?> ctor = detectionType.getConstructor(String.class, String.class, String.class,
                            int.class, int.class, File.class, int.class, boolean.class);
                    Object detection = ctor.newInstance(call(processor, "getCurrentWorldId"),
                            call(processor, "getCurrentDimId"), call(processor, "getCurrentMWId"),
                            regionX, regionZ, file, call(processor, "getGlobalVersion"), true);
                    call(layer, "addRegionDetection", new Class<?>[] {detectionType}, detection);
                }
                return;
            }
            Object saveLoad = call(processor, "getMapSaveLoad");
            synchronized (region) {
                byte state = (Byte) call(region, "getLoadState");
                if (Boolean.TRUE.equals(call(region, "isBeingWritten")) && state == 1) {
                    return;
                }
                if (call(region, "getCacheFile") != null) {
                    call(region, "convertCacheToOutdated", new Class<?>[] {saveLoad.getClass(), String.class},
                            saveLoad, "chunksmith");
                }
                call(region, "setLoadState", new Class<?>[] {byte.class}, (byte) 4);
            }
            call(saveLoad, "requestLoad", new Class<?>[] {region.getClass(), String.class, boolean.class},
                    region, "chunksmith", false);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            failures.incrementAndGet();
            lastFailure = e.toString();
            noteBroken(e);
        }
    }

    /**
     * Renames the cached picture of a region the way World Map marks one as out of date, so the region file is read
     * again the next time the region is loaded. Does nothing when there is no picture.
     */
    static void outdatePicture(final File regionFile, final int globalVersion) {
        String name = regionFile.getName();
        Path picture = regionFile.toPath().resolveSibling("cache_" + globalVersion)
                .resolve(name.substring(0, name.length() - ".zip".length()) + ".xwmc");
        if (!Files.isRegularFile(picture)) {
            return;
        }
        try {
            Files.move(picture, picture.resolveSibling(picture.getFileName() + ".outdated"),
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOGGER.debug("Chunksmith: could not mark {} as outdated: {}", picture, e.toString());
        }
    }

    // ---- debug helpers (the /csclient xaero command) ------------------------------------------------------

    /**
     * Builds World Map's full-screen map for the caller to show. Opening it needs Minecraft's own methods, whose
     * names differ per loader, so only World Map's classes are looked up by name here.
     *
     * @param zoom   World Map's zoom (pixels per block; its default is 3, 0.1 shows several thousand blocks), or
     *               a value of zero or less to leave it as the player last set it
     * @param player the local player
     * @return the screen, or {@code null} when World Map has no world open
     */
    public static Object mapScreen(final double zoom, final Object player) throws ReflectiveOperationException {
        Object processor = processor();
        if (processor == null) {
            return null;
        }
        Class<?> guiType = Class.forName("xaero.map.gui.GuiMap");
        if (zoom > 0.0) {
            java.lang.reflect.Field scale = guiType.getDeclaredField("destScale");
            scale.setAccessible(true);
            scale.setDouble(null, zoom);
        }
        for (Constructor<?> ctor : guiType.getConstructors()) {
            Class<?>[] types = ctor.getParameterTypes();
            if (types.length == 4 && types[2].isInstance(processor) && types[3].isInstance(player)) {
                return ctor.newInstance(null, null, processor, player);
            }
        }
        throw new NoSuchMethodException("xaero.map.gui.GuiMap constructor");
    }

    /** One line for logs and {@code /csclient status}. */
    public static String describe() {
        return "xaero: " + (available() ? "ready" : "not ready") + ", " + regionsWritten.get() + " region file(s) written, "
                + tilesAdded.get() + " tile(s) added, " + tilesKept.get() + " kept from World Map"
                + (failures.get() > 0 ? ", " + failures.get() + " failure(s), last: " + lastFailure : "")
                + (skippedDimension != null ? "; NOT written for " + skippedDimension + ": " + skippedReason : "");
    }

    // ---- reflection plumbing ----------------------------------------------------------------------------

    /** The folder name World Map gives a dimension: {@code null} for the overworld, {@code DIM-1}, {@code DIM1}, else {@code ns$path}. */
    static String folderName(final String csDimension) {
        switch (csDimension) {
            case "minecraft_overworld":
                return "null";
            case "minecraft_the_nether":
                return "DIM-1";
            case "minecraft_the_end":
                return "DIM1";
            default:
                int sep = csDimension.indexOf('_');
                return sep < 0 ? csDimension : csDimension.substring(0, sep) + "$" + csDimension.substring(sep + 1);
        }
    }

    static Object call(final Object target, final String name) throws ReflectiveOperationException {
        return call(target, name, new Class<?>[0]);
    }

    static Object call(final Object target, final String name, final Class<?>[] types, final Object... args)
            throws ReflectiveOperationException {
        try {
            Method method = findMethod(target.getClass(), name, types);
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw e;
        }
    }

    private static Method findMethod(final Class<?> type, final String name, final Class<?>[] types) throws NoSuchMethodException {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            for (Method m : c.getMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == types.length && assignable(m.getParameterTypes(), types)) {
                    return m;
                }
            }
        }
        throw new NoSuchMethodException(type.getName() + "#" + name);
    }

    private static boolean assignable(final Class<?>[] declared, final Class<?>[] wanted) {
        for (int i = 0; i < declared.length; i++) {
            if (!declared[i].isAssignableFrom(wanted[i]) && !wanted[i].isAssignableFrom(declared[i])) {
                return false;
            }
        }
        return true;
    }

    private static void onMainThread(final Runnable task) {
        gameThread.execute(task);
    }

    private static void noteBroken(final Throwable cause) {
        if (!brokenLogged) {
            brokenLogged = true;
            LOGGER.warn("Chunksmith: the Xaero's World Map hooks failed ({}). The far map will not be filled this session;"
                    + " everything else works. Please report this with your World Map version.", cause.toString());
        }
    }
}

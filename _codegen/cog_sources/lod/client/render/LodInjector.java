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

package com.kishku7.chunksmith.lod.client.render;

import com.kishku7.chunksmith.lod.client.CsLodClientConfig;
import com.kishku7.chunksmith.lod.client.CsLodDimension;
import com.kishku7.chunksmith.lod.client.CsLodStore;
import com.kishku7.chunksmith.lod.client.InjectedIndex;
import com.kishku7.chunksmith.lod.client.InjectedRegions;
import com.kishku7.chunksmith.lod.client.Renderers;
import com.kishku7.chunksmith.lod.client.net.CsLodClientNet;
import com.kishku7.chunksmith.lod.CsLodCodec;
import com.kishku7.chunksmith.lod.CsLodChunk;
import com.kishku7.chunksmith.lod.CsLodRegionStore;
import com.kishku7.chunksmith.lod.xaero.XaeroTarget;
import com.kishku7.chunksmith.lod.net.CsLodMessages;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The store-to-renderer walk: every downloaded CSLOD record, handed to whichever renderer the player has.
 * Runs off the game thread; rebuilding chunks and pushing them into a renderer is real work, and it must
 * never make the game stutter while the player keeps playing and their horizon fills in behind them.
 */
public final class LodInjector {

    private static final Logger LOGGER = LoggerFactory.getLogger("Chunksmith");

    private static final long READY_TIMEOUT_MILLIS = 60_000L;

    private static final long READY_POLL_MILLIS = 250L;

    private static final AtomicLong chunks = new AtomicLong();
    private static final AtomicLong voxySections = new AtomicLong();
    private static final AtomicLong dhChunks = new AtomicLong();
    private static final AtomicLong mapRegions = new AtomicLong();

    /**
     * Which injection session is current. Bumped when the session a running injection belongs to has gone
     * away: a disconnect, a cancel, or a server that has stopped (mod_support #16).
     *
     * <p>A worker captures this value when it starts and stops as soon as it no longer matches. The level
     * check below is not enough alone: it catches the player changing dimension but not the world ending
     * underneath us; in singleplayer the client level can still be there while the integrated server is
     * shutting down. One was seen logging "injected 17500 chunks" ~45s after "Stopping server".
     *
     * <p>A counter rather than the boolean it replaces. The boolean was set true by {@code stop()} on
     * disconnect and cleared by an {@code arm()} that only one of the two callers made, the in-band
     * fallback. The backchannel is the path almost every player is on, so the first disconnect of a game
     * session latched the flag true and every join after it aborted at region 0 for the remaining life of
     * the process. A generation has no pairing to get wrong: a new injection reads the current value as
     * its own baseline, so there is nothing to arm and {@code arm()} is gone rather than fixed.
     */
    private static final AtomicInteger SESSION = new AtomicInteger();

    /** Asks every running injection to stop at its next region boundary. */
    public static void stop() {
        SESSION.incrementAndGet();
    }

    private LodInjector() {
    }

    /**
     * Regions already injected this session, keyed by ({@code dimension}, x, z), never by x/z alone;
     * {@link InjectedRegions} says what keying on coordinates alone cost. Cleared on disconnect: the store
     * is keyed by server, and so is this.
     */
    private static final InjectedRegions INJECTED = new InjectedRegions();

    /** How many times a region may be handed back to try Distant Horizons again within one session. */
    private static final int DH_RETRY_LIMIT = 3;

    /**
     * Regions handed back this session because Distant Horizons did not take them, keyed {@code dimension:x:z}. The
     * cap exists because a DH that refuses a region for a reason of its own would otherwise have it pushed to
     * voxy and the map again at every sync, forever.
     */
    private static final Map<String, Integer> DH_RETRIES = new ConcurrentHashMap<>();

    private static boolean mayRetryDh(final String dimension, final int x, final int z) {
        return DH_RETRIES.merge(dimension + ":" + x + ":" + z, 1, Integer::sum) <= DH_RETRY_LIMIT;
    }

    /**
     * The on-disk half of the same question, one per dimension we have injected into this session.
     *
     * <p>{@link #INJECTED} is emptied on disconnect, which meant a join began believing the renderer held
     * nothing, so every region in range was decoded and pushed again into a voxy database and a DH sqlite
     * that had persisted every one of them. That is minutes of CPU per join for terrain already on screen,
     * and on a two-core machine the difference between playable and not (mod_support #15). So each
     * dimension's claims go to a {@code .injected} sidecar; this map is only a per-session handle cache.
     */
    private static final Map<String, InjectedIndex> PERSISTED =
            new ConcurrentHashMap<>();

    /**
     * Injects specific regions of a downloaded store into every renderer that is present. Skips any region
     * already injected this session, so this is safe to call on every travel refresh.
     *
     * <p>The records must belong to the level they are being pushed into, and this is where that is
     * checked. Both adapters resolve their target from the level we hand them, so the wrong dimension's
     * records are faithfully written into the right renderer for the wrong world, and neither DH nor
     * voxy validates it. (It has happened: 1089 overworld chunks into the End's database, and in
     * 3.1.0-beta-2 the overworld's whole store into the Nether.)
     *
     * @param storeRoot the client's store for this server ({@code .../chunksmith/lod/<server>})
     * @param dimension the dimension these records belong to -- MUST be the level's own dimension
     * @param regions   the regions to inject, typically everything the server just told us is in range
     */
    public static void injectRegions(final Path storeRoot, final String dimension,
                                     final List<CsLodMessages.RegionEntry> regions,
                                     final Consumer<String> progress) {
        // Captured together with the level, and for the same reason: both are "the world this batch of
        // records belongs to", and both are re-checked per region below.
        int session = SESSION.get();
        Minecraft client = Minecraft.getInstance();
        Level level = client.level;
        if (level == null) {
            LOGGER.info("Chunksmith: no world loaded; nothing to inject");
            return;
        }

        // A download that was in flight when the player stepped through a portal lands here with the
        // dimension it was fetched for, and the level is now somewhere else entirely.
        String levelDimension = CsLodDimension.of(level);
        if (!levelDimension.equals(dimension)) {
            LOGGER.info("Chunksmith: not injecting {} LOD data. The player is now in {}. (Terrain from"
                            + " another dimension is not a substitute for this one's; the data for {} will"
                            + " be fetched for the level the player is actually in.)",
                    dimension, levelDimension, levelDimension);
            return;
        }

        // What did the last session hand this renderer? Seeded before the first claim of this dimension,
        // so the claims below start from the truth on disk rather than an empty map; without it the
        // whole in-range store is "new" at every join. Null means a malformed dimension id; do not persist.
        boolean voxyInstalled = Renderers.hasVoxy();
        boolean dhInstalled = Renderers.hasDh();
        // Xaero's World Map reads these regions as map files, but only on a server: in singleplayer it builds
        // its map from the world's own chunk storage (see CsLodClientNet.hello).
        boolean mapInstalled = CsLodClientNet.feedsMap();
        // Installed is not the same as fed: the Nether is left out of the map for now (see XaeroTarget.supportsDimension).
        boolean mapWanted = mapInstalled && XaeroTarget.supportsDimension(dimension);
        InjectedIndex index = PERSISTED.computeIfAbsent(dimension, dim -> {
            InjectedIndex opened = InjectedIndex.open(storeRoot, dim,
                    InjectedIndex.epochFor(voxyInstalled, dhInstalled, mapInstalled, dim, CsLodCodec.VERSION),
                    CsLodClientConfig.reinjectOnJoin());
            if (opened != null && opened.size() > 0) {
                for (long[] entry : opened.entries()) {
                    INJECTED.seed(dim, (int) entry[0], (int) entry[1], entry[2]);
                }
                LOGGER.info("Chunksmith: {} region(s) of {} were already given to this renderer in an"
                        + " earlier session; only what has changed will be injected", opened.size(), dim);
            }
            return opened;
        });

        // Claim by (dimension, region, token). An already-drawn region is skipped, unless the server is
        // advertising a different version of it, which during a pregen is the normal case under the
        // player's feet. Keying on coordinates alone threw a re-downloaded, grown region away.
        List<CsLodMessages.RegionEntry> fresh = new ArrayList<>();
        for (CsLodMessages.RegionEntry region : regions) {
            if (INJECTED.claim(dimension, region.regionX(), region.regionZ(), region.hash())) {
                fresh.add(region);
            }
        }
        if (fresh.isEmpty()) {
            return;
        }

        // Wait for a renderer to become ready. On a 1 GbE LAN the whole 19 MB store downloads in under a
        // second, roughly one second before Distant Horizons announces the level; inject immediately and
        // there is nothing to inject into. The download succeeds, the injector bails, and the player sees
        // empty sky while every log line says success.
        if (!awaitRenderer(level)) {
            // Un-mark them: a renderer that shows up later must still get this data.
            for (CsLodMessages.RegionEntry region : fresh) {
                INJECTED.release(dimension, region.regionX(), region.regionZ());
                forget(index, region);
            }
            LOGGER.info("Chunksmith: no renderer became ready within {}s (voxy={} dh={}); "
                            + "downloaded LODs are cached and will be injected on the next join",
                    READY_TIMEOUT_MILLIS / 1000, Renderers.hasVoxy(), Renderers.hasDh());

            return;
        }

        boolean voxy = voxyInstalled && VoxyTarget.available();
        boolean dh = dhInstalled && DhTarget.available(level);
        boolean map = mapWanted && XaeroTarget.available();
        XaeroTarget.noteSkipped(mapInstalled && !mapWanted ? dimension : null);

        // Only write a claim down when we are injecting into every renderer the player has. If one is
        // installed but not ready, this pass feeds the other and the session-only claim still suppresses a
        // re-push during this session, but nothing goes on disk, because a persisted claim would tell
        // the next join that the renderer which never received the data already has it.
        boolean persist = index != null && voxy == voxyInstalled && dh == dhInstalled && map == mapWanted;

        // Name the dimension. It is the one fact that made the difference between "it works" and "there is
        // an ocean in the Nether", and it costs nothing to print.
        progress.accept("injecting " + fresh.size() + " new region(s) of " + dimension + " into "
                + (voxy ? "voxy " : "") + (dh ? "distant-horizons " : "") + (map ? "xaero-world-map" : "")
                + (mapInstalled && !mapWanted ? " (Xaero's World Map is NOT fed from " + dimension + " yet)" : ""));

        Path dir = CsLodStore.dimensionDir(storeRoot, dimension);
        if (dir == null) {
            LOGGER.warn("Chunksmith: refusing to inject a malformed dimension id");
            return;
        }

        // A first join on a big world is tens of minutes of installing after a download that took
        // seconds, and the only sign of life used to be a log line nobody reads. So a long install says where
        // it is every two minutes, in the log and in chat. A short one stays quiet in chat.
        final long installStart = System.nanoTime();
        final long chunksAtStart = chunks.get();
        long nextStatus = installStart + STATUS_INTERVAL_NANOS;
        final boolean chatty = fresh.size() >= CHAT_MIN_REGIONS;
        if (chatty) {
            tell("Installing " + fresh.size() + " LOD regions of far terrain. It fills in outward from you, and"
                    + " you will get an update here every 2 minutes.");
        }
        for (int i = 0; i < fresh.size(); i++) {
            CsLodMessages.RegionEntry region = fresh.get(i);

            long now = System.nanoTime();
            if (now >= nextStatus) {
                nextStatus = now + STATUS_INTERVAL_NANOS;
                String status = statusLine(i, fresh.size(), chunks.get() - chunksAtStart, now - installStart);
                progress.accept(status);
                if (chatty) {
                    tell(status);
                }
            }

            // A large store is minutes of work and the player can walk into a portal half way through.
            // The level we were handed is then not the level on screen, and DH/voxy would take the rest of
            // this dimension's records into the new one. Stop, and give the untouched regions back.
            boolean sessionEnded = SESSION.get() != session;
            if (sessionEnded || Minecraft.getInstance().level != level) {
                for (int j = i; j < fresh.size(); j++) {
                    INJECTED.release(dimension, fresh.get(j).regionX(), fresh.get(j).regionZ());
                    forget(index, fresh.get(j));
                }
                flush(index, dimension);
                // Say which of the two happened: they are different events with different fixes, and the
                // old wording announced a dimension change for both, hiding the latched-flag bug above.
                LOGGER.info("Chunksmith: stopping the {} LOD injection ({}). {} region(s) were not"
                                + " injected and will be re-fetched {}.",
                        dimension,
                        sessionEnded ? "the session ended" : "the player is no longer in this world",
                        fresh.size() - i,
                        sessionEnded ? "on the next join" : "if the player returns");
                return;
            }

            // Xaero takes a whole region at once: its file holds one palette across all 1024 tiles.
            List<CsLodChunk> forMap = map ? new ArrayList<>() : null;
            final AtomicInteger dhMissed = new AtomicInteger();
            try {
                CsLodRegionStore.forEachChunkInRegion(dir, region.regionX(), region.regionZ(),
                        record -> {
                    if (map) {
                        forMap.add(record);
                    }
                    if (voxy) {
                        voxySections.addAndGet(VoxyTarget.inject(level, record));
                    }
                    if (dh) {
                        if (DhTarget.inject(level, record)) {
                            dhChunks.incrementAndGet();
                        } else {
                            dhMissed.incrementAndGet();
                        }
                    }
                    long done = chunks.incrementAndGet();
                    if (done % 500 == 0) {
                        progress.accept("injected " + done + " chunks");
                    }
                });
                if (map) {
                    XaeroTarget.Outcome outcome = XaeroTarget.inject(Minecraft.getInstance(), dimension, region.regionX(), region.regionZ(), forMap);
                    // World Map follows a level change a moment after the game does, so give it up to 20 s to catch up
                    // before handing the region back for the next sync.
                    for (int wait = 0; outcome == XaeroTarget.Outcome.NOT_READY && wait < 40 && SESSION.get() == session; wait++) {
                        try {
                            Thread.sleep(500L);
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                        outcome = XaeroTarget.inject(Minecraft.getInstance(), dimension, region.regionX(), region.regionZ(), forMap);
                    }
                    if (outcome == XaeroTarget.Outcome.NOT_READY || outcome == XaeroTarget.Outcome.FAILED) {
                        // World Map was not in a state to take it: give the region back so a later refresh retries.
                        INJECTED.release(dimension, region.regionX(), region.regionZ());
                        forget(index, region);
                        continue;
                    }
                    mapRegions.incrementAndGet();
                }
                // Distant Horizons refused some of this region (it closed, or was restarting, under us). Writing it
                // down as injected would tell every later join that DH has terrain it never got, a hole that
                // nothing ever repaired. Hand it back instead; the next sync pushes it again.
                if (dhMissed.get() > 0 && mayRetryDh(dimension, region.regionX(), region.regionZ())) {
                    INJECTED.release(dimension, region.regionX(), region.regionZ());
                    forget(index, region);
                    LOGGER.info("Chunksmith: Distant Horizons did not take {} chunk(s) of region {}.{}; it will be"
                            + " pushed again at the next sync", dhMissed.get(), region.regionX(), region.regionZ());
                    continue;
                }
                // Recorded per region as it completes, not in one write at the end: a session killed
                // half way through must not lose the regions it did inject, or claim ones it did not.
                if (persist) {
                    index.put(region.regionX(), region.regionZ(), region.hash());
                }
            } catch (IOException e) {
                // Un-mark it so a later refresh retries this region rather than skipping it forever.
                INJECTED.release(dimension, region.regionX(), region.regionZ());
                forget(index, region);
                LOGGER.warn("Chunksmith: failed to read region {}.{}: {}",
                        region.regionX(), region.regionZ(), e.toString());
            }
        }

        // Distant Horizons is installed but was not ready, so this pass fed only the others. The session claim made
        // above would keep DH from ever getting these regions this session; hand them back so the next sync
        // feeds it once it is up (voxy and the map are fed again, which costs less than a hole).
        if (dhInstalled && !dh && !DhTarget.isDisabled()) {
            int owed = 0;
            for (CsLodMessages.RegionEntry region : fresh) {
                if (mayRetryDh(dimension, region.regionX(), region.regionZ())) {
                    INJECTED.release(dimension, region.regionX(), region.regionZ());
                    owed++;
                }
            }
            if (owed > 0) {
                LOGGER.info("Chunksmith: Distant Horizons was not ready, so {} region(s) of {} were not given to it;"
                        + " they will be pushed at the next sync", owed, dimension);
            }
        }

        flush(index, dimension);

        progress.accept("done, " + chunks.get() + " chunks"
                + (voxy ? ", " + voxySections.get() + " voxy sections" : "")
                + (dh ? ", " + dhChunks.get() + " to distant-horizons (" + DhTarget.describe() + ")" : "")
                + (map ? ", " + XaeroTarget.describe() : "")
                + (mapInstalled && !mapWanted ? ", xaero: skipped, " + dimension + " is not supported yet" : ""));

        if (chatty) {
            long seconds = Math.max(1L, (System.nanoTime() - installStart) / 1_000_000_000L);
            tell("LOD install finished: " + (chunks.get() - chunksAtStart) + " chunks in " + duration(seconds)
                    + ". Open the map to see the far terrain.");
        }

        reportDhGate(dh);
        reportInjection(voxy, dh);
    }

    /** How often a long install reports where it is. */
    private static final long STATUS_INTERVAL_NANOS = 120_000_000_000L;

    /** An install of fewer regions than this stays out of chat; its log lines still print. */
    private static final int CHAT_MIN_REGIONS = 12;

    /**
     * One progress line: region count, chunks, speed and a rough time left. The time left is by REGIONS done,
     * not chunks, because the total chunk count is not known until every region is read; regions near the edge
     * of the range hold fewer chunks, so the estimate runs a little long, never short.
     */
    static String statusLine(final int regionsDone, final int regionsTotal, final long chunksDone,
                             final long elapsedNanos) {
        long seconds = Math.max(1L, elapsedNanos / 1_000_000_000L);
        StringBuilder line = new StringBuilder("LOD install: region ").append(regionsDone).append(" of ")
                .append(regionsTotal).append(" (").append(regionsTotal == 0 ? 0 : regionsDone * 100 / regionsTotal)
                .append("%), ").append(chunksDone).append(" chunks, ").append(chunksDone / seconds)
                .append(" chunks/s");
        if (regionsDone > 0 && regionsDone < regionsTotal) {
            long left = seconds * (regionsTotal - regionsDone) / regionsDone;
            line.append(", about ").append(duration(left)).append(" left");
        }
        return line.append('.').toString();
    }

    static String duration(final long seconds) {
        if (seconds < 90L) {
            return seconds + " s";
        }
        long minutes = (seconds + 30L) / 60L;
        return minutes < 90L ? minutes + " min" : (minutes / 60L) + " h " + (minutes % 60L) + " min";
    }

    /** One line into the player's chat, from whichever thread the injector is on. */
    private static void tell(final String line) {
        Minecraft.getInstance().execute(
                () -> com.kishku7.chunksmith.lod.client.net.CsLodClientNet.chat("[Chunksmith] " + line));
    }

    /**
     * Where an injection report goes, or null when the server did not say it wants them. Set by the network
     * layer from the server's hello (see {@code CsLodProtocol.CAP_INJECTION_REPORT}); an older server never
     * advertises it, so it never gets a message it would log as an unknown id.
     */
    private static volatile java.util.function.Consumer<CsLodMessages.InjectionReport> reportSink;

    /** The counters above are totals since the game started; a report is the change since the last one. */
    private static long reportedDhChunks;
    private static long reportedChunks;
    private static long reportedDhFailed;

    public static void setReportSink(java.util.function.Consumer<CsLodMessages.InjectionReport> sink) {
        reportSink = sink;
    }

    /**
     * Tells the server what this batch put into each renderer, so its console can say which player received
     * and used it. The baseline moves even with no sink, so the first report after a server is connected is
     * one batch and not everything injected since the game started.
     */
    private static synchronized void reportInjection(boolean voxy, boolean dh) {
        long dhNow = dhChunks.get();
        long chunksNow = chunks.get();
        // Only ask DH when DH took part: DhTarget references DH classes, which a voxy-only or map-only client lacks.
        long failedNow = dh ? DhTarget.failedCount() : reportedDhFailed;
        long dhDelta = dhNow - reportedDhChunks;
        long chunksDelta = chunksNow - reportedChunks;
        long failedDelta = failedNow - reportedDhFailed;
        reportedDhChunks = dhNow;
        reportedChunks = chunksNow;
        reportedDhFailed = failedNow;
        java.util.function.Consumer<CsLodMessages.InjectionReport> sink = reportSink;
        if (sink == null) {
            return;
        }
        if (dh && (dhDelta > 0 || failedDelta > 0)) {
            sink.accept(new CsLodMessages.InjectionReport("distant-horizons", clampInt(dhDelta), clampInt(failedDelta)));
        }
        if (voxy && chunksDelta > 0) {
            sink.accept(new CsLodMessages.InjectionReport("voxy", clampInt(chunksDelta), 0));
        }
    }

    private static int clampInt(long value) {
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, value));
    }

    /**
     * Reports when the DH dedupe gate never opened.
     *
     * <p>The mixin on {@code DhClientLevel.shouldProcessChunkUpdate} is what stops a DH server silently
     * eating our pushes (see {@link DhPushGuard}). Its config is deliberately {@code "required": false}, so
     * if the target vanishes Mixin skips it and announces that with wording like "Critical injection
     * failure", which reads FATAL in a user's log and is not, hence our own wording here. What we check is
     * what actually matters: we pushed chunks into a DH with a live network session and the gate was forced
     * zero times, meaning the mixin did not fire. Zero forced pushes in singleplayer (or on a server without
     * DH) is normal (the gate returns true on its own with no network state), so we only complain when we
     * actually pushed.
     */
    private static void reportDhGate(boolean dh) {
        if (!dh || dhChunks.get() == 0 || DhPushGuard.forcedCount() > 0) {
            return;
        }
        LOGGER.info("Chunksmith: pushed {} chunks to Distant Horizons and never had to force its"
                        + " dedupe gate. On a singleplayer world or a server WITHOUT DH that is normal and"
                        + " expected. If this IS a DH-enabled server, our mixin did not fire and DH may be"
                        + " silently discarding terrain it has seen in the last 10 minutes. Please report"
                        + " it with your DH version ({}).",
                dhChunks.get(), DhTarget.version());
    }

    /** Drops a region from the on-disk record. Null-safe, because not every store has a writable sidecar. */
    private static void forget(InjectedIndex index, CsLodMessages.RegionEntry region) {
        if (index != null) {
            index.remove(region.regionX(), region.regionZ());
        }
    }

    /**
     * Writes the record out. Failure is logged and survivable, and it fails in the safe direction. A sidecar
     * we could not write means the next join re-injects those regions, which is exactly the behaviour this
     * mechanism replaces.
     */
    private static void flush(InjectedIndex index, String dimension) {
        if (index == null) {
            return;
        }
        try {
            index.save();
        } catch (IOException e) {
            LOGGER.warn("Chunksmith: could not record which {} LOD regions were injected ({}); they will"
                    + " be injected again on the next join", dimension, e.toString());
        }
    }

    /** Forgets what we have injected. Call on disconnect. */
    public static void reset() {
        INJECTED.clear();
        DH_RETRIES.clear();
        // The files are deliberately left alone: they are the record the next join reads.
        PERSISTED.clear();
    }

    /**
     * Blocks until a renderer can actually receive data, or we give up. voxy is ready when its engine exists;
     * DH when it has fired its level-load event for this level. Both happen shortly after the world loads,
     * and on a fast connection our download beats them.
     *
     * @return true once a renderer is ready, false if we gave up waiting
     */
    private static boolean awaitRenderer(Level level) {
        long deadline = System.currentTimeMillis() + READY_TIMEOUT_MILLIS;
        while (System.currentTimeMillis() < deadline) {
            if ((Renderers.hasVoxy() && VoxyTarget.available())
                    || (Renderers.hasDh() && DhTarget.available(level))
                    || (CsLodClientNet.feedsMap() && XaeroTarget.available())) {
                return true;
            }
            try {
                Thread.sleep(READY_POLL_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    /** Counters: present from the first commit, because every silent failure here looks like success. */
    public static String describe() {
        return chunks.get() + " chunks injected (" + voxySections.get() + " voxy sections, "
                + dhChunks.get() + " dh chunks, " + mapRegions.get() + " xaero regions)";
    }
}

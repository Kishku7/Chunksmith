/*
 * Chunksmith -- a chunk pre-generator for Minecraft.
 * Copyright (C) 2025-2026 Kishku7
 * Copyright (C) pop4959 and contributors.
 *
 * This file is derived from Chunky (https://github.com/pop4959/Chunky).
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

package com.kishku7.chunksmith;

import com.kishku7.chunksmith.lod.CsLodPresenceIndex;
import com.kishku7.chunksmith.lod.LodHorizon;
import com.kishku7.chunksmith.lod.LodPresence;
import com.kishku7.chunksmith.lod.LodSinks;

import com.kishku7.chunksmith.api.event.task.GenerationCompleteEvent;
import com.kishku7.chunksmith.api.event.task.GenerationProgressEvent;
import com.kishku7.chunksmith.event.task.GenerationTaskFinishEvent;
import com.kishku7.chunksmith.event.task.GenerationTaskUpdateEvent;
import com.kishku7.chunksmith.iterator.ChunkIterator;
import com.kishku7.chunksmith.iterator.ChunkIteratorFactory;
import com.kishku7.chunksmith.platform.Sender;
import com.kishku7.chunksmith.shape.Shape;
import com.kishku7.chunksmith.shape.ShapeFactory;
import com.kishku7.chunksmith.shape.ShapeType;
import com.kishku7.chunksmith.util.ChunkCoordinate;
import com.kishku7.chunksmith.util.Formatting;
import com.kishku7.chunksmith.util.GeneratedChunkScan;
import com.kishku7.chunksmith.util.AutoPause;
import com.kishku7.chunksmith.util.ServerThreadProfile;
import com.kishku7.chunksmith.util.ChunkResidency;
import com.kishku7.chunksmith.util.DispatchControl;
import com.kishku7.chunksmith.util.DispatchStats;
import com.kishku7.chunksmith.util.HeapPressure;
import com.kishku7.chunksmith.util.TickBudget;
import com.kishku7.chunksmith.util.Input;
import com.kishku7.chunksmith.util.Pair;
import com.kishku7.chunksmith.util.RegionCache;
import com.kishku7.chunksmith.util.TranslationKey;

import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import com.kishku7.chunksmith.util.ChunkSettleSupport;
import com.kishku7.chunksmith.util.SettleSweep;
import com.kishku7.chunksmith.util.TicketLedger;
import java.nio.file.Path;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GenerationTask implements Runnable {
    // slf4j, not JUL: JUL does not reach the game log on any loader, which is how a
    // diagnostic can run and be invisible (same trap the config layer hit).
    private static final Logger LOGGER = LoggerFactory.getLogger("Chunksmith");
    /**
     * Fallback width when the config cannot answer. The system property
     * is retained so an operator who already set {@code
     * -Dchunksmith.maxWorkingCount} on the command line keeps that value
     * as their default; the {@code dispatchMaxConcurrent} config key
     * overrides it and is settable live.
     */
    private static final int DEFAULT_WORKING_COUNT = Input.tryInteger(System.getProperty("chunksmith.maxWorkingCount")).orElse(50);
    private static final double SAMPLE_INTERVAL = 1000d * Math.max(Input.tryInteger(System.getProperty("chunksmith.sampleInterval")).orElse(30), 30);
    private static final double SAMPLE_SUB_INTERVAL = SAMPLE_INTERVAL / 30;
    /**
     * Never average a rate over less than this many seconds (mod_support #17).
     *
     * <p>The sample window starts empty, so the first few updates divide
     * a handful of chunks by a fraction of a second and publish a number
     * in the thousands. It then decays toward the real rate as the
     * window fills. To anyone watching, that reads as the pre-gen
     * getting slower and slower. It is not: it is an average converging
     * after starting from a fiction. Measured on a resumed selection:
     * 7310 cps in the first update against a true 39 cps.
     *
     * <p>Five seconds costs nothing once a run is underway: the window
     * is 30 seconds, so this floor only ever bites at the very start,
     * which is exactly where the lie was.
     */
    private static final double RATE_MIN_WINDOW_SECONDS = 5.0d;
    private static final long NOTICE_INTERVAL_MS = 10_000L;
    // How long the LOD summary waits for the last in-flight chunks to land before reporting.
    private static final long DRAIN_TIMEOUT_MS = 60_000L;
    // Post-run proof that "generated" meant something; see verifyGeneratedSample().
    private static final int VERIFY_SAMPLE_MAX = 32;
    private static final long VERIFY_TIMEOUT_MS = 15_000L;
    // How long to let the chunk-write queue drain before believing "not on disk" means anything.
    private static final long VERIFY_WRITE_DRAIN_MS = 30_000L;
    // Only a decisive result is worth reporting. A run that wrote nothing misses ~100% of the
    // sample; a healthy run under a replaced chunk system can still miss a couple to ordinary
    // write lag (measured: 2 of 31 on a run that put all 4225 chunks on disk correctly). Reporting
    // on "any missing" would turn the check into noise.
    private static final int VERIFY_MIN_MISSING = 4;
    private static final double VERIFY_MISSING_FRACTION = 0.5d;
    // Adaptive concurrency. Tick health is sampled on a fixed cadence so the limit can fall even
    // when chunk completions have stalled entirely (disk blocked, no callbacks firing).
    //
    // These two intervals are the RATE LIMITS on a step, not the step sizes, and they are no longer
    // the whole story: the recovery path may take up to 8 steps per sample when there is headroom,
    // and a sustained overload halves rather than stepping. Sizes live in DispatchControl.
    //
    // This comment used to say the timing was asymmetric in favour of backing off quickly. It had
    // not been true since the burst recovery landed -- +8 per 250ms against -1 per 250ms is eight
    // times faster UP than down, the opposite of what was written, and that asymmetry against a
    // ceiling chosen for a bigger machine is what a reporter experienced as the pregen bursting and
    // stalling on repeat (mod_support #33).
    private static final long RAMP_INTERVAL_MS = 1_000L;     // at most +1 per second
    private static final long BACKOFF_INTERVAL_MS = 250L;    // at most -1 per 250 ms
    /**
     * Consecutive back-offs before the decrease turns multiplicative (mod_support #33).
     *
     * <p>Additive decrease alone takes as many steps as the distance to a sustainable width: from a
     * ceiling of 100 down to a workable 16 is 84 steps at one per 250 ms, so a starved machine
     * spends 21 seconds overloaded before the controller arrives. Four consecutive overloaded
     * samples is one second of continuous pain -- long enough that it is not a spike, short enough
     * that the halving lands before the user reads it as a freeze.
     *
     * <p>Isolated back-offs stay at -1: a single tick over budget is not congestion.
     */
    private static final int BACKOFF_STREAK_FOR_HALVING = 4;
    /**
     * How long a width must stay healthy before it is believed and remembered as good.
     *
     * <p>Shorter than this and a lull promotes a width that is about to overload again, which is
     * the oscillation this is here to stop.
     */
    private static final long GOOD_WIDTH_PROMOTE_MS = 10_000L;

    /** How often to re-read the sink's depth while the barrier holds. Matches the store-replay path. */
    private static final long LOD_DRAIN_POLL_MS = 20L;

    /**
     * Longest the barrier will hold before giving up and letting the governor take over.
     *
     * <p>The sink is another mod's code and its queue is unbounded; a renderer that stops consuming
     * must cost a pause, not the whole run. TODO measure this against a real drain on the core-starved
     * rig -- 30s is a guard, not a tuned number.
     */
    private static final long LOD_DRAIN_MAX_MS = 30_000L;
    private static final long MSPT_CHECK_INTERVAL_MS = 250L; // how often tick health is evaluated
    private static final long WRITE_CHECK_INTERVAL_MS = 100L; // how often the disk write-queue depth is sampled
    // Drain-stall backpressure. The region writer is a single consecutive-executor thread, so
    // if the queue stops shrinking while still holding work the writer is blocked in fsync
    // (region-file eviction on a saturated disk). Absolute depth misses this: the queue can
    // stay shallow while each individual flush blocks for seconds. Trip when the queue has held
    // >= MIN_DEPTH with no drain progress for STALL_MILLIS. JVM-tunable; STALL_MILLIS=0 disables.
    private static final long WRITE_STALL_MILLIS = Math.max(0L, Input.tryInteger(System.getProperty("chunksmith.writeStallMillis")).orElse(2000));
    private static final long WRITE_STALL_MIN_DEPTH = Math.max(1L, Input.tryInteger(System.getProperty("chunksmith.writeStallMinDepth")).orElse(16));
    // Chunk-residency backpressure. Sampled on the same cadence as the write queue.
    private static final long RESIDENCY_CHECK_INTERVAL_MS = 250L;
    // Heap is sampled on a slower cadence than the chunk counters: it is a whole-JVM number that moves
    // in GC-sized steps, and sampling it faster would only multiply the cost of reading it.
    private static final long HEAP_CHECK_INTERVAL_MS = 500L;
    // A heap hold used to announce itself once and then say nothing for as long as it lasted, which on
    // mod_support #37 was over ten minutes that looked exactly like a hang. Say it again at this cadence.
    private static final long HEAP_HELD_LOG_INTERVAL_MS = 30_000L;
    // How long residency may stay over its cap before we give up waiting and generate anyway. A run must
    // never wedge: if the server genuinely will not unload (a foreign mod pinning chunks, a selection
    // whose legitimate frontier exceeds the cap), a Chunksmith that waits forever is a Chunksmith that
    // silently stopped working, which is worse than a slow one. Say so out loud and carry on.
    private static final long RESIDENCY_STALL_MAX_MS = Math.max(0L, Input.tryInteger(System.getProperty("chunksmith.residencyStallMaxMillis")).orElse(120_000));
    private final Chunksmith chunky;
    private final Selection selection;
    private final Shape shape;
    private final AtomicLong startTime = new AtomicLong();
    private final AtomicLong updateTime = new AtomicLong();
    private final AtomicLong finishedChunks = new AtomicLong();
    // Outcome counters, reported at the end of a LOD-active run. A pregen that silently does nothing
    // (or silently skips the work you asked for) is the failure mode this feature exists to kill, so a
    // run that fills LOD holes reports how many it filled, and a run that does nothing says so.
    private final AtomicLong generatedChunks = new AtomicLong();  // chunk was absent -> generated (LOD built on the way past)
    private final AtomicLong lodOnlyChunks = new AtomicLong();    // chunk existed, LOD did not -> loaded purely to build the LOD
    private final AtomicLong skippedChunks = new AtomicLong();    // chunk + LOD both present -> no load, no write
    private final AtomicLong horizonChunks = new AtomicLong();    // past the LOD horizon -> generated for LOD, never saved
    private final Deque<ChunkCoordinate> verifySamples = new ConcurrentLinkedDeque<>();
    private final AtomicInteger verifySampleCount = new AtomicInteger(0);
    private final AtomicLong generatedSeen = new AtomicLong();
    private final Deque<Pair<Long, AtomicLong>> updateSamples = new ConcurrentLinkedDeque<>();
    private final Progress progress;
    private final RegionCache.WorldState worldState;
    private final AtomicInteger inFlight = new AtomicInteger(0);
    private final AtomicInteger dispatchLimit = new AtomicInteger(DEFAULT_WORKING_COUNT);
    /** Pipeline width for this run. See Config#getDispatchMaxConcurrent for why width is the lever. */
    private final int maxWorkingCount;
    private final AtomicLong lastThrottleNoticeTime = new AtomicLong(0);
    private final AtomicLong lastRampTime = new AtomicLong(0);
    private final AtomicLong lastBackoffTime = new AtomicLong(0);
    /**
     * The widest dispatch known to have run healthily -- a slow-start threshold (mod_support #33).
     *
     * <p>Before this existed the controller only ever climbed back toward {@code maxWorkingCount},
     * so on a machine that could not sustain the ceiling it re-entered overload every single time
     * it recovered, forever. That sawtooth is what a reporter described as generate-pause-generate.
     *
     * <p>Below it, recovery may burst. At or above it, the climb is one step per second, because
     * past the last width that actually worked we are guessing again.
     *
     * <p>Starts at the ceiling: until something overloads we know nothing bad about any width, and
     * a healthy server must behave exactly as it did before.
     */
    private final AtomicInteger goodWidth = new AtomicInteger(Integer.MAX_VALUE);
    /** Consecutive back-offs; reset by any healthy sample. See BACKOFF_STREAK_FOR_HALVING. */
    private final AtomicInteger overloadStreak = new AtomicInteger(0);

    // WHICH signal narrowed the pipeline (mod_support #37). A 7-hour run sat at a width of 8 of 200
    // for 4.5 hours and the log could not say why: tick time, one slow chunk, and the LOD queue all
    // call the same backoff(). Counted per signal and reported every NARROW_REPORT_MS while the
    // width is below its ceiling, so a reporter's log names the brake.
    private static final int NARROW_TICK = 0;
    private static final int NARROW_SLOW_CHUNK = 1;
    private static final int NARROW_LOD_QUEUE = 2;
    private static final long NARROW_REPORT_MS = 300_000L;
    private final AtomicLong[] narrowSignals = {new AtomicLong(), new AtomicLong(), new AtomicLong()};
    private volatile long narrowReportAt;
    /** When the current width last became healthy, for promoting it into goodWidth. */
    private final AtomicLong healthySince = new AtomicLong(0);
    private final AtomicLong lastMsptCheckTime = new AtomicLong(0);
    private final boolean ioThrottleEnabled;
    private final double targetMspt;
    private final long maxChunkMillis;
    private final long maxQueuedWrites;
    private final long maxLodQueue;
    private final long lodDrainTo;
    private final long resumeQueuedWrites;
    private final AtomicLong lastWriteCheckTime = new AtomicLong(0);
    private final AtomicLong lastWriteNoticeTime = new AtomicLong(0);
    private volatile boolean writeQueueStalled;
    private final AtomicLong lastWriteDrainTime = new AtomicLong(0);
    private long lastQueuedObserved = -1L;
    private final long maxAddedChunks;
    private final long maxHeapPercent;
    private final long tickBudgetMillis;
    private final AtomicLong lastHeapCheckTime = new AtomicLong(0);
    private final AtomicLong lastHeapNoticeTime = new AtomicLong(0);
    private final AtomicLong lastHeapHeldLogTime = new AtomicLong(0);
    private volatile boolean heapStalled;
    private boolean heldNotified;
    private final AtomicLong lastResidencyCheckTime = new AtomicLong(0);
    private final AtomicLong lastResidencyNoticeTime = new AtomicLong(0);
    private final AtomicLong residencyStalledSince = new AtomicLong(0);
    private volatile boolean chunkResidencyStalled;
    private volatile Thread dispatchThread;
    private ChunkIterator chunkIterator;
    private boolean stopped, cancelled;

    /**
     * The trailing settle sweep, or null when settling is off.
     *
     * <p>Holds a single window at a time, a few chunks behind the
     * generation front, so mods that build on new land get a moment with
     * their footprint loaded (mod_support #14). Driven from chunk
     * completions rather than from a tick, because that is the clock
     * this class already has; at typical pregen rates the hold below
     * works out at roughly a second.
     */
    private final SettleSweep settleSweep;
    private int[] settleStop;
    private int settleHeldFor;

    /** Chunk completions to keep a settle window open before moving on. */
    private static final int SETTLE_HOLD_COMPLETIONS = 60;
    private long prevTime;

    public GenerationTask(Chunksmith chunky, Selection selection, long count, long time, boolean cancelled) {
        this(chunky, selection);
        this.chunkIterator = ChunkIteratorFactory.getChunkIterator(selection, count);
        this.finishedChunks.set(count);
        this.cancelled = cancelled;
        this.prevTime = time;
    }

    public GenerationTask(Chunksmith chunky, Selection selection) {
        this.chunky = chunky;
        this.selection = selection;
        this.chunkIterator = ChunkIteratorFactory.getChunkIterator(selection);
        this.shape = ShapeFactory.getShape(selection);
        this.progress = new Progress(selection.world().getName());
        this.worldState = chunky.getRegionCache().getWorld(selection.world().getName());
        this.ioThrottleEnabled = chunky.getConfig().isIoThrottleEnabled();
        this.targetMspt = chunky.getConfig().getThrottleTargetMspt();
        this.maxChunkMillis = chunky.getConfig().getThrottleMaxChunkMillis();
        this.maxQueuedWrites = chunky.getConfig().getThrottleMaxQueuedWrites();
        this.maxLodQueue = chunky.getConfig().getThrottleMaxLodQueue();
        this.lodDrainTo = chunky.getConfig().getThrottleLodDrainTo();
        this.maxWorkingCount = (int) Math.max(1L, chunky.getConfig().getDispatchMaxConcurrent());
        // A run resumed after an auto-pause starts BELOW the width that failed, not at the
        // configured ceiling. Coming back at the ceiling is what made recovery a sawtooth: the
        // controller walked straight back into the wall it had just been stopped by.
        int startWidth = AutoPause.recommendedStartWidth();
        int opening = startWidth > 0 ? Math.min(this.maxWorkingCount, startWidth) : this.maxWorkingCount;
        this.dispatchLimit.set(opening);
        // ...and the permission to LEAVE that width has to come back with it (mod_support #36).
        // This line used to be an unconditional reset to the ceiling. The width was resumed narrow
        // and the slow-start threshold was resumed wide, so rampUp's burst -- allowed anywhere
        // below the threshold, eight steps a sample -- carried the run from a width of 1 straight
        // back toward a ceiling of 200 and into the wall that had just stopped it. Resuming narrow
        // bought nothing; it took one sample to undo. A resumed run now inherits the width that
        // failed as its threshold, so the burst stops where the evidence stops. Floored at
        // MIN_USEFUL_WIDTH for the reason the back-off path already documents: a threshold below
        // the floor is a memory of the collapse, not of anything that worked.
        this.goodWidth.set(
                DispatchControl.resumeThreshold(this.maxWorkingCount, AutoPause.failedWidth()));
        this.maxAddedChunks = chunky.getConfig().getThrottleMaxAddedChunks();
        this.maxHeapPercent = chunky.getConfig().getThrottleMaxHeapPercent();
        this.tickBudgetMillis = chunky.getConfig().getThrottleTickBudgetMillis();
        TickBudget.configure(this.tickBudgetMillis,
                chunky.getConfig().getThrottlePlayerReserveMillis(),
                chunky.getConfig().getThrottleCeilingMillis());
        AutoPause.configure(chunky.getConfig().isAutoPauseEnabled(),
                chunky.getConfig().getAutoPauseGraceSeconds() * 1000L,
                chunky.getConfig().getThrottleMaxHeapPercent());
        // State the settle policy for this run. A pregen is the only thing that drops chunk tickets the
        // instant generation finishes, so it is the only thing for which "hold it until the neighbours
        // exist" means anything. See ChunkSettleWindow (mod_support #14).
        ChunkSettleSupport.configure(
                chunky.getConfig().isPregenSettleEnabled(),
                chunky.getConfig().getPregenSettleDelayTicks(),
                chunky.getConfig().getPregenSettleMaxHeld());
        if (chunky.getConfig().isPregenSettleEnabled()) {
            int radius = chunky.getConfig().getPregenSettleRadius();
            this.settleSweep = new SettleSweep(
                    selection.centerChunkX() - selection.radiusChunksX(),
                    selection.centerChunkZ() - selection.radiusChunksZ(),
                    selection.diameterChunksX(), selection.diameterChunksZ(), radius);
        } else {
            this.settleSweep = null;
        }
        this.resumeQueuedWrites = this.maxQueuedWrites > 0 ? Math.max(1L, this.maxQueuedWrites / 2L) : 0L;
    }

    /**
     * Primes the in-memory generated-chunk bitmap from the region files, once, before dispatching.
     *
     * <p>{@code worldState} starts cold on a fresh boot, so without this
     * every already-generated chunk in a resumed selection takes an
     * asynchronous per-chunk round-trip just to be told it exists,
     * measured at about seven seconds per 5929 chunks, and linear
     * (mod_support #17). One read per region file answers the same
     * question.
     *
     * <p>Skipped entirely when {@code forceLoadExistingChunks} is set,
     * because then every chunk is being reprocessed on purpose and there
     * is nothing to skip; and when the platform cannot tell us where its
     * region files are (Bukkit worlds that expose no directory), where
     * the old path remains correct and simply stays slower.
     *
     * <p>Never fatal. A failure here leaves the bitmap however far it
     * got, and every unseeded chunk takes exactly the path it took
     * before.
     */
    private void preScanExistingChunks(boolean forceLoadExistingChunks) {
        if (forceLoadExistingChunks) {
            return;
        }
        Optional<Path> regionDirectory =
                selection.world().getRegionDirectory();
        if (regionDirectory.isEmpty()) {
            return;
        }
        // Say so while it runs: on a large, mostly-generated selection this is minutes of nothing, and the
        // boss bar and /cs progress are otherwise driven only by chunk completions.
        progress.scanning = true;
        chunky.getEventBus().call(new GenerationTaskUpdateEvent(this));
        if (!chunky.getConfig().isSilent()) {
            progress.sendUpdate(chunky.getServer().getConsole());
        }
        try {
            int centerChunkX = selection.centerChunkX();
            int centerChunkZ = selection.centerChunkZ();
            int radiusChunksX = selection.radiusChunksX();
            int radiusChunksZ = selection.radiusChunksZ();
            long began = System.currentTimeMillis();
            long seeded = GeneratedChunkScan.seed(
                    regionDirectory.get(), worldState,
                    centerChunkX - radiusChunksX, centerChunkZ - radiusChunksZ,
                    centerChunkX + radiusChunksX, centerChunkZ + radiusChunksZ);
            if (seeded > 0) {
                LOGGER.info("Chunksmith: " + seeded + " chunk(s) in this selection are already"
                        + " generated (found in " + (System.currentTimeMillis() - began)
                        + " ms); they will be skipped without loading.");
            }
        } catch (Throwable t) {
            LOGGER.info("Chunksmith: could not pre-scan the region files (" + t
                    + "); existing chunks will be detected individually as before");
        } finally {
            progress.scanning = false;
        }
    }

    private void update(int chunkX, int chunkZ, boolean loaded) {
        update(chunkX, chunkZ, loaded, loaded);
    }

    // persisted is false for a chunk generated past the LOD horizon: it counts as done, but it is never
    // written, so the region cache must not be told it exists on disk.
    private synchronized void update(int chunkX, int chunkZ, boolean loaded, boolean persisted) {
        if (stopped) {
            return;
        }
        progress.chunkCount = finishedChunks.addAndGet(1);
        progress.percentComplete = 100f * progress.chunkCount / chunkIterator.total();
        // Split the two populations. They are not the same work and must not read as one number:
        // a skipped chunk is free, a generated one is the entire cost of the run.
        progress.skipped = skippedChunks.get();
        progress.generated = progress.chunkCount - progress.skipped;
        long currentTime = System.currentTimeMillis();
        Pair<Long, AtomicLong> bin = updateSamples.peekLast();
        if (loaded) {
            if (persisted) {
                worldState.setGenerated(chunkX, chunkZ);
            }
            if (bin != null && currentTime - bin.left() < SAMPLE_SUB_INTERVAL) {
                bin.right().addAndGet(1);
            } else if (updateSamples.add(Pair.of(currentTime, new AtomicLong(1)))) {
                while (!updateSamples.isEmpty() && currentTime - updateSamples.peek().left() > SAMPLE_INTERVAL) {
                    updateSamples.poll();
                }
            }
        }
        Pair<Long, AtomicLong> oldest = updateSamples.peek();
        long oldestTime = oldest == null ? currentTime : oldest.left();
        long chunksLeft = chunkIterator.total() - finishedChunks.get();
        double timeDiff = (currentTime - oldestTime) / 1e3;
        if (chunksLeft > 0 && timeDiff < 1e-1) {
            return;
        }
        long sampleCount = 0;
        for (Pair<Long, AtomicLong> b : updateSamples) {
            sampleCount += b.right().get();
        }
        // Divide by the floored window, never the real one, so a barely-started window cannot
        // manufacture a four-figure rate. Once timeDiff passes the floor this is a no-op.
        progress.rate = sampleCount / Math.max(timeDiff, RATE_MIN_WINDOW_SECONDS);
        long time;
        if (chunksLeft == 0) {
            time = (prevTime + (currentTime - startTime.get())) / 1000;
            progress.complete = true;
        } else {
            time = (long) (chunksLeft / progress.rate);
        }
        progress.hours = time / 3600;
        progress.minutes = (time - progress.hours * 3600) / 60;
        progress.seconds = time - progress.hours * 3600 - progress.minutes * 60;
        progress.chunkX = chunkX;
        progress.chunkZ = chunkZ;
        progress.dispatchCurrent = dispatchLimit.get();
        progress.dispatchMax = maxWorkingCount;
        publishDispatchStats();
        chunky.getEventBus().call(new GenerationProgressEvent(progress.world, progress.chunkCount, progress.complete, progress.percentComplete, progress.hours, progress.minutes, progress.seconds, progress.rate, progress.chunkX, progress.chunkZ));
        if (progress.complete) {
            progress.sendUpdate(chunky.getServer().getConsole());
            chunky.getEventBus().call(new GenerationTaskUpdateEvent(this));
            return;
        }
        boolean silentMode = chunky.getConfig().isSilent();
        boolean updateIntervalElapsed = ((currentTime - updateTime.get()) / 1e3) > chunky.getConfig().getUpdateInterval();
        if (updateIntervalElapsed) {
            if (!silentMode) {
                progress.sendUpdate(chunky.getServer().getConsole());
            }
            chunky.getEventBus().call(new GenerationTaskUpdateEvent(this));
            updateTime.set(currentTime);
        }
    }

    /**
     * Primary throttle signal. Evaluated on a fixed cadence (even while
     * completions are stalled) so concurrency can fall under sustained
     * load. When the server main thread falls behind its tick budget we
     * back off; when it is comfortably keeping up we ramp back up. On
     * platforms that cannot report tick time this is a no-op and the
     * per-chunk latency backstop carries the throttle instead.
     */
    private void adjustFromTickHealth() {
        long now = System.currentTimeMillis();
        long last = lastMsptCheckTime.get();
        if (now - last < MSPT_CHECK_INTERVAL_MS || !lastMsptCheckTime.compareAndSet(last, now)) {
            return;
        }
        // Publish before the early return: a platform that cannot report tick time still has a
        // pipeline, and "no generation task running" while one is running is the exact species of
        // lying readout mod_support #32 exists to kill.
        publishDispatchStats();
        double mspt = chunky.getServer().getMillisPerTick();
        if (mspt < 0.0D) {
            return;
        }
        // "Our work is in flight" must mean we are actually adding load. A run held by one of our own
        // gates (or holding itself still for a baseline probe) has stopped dispatching, so those
        // ticks are baseline samples.
        boolean addingLoad = inFlight.get() > 0
                && !writeQueueStalled && !chunkResidencyStalled && !heapStalled
                && !TickBudget.isProbing();
        TickBudget.sample(mspt, addingLoad, chunky.getServer().getPlayers().size());
        double target = effectiveTargetMspt();
        if (mspt > target + TickBudget.MSPT_BAND) {
            narrowSignals[NARROW_TICK].incrementAndGet();
            backoff();
        } else if (mspt < target - TickBudget.MSPT_BAND) {
            noteHealthy(now);
            // Recovery, not just back-off. A single spike used to cost a full second of climbing back
            // at +1 per second, and a run that spent its life one step below the limit left work on
            // the table for no reason. The further under target we are, the faster we climb.
            double headroom = target - mspt;
            int steps = 1;
            if (headroom > TickBudget.MSPT_BAND * 4.0D) {
                steps = 8;
            } else if (headroom > TickBudget.MSPT_BAND * 2.0D) {
                steps = 3;
            }
            for (int i = 0; i < steps; i++) {
                rampUp(steps > 1);
            }
        }
    }

    /**
     * Returns the tick cost this run should steer to.
     *
     * <p>An absolute target cannot work on a busy server, and this was
     * not theoretical. See {@link TickBudget} for the server it was
     * measured on. The governor backs off above target+band and only
     * ramps below target-band, so where the server's own idle cost
     * already sits at the target it never observes a healthy tick:
     * dispatch pins at 1 permanently, however little the run is actually
     * costing.
     *
     * <p>So the target is whichever is higher, the operator's absolute
     * figure or what the server already costs plus the budget this run
     * is allowed to add. That bounds what Chunksmith costs instead of
     * demanding the whole server be healthy in absolute terms, the same
     * delta-not-absolute correction already applied to chunk residency.
     *
     * @return the tick cost, in milliseconds, this run should steer to
     */
    private double effectiveTargetMspt() {
        if (tickBudgetMillis <= 0L) {
            return targetMspt;
        }
        double measured = TickBudget.effectiveTarget();
        if (measured < 0.0D) {
            return targetMspt;
        }
        // Whichever is higher. The operator's absolute figure is a floor, not a ceiling: on a server
        // whose baseline already sits at it, obeying it literally is what pinned dispatch at 1 and
        // throttled a run to 2 chunks/sec for load it was not causing.
        return Math.max(targetMspt, measured);
    }

    /**
     * Backstop signal. A single chunk load exceeding the absolute
     * latency cap means the disk is stalling regardless of what the tick
     * average has done; back off immediately.
     */
    private void adjustFromChunkLatency(long elapsed) {
        if (elapsed > maxChunkMillis) {
            narrowSignals[NARROW_SLOW_CHUNK].incrementAndGet();
            backoff();
        }
    }

    /**
     * LOD-sink governor, or barrier. The LOD sink (voxy) queues ingest work
     * on an unbounded queue and never reports saturation, so it cannot push
     * back on us -- we have to watch it.
     *
     * <p>Two behaviours, chosen by {@code throttleLodDrainTo}:
     *
     * <ul>
     *   <li><b>0, the default and every release before 4.0.0:</b> a GOVERNOR.
     *       Drop dispatch by one, at most once per interval, never below one.
     *       It never stops, so both workloads run together indefinitely --
     *       right on a machine with cores to spare.</li>
     *   <li><b>Above 0:</b> a BARRIER. Stop dispatching entirely and let the
     *       renderer drain to that depth before resuming. The theory is that
     *       alternating beats competing when there are no spare cores. It is
     *       the same stop-drain-resume the store-replay path has always used.
     *       Read the measurement below before turning it on.</li>
     * </ul>
     *
     * <p>Opt-in, and MEASURED rather than assumed (2026-09-12, Fabric
     * 1.21.11 client pinned to 4 cores with voxy 0.2.16; full record in
     * mod_support issue-20). Two results, both arguing for the default of 0:
     *
     * <ul>
     *   <li>At the DEFAULT {@code throttleMaxLodQueue} of 512 the sink queue
     *       peaked near 46, so {@link #adjustFromLodQueue()} returns at its
     *       first check and NEITHER the barrier nor the governor ever runs.
     *       voxy ingests about as fast as we generate.</li>
     *   <li>With the ceiling lowered until the barrier does engage, it ran
     *       ~11% SLOWER than the governor over interleaved arms, and the
     *       pause distribution was unchanged (p90 2.42-2.43s in every arm).
     *       It costs throughput and buys no smoothness.</li>
     * </ul>
     *
     * <p>So this is not the fix for "pregen pauses pretty often" -- a 45s
     * progress gap was observed while the queue sat under 46, with the I/O
     * throttle active. Whatever causes those pauses, it is not this.
     */
    private void adjustFromLodQueue() {
        if (maxLodQueue <= 0L) {
            return;
        }
        if (LodSinks.get().queueDepth() <= maxLodQueue) {
            return;
        }
        if (lodDrainTo <= 0L) {
            narrowSignals[NARROW_LOD_QUEUE].incrementAndGet();
            backoff();
            return;
        }
        drainLodQueue();
    }

    /**
     * Holds the dispatcher until the LOD sink has drained to {@code lodDrainTo}.
     *
     * <p>Safe to sleep here, and only here: this runs on the Chunksmith worker thread, never the
     * server thread, which is also why no ticket work may happen in this loop (mod_support #16).
     * Blocking the server thread on a renderer's queue would be a watchdog kill.
     *
     * <p>Bounded by {@link #LOD_DRAIN_MAX_MS} because the sink is somebody else's code: a renderer
     * that wedges must cost a pause, not the run. On expiry the generator carries on and the governor
     * takes over, which is strictly the old behaviour.
     */
    private void drainLodQueue() {
        long started = System.currentTimeMillis();
        long depth = LodSinks.get().queueDepth();
        long startedAt = depth;
        boolean waited = false;

        while (depth > lodDrainTo && !cancelled) {
            if (System.currentTimeMillis() - started > LOD_DRAIN_MAX_MS) {
                LOGGER.warn(String.format("Chunksmith: the LOD sink did not drain below %d within %ds"
                        + " (still %d); carrying on and letting the governor handle it.",
                        lodDrainTo, LOD_DRAIN_MAX_MS / 1000L, depth));
                return;
            }
            try {
                Thread.sleep(LOD_DRAIN_POLL_MS);
            } catch (InterruptedException e) {
                // A cancel or a shutdown. Restore the flag and let the run loop see it rather than
                // swallowing it here.
                Thread.currentThread().interrupt();
                return;
            }
            waited = true;
            depth = LodSinks.get().queueDepth();
        }

        if (waited) {
            LOGGER.debug(String.format("Chunksmith: paused generation for %dms while the LOD sink drained"
                    + " %d -> %d", System.currentTimeMillis() - started, startedAt, depth));
        }
    }

    /**
     * Publishes the pipeline sample {@code /cs debug} reads (mod_support #32).
     *
     * <p>Called on the controller's cadence rather than the progress-update one. Progress updates
     * are throttled and can be silenced entirely; the diagnostic must not inherit that, or it
     * reports "no task" during a run that is plainly underway.
     */
    private void publishDispatchStats() {
        DispatchStats.publish(inFlight.get(), dispatchLimit.get(), goodWidth.get(),
                maxWorkingCount, LodSinks.get().queueDepth());
        reportNarrowing(System.currentTimeMillis());
    }

    /** Every NARROW_REPORT_MS, name what has been narrowing the pipeline -- only while under half its ceiling. */
    private void reportNarrowing(long now) {
        long due = narrowReportAt;
        if (due == 0L) {
            narrowReportAt = now + NARROW_REPORT_MS;
            return;
        }
        if (now < due) {
            return;
        }
        narrowReportAt = now + NARROW_REPORT_MS;
        long tick = narrowSignals[NARROW_TICK].getAndSet(0L);
        long slow = narrowSignals[NARROW_SLOW_CHUNK].getAndSet(0L);
        long lod = narrowSignals[NARROW_LOD_QUEUE].getAndSet(0L);
        int width = dispatchLimit.get();
        // Only when it is narrowed in earnest. The controller idles a step under the ceiling on a
        // healthy run (99 of 100 on the rig), and a line every five minutes saying so is noise.
        if (width * 2 > maxWorkingCount) {
            return;
        }
        LOGGER.info("Chunksmith: generating {} chunks at a time (ceiling {}). What narrowed it over the"
                + " last {} min: tick time {}, a slow chunk load {}, the LOD queue {}.",
                width, maxWorkingCount, NARROW_REPORT_MS / 60_000L, tick, slow, lod);
    }

    /**
     * Narrows the pipeline under load: additively for a blip, multiplicatively once the overload
     * persists.
     *
     * <p>A width that has overloaded four samples running is not one step too wide, and stepping
     * down one at a time from a ceiling chosen for a different machine is how a two-core client
     * spent twenty seconds pinned before the controller caught up (mod_support #33). On a streak
     * the width halves and that half becomes the new slow-start threshold, so recovery climbs back
     * to something that worked rather than to the ceiling that did not.
     */
    private void backoff() {
        long now = System.currentTimeMillis();
        long last = lastBackoffTime.get();
        if (now - last < BACKOFF_INTERVAL_MS || !lastBackoffTime.compareAndSet(last, now)) {
            return;
        }
        // Any back-off means the current width is not healthy, so it is not a candidate for promotion.
        healthySince.set(0L);
        // "Consecutive" has to mean consecutive. Samples land every MSPT_CHECK_INTERVAL_MS, so two
        // back-offs further apart than a couple of intervals are separate events, not a streak --
        // otherwise four unrelated spikes over a calm minute would halve a width that is coping.
        if (last != 0L && now - last > BACKOFF_INTERVAL_MS * 3L) {
            overloadStreak.set(0);
        }
        boolean sustained = overloadStreak.incrementAndGet() >= BACKOFF_STREAK_FOR_HALVING;
        // A good hard try at the comfort floor, before the width is allowed below it. Measured
        // on the same clock auto-pause runs on: once the machine has been struggling for longer
        // than a pause is allowed to last, the floor has had its chance, and stopping is not
        // the answer -- a narrower run still generates.
        boolean belowFloorEarned =
                AutoPause.strugglingSeconds(now) * 1000L >= AutoPause.belowFloorGraceMillis();
        int current;
        int reduced;
        do {
            current = dispatchLimit.get();
            if (current <= 1) {
                return;
            }
            reduced = DispatchControl.reduce(current, sustained, belowFloorEarned);
        } while (!dispatchLimit.compareAndSet(current, reduced));
        if (sustained) {
            // The threshold is what we now believe this machine can carry. Climbing past it again
            // is allowed, but only one careful step at a time -- see rampUp.
            //
            // It must NOT simply track every collapse downward. Setting it to the reduced width on
            // each halving ratchets it toward the floor, and since rampUp refuses to BURST at or
            // above it, the fast recovery switches itself off exactly when the run is at its
            // narrowest and needs it most. Measured on a two-core Paper server: the width sat at
            // 1-2 for minutes, climbing at one per second, and two of five runs took twice as long
            // as the best. Never drop the threshold below the floor -- below that it is not a
            // memory of what worked, it is a memory of the collapse.
            final int settled = reduced;
            goodWidth.updateAndGet(previous ->
                    Math.max(DispatchControl.MIN_USEFUL_WIDTH, Math.min(previous, settled)));
            overloadStreak.set(0);
        }
        // Hold off ramping briefly so a single back-off isn't immediately undone.
        lastRampTime.set(now);
        maybeNotify(reduced);
    }

    private void rampUp() {
        rampUp(false);
    }

    /**
     * @param burst skip the once-a-second rate limit (used by the recovery path, where the whole
     *              point is to climb back quickly instead of one step per second after a single spike)
     */
    private void rampUp(boolean burst) {
        long now = System.currentTimeMillis();
        long last = lastRampTime.get();
        if (!burst && (now - last < RAMP_INTERVAL_MS || !lastRampTime.compareAndSet(last, now))) {
            return;
        }
        if (burst) {
            lastRampTime.set(now);
        }
        int current;
        do {
            current = dispatchLimit.get();
            if (current >= maxWorkingCount) {
                return;
            }
            // Past the widest setting known to have worked here, the burst recovery is not a
            // shortcut back to a proven state any more -- it is a guess, and repeating it every
            // time the box recovers is precisely the sawtooth. Step, do not leap.
            if (burst && !DispatchControl.mayBurst(current, goodWidth.get())) {
                return;
            }
        } while (!dispatchLimit.compareAndSet(current, current + 1));
        maybeNotify(current + 1);
    }

    /**
     * Records that the pipeline is coping at its current width, and promotes that width to the
     * slow-start threshold once it has held for {@link #GOOD_WIDTH_PROMOTE_MS}.
     *
     * <p>Without the promotion a single halving would cap the run for good: a machine that has
     * since freed up -- the renderer finished, a player logged off -- would never be allowed to
     * use the headroom it now has.
     */
    private void noteHealthy(long now) {
        overloadStreak.set(0);
        long since = healthySince.get();
        if (since == 0L) {
            healthySince.compareAndSet(0L, now);
            return;
        }
        if (now - since < GOOD_WIDTH_PROMOTE_MS) {
            return;
        }
        int current = dispatchLimit.get();
        int known = goodWidth.get();
        if (current > known) {
            goodWidth.set(current);
        }
        healthySince.set(now);
        // A width this machine has now HELD for GOOD_WIDTH_PROMOTE_MS is the evidence the resume
        // escalation was waiting for. Clearing it here rather than on the resume itself is the
        // whole point: coming back is not success, staying back is (mod_support #36).
        AutoPause.noteSustainedHealth();
    }

    private void maybeNotify(int newLimit) {
        long now = System.currentTimeMillis();
        long last = lastThrottleNoticeTime.get();
        if (now - last >= NOTICE_INTERVAL_MS && lastThrottleNoticeTime.compareAndSet(last, now)) {
            chunky.getServer().getConsole().sendMessagePrefixed(TranslationKey.TASK_THROTTLE_NOTICE, newLimit, maxWorkingCount);
        }
    }

    /**
     * Write-queue backpressure. Tick-health and per-chunk latency react
     * to the server thread and to load completion, but the deferred
     * region-write backlog can still grow unbounded when chunks finish
     * generating faster than the disk can flush them (async I/O does not
     * raise tick time). This samples that backlog on a fixed cadence
     * and, once it exceeds the configured cap, holds off all new
     * dispatches until it drains back below half the cap (hysteresis),
     * directly bounding the unflushed-write window so a slow disk paces
     * generation instead of being buried. <p> Absolute depth alone,
     * though, misses the worst case: a single-threaded region writer
     * blocked in fsync during region-file eviction keeps the queue
     * <em>shallow</em> while each flush blocks for seconds, so depth
     * never reaches the cap even as the disk pegs and an autosave {@code
     * synchronize()} on the main thread eventually overruns the
     * watchdog. So it also trips on <em>drain-stall</em>: queued work
     * that shows no progress for {@code WRITE_STALL_MILLIS}. No-op when
     * the platform cannot report the depth.
     */
    private void evaluateWriteBackpressure() {
        long now = System.currentTimeMillis();
        long last = lastWriteCheckTime.get();
        if (now - last < WRITE_CHECK_INTERVAL_MS || !lastWriteCheckTime.compareAndSet(last, now)) {
            return;
        }
        long queued = selection.world().getQueuedChunkWrites();
        if (queued < 0) {
            writeQueueStalled = false;
            lastQueuedObserved = -1L;
            return;
        }
        // Track drain progress. The region writer pops one chunk at a time, so any decrease in
        // depth means the disk is flushing; an empty queue is fully drained. When the queue
        // holds work but stops shrinking, the writer is blocked in fsync.
        long prev = lastQueuedObserved;
        lastQueuedObserved = queued;
        if (queued <= 0L || prev < 0L || queued < prev) {
            lastWriteDrainTime.set(now);
        }
        long sinceDrain = now - lastWriteDrainTime.get();
        if (writeQueueStalled) {
            boolean resume;
            if (WRITE_STALL_MILLIS <= 0L) {
                resume = queued <= resumeQueuedWrites;
            } else {
                resume = queued <= 0L
                        || (queued <= resumeQueuedWrites && sinceDrain < WRITE_STALL_MILLIS);
            }
            if (resume) {
                writeQueueStalled = false;
            }
        } else {
            boolean depthExceeded = maxQueuedWrites > 0L && queued >= maxQueuedWrites;
            boolean drainStalled = WRITE_STALL_MILLIS > 0L
                    && queued >= WRITE_STALL_MIN_DEPTH
                    && sinceDrain >= WRITE_STALL_MILLIS;
            if (depthExceeded || drainStalled) {
                writeQueueStalled = true;
                maybeNotifyWrite(queued);
            }
        }
    }

    /**
     * Chunk-residency backpressure. The bound on what is already in memory.
     *
     * <p>Tick time, per-chunk latency, the write queue and the LOD sink
     * all measure how fast work arrives. None of them can see the
     * resident chunk set, and on the run {@link ChunkResidency}
     * documents every one of them read "slow down" while the set grew to
     * many times the sweep frontier, which is precisely what stopped it
     * draining.
     *
     * <p>It is a feedback loop rather than a threshold. Vanilla's unload
     * pass is budgeted by the server's own per-tick time allowance, so a
     * server that has fallen behind unloads almost nothing; a bigger
     * resident set costs more to tick; it falls further behind. Backing
     * dispatch off feeds the loop instead of breaking it, because a
     * settle window's releases are driven by new arrivals. Hence a
     * signal of its own and a hard gate. Past the cap, dispatch nothing
     * at all until the server has unloaded back to half of it.
     *
     * <p>No-op when the platform does not report residency, and when the operator has set the cap to 0.
     */
    private void evaluateChunkResidency() {
        if (maxAddedChunks <= 0L) {
            return;
        }
        long now = System.currentTimeMillis();
        long last = lastResidencyCheckTime.get();
        if (now - last < RESIDENCY_CHECK_INTERVAL_MS || !lastResidencyCheckTime.compareAndSet(last, now)) {
            return;
        }
        // The delta, not the absolute count. 3.5.0 gated on "how many chunks exist", which on a server
        // whose ordinary resident set was already near the cap meant the gate closed on somebody else's
        // chunks and never opened. Live, that stuttered a run at the never-wedge interval. What a
        // pregen can be held responsible for is what it added.
        long added = ChunkResidency.addedChunks();
        if (added < 0L) {
            // The platform is not reporting, the reading went stale, or we never got a baseline.
            // Unknown is not zero: leave the gate exactly as it was rather than opening it on the
            // strength of a measurement we do not have. It cannot latch shut: the deadline applies.
            return;
        }
        if (chunkResidencyStalled) {
            if (added <= Math.max(1L, maxAddedChunks / 2L)) {
                chunkResidencyStalled = false;
                residencyStalledSince.set(0L);
                return;
            }
            long since = residencyStalledSince.get();
            if (RESIDENCY_STALL_MAX_MS > 0L && since > 0L && now - since >= RESIDENCY_STALL_MAX_MS) {
                chunkResidencyStalled = false;
                residencyStalledSince.set(0L);
                // Reset the notice clock too, so the give-up line is never swallowed by the throttle
                // notice that preceded it.
                lastResidencyNoticeTime.set(0L);
                chunky.getServer().getConsole().sendMessagePrefixed(TranslationKey.TASK_RESIDENCY_STUCK_NOTICE,
                        maxAddedChunks, (now - since) / 1000L);
            }
            return;
        }
        if (added >= maxAddedChunks) {
            chunkResidencyStalled = true;
            residencyStalledSince.set(now);
            maybeNotifyResidency(added);
        }
    }

    /**
     * Pauses dispatch when the heap is close to full.
     *
     * <p>Three releases of this mod have tried to bound a pregen by
     * counting proxies (queued writes, LOD queue depth, resident chunks,
     * chunks added since the run started), and each has been wrong on a
     * real server in a different way. A chunk is worth wildly different
     * amounts of heap depending on the entities and block entities that
     * came with it, so no chunk count can be tuned to mean the same
     * thing on two worlds. What actually ends a pregen badly is running
     * out of memory. Measure that instead, and let the counters handle
     * the cases they are genuinely good at.
     */
    private void evaluateHeapPressure() {
        if (maxHeapPercent <= 0L) {
            return;
        }
        long now = System.currentTimeMillis();
        long last = lastHeapCheckTime.get();
        if (now - last < HEAP_CHECK_INTERVAL_MS || !lastHeapCheckTime.compareAndSet(last, now)) {
            return;
        }
        // Read before deciding: a release clears the hold, and the release line needs to say how long it was.
        long heldFor = HeapPressure.heldMillis(now);
        long waitedFor = HeapPressure.waitingMillis(now);
        boolean hold = HeapPressure.shouldHold(heapStalled, maxHeapPercent);
        if (HeapPressure.consumeReleasedBlind()) {
            LOGGER.warn("Chunksmith: the heap guard held generation for {}s, and {} MB of what it counts went"
                            + " {}s without a garbage collection, so its reading ({}% raw) cannot tell"
                            + " uncollected garbage from memory in use. Generating again, which lets the"
                            + " collector run; the guard closes again if the memory really is in use.",
                    heldFor / 1000L, HeapPressure.staleMegabytes(), waitedFor / 1000L,
                    String.format("%.0f", HeapPressure.usedPercent()));
        }
        if (hold && !heapStalled) {
            maybeNotifyHeap();
            lastHeapHeldLogTime.set(now);
        } else if (hold) {
            long lastLog = lastHeapHeldLogTime.get();
            if (now - lastLog >= HEAP_HELD_LOG_INTERVAL_MS && lastHeapHeldLogTime.compareAndSet(lastLog, now)) {
                double after = HeapPressure.afterCollectionPercent();
                long stale = HeapPressure.staleMegabytes();
                LOGGER.info("Chunksmith: generation still held by the heap guard after {}s -- {}% raw, {} after"
                                + " the last collections, resumes at or under {}%; {}.",
                        heldFor / 1000L,
                        String.format("%.0f", HeapPressure.usedPercent()),
                        after < 0.0D ? "not reported" : String.format("%.0f%%", after),
                        Math.max(50L, maxHeapPercent - HeapPressure.RESUME_MARGIN_PERCENT),
                        stale < 0L ? "no per-pool collection data"
                                : stale == 0L ? "every large pool has been collected and it is still full, so this"
                                        + " is memory in use"
                                : stale + " MB has gone " + (waitedFor / 1000L) + "s without a collection");
            }
        }
        if (heapStalled && !hold) {
            // A hold used to end without a word, so nobody could say what it had cost. One line says it.
            LOGGER.info("Chunksmith: the heap guard released generation after {}s ({}% raw heap now, resumes at or under {}%).",
                    heldFor / 1000L, String.format("%.0f", HeapPressure.usedPercent()),
                    Math.max(50L, maxHeapPercent - HeapPressure.RESUME_MARGIN_PERCENT));
        }
        heapStalled = hold;
    }

    private void maybeNotifyHeap() {
        long now = System.currentTimeMillis();
        long last = lastHeapNoticeTime.get();
        if (now - last >= NOTICE_INTERVAL_MS && lastHeapNoticeTime.compareAndSet(last, now)) {
            chunky.getServer().getConsole().sendMessagePrefixed(TranslationKey.TASK_HEAP_BACKPRESSURE_NOTICE,
                    String.format("%.0f", HeapPressure.usedPercent()),
                    HeapPressure.usedMegabytes(), HeapPressure.maxMegabytes(), maxHeapPercent);
        }
    }

    private void maybeNotifyResidency(long added) {
        long now = System.currentTimeMillis();
        long last = lastResidencyNoticeTime.get();
        if (now - last >= NOTICE_INTERVAL_MS && lastResidencyNoticeTime.compareAndSet(last, now)) {
            chunky.getServer().getConsole().sendMessagePrefixed(TranslationKey.TASK_RESIDENCY_BACKPRESSURE_NOTICE,
                    added, maxAddedChunks, ChunkResidency.loadedChunks());
        }
    }

    private void maybeNotifyWrite(long queued) {
        long now = System.currentTimeMillis();
        long last = lastWriteNoticeTime.get();
        if (now - last >= NOTICE_INTERVAL_MS && lastWriteNoticeTime.compareAndSet(last, now)) {
            chunky.getServer().getConsole().sendMessagePrefixed(TranslationKey.TASK_WRITE_BACKPRESSURE_NOTICE, queued, maxQueuedWrites);
        }
    }

    @Override
    public void run() {
        String poolThreadName = Thread.currentThread().getName();
        Thread.currentThread().setName(String.format("Chunksmith-%s Thread", selection.world().getName()));
        dispatchThread = Thread.currentThread();
        if (!chunkIterator.process()) {
            stop(true);
        }
        boolean forceLoadExistingChunks = chunky.getConfig().isForceLoadExistingChunks();
        // Learn what this selection already has, in one pass over the region files, before the
        // first dispatch; otherwise every existing chunk costs an async round-trip to discover.
        preScanExistingChunks(forceLoadExistingChunks);
        // The CSLOD store is a first-class part of the skip decision, but only when LOD generation is
        // actually active for this world. Null means it is not, and null takes the original code path
        // untouched. Null happens in two ways, both of which must behave exactly as they did before:
        //   - a plugin cell (Bukkit/Paper/Folia): there is no LOD pipeline there at all, so nothing
        //     ever publishes a provider and this is unconditionally null;
        //   - a loader cell whose lodEnabled tristate resolved to off.
        // forceLoadExistingChunks keeps its old meaning as the explicit override: reprocess every
        // chunk in the selection regardless, LOD present or not, so there is nothing for the index
        // to decide and we do not even build one.
        CsLodPresenceIndex lodIndex = forceLoadExistingChunks
                ? null
                : selection.horizon() > 0
                        ? LodPresence.horizonIndexFor(selection.world().getName())
                        : LodPresence.indexFor(selection.world().getName());
        // The index outlives the task (it is cached per dimension for the server's lifetime), so its
        // counters are cumulative. Snapshot them here and report the delta, or the summary would bill
        // this run for every earlier run's work too.
        CsLodPresenceIndex.Cost lodCostBefore = lodIndex == null ? null : lodIndex.cost();
        // The LOD horizon (mod_support #39). Past it, a chunk is generated only for its LOD and the save
        // vetoes drop it. It cannot run without an LOD index: the store is then the ring's only copy, and
        // a re-run has to see it there or it regenerates the whole ring every time.
        final String worldName = selection.world().getName();
        final double horizon = selection.horizon();
        final boolean horizonRound = ShapeType.CIRCLE.equals(selection.shape()) || ShapeType.ELLIPSE.equals(selection.shape());
        boolean horizonOn = horizon > 0;
        if (horizonOn) {
            String reason = LodHorizon.unavailableReason();
            if (reason == null && lodIndex == null) {
                reason = forceLoadExistingChunks ? "forceLoadExistingChunks is on"
                        : chunky.getConfig().isLodExcluded(selection.world().getKey())
                                ? "this dimension is in lodExcludedDimensions" : "LOD generation is off";
            }
            if (reason != null) {
                chunky.getServer().getConsole().sendMessagePrefixed(TranslationKey.TASK_HORIZON_UNAVAILABLE, worldName, reason);
                horizonOn = false;
                stop(false);
            } else {
                LodHorizon.arm(worldName, selection.centerChunkX(), selection.centerChunkZ(), horizon, horizonRound,
                        worldState::isGenerated);
                chunky.getServer().getConsole().sendMessagePrefixed(TranslationKey.TASK_HORIZON_START, worldName,
                        Formatting.number(horizon), Formatting.number(horizon + LodHorizon.SEAL_CHUNKS * 16));
            }
        }
        // Everything already resident belongs to the server, not to this run. Capture it before the
        // first dispatch so the gate below measures our growth and nothing else's.
        ChunkResidency.noteTaskStart();
        HeapPressure.reset();
        TickBudget.reset();
        TicketLedger.reset();
        startTime.set(System.currentTimeMillis());
        while (!stopped && chunkIterator.hasNext()) {
            ChunkCoordinate chunk = chunkIterator.next();
            int chunkCenterX = (chunk.x() << 4) + 8;
            int chunkCenterZ = (chunk.z() << 4) + 8;
            if (!shape.isBounding(chunkCenterX, chunkCenterZ)) {
                update(chunk.x(), chunk.z(), false);
                continue;
            }
            // Past the horizon, the LOD store is the only record a chunk will ever have, so it is the skip
            // authority: the region files and the cache both say "not generated" for every ring chunk.
            final boolean ring = horizonOn && LodHorizon.isBeyond(selection.centerChunkX(), selection.centerChunkZ(),
                    horizon, horizonRound, chunk.x(), chunk.z());
            if (ring && lodIndex.hasLod(chunk.x(), chunk.z())) {
                skippedChunks.incrementAndGet();
                update(chunk.x(), chunk.z(), false);
                continue;
            }
            // The rule, in order:
            //   no chunk       -> generate it; the load hook builds the LOD on the way past
            //   chunk, no LOD  -> load it (no worldgen) purely so the load hook builds the LOD
            //   chunk + LOD    -> nothing, next
            boolean lodBackfill = false;
            if (!forceLoadExistingChunks && worldState.isGenerated(chunk.x(), chunk.z())) {
                if (lodIndex == null || lodIndex.hasLod(chunk.x(), chunk.z())) {
                    skippedChunks.incrementAndGet();
                    update(chunk.x(), chunk.z(), false);
                    continue;
                }
                // Chunk on disk, no CSLOD record. Fall through to the dispatch below with the
                // generated-check forced to "not generated". That sends it down getChunkAtAsync, where
                // the chunk system reads the existing FULL chunk off disk (no worldgen runs for a
                // chunk that is already complete) and the platform's load hook offers the live chunk
                // to LodSupport, which extracts and writes the LOD. This is the hole-filling path, and
                // it reuses the existing hook exactly: no worldgen behaviour is touched.
                lodBackfill = true;
            }
            boolean lodOnly = lodBackfill;
            // Wait for a dispatch slot. Park 1ms at a time so stop() is responsive.
            // Re-evaluate tick health each pass so the limit can drop even while saturated
            // (no slot free) and chunk-completion callbacks have stopped firing.
            // Math.max(1, ...) guards against dispatchLimit ever hitting 0.
            while (!stopped) {
                if (ioThrottleEnabled) {
                    adjustFromTickHealth();
                    if (maxQueuedWrites > 0) {
                        evaluateWriteBackpressure();
                    }
                }
                // The LOD sink is governed regardless of ioThrottleEnabled: it is not a disk-I/O
                // signal, and an unbounded ingest backlog is an OOM, not a slowdown. Chunk residency is
                // governed for the same reason: an unbounded resident set is an OOM and a watchdog
                // kill, not a slowdown, so neither is gated on the operator's I/O-throttle switch.
                adjustFromLodQueue();
                evaluateChunkResidency();
                evaluateHeapPressure();
                // Periodically stop dispatching for a moment so the baseline can be re-measured. A
                // baseline sampled once at the start and then trusted for ever is how a run came to
                // attribute the server's own GC pressure to itself and throttle to 1/50.
                //
                // The probe holds dispatch but is not a throttle gate. Conflating the two crashed a
                // live server (2026-08-20 18:08): entering a gate used to hand back the whole settle
                // frontier at once, so a two-second measurement window was dumping hundreds of ticket
                // mutations into the distance manager every two minutes.
                boolean probing = TickBudget.shouldProbe(System.currentTimeMillis());
                boolean gated = writeQueueStalled || chunkResidencyStalled || heapStalled;
                long gateNow = System.currentTimeMillis();
                // "Cannot sustain" is either of our gates holding, or the tick running far past the
                // target the throttle steers to. The gates alone are too narrow: with the chunk gate
                // off and the heap under its threshold, a live server logged twelve "Can't keep up"
                // warnings at 5 cps and nothing of ours ever closed, so auto-pause could not see the
                // situation it exists for. Twice the target is well clear of a healthy pre-gen and
                // well short of a server that is merely busy.
                double mspt = chunky.getServer().getMillisPerTick();
                // Compare against the absolute ceiling, not the adaptive target. Once the target is
                // derived from the baseline, "twice the target" moves with the server and becomes
                // nearly unreachable. Auto-pause stopped being able to see a struggling server at
                // all the moment the target went adaptive. Same shape as the 3.7.1 bug: a trigger
                // keyed to the wrong reference.
                boolean tickFarBehind = mspt >= 0.0D && TickBudget.atCeiling()
                        && mspt > TickBudget.effectiveTarget() + TickBudget.MSPT_BAND;
                boolean atHardMinimum = dispatchLimit.get() <= DispatchControl.MIN_WORKING_WIDTH;
                AutoPause.noteStruggling(gated || tickFarBehind, atHardMinimum, gateNow);
                // Samples the server thread for as long as the struggle lasts, so the pause message
                // below can say what the server thread was doing instead of only that it was slow.
                ServerThreadProfile.noteStruggling(gated || tickFarBehind);
                if (AutoPause.shouldPause(gateNow, atHardMinimum)) {
                    // Stuttering is worse than stopping: on a server that cannot keep up, the
                    // never-wedge valve lets through about a second of work every grace period and
                    // nothing useful gets generated, while the server stays under load throughout.
                    // Stop, say why, and let the resume watcher restart it when the pressure lifts.
                    //
                    // The translated line below is the OPERATOR's notice and it goes to the console
                    // SENDER -- which is not the server log, and on an integrated server is not
                    // anywhere the player is looking either. A reporter on mod_support #33 watched a
                    // run stop dead at 5.08% with "no warnings, no errors, nothing", and an
                    // auto-pause that leaves no trace in the log is indistinguishable from a hang:
                    // it cost four rounds of guessing to work out that the run had stopped rather
                    // than wedged. So the reason ALSO goes to the log, with the numbers that chose
                    // it, because "it paused" without a trigger value is another thing to guess at.
                    long pausedTotal = chunkIterator.total();
                    long pausedDone = finishedChunks.get();
                    LOGGER.warn("Chunksmith: AUTO-PAUSED pre-gen for {} after {}s unable to sustain it"
                                    + " -- trigger: {} (writeQueueStalled={} chunkResidencyStalled={}"
                                    + " heapStalled={} tickFarBehind={} mspt={} effectiveTarget={}"
                                    + " msptBand={} atCeiling={}); stopped at {}/{} chunks ({}%)."
                                    + " It will resume by itself once the server has been healthy for"
                                    + " {}s (auto-pause #{} for this run). Set"
                                    + " autoPauseOnOverload=false to push on regardless.",
                            selection.world().getName(),
                            AutoPause.strugglingSeconds(gateNow),
                            gated ? "a Chunksmith gate held" : "tick running far behind target",
                            writeQueueStalled, chunkResidencyStalled, heapStalled, tickFarBehind,
                            String.format("%.1f", mspt),
                            String.format("%.1f", TickBudget.effectiveTarget()),
                            TickBudget.MSPT_BAND, TickBudget.atCeiling(),
                            pausedDone, pausedTotal,
                            pausedTotal > 0L
                                    ? String.format("%.2f", 100.0D * pausedDone / pausedTotal)
                                    : "?",
                            AutoPause.resumeGraceMillis() / 1000L,
                            AutoPause.consecutivePauses() + 1);
                    // Why the server was slow, as a MEASUREMENT: how the server thread's stack samples
                    // fell, and a cause only if one category held a clear majority. See
                    // ServerThreadProfile. Both the log and the console get it: the log is what a
                    // reporter attaches, and the console is where the operator is looking.
                    // A diagnostic must never be able to stop the pause it explains.
                    try {
                        ServerThreadProfile.Report slowReport = ServerThreadProfile.reportNow();
                        for (String profileLine : slowReport.lines()) {
                            LOGGER.warn("Chunksmith: {}", profileLine);
                        }
                        for (String profileLine : slowReport.senderLines()) {
                            chunky.getServer().getConsole().sendMessagePrefixed(profileLine);
                        }
                    } catch (RuntimeException e) {
                        LOGGER.warn("Chunksmith: could not work out why the server was slow: {}", e.toString());
                    }
                    chunky.getServer().getConsole().sendMessagePrefixed(TranslationKey.TASK_AUTO_PAUSED,
                            selection.world().getName(), AutoPause.strugglingSeconds(gateNow));
                    AutoPause.noteWidthFailed(dispatchLimit.get());
                    AutoPause.markAutoPaused(selection.world().getName());
                    stop(false);
                    break;
                }
                if (gated != heldNotified) {
                    heldNotified = gated;
                    ChunkResidency.noteGenerationHeld(gated);
                    // NO ticket work here. This loop runs on the Chunksmith worker thread, and the
                    // server thread is the only one allowed to touch a chunk ticket (mod_support #16).
                    // The flush that used to live here is gone; ChunkSettleSupport records what it cost.
                    // The frontier is capped at pregenSettleMaxHeld and released through the tick pump
                    // on the server thread, which is enough.
                }
                if (!gated && !probing && inFlight.get() < Math.max(1, dispatchLimit.get())) {
                    break;
                }
                LockSupport.parkNanos(1_000_000L);
            }
            if (stopped) {
                break;
            }
            inFlight.incrementAndGet();
            long dispatchTime = System.currentTimeMillis();
            // Set only when this dispatch generates a ring chunk, the one kind that never reaches disk.
            final boolean[] lodOnlyRing = {false};
            // A LOD backfill forces the load: the chunk is already generated, and saying so here would
            // send it straight back down the skip branch, which is precisely the bug (an
            // already-generated chunk was never loaded, so the LOD hook never saw it).
            CompletableFuture<Boolean> isChunkGenerated = (forceLoadExistingChunks || lodOnly) ?
                    CompletableFuture.completedFuture(false) :
                    selection.world().isChunkGenerated(chunk.x(), chunk.z());
            isChunkGenerated
                    .thenCompose(generated -> {
                        if (Boolean.TRUE.equals(generated)) {
                            // The chunk is on disk. This is the gate that actually decides on a freshly
                            // booted server: worldState above is an in-memory RegionCache that starts
                            // cold, so on the re-run that matters (server restarted, world already
                            // pregenerated) every chunk arrives here, not at the cache check. The LOD
                            // decision therefore has to be made here too. Making it only against the
                            // cache is the bug: it silently skips the entire selection and builds no
                            // LODs at all.
                            if (lodIndex != null && !lodIndex.hasLod(chunk.x(), chunk.z())) {
                                // Chunk, no LOD -> load it (no worldgen: it is already complete) purely
                                // so the platform's load hook extracts and writes the LOD.
                                lodIndex.markLod(chunk.x(), chunk.z());
                                lodOnlyChunks.incrementAndGet();
                                return selection.world().getChunkAtAsync(chunk.x(), chunk.z());
                            }
                            // Chunk + LOD (or LOD off): nothing to do, and nothing gets loaded.
                            skippedChunks.incrementAndGet();
                            return CompletableFuture.completedFuture(null);
                        }
                        // We are about to load the chunk, which is what fires the LOD hook. Claim it
                        // now rather than when the store's writer thread lands it: the write is async,
                        // so the on-disk header lags dispatch, and only the in-memory bitmap can stop
                        // this same run from re-processing the chunk.
                        if (lodIndex != null) {
                            lodIndex.markLod(chunk.x(), chunk.z());
                        }
                        if (lodOnly) {
                            lodOnlyChunks.incrementAndGet();
                        } else if (ring) {
                            // Not sampled for verification: it is supposed to be absent from disk.
                            lodOnlyRing[0] = true;
                            horizonChunks.incrementAndGet();
                        } else {
                            generatedChunks.incrementAndGet();
                            noteVerifySample(chunk.x(), chunk.z());
                        }
                        return selection.world().getChunkAtAsync(chunk.x(), chunk.z());
                    }).whenComplete((ignored, throwable) -> {
                        long elapsed = System.currentTimeMillis() - dispatchTime;
                        if (ioThrottleEnabled) {
                            adjustFromChunkLatency(elapsed);
                        }
                        // Publish this chunk's progress BEFORE it stops counting as in flight. The run
                        // loop below waits for inFlight to reach zero and then fires GenerationCompleteEvent;
                        // with the decrement first, the last chunk's update -- the one that carries
                        // complete=true -- could land after that event. The world-enter pregen reads the
                        // flag when the complete event arrives, saw false on a run that had covered every
                        // chunk, and refused to record the world as done (found by we-done-gate, 4.5.0).
                        try {
                            update(chunk.x(), chunk.z(), true, !lodOnlyRing[0]);
                        } finally {
                            inFlight.decrementAndGet();
                            LockSupport.unpark(dispatchThread);
                        }
                        driveSettleSweep(chunk.x(), chunk.z());
                    });
        }
        // Say what actually happened. A run that filled LOD holes must report how many it filled, and a
        // run that found nothing to do must say so rather than just going quiet; the counts are the
        // whole point. Only emitted when LOD was active, so a non-LOD run's output is unchanged.
        // The final dispatches are still in flight here, and their outcomes are not counted until
        // they land. Without this wait the summary silently under-reports by up to the dispatch
        // limit, and the verification below would sample chunks that have not landed yet. Bounded,
        // so a wedged chunk can never hang the task's completion. Runs for every task, not just LOD
        // ones: a task should not declare itself finished while its own work is still outstanding.
        long drainDeadline = System.currentTimeMillis() + DRAIN_TIMEOUT_MS;
        while (inFlight.get() > 0 && System.currentTimeMillis() < drainDeadline) {
            LockSupport.parkNanos(1_000_000L);
        }
        if (lodIndex != null) {
            chunky.getServer().getConsole().sendMessagePrefixed(TranslationKey.TASK_LOD_SUMMARY,
                    selection.world().getName(),
                    generatedChunks.get(),
                    lodOnlyChunks.get(),
                    skippedChunks.get(),
                    lodIndex.describeCostSince(lodCostBefore));
        }
        if (horizonOn) {
            chunky.getServer().getConsole().sendMessagePrefixed(TranslationKey.TASK_HORIZON_SUMMARY, worldName,
                    horizonChunks.get());
        }
        if (!stopped) {
            verifyGeneratedSample();
        }
        if (stopped) {
            chunky.getServer().getConsole().sendMessagePrefixed(TranslationKey.TASK_STOPPED, selection.world().getName());
        } else {
            cancelled = true;
        }
        chunky.getTaskLoader().saveTask(this);
        chunky.getGenerationTasks().remove(selection.world().getName());
        Thread.currentThread().setName(poolThreadName);
        // Nothing more is coming, so the chunks on the edge of the run will never have their
        // neighbourhood completed. Hand every held ticket back before anyone is told the task is done.
        ChunkResidency.noteGenerationHeld(false);
        finishSettleSweep();
        selection.world().settleDrain();
        if (horizonOn) {
            // The last chunks are still unloading; the horizon stays armed for a grace period to cover them.
            LodHorizon.release(worldName);
        }
        // Ending a task is not the same as finishing the work. The tickets come back now; the chunks do
        // not go away until the distance manager has propagated that and the unload pass has run.
        // 3.5.0 stopped driving the unload pass the moment a task ended, which orphaned the backlog
        // until the next restart. ChunkResidency has the measurement. Declare the debt here; the
        // platform's tick hook keeps paying it until residency is actually back down.
        DispatchStats.clear();
        ChunkResidency.noteTaskEnd();
        chunky.getEventBus().call(new GenerationTaskFinishEvent(this));
        chunky.getEventBus().call(new GenerationCompleteEvent(selection.world().getName()));
    }

    // A chunk counted as "generated" is only a claim. The counter is incremented when the load
    // future completes, and a future can complete having done nothing at all: mod_support #13 was
    // exactly that: getChunkFutureMainThread handed back an already-completed FAILED ChunkResult,
    // which is not an exception, so the completion callback saw no error and counted the chunk.
    // Every counter and log line reported success while the world stayed empty.
    //
    // So do not trust the counter: take a spread of the chunks this run says it generated and ask
    // the world whether they are actually there. At most VERIFY_SAMPLE_MAX status reads, once, at
    // the end of a run -- negligible next to the generation itself.
    private void noteVerifySample(int x, int z) {
        if (verifySampleCount.get() >= VERIFY_SAMPLE_MAX) {
            return;
        }
        long seen = generatedSeen.incrementAndGet();
        // Spread the sample across the selection rather than taking the first N, so a run that
        // breaks partway through is still caught.
        long stride = Math.max(1L, chunkIterator.total() / VERIFY_SAMPLE_MAX);
        if (seen % stride == 0L && verifySampleCount.incrementAndGet() <= VERIFY_SAMPLE_MAX) {
            verifySamples.add(new ChunkCoordinate(x, z));
        }
    }

    private void verifyGeneratedSample() {
        if (verifySamples.isEmpty()) {
            return;
        }
        // Let the writes land first. The chunk is generated the moment the load future completes,
        // but it reaches disk only when the write queue drains, and asking the world whether a
        // chunk is on disk while its write is still queued reports a perfectly good chunk as
        // missing. Bounded, and skipped entirely where the gauge is unavailable (-1 on Bukkit and
        // on replaced chunk systems we cannot read).
        long drainUntil = System.currentTimeMillis() + VERIFY_WRITE_DRAIN_MS;
        while (System.currentTimeMillis() < drainUntil) {
            long queued = selection.world().getQueuedChunkWrites();
            if (queued <= 0L) {
                break;
            }
            LockSupport.parkNanos(50_000_000L);
        }
        List<ChunkCoordinate> missing = new ArrayList<>();
        long deadline = System.currentTimeMillis() + VERIFY_TIMEOUT_MS;
        int checked = 0;
        for (ChunkCoordinate coordinate : verifySamples) {
            long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0L) {
                break;
            }
            try {
                Boolean present = selection.world()
                        .isChunkGenerated(coordinate.x(), coordinate.z())
                        .get(remaining, TimeUnit.MILLISECONDS);
                checked++;
                if (!Boolean.TRUE.equals(present)) {
                    missing.add(coordinate);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                // Timed out, or the world could not answer: a busy or shutting-down server, not
                // evidence of anything. Stay quiet: a check that cries wolf gets ignored, which is
                // worse than no check at all. Only a definite "not on disk" is reported.
                break;
            }
        }
        // Decisive or silent.
        if (missing.size() < VERIFY_MIN_MISSING || missing.size() < checked * VERIFY_MISSING_FRACTION) {
            return;
        }
        StringBuilder examples = new StringBuilder();
        for (int i = 0; i < Math.min(3, missing.size()); i++) {
            if (i > 0) {
                examples.append("; ");
            }
            examples.append(missing.get(i).x()).append(",").append(missing.get(i).z());
        }
        chunky.getServer().getConsole().sendMessagePrefixed(TranslationKey.TASK_VERIFY_FAILED,
                selection.world().getName(), missing.size(), checked, examples.toString());
    }

    /**
     * Advances the trailing settle window as chunks land.
     *
     * <p>One window at a time. Hold it for a while so the server can
     * tick with that ground loaded, then let it go and take the next
     * eligible stop. Eligibility is the sweep's business; it only offers
     * a window whose chunks are all already generated, so nothing here
     * can trigger worldgen.
     */
    private synchronized void driveSettleSweep(int chunkX, int chunkZ) {
        if (settleSweep == null || stopped) {
            return;
        }
        settleSweep.markGenerated(chunkX, chunkZ);
        if (settleStop != null) {
            if (++settleHeldFor < SETTLE_HOLD_COMPLETIONS) {
                return;
            }
            selection.world().settleRelease(settleStop[0], settleStop[1], settleSweep.radius());
            settleStop = null;
        }
        int[] next = settleSweep.nextStop();
        if (next != null) {
            settleStop = next;
            settleHeldFor = 0;
            selection.world().settleLoad(next[0], next[1], settleSweep.radius());
        }
    }

    /**
     * Sweeps whatever the trailing pass could not reach while generation was still running.
     *
     * <p>The last band is only eligible once the final chunks land, so
     * it is necessarily swept here. It is bounded by the width of that
     * band, not by the size of the run, since everything behind it was
     * already settled on the way past.
     */
    private void finishSettleSweep() {
        if (settleSweep == null) {
            return;
        }
        synchronized (this) {
            if (settleStop != null) {
                selection.world().settleRelease(settleStop[0], settleStop[1], settleSweep.radius());
                settleStop = null;
            }
        }
        int[] stop;
        while (!cancelled && (stop = settleSweep.nextStop()) != null) {
            selection.world().settleLoad(stop[0], stop[1], settleSweep.radius());
            LockSupport.parkNanos(SETTLE_TAIL_HOLD_NANOS);
            selection.world().settleRelease(stop[0], stop[1], settleSweep.radius());
        }
    }

    /** How long the tail pass keeps each window. A tick is 50 ms; this is about a second. */
    private static final long SETTLE_TAIL_HOLD_NANOS = 1_000_000_000L;

    public void stop(boolean cancelled) {
        this.stopped = true;
        this.cancelled = cancelled;
    }

    public Chunksmith getChunky() {
        return chunky;
    }

    public Selection getSelection() {
        return selection;
    }

    public long getCount() {
        return finishedChunks.get();
    }

    public long getGeneratedChunks() {
        return generatedChunks.get();
    }

    public long getLodOnlyChunks() {
        return lodOnlyChunks.get();
    }

    public long getSkippedChunks() {
        return skippedChunks.get();
    }

    public ChunkIterator getChunkIterator() {
        return chunkIterator;
    }

    public Shape getShape() {
        return shape;
    }

    /**
     * Returns true from the moment a stop was requested until the run loop actually exits.
     *
     * <p>Stopping is not instant, and the task drains its chunks first,
     * which takes several seconds. The task stays in Chunksmith's
     * live-task map for that whole window, so a `continue` issued during
     * it used to be answered with "Task already started!" and then do
     * nothing, leaving the operator with a stopped run and a message
     * saying the opposite. Callers check this so they can say what is
     * really happening instead.
     *
     * @return true once a stop has been requested and the run loop has not yet exited
     */
    public boolean isStopping() {
        return stopped;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public long getTotalTime() {
        return prevTime + (startTime.get() > 0 ? System.currentTimeMillis() - startTime.get() : 0);
    }

    public Progress getProgress() {
        return progress;
    }

    @SuppressWarnings("unused")
    public static final class Progress {
        private static final long THROTTLE_STATUS_INTERVAL_MS = 5_000L;
        private final String world;
        private long chunkCount;
        private boolean complete;
        private float percentComplete;
        private long hours, minutes, seconds;
        private double rate;
        private long skipped;
        private long generated;
        // True only while the pre-scan of the region files runs, before the first chunk is counted. The
        // scan can take minutes on a large, mostly-generated selection and nothing else reports during
        // it, so a task in this state otherwise looks hung: 0 chunks, 0.0 cps, no boss bar.
        private volatile boolean scanning;
        private int chunkX, chunkZ;
        private int dispatchCurrent;
        private int dispatchMax;
        private long lastThrottleStatusPrintMs = 0;

        private Progress(String world) {
            this.world = world;
        }

        public String getWorld() {
            return world;
        }

        public long getChunkCount() {
            return chunkCount;
        }

        public boolean isComplete() {
            return complete;
        }

        /** True while the region-file pre-scan runs, before any chunk has been counted. */
        public boolean isScanning() {
            return scanning;
        }

        public float getPercentComplete() {
            return percentComplete;
        }

        public long getHours() {
            return hours;
        }

        public long getMinutes() {
            return minutes;
        }

        public long getSeconds() {
            return seconds;
        }

        public double getRate() {
            return rate;
        }

        public long getSkipped() {
            return skipped;
        }

        /** Chunks this run actually generated, the only ones the rate is measured over. */
        public long getGenerated() {
            return generated;
        }

        public int getChunkX() {
            return chunkX;
        }

        public int getChunkZ() {
            return chunkZ;
        }

        public int getDispatchCurrent() {
            return dispatchCurrent;
        }

        public int getDispatchMax() {
            return dispatchMax;
        }

        public void sendUpdate(Sender sender) {
            if (scanning) {
                sender.sendMessagePrefixed(TranslationKey.TASK_SCANNING, world);
            } else if (complete) {
                sender.sendMessagePrefixed(TranslationKey.TASK_DONE, world, chunkCount, String.format("%.2f", percentComplete), String.format("%01d", hours), String.format("%02d", minutes), String.format("%02d", seconds), skipped, generated);
            } else {
                sender.sendMessagePrefixed(TranslationKey.TASK_UPDATE, world, chunkCount, String.format("%.2f", percentComplete), String.format("%01d", hours), String.format("%02d", minutes), String.format("%02d", seconds), String.format("%.1f", rate), chunkX, chunkZ, skipped, generated);
                if (dispatchCurrent < dispatchMax) {
                    long now = System.currentTimeMillis();
                    if (now - lastThrottleStatusPrintMs >= THROTTLE_STATUS_INTERVAL_MS) {
                        lastThrottleStatusPrintMs = now;
                        sender.sendMessagePrefixed(TranslationKey.TASK_THROTTLE_STATUS, dispatchCurrent, dispatchMax);
                    }
                }
            }
        }
    }
}

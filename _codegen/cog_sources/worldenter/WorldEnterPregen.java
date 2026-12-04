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

package com.kishku7.chunksmith.worldenter;

import com.kishku7.chunksmith.util.WorldEnterFreeze;
import com.kishku7.chunksmith.lod.LodHorizon;
import com.kishku7.chunksmith.lod.LodPresence;
import com.kishku7.chunksmith.ChunksmithProvider;
import com.kishku7.chunksmith.platform.Config;
import com.kishku7.chunksmith.platform.World;
import com.kishku7.chunksmith.platform.util.Location;
//[[[cog
// import cog, compat
// if compat.has_world_clock(mcver):
//     cog.outl("import net.minecraft.core.Holder;")
//]]]
import net.minecraft.core.Holder;
//[[[end]]]
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
//[[[cog
// import cog, compat
// if compat.has_world_clock(mcver):
//     cog.outl("import net.minecraft.world.clock.WorldClock;")
//]]]
import net.minecraft.world.clock.WorldClock;
//[[[end]]]
//[[[cog
// import cog, compat
// cog.outl(compat.gamerules_import(mcver))
//]]]
import net.minecraft.world.level.gamerules.GameRules;
//[[[end]]]
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Pre-generates a single-player world on entry, before handing the player control.
 *
 * <p>The shape, from mod_support #20: enter the world, freeze it, pregenerate out
 * to a radius behind a progress screen, then play -- or press the button and play
 * immediately while it keeps working behind you. The run starts after a countdown
 * ({@link WorldEnterCountdown}), and can be cancelled during it or afterwards.
 *
 * <p><b>Freezing does not stop generation.</b> That is the fact the whole feature
 * rests on, and it was measured rather than assumed: with the tick frozen and
 * {@code gametime} pinned, a task started from zero still generated. What a
 * freeze stops is chunks being <i>ticked</i> -- mobs, random ticks, weather --
 * because {@code ServerChunkCache.tick} gates only {@code tickChunks()} on
 * {@code runsNormally()}, while the ticket updates and the chunk load/generate
 * pump run either way.
 *
 * <p><b>It is not faster, and nothing here should imply it is.</b> Frozen runs at
 * roughly 60-70% of normal throughput -- the tick that drives chunk promotion is
 * the same tick being frozen. The reporter expected a speed-up and there is not
 * one. The value is that the work happens before you play instead of stuttering
 * underneath you.
 *
 * <p><b>Everything borrowed is written down before it is taken.</b> See {@link
 * WorldEnterState}. The player may quit mid-freeze, and a world left frozen with
 * our gamerule values baked in would be a bug they could not diagnose.
 *
 * <p>Single-player only. It runs off the integrated server, in the client's own
 * JVM, so the screen reads this class directly -- no packets, no protocol.
 */
public final class WorldEnterPregen {

    private static final Logger LOGGER = LoggerFactory.getLogger("Chunksmith");

    /** Pattern for the generated selection. Concentric finishes near the player first. */
    private static final String PATTERN = "concentric";

    private static final AtomicBoolean ACTIVE = new AtomicBoolean(false);

    /**
     * Each player's "time since last rest" (the insomnia counter) as it was when the freeze began, by player.
     * A frozen world still ticks its players, so without this the counter runs for the whole pregen, which can be
     * an hour, and the player spawns into phantoms that never had the time to appear (mod_support #54). The value is
     * written back about once a second while frozen, so a quit mid-freeze saves the held value, not the drifted one.
     */
    private static final Map<UUID, Integer> restHeld = new ConcurrentHashMap<>();
    /** The most ticks of drift undone for any one player this run; reported once at release. */
    private static volatile int restDrift;
    private static final PregenEta ETA = new PregenEta();
    private static final WorldEnterCountdown COUNTDOWN = new WorldEnterCountdown();

    private static volatile MinecraftServer server;
    private static volatile String worldKey;
    private static volatile long chunksTotal;
    private static volatile boolean frozenByUs;
    private static volatile long chunksDone;
    private static volatile float percentComplete;
    /**
     * Did the TASK say it had covered its selection? mod_support #35.
     *
     * <p>{@code GenerationCompleteEvent} means the task ENDED, not that the work finished --
     * {@code GenerationTask.run()} fires it from the single end-of-task path that an auto-pause,
     * a cancel and a genuine exhaustion of the iterator all reach. The task's own comment there says
     * so outright: "Ending a task is not the same as finishing the work."
     *
     * <p>The progress event carries the honest answer. {@code GenerationTask.update()} sets
     * {@code complete} only when {@code chunkIterator.total() - finishedChunks == 0}, i.e. when the
     * selection really is covered, measured against the iterator's own total rather than against our
     * {@link #estimateChunks} circle-area approximation -- which is explicitly NOT exact and must
     * never be used to decide whether a permanent record gets written.
     */
    private static volatile boolean selectionCovered;
    private static volatile long radiusBlocks;
    /** The shape of the run in progress (#51). */
    private static volatile String shape = WorldEnterShape.DEFAULT;
    /** Dimensions still to run after the current one (#52), in order. */
    private static volatile List<String> pending = List.of();
    /** How many dimensions this load set out to run, and how many have finished (#52). */
    private static volatile int dimensionsTotal = 1;
    private static volatile int dimensionsDone;
    private static volatile double centerBlocksX;
    private static volatile double centerBlocksZ;

    private WorldEnterPregen() {
    }

    // ---------------------------------------------------------------- lifecycle

    /**
     * Called once the integrated server is up.
     *
     * <p>Two jobs, in this order and not the other: <b>first</b> hand back
     * anything a previous session borrowed and never returned, <b>then</b>
     * consider borrowing again. Doing it the other way round would overwrite the
     * record of what the player's settings used to be with our own values, and
     * they would never get them back.
     *
     * @param integrated true only when this is a single-player integrated server
     */
    public static void onServerStarted(MinecraftServer mcServer, boolean integrated) {
        restoreAbandoned(mcServer);

        if (!integrated) {
            return;   // a dedicated server has no world-entry moment and nobody to show a screen to
        }
        Config config = ChunksmithProvider.isLoaded()
                ? ChunksmithProvider.get().getConfig() : null;
        if (config == null || !config.isWorldEnterPregenEnabled()) {
            return;
        }
        ServerLevel level = mcServer.overworld();
        long radius = config.getWorldEnterPregenRadius();
        String wantedShape = config.getWorldEnterPregenShape();
        List<String> wantedDimensions = WorldEnterDimensions.parse(config.getWorldEnterPregenDimensions());
        if (wantedDimensions == null) {
            wantedDimensions = List.of(WorldEnterDimensions.OVERWORLD_ID);
        }
        // mod_support #34: this was hard-coded to (0, 0), so any mod that relocates world spawn had
        // it pregenerate terrain the player never stands on. Resolved HERE, per load, because
        // 'spawn' can move between loads -- what gets recorded as complete is the resolved place.
        //
        // ONCE IT IS DONE, IT IS DONE (decided 2026-09-02), now per dimension (#52): a dimension whose
        // record already covers what is wanted -- same shape or a covering one, same or larger radius,
        // containing the wanted centre -- is left out of this run. Only the rest run.
        List<String> todo = new ArrayList<>();
        for (String wanted : wantedDimensions) {
            double[] wantedCenter = resolveCenter(mcServer, config, wanted);
            Optional<WorldEnterDone> finished = WorldEnterDone.read(worldDir(mcServer), wanted);
            if (finished.isPresent() && finished.get().satisfies(
                    wanted, radius, wantedCenter[0], wantedCenter[1], wantedShape)) {
                LOGGER.info("Chunksmith: {} has already been pre-generated to {} blocks, so its world-enter"
                        + " pregen is being skipped. Raise worldEnterPregenRadius if you want more, or delete"
                        + " {} in the world folder to run it again.",
                        WorldEnterDimensions.displayName(wanted), finished.get().radiusBlocks(),
                        WorldEnterDimensions.recordFileName(wanted));
                continue;
            }
            todo.add(wanted);
        }
        if (todo.isEmpty()) {
            return;
        }
        String dimension = todo.get(0);
        double[] center = resolveCenter(mcServer, config, dimension);
        double centerX = center[0];
        double centerZ = center[1];

        // Continuing a PARTIAL run is still wanted -- pressing "Enter World Now" leaves no record, so
        // the next load picks up where it stopped. Only a real completion writes one.

        if (!ACTIVE.compareAndSet(false, true)) {
            return;
        }

        server = mcServer;
        worldKey = dimension;
        radiusBlocks = radius;
        shape = wantedShape;
        pending = List.copyOf(todo.subList(1, todo.size()));
        dimensionsTotal = todo.size();
        dimensionsDone = 0;
        centerBlocksX = centerX;
        centerBlocksZ = centerZ;
        chunksTotal = WorldEnterShape.estimateChunks(wantedShape, radius);
        ETA.reset();
        chunksDone = 0L;
        percentComplete = 0.0f;
        selectionCovered = false;
        listenForProgress();

        // Write the borrow record BEFORE touching anything. If it cannot be written we do not
        // proceed: changing settings we have no way to restore is worse than not running at all.
        // Read through the seam, into a local, rather than inline in the constructor call: the
        // gamerule moved package AND changed accessor shape at 1.21.11, and keeping the drift on one
        // line leaves the record's argument list identical on every version.
        //[[[cog
        // import cog, compat
        // cog.outl("        final boolean timeAdvanceWasOn = %s;" % compat.gamerule_time_get(mcver, "level"))
        //]]]
        final boolean timeAdvanceWasOn = level.getGameRules().get(GameRules.ADVANCE_TIME);
        //[[[end]]]
        WorldEnterState borrowed = new WorldEnterState(
                timeAdvanceWasOn,
                0L,
                config.getThrottleTickBudgetMillis(),
                config.getThrottlePlayerReserveMillis(),
                config.getThrottleTargetMspt());
        if (!borrowed.write(worldDir(mcServer))) {
            LOGGER.warn("Chunksmith: could not record the world-enter state, so the world-enter"
                    + " pregen is being skipped. Nothing has been changed.");
            ACTIVE.set(false);
            return;
        }

        stopTimeAdvancing(mcServer, level);
        raiseThrottleForAnEmptyWorld(config);
        freeze(mcServer, true);

        COUNTDOWN.arm();
        LOGGER.info("Chunksmith: world-enter pregen starts in {} seconds unless it is cancelled.",
                WorldEnterCountdown.SECONDS);
    }

    /** Called every client tick while the screen is up: starts the run once the countdown has run out. */
    public static void tickCountdown() {
        if (ACTIVE.get() && COUNTDOWN.claimIfDue(System.currentTimeMillis())) {
            beginRun();
        }
    }

    /** The "Start Now" button. */
    public static void startNow() {
        if (ACTIVE.get() && COUNTDOWN.claim()) {
            beginRun();
        }
    }

    private static void beginRun() {
        MinecraftServer mcServer = server;
        if (mcServer == null) {
            return;
        }
        mcServer.execute(() -> {
            // Cancelled between the countdown ending and this reaching the server thread.
            if (!ACTIVE.get() || server != mcServer) {
                return;
            }
            if (!startCurrentTask(ChunksmithProvider.get().getConfig())) {
                LOGGER.warn("Chunksmith: the world-enter pregen could not start a task; releasing the"
                        + " world and restoring settings.");
                release();
            }
        });
    }

    /**
     * The "Cancel Pregen" button: stop (or never start) the run and hand the world back. Nothing is recorded as
     * done, so the countdown is offered again the next time this world is loaded.
     */
    public static void cancel() {
        MinecraftServer mcServer = server;
        if (mcServer == null || !ACTIVE.get()) {
            return;
        }
        boolean neverStarted = COUNTDOWN.claim();
        String running = worldKey;
        pending = List.of();
        unlock("Chunksmith: world-enter pregen cancelled; the world is released and nothing is generating"
                + " for it. It will be offered again the next time this world is loaded.");
        if (!neverStarted) {
            mcServer.execute(() -> ChunksmithProvider.get().getApi().cancelTask(running));
        }
    }

    /**
     * Starts the task for {@link #worldKey} with the current shape, radius and centre, and says so.
     * Called for the first dimension of a load and again for each one after it (#52).
     */
    private static boolean startCurrentTask(Config config) {
        // The LOD horizon (mod_support #39) is best effort here: a player entering a world must never be
        // refused a pregen over it. Where it cannot run, run without it and say why in the log. Checked after
        // the freeze, because whether LOD is built during the world-enter run depends on it.
        double horizon = config.getWorldEnterLodHorizon();
        if (horizon > 0) {
            String reason = LodHorizon.unavailableReason();
            if (reason == null && LodPresence.indexFor(worldKey) == null) {
                reason = "LOD is not being built for this world-enter run (worldEnterLod)";
            }
            if (reason != null) {
                LOGGER.info("Chunksmith: world-enter pregen running without its LOD horizon -- {}. Every chunk will be saved.", reason);
                horizon = 0;
            }
        }
        boolean started = ChunksmithProvider.get().getApi().startTask(
                worldKey, shape, centerBlocksX, centerBlocksZ, radiusBlocks, radiusBlocks, PATTERN, horizon);
        if (!started) {
            return false;
        }
        LOGGER.info("Chunksmith: world-enter pregen started in {} -- {} of radius {} blocks (~{} chunks)"
                + " centred on {}, {}."
                + " The world is frozen until it finishes or you choose to enter."
                + " Freezing does NOT make this faster; it stops the world moving while it runs.",
                WorldEnterDimensions.displayName(worldKey), shape, radiusBlocks, chunksTotal,
                (long) centerBlocksX, (long) centerBlocksZ);
        return true;
    }

    /**
     * The "Enter World Now" button, and also what completion calls.
     *
     * <p>Generation is deliberately NOT stopped. The player asked to start
     * playing, not to abandon the run -- the throttle's player reserve now
     * applies, so it yields to them from here on.
     */
    public static void release() {
        unlock("Chunksmith: world released. Any remaining pre-generation continues in the"
                + " background and now yields to you.");
    }

    /** Gives back everything the freeze borrowed and lets the player into the world. */
    private static void unlock(String message) {
        MinecraftServer mcServer = server;
        if (mcServer == null || !ACTIVE.get()) {
            return;
        }
        final MinecraftServer releasing = mcServer;
        releasing.execute(() -> {
            holdRest(releasing);
            LOGGER.info("Chunksmith: held the insomnia counter for {} player(s) while the world was frozen;"
                    + " up to {} ticks of drift were undone.", restHeld.size(), restDrift);
            restHeld.clear();
            restDrift = 0;
        });
        restoreFrom(mcServer, WorldEnterState.read(worldDir(mcServer)).orElse(null));
        WorldEnterState.clear(worldDir(mcServer));
        COUNTDOWN.claim();
        ACTIVE.set(false);
        LOGGER.info(message);
    }

    /**
     * Subscribes to the task's own progress. Deliberately NOT a poll: ChunksmithAPI exposes no
     * "chunks done" getter, and the event already carries the authoritative count the task itself
     * is working from -- which is a better number than anything the screen could reassemble.
     *
     * <p>Subscribed on the Chunksmith instance, which is rebuilt on every server start, so these
     * die with it rather than accumulating across world loads.
     */
    private static void listenForProgress() {
        var api = ChunksmithProvider.get().getApi();
        api.onGenerationProgress(event -> {
            if (!ACTIVE.get() || !event.world().equals(worldKey)) {
                return;
            }
            chunksDone = event.chunks();
            percentComplete = event.progress();
            MinecraftServer held = server;
            if (held != null && frozenByUs) {
                held.execute(() -> holdRest(held));
            }
            // The task's own verdict on whether the selection is covered. Latched here because the
            // complete event that follows carries no such flag -- it only says the task stopped.
            selectionCovered = event.complete();
            ETA.sample(System.currentTimeMillis(), event.chunks());
        });
        api.onGenerationComplete(event -> {
            if (!ACTIVE.get() || !event.world().equals(worldKey)) {
                return;
            }
            // RELEASE EITHER WAY. Whatever ended the task, the player is sitting behind a frozen
            // world and a progress screen, and the one unacceptable outcome is leaving them there.
            // Only the permanent record is conditional.
            if (selectionCovered) {
                recordCompletion();
                if (!pending.isEmpty()) {
                    // The player stays behind the screen: there is another dimension to do (#52).
                    advanceToNextDimension();
                    return;
                }
                LOGGER.info("Chunksmith: world-enter pregen finished; releasing the world."
                        + " It will not run again on this world.");
            } else {
                // mod_support #35. The reporter set a 5000-block radius, got a partial area, and the
                // feature then refused to run on that world ever again. This is that path: the task
                // AUTO-PAUSED under load (GenerationTask stops rather than stutter, expecting the
                // resume watcher to pick it up), which ends the task and fires the same complete
                // event a real finish does. Recording a completion here wrote "done to 5000 blocks"
                // over a run that had covered a fraction of it, and satisfies() then correctly --
                // and permanently -- skipped the world on every later load.
                LOGGER.info("Chunksmith: the world-enter pregen stopped after {} of ~{} chunks"
                        + " ({}%) without covering the {}-block radius, so it is NOT being recorded"
                        + " as done and will pick up where it left off next time you load this"
                        + " world. Releasing the world now; anything still running continues in the"
                        + " background. A pause under load is the usual reason -- look for an"
                        + " auto-pause line above this one.",
                        chunksDone, chunksTotal, Math.round(percentComplete), radiusBlocks);
            }
            release();
        });
    }

    /**
     * The current dimension is finished and recorded; start the next one, behind the same freeze and the
     * same screen. If it cannot start, release the player rather than leave them waiting on nothing.
     */
    private static void advanceToNextDimension() {
        MinecraftServer mcServer = server;
        if (mcServer == null || !ChunksmithProvider.isLoaded()) {
            release();
            return;
        }
        Config config = ChunksmithProvider.get().getConfig();
        String next = pending.get(0);
        pending = List.copyOf(pending.subList(1, pending.size()));
        dimensionsDone++;
        double[] center = resolveCenter(mcServer, config, next);
        worldKey = next;
        centerBlocksX = center[0];
        centerBlocksZ = center[1];
        chunksTotal = WorldEnterShape.estimateChunks(shape, radiusBlocks);
        ETA.reset();
        chunksDone = 0L;
        percentComplete = 0.0f;
        selectionCovered = false;
        if (!startCurrentTask(config)) {
            LOGGER.warn("Chunksmith: could not start the world-enter pregen for {}; releasing the world."
                    + " It will be tried again next time you load this world.",
                    WorldEnterDimensions.displayName(next));
            release();
        }
    }

    /**
     * Marks this world as pre-generated so it is never pre-generated again.
     *
     * <p>A failure here is logged but NOT fatal: not recording a completion costs one redundant
     * pregen on the next load, which the player can skip with the button. Refusing to finish
     * because the bookkeeping failed would cost them the run they just waited for.
     */
    private static void recordCompletion() {
        MinecraftServer mcServer = server;
        if (mcServer == null) {
            return;
        }
        boolean recorded = new WorldEnterDone(worldKey, radiusBlocks,
                centerBlocksX, centerBlocksZ, shape, System.currentTimeMillis())
                .write(worldDir(mcServer));
        if (!recorded) {
            LOGGER.warn("Chunksmith: the world-enter pregen finished but its completion could not be"
                    + " recorded, so it may run again on the next load. Nothing is wrong with the"
                    + " generated chunks.");
        }
    }

    /**
     * Hands back anything a previous session borrowed and never returned.
     *
     * <p>A state file surviving startup means exactly one thing: we changed those
     * settings and the process did not live long enough to change them back.
     */
    private static void restoreAbandoned(MinecraftServer mcServer) {
        Path dir = worldDir(mcServer);
        Optional<WorldEnterState> abandoned = WorldEnterState.read(dir);
        if (abandoned.isEmpty()) {
            return;
        }
        LOGGER.info("Chunksmith: a previous session left this world mid-pregen. Restoring the"
                + " settings it had borrowed.");
        restoreFrom(mcServer, abandoned.get());
        WorldEnterState.clear(dir);
    }

    private static void restoreFrom(MinecraftServer mcServer, WorldEnterState state) {
        freeze(mcServer, false);
        if (state == null) {
            return;
        }
        ServerLevel level = mcServer.overworld();
        // The player's own value, never a vanilla default -- somebody may have turned time
        // advancement off on purpose, and silently switching it back on is not ours to do.
        //[[[cog
        // import cog, compat
        // cog.outl("        " + compat.gamerule_time_set(mcver, "level", "state.timeAdvanceWasOn()", "mcServer"))
        //]]]
        level.getGameRules().set(GameRules.ADVANCE_TIME, state.timeAdvanceWasOn(), mcServer);
        //[[[end]]]
        if (ChunksmithProvider.isLoaded()) {
            Config config = ChunksmithProvider.get().getConfig();
            config.setThrottleTickBudgetMillis(state.tickBudgetMillis());
            config.setThrottlePlayerReserveMillis(state.playerReserveMillis());
            config.setThrottleTargetMspt(state.targetMspt());
        }
    }

    // ---------------------------------------------------------------- the world

    /**
     * Puts every player's time-since-rest back to what it was when we first saw them frozen (see {@link #restHeld}).
     * Server thread only. A player seen for the first time is recorded, not rewritten.
     */
    private static void holdRest(MinecraftServer mcServer) {
        try {
            var stat = Stats.CUSTOM.get(Stats.TIME_SINCE_REST);
            for (ServerPlayer player : mcServer.getPlayerList().getPlayers()) {
                int now = player.getStats().getValue(stat);
                Integer held = restHeld.putIfAbsent(player.getUUID(), now);
                if (held != null && held < now) {
                    player.getStats().setValue(player, stat, held);
                    restDrift = Math.max(restDrift, now - held);
                }
            }
        } catch (RuntimeException e) {
            LOGGER.debug("Chunksmith: could not hold the insomnia counter: {}", e.toString());
        }
    }

    private static void freeze(MinecraftServer mcServer, boolean frozen) {
        try {
            //[[[cog
            // import cog, compat
            // if not compat.hand_rolled_freeze(mcver):
            //     cog.outl("            mcServer.tickRateManager().setFrozen(frozen);")
            // else:
            //     cog.outl("            // This cell ships the hand-rolled freeze, so there is nothing to ask. The flag set")
            //     cog.outl("            // below IS the freeze on this version: ServerLevelFreezeMixin and")
            //     cog.outl("            // LevelEntityFreezeMixin read it through isFrozen() and hold the world")
            //     cog.outl("            // themselves. See compat.has_tick_rate_manager.")
            //]]]
            mcServer.tickRateManager().setFrozen(frozen);
            //[[[end]]]
            frozenByUs = frozen;
            WorldEnterFreeze.set(frozen);
        } catch (RuntimeException e) {
            // Never let the freeze be the reason a world will not load.
            LOGGER.warn("Chunksmith: could not set the tick freeze ({}); carrying on unfrozen.",
                    e.toString());
            frozenByUs = false;
            WorldEnterFreeze.set(false);
        }
    }

    /**
     * Stops time advancing, and puts the clock at dawn.
     *
     * <p>Set directly on the gamerule and the clock rather than through the
     * command interpreter, because that is permission-gated -- and this has to
     * work in a world created without cheats, which is most of them.
     */
    private static void stopTimeAdvancing(MinecraftServer mcServer, ServerLevel level) {
        //[[[cog
        // import cog, compat
        // cog.outl("        " + compat.gamerule_time_set(mcver, "level", "false", "mcServer"))
        //]]]
        level.getGameRules().set(GameRules.ADVANCE_TIME, false, mcServer);
        //[[[end]]]
        // 26 moved the day-time API onto a clock manager; before that ServerLevel owned it directly.
        // Present as setDayTime from 1.20.3 through 1.21.11, and gone at 26.
        //[[[cog
        // import cog, compat
        // if compat.has_world_clock(mcver):
        //     cog.outl("        Optional<Holder<WorldClock>> clock = level.dimensionType().defaultClock();")
        //     cog.outl("        clock.ifPresent(worldClock -> mcServer.clockManager().setTotalTicks(worldClock, 0L));")
        // else:
        //     cog.outl("        level.setDayTime(0L);")
        //]]]
        Optional<Holder<WorldClock>> clock = level.dimensionType().defaultClock();
        clock.ifPresent(worldClock -> mcServer.clockManager().setTotalTicks(worldClock, 0L));
        //[[[end]]]
    }

    /**
     * Gives the run the tick budget it can safely have while nobody is playing.
     *
     * <p><b>The write queue is deliberately left alone.</b> Raising
     * {@code throttleMaxQueuedWrites} was measured to make {@code save-all} block
     * past the 60-second watchdog and kill the server on shutdown. Write
     * backpressure is what protects the save path, and a save fires exactly when
     * the player presses the button.
     */
    private static void raiseThrottleForAnEmptyWorld(Config config) {
        config.setThrottleTickBudgetMillis(45L);
        config.setThrottlePlayerReserveMillis(0L);   // nobody is playing yet
        config.setThrottleTargetMspt(400.0);
    }

    // ---------------------------------------------------------------- the screen reads these

    public static boolean isActive() {
        return ACTIVE.get();
    }

    public static boolean isFrozen() {
        return frozenByUs;
    }

    public static boolean isCountingDown() {
        return COUNTDOWN.counting();
    }

    public static int countdownSeconds() {
        return COUNTDOWN.secondsLeft(System.currentTimeMillis());
    }

    public static long chunksTotal() {
        return chunksTotal;
    }

    /**
     * The line under the screen's title. The same sentence as ever for a one-dimension run; with several,
     * it names the one in progress and how far through the list the run is (#52).
     */
    public static String headline() {
        if (dimensionsTotal <= 1) {
            return "Pre-generating terrain so it is ready before you arrive.";
        }
        return "Pre-generating " + WorldEnterDimensions.displayName(worldKey) + " (" + (dimensionsDone + 1)
                + " of " + dimensionsTotal + ") so it is ready before you arrive.";
    }

    /** Records progress and returns chunks done, for the bar and the estimate. */
    public static long chunksDone() {
        return chunksDone;
    }

    /**
     * The bar's fraction, 0..1.
     *
     * <p>Prefers the task's OWN percentage over our chunk estimate. estimateChunks() is a circle-area
     * approximation of a square-ish chunk iteration, so it is not exact, and a bar that fills past
     * the end -- or stops short of it -- is a bug the player can see. The estimate is only the
     * fallback for the window before the first progress event arrives.
     */
    public static double fraction() {
        float reported = percentComplete;
        if (reported > 0.0f) {
            return Math.max(0.0, Math.min(1.0, reported / 100.0));
        }
        return PregenEta.fraction(chunksDone, chunksTotal);
    }

    public static String eta() {
        return ETA.describe(chunksDone, chunksTotal);
    }

    // ---------------------------------------------------------------- helpers

    /**
     * The configured centre as {@code [x, z]} blocks.
     *
     * <p>{@code spawn} goes through the platform {@code World} rather than touching
     * {@code ServerLevel} here, because {@code World.getSpawn()} is already generated per MC version
     * by the platform layer -- the same accessor {@code /cs spawn} uses. Reaching for the mojmap
     * method in this file would put a version-drifting symbol into a cog source for no gain.
     *
     * <p>If the world cannot be resolved -- which should not happen, the server has just started it
     * -- this falls back to origin and SAYS so. Silently pregenerating the wrong place is the bug
     * this whole change exists to fix.
     */
    private static double[] resolveCenter(MinecraftServer mcServer, Config config, String dimension) {
        // The configured centre is an overworld position. The Nether and the End are centred on their own
        // origin: the overworld spawn means nothing there, and a Nether coordinate is one eighth of the
        // overworld one, so reusing the number would pregenerate somewhere the player never goes (#52).
        if (!WorldEnterDimensions.OVERWORLD_ID.equals(dimension)) {
            return new double[] {0.0, 0.0};
        }
        WorldEnterCenter wanted = WorldEnterCenter.parse(config.getWorldEnterPregenCenter());
        if (wanted == null) {
            // The config getter already warned and canonicalised; this is belt and braces.
            return new double[] {0.0, 0.0};
        }
        if (!wanted.followsSpawn()) {
            return new double[] {wanted.x(), wanted.z()};
        }
        if (wanted.isAuto()) {
            // A world that already finished a world-enter run keeps that run's centre, so the default
            // moving from origin to spawn at 4.5.0 cannot send a finished world back behind the freeze
            // screen. Every other world -- new, or never finished -- is centred where the player spawns.
            Optional<WorldEnterDone> done = WorldEnterDone.read(worldDir(mcServer), dimension);
            if (done.isPresent() && dimension.equals(done.get().dimension())) {
                return new double[] {done.get().centerX(), done.get().centerZ()};
            }
        }
        Optional<World> world = ChunksmithProvider.get().getServer().getWorld(dimension);
        if (world.isEmpty()) {
            LOGGER.warn("Chunksmith: worldEnterPregenCenter is 'spawn' but {} could not be resolved,"
                    + " so the pregen is centred on 0, 0 instead.", dimension);
            return new double[] {0.0, 0.0};
        }
        Location spawn = world.get().getSpawn();
        return new double[] {spawn.getX(), spawn.getZ()};
    }

    /**
     * The world's id as Chunksmith's task map keys it.
     *
     * <p>Cog-gated rather than hardcoded: {@code ResourceKey.location()} became
     * {@code identifier()} at the 1.21.11 rename. 26.x only needs the new name
     * today, but writing it this way is what makes backporting this feature to
     * the pre-26 cells a gate change rather than a code change.
     */
    private static String dimensionId(ServerLevel level) {
        //[[[cog
        // import cog, compat
        // cog.outl("return level.dimension().%s().toString();" % compat.dimension_identifier_call(mcver))
        //]]]
        //[[[end]]]
    }

    private static Path worldDir(MinecraftServer mcServer) {
        return mcServer.getWorldPath(LevelResource.ROOT);
    }
}

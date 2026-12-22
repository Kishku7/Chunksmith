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

package com.kishku7.chunksmith.platform;

import java.nio.file.Path;

public interface Config {

    /**
     * Default chunks in flight, for EVERY platform that implements this interface.
     *
     * <p>It lives here because it did not, and the cost was silent. {@code GsonConfig} scaled its
     * default by core count while {@code BukkitConfig} returned a flat hard-coded 50, so a Paper
     * server never saw any of it -- and 50 is the width measured at 16.9 cps against 29.8 at 200 on
     * the same two cores. One setting, two registries, and only one of them was ever maintained.
     *
     * <p>The number is the measured knee. See {@link #getDispatchMaxConcurrent()} and the
     * measurements recorded on the default in GsonConfig.
     */
    long DISPATCH_MAX_CONCURRENT_DEFAULT = 200L;

    /**
     * Default LOD index budget in megabytes, for every platform.
     *
     * <p>Here for the same reason: it existed as two private constants of the same name holding the
     * same value in two files, which is a drift waiting to happen rather than a shared default.
     * mod_support #23 pinned this number precisely so upgrading would not change what an untouched
     * server serves; that guarantee is worth exactly as much as its weakest copy.
     */
    long LOD_INDEX_BUDGET_MB_DEFAULT = 2048L;

    Path getDirectory();

    int getVersion();

    String getLanguage();

    boolean getContinueOnRestart();

    boolean isForceLoadExistingChunks();

    boolean isSilent();

    void setSilent(boolean silent);

    int getUpdateInterval();

    void setUpdateInterval(int updateInterval);

    boolean isIoThrottleEnabled();

    /** Returns the target tick time (ms/tick) the throttle steers toward. Concurrency falls above it, rises below. */
    double getThrottleTargetMspt();

    /**
     * Returns the absolute per-chunk latency backstop (ms). One slow chunk
     * load backs off regardless of tick health. Catches a pure I/O stall,
     * and is the only signal on platforms that cannot report tick time.
     */
    long getThrottleMaxChunkMillis();

    /**
     * Max chunk writes queued to disk before dispatch stops until the
     * backlog drains (hysteresis, resuming at half). Bounds the
     * deferred-write backlog so generation cannot outrun disk throughput. 0
     * disables.
     */
    long getThrottleMaxQueuedWrites();

    /**
     * Max chunks one run may add to the server's resident set before
     * dispatch stops (hysteresis: resumes at half). 0 disables. Delta, not
     * absolute: 3.5.0 gated on the absolute number and tripped on servers
     * whose ordinary resident set was already near the cap: the gate closed
     * on somebody else's chunks and never opened. Set it above the largest
     * sweep frontier a run needs (roughly 16x the selection radius in
     * chunks, plus {@link #getPregenSettleMaxHeld()}) and below what the
     * heap can hold. See {@code ChunkResidency}.
     */
    long getThrottleMaxAddedChunks();

    /**
     * Returns the heap usage, as a percentage of {@code -Xmx}, at which
     * generation stops dispatching until the heap drains. 0 disables. Every
     * other bound counts a proxy, and a chunk is worth wildly different
     * amounts of heap depending on the entities and block entities that came
     * with it, so this is the backstop the chunk counters could not be.
     * Confirmed over several consecutive samples so ordinary uncollected
     * garbage cannot trip it, and resumed only once there is real headroom
     * again.
     */
    long getThrottleMaxHeapPercent();

    /**
     * How many extra milliseconds per tick a pre-gen may add to what the
     * server already costs. 0 falls back to steering on {@link
     * #getThrottleTargetMspt()} alone.
     *
     * <p>An absolute target cannot work on a busy server: one whose idle
     * tick cost already sits at the configured target never shows the
     * governor a healthy tick, so dispatch pins at its floor for ever and
     * the run crawls while costing almost nothing. {@code TickBudget} has
     * the live measurement. The effective target is therefore {@code
     * max(throttleTargetMspt, baseline + this)}, the baseline being the tick
     * cost with nothing in flight.
     */
    long getThrottleTickBudgetMillis();

    /**
     * Returns the tick time reserved for each online player, out of
     * Chunksmith's own allowance. A rising baseline already stops Chunksmith
     * making things worse but gives the player nothing back; this yields, so
     * an empty server gets the full allowance and a populated one is
     * actively given room.
     */
    long getThrottlePlayerReserveMillis();

    /**
     * Absolute tick cost the run will never steer past, whatever the
     * measured baseline says. 0 disables. Every other bound here is
     * relative, so without this one the target can wander to a figure at
     * which nothing else objects: the heap gate sits under its threshold and
     * auto-pause compares against this very target. {@code
     * TickBudget#effectiveTarget} has the measurement. Past this figure the
     * server is not playable whoever is to blame, so the run yields.
     */
    long getThrottleCeilingMillis();

    /**
     * Pause a run when the server cannot sustain it, and resume it when the
     * server recovers. On by default. A gated pre-gen on an overloaded
     * server does not stop, it stutters, measured at 60 chunks in two
     * minutes, which looks exactly like a hang. {@code AutoPause} records
     * the decision.
     */
    boolean isAutoPauseEnabled();

    /**
     * How long the server must stay in a state (bad, then good) before
     * auto-pause acts. Both directions. Pausing on the first bad second
     * would stop a run for a passing autosave, and resuming on the first
     * good second would restart it into the same wall.
     */
    int getAutoPauseGraceSeconds();

    /**
     * Returns whether ChunkSmith emits LOD data for the chunks it generates,
     * a tristate, not a boolean. The default is {@link LodMode#AUTO}, on
     * when an LOD renderer (Distant Horizons, voxy, or a voxy fork) is
     * present in the JVM, and always on a dedicated server, which exists to
     * serve the store to connecting Chunksmith clients. An explicit {@code true}
     * or {@code false} is an operator decision and is NEVER overridden. The
     * resolution lives in {@code LodSupport}, which has the loader's
     * mod-loaded check and the running server.
     */
    LodMode getLodMode();

    /**
     * Returns the max items queued in the LOD sink before the throttle backs
     * off dispatch. 0 disables. Voxy's ingest queue is unbounded and its
     * ingest call never reports saturation, so without this governor a fast
     * pregen can outrun LOD ingestion and drive the heap into an OOM.
     */
    long getThrottleMaxLodQueue();

    /**
     * Returns the LOD-sink backlog the generator waits DOWN to once
     * {@link #getThrottleMaxLodQueue()} has been exceeded, or 0 to keep the
     * old governor-only behaviour.
     *
     * <p>The governor alone never stops: it drops dispatch by one at a time
     * and never below one, so both workloads grind on together forever. On a
     * machine with spare cores that is the right trade. On two cores it is
     * the contention a reporter measured as "the pregeneration pauses pretty
     * often" (mod_support #20). Above zero, the generator instead stops dead
     * and lets the renderer drain -- the pattern the store-replay path has
     * always used -- which finishes sooner on a starved box and wastes cores
     * on a wide one. Hence a setting, not a behaviour change.
     */
    long getThrottleLodDrainTo();

    /**
     * How many chunk requests Chunksmith keeps in flight at once, the
     * pipeline's width, and on a healthy server what actually sets the rate.
     * A chunk request spends almost all of its life waiting, because vanilla
     * walks it up through its generation statuses roughly a hop per tick, so
     * per-chunk latency runs over a second even when nothing is busy.
     * Measured on a dedicated server at 40 percent CPU across 8 cores, with
     * the server thread spending 0.2ms of a 25ms allowance on us, dispatch
     * was pinned at its cap for the whole run while every other governor
     * read "idle". Costs memory roughly linearly, which the heap and
     * residency gates are there to catch. Previously reachable only via the
     * {@code chunksmith.maxWorkingCount} system property, still honoured as
     * this key's default so existing launch scripts keep working.
     */
    long getDispatchMaxConcurrent();

    /**
     * Keep a generated chunk loaded until its neighbours exist, so other
     * mods can act on it. On by default; turn it off for a pure terrain
     * pregen, since holding the sweep frontier costs memory and a little
     * throughput and buys nothing if nothing is listening. See {@code
     * ChunkSettleWindow}.
     */
    boolean isPregenSettleEnabled();

    /**
     * Extra ticks to keep a chunk after its neighbourhood is complete, so a
     * mod that acts a tick or two after the chunk appears still finds it.
     * Only meaningful when {@link #isPregenSettleEnabled()}.
     */
    long getPregenSettleDelayTicks();

    /**
     * Window radius, in chunks, for the settle sweep. Sized to the biggest
     * footprint another mod might want to build: a Millenaire village wants
     * 90 blocks, which is six chunks, so seven gives it room. Larger costs
     * more memory and disk reads per stop; smaller silently stops helping
     * the bigger structures.
     */
    int getPregenSettleRadius();

    /**
     * Hard ceiling on how many chunks the settle window may hold open at once. 0 means unbounded.
     *
     * <p><b>Read this as a memory setting.</b> A held chunk keeps a
     * FULL-level ticket and vanilla propagates that level outward ring by
     * ring, so one held ticket keeps roughly a neighbourhood, measured at
     * about 25 resident chunks per held ticket during a pre-gen. A cap of
     * 8192 is not "8192 chunks", it is closer to two hundred thousand. The
     * frontier is self-bounding only while every held chunk eventually gets
     * all nine neighbours; chunks beside skipped ground never do, so a
     * resumed world strands them, and past this cap the oldest held chunk is
     * released early -- age being the evidence its neighbourhood is not
     * coming.
     */
    long getPregenSettleMaxHeld();

    /** Turns the settle window on or off, and persists it, since a run may outlive several restarts. */
    void setPregenSettleEnabled(boolean enabled);

    /** Sets the post-neighbourhood delay in ticks and persists it, clamped to the range the getter enforces. */
    void setPregenSettleDelayTicks(long ticks);

    /** Sets the settle sweep radius in chunks and persists it. Clamped like the other settle setters. */
    void setPregenSettleRadius(int radius);

    /** Sets the settle frontier cap and persists it. Clamped like the other settle setters. */
    void setPregenSettleMaxHeld(long maxHeld);

    /**
     * Returns whether this platform can honour the settle settings at all.
     * False on Bukkit, which does not manage chunk tickets itself. There is
     * nothing to hold open, so the setting would be a lie rather than a
     * no-op, and the command reports that instead of pretending to have set
     * something.
     */
    default boolean isPregenSettleSupported() {
        return true;
    }

    /**
     * Whether ChunkSmith registers as Distant Horizons' world-generator
     * override, serving DH from the CSLOD store. Opt-in, default false:
     * overriding DH's generator means DH stops generating for itself, so
     * pregenerated area appears instantly and everything else returns no
     * data.
     */
    boolean isLodDhOverrideEnabled();

    /**
     * Whether chunks that players explore are added to the CSLOD store, so the LOD covers where people
     * have been and not only what a pregen made. On by default (4.6.0), single player included,
     * so every setup behaves the same.
     * <p>A chunk is taken once, the first time it is saved fully generated, and only if the store does not
     * already hold it; a pregen's chunks are never taken twice. It rides the same pipeline as a pregen,
     * so connected players get it through the growth push and joiners through the usual index.
     */
    boolean isLodFromExploredChunksEnabled();

    /**
     * Dimensions no LOD is built for ({@code lodExcludedDimensions}): a comma-separated list of ids, or
     * {@code none}. LOD already stored for such a dimension is kept and still served.
     */
    String getLodExcludedDimensions();

    /** Whether no LOD is to be built for this dimension id, such as {@code minecraft:the_nether}. */
    default boolean isLodExcluded(String dimensionId) {
        return com.kishku7.chunksmith.lod.LodDimensions.excludes(getLodExcludedDimensions(), dimensionId);
    }

    /**
     * Whether, once a client has everything within its own render radius, the server keeps sending it the
     * LOD beyond that radius, a ring at a time, until it holds what the server has (4.7.0, mod_support
     * #45). On by default. What the player needs now is always served first, exactly as before; this only
     * adds the rest, one step per sync poll, and only while the client is idle. Off restores the old
     * behaviour: a client receives only the area its renderer is set to draw around where it stands.
     */
    boolean isLodBackgroundSendEnabled();

    /**
     * Returns the TCP port the LOD backchannel binds, or 0 to derive it from the game port.
     *
     * <p>0 means {@code gamePort + 1}, right on a machine you control and
     * wrong on a managed host, which hands out a fixed set of ports and will
     * not give you the one adjacent to your game port; before this key those
     * servers could not use the backchannel at all (mod_support #19). An
     * explicit port is never second-guessed. Changing it does not require a
     * restart and clients need no matching setting, since the port is
     * advertised to each client on connect.
     */
    int getLodBackchannelPort();

    /**
     * Returns the ceiling, in megabytes, on how much LOD one index answer may
     * offer a client. Defaults to 2048; 0 means no ceiling.
     *
     * <p>Until 3.16.0 this exact number was a compile-time constant, and that
     * was the bug (mod_support #23): not the value, but that an operator could
     * neither raise it nor see why their players were missing terrain. It does
     * not scale with the radius a client asks for, so it binds at the same
     * distance on every answer, and a standing player never receives the far
     * half of what they asked to draw.
     *
     * <p>The default is unchanged at 2048 deliberately, so upgrading changes no
     * server's behaviour. What changed is that it is now a key, and that the log
     * says which cap bound and whether travelling will help. Roughly: a Distant
     * Horizons radius of 4096 needs about 1.5 GB and fits; a radius of 8192
     * needs about 4 GB and does not. A server that wants to serve large radii
     * should raise this or set it to 0.
     */
    long getLodIndexBudgetMb();

    /**
     * Returns the address the LOD backchannel binds, or empty to follow the game.
     *
     * <p>Empty means "whatever the game bound", which is right on a machine you
     * control and wrong behind a proxy: a host that sets {@code server-ip} to
     * 127.0.0.1 gets a backchannel on loopback that no player can reach, and the
     * startup line says {@code listening on /127.0.0.1:25566} while everyone
     * silently falls back to the in-band channel (mod_support #24). Set
     * {@code 0.0.0.0} to listen on every interface regardless of what the game
     * did. This is where the socket LISTENS; it is not what clients are told to
     * connect to -- see {@link #getLodBackchannelHost()}.
     */
    String getLodBackchannelBindAddress();

    /**
     * Returns the host clients are told to fetch LOD from, or empty to let each
     * client use the address it already connected to.
     *
     * <p>Empty is right almost always, and the client's own connection address
     * is a better answer than anything the server can guess: it is the address
     * that demonstrably reaches this server from where that player is sitting.
     * It is wrong in exactly one shape, which is the shape that raised this --
     * the backchannel reachable at a different address from the game port
     * (a proxy in front, a host that maps extra ports onto another IP). Binding
     * to {@code 0.0.0.0} does not solve that on its own: the socket then listens
     * everywhere and the client still has to be told where to look.
     */
    String getLodBackchannelHost();

    /**
     * Returns true when a single-player world should pre-generate itself on
     * entry, before handing the player control.
     *
     * <p>On by default. Entering a fresh world freezes it, pregenerates out to
     * {@link #getWorldEnterPregenRadius()} behind a progress screen, and then
     * lets the player in -- or lets them in immediately if they press the
     * button, with generation continuing behind them (mod_support #20).
     *
     * <p>Single-player only, and only with a full game client: a dedicated
     * server has no world-enter moment and nobody to show a screen to. The
     * Bukkit plugin reports this as off for the same reason.
     *
     * <p>It is worth being honest about what this is for. Freezing does NOT make
     * generation faster -- measured at roughly 60-70% of normal throughput,
     * because the tick that drives chunk promotion is the same tick being
     * frozen. The value is that the work happens before you play instead of
     * stuttering underneath you.
     */
    boolean isWorldEnterPregenEnabled();

    /**
     * Returns true where the world-enter pregen can run at all -- a game client
     * with an integrated server. False on a dedicated server and on Bukkit,
     * where `/cs set worldEnterPregen` is hidden rather than accepting a value
     * it would then ignore.
     */
    boolean isWorldEnterPregenSupported();

    /**
     * Returns how far out, in blocks, the world-enter pregen reaches.
     *
     * <p>Defaults to 4096 -- 256 chunks -- because that is what Distant Horizons
     * and voxy will draw without being reconfigured. A shorter pregen would
     * leave the renderers able to see further than the world has been built.
     *
     * <p>It is a large default on purpose and it is not quick: 4096 is about
     * 205,000 chunks. It resumes across sessions rather than demanding one
     * sitting, and the player can enter at any time.
     */
    long getWorldEnterPregenRadius();

    /**
     * The LOD horizon for the world-enter pregen, in blocks (mod_support #39). 0, the default, is off. Past
     * it, chunks are generated only for their LOD and never saved. Where a horizon cannot run (no LOD for
     * this world, or a chunk system that saves past our vetoes) the world-enter pregen simply runs without
     * one and says so in the log.
     */
    long getWorldEnterLodHorizon();

    /**
     * Where the world-enter pregen is centred: {@code auto} (default from 4.5.0: spawn, or the centre a
     * finished run used), {@code origin}, {@code spawn}, or {@code x,z}.
     *
     * <p>Returned as the raw spec rather than as coordinates, because {@code spawn} cannot be
     * resolved here -- it is a property of the world, read when the pregen starts. Parse it with
     * {@code WorldEnterCenter.parse}. An implementation that cannot offer the feature at all should
     * return {@code origin}; that is what it would have done.
     */
    String getWorldEnterPregenCenter();

    /**
     * The shape the world-enter pregen covers (4.8.0, mod_support #51): one of {@code circle} (the default),
     * {@code square}, {@code diamond}, {@code hexagon}, {@code pentagon}, {@code triangle} or {@code star}.
     * The radius is the distance from the centre to the farthest point. An implementation that cannot offer
     * the feature returns {@code circle}.
     */
    String getWorldEnterPregenShape();

    /**
     * Which dimensions the world-enter pregen covers (4.8.0, mod_support #52), as a spec for
     * {@code WorldEnterDimensions.parse}: {@code overworld} (the default), or a comma-separated mix of
     * {@code overworld}, {@code nether} and {@code end}, or {@code all}. They run one after another.
     */
    String getWorldEnterPregenDimensions();

    void setLanguage(String language);

    void setContinueOnRestart(boolean continueOnRestart);

    void setForceLoadExistingChunks(boolean forceLoadExistingChunks);

    void setIoThrottleEnabled(boolean enabled);

    void setThrottleTargetMspt(double mspt);

    void setThrottleMaxChunkMillis(long millis);

    void setThrottleMaxQueuedWrites(long writes);

    void setThrottleMaxAddedChunks(long chunks);

    void setThrottleMaxHeapPercent(long percent);

    void setThrottleTickBudgetMillis(long millis);

    void setThrottlePlayerReserveMillis(long millis);

    void setThrottleCeilingMillis(long millis);

    void setAutoPauseEnabled(boolean enabled);

    void setAutoPauseGraceSeconds(int seconds);

    void setThrottleMaxLodQueue(long items);

    void setThrottleLodDrainTo(long items);

    void setDispatchMaxConcurrent(long chunks);

    void setLodMode(LodMode mode);

    void setLodDhOverrideEnabled(boolean enabled);

    void setLodFromExploredChunksEnabled(boolean enabled);

    void setLodExcludedDimensions(String spec);

    void setLodBackgroundSendEnabled(boolean enabled);

    /**
     * Sets the backchannel port and persists it; 0 restores the derived
     * {@code gamePort + 1}. Persisting is the point, because a port
     * re-applied after every restart would not solve the problem this key
     * exists for.
     */
    void setLodBackchannelPort(int port);

    /**
     * Sets the index byte budget in megabytes and persists it; 0 removes the
     * ceiling. Takes effect on the next index a client asks for, so there is
     * nothing to restart and nothing to rebind.
     */
    void setLodIndexBudgetMb(long megabytes);

    /**
     * Sets the bind address and persists it; empty restores "follow the game".
     * Rebinds live, the same way the port does, so an operator whose IP has
     * moved does not have to restart to follow it.
     */
    void setLodBackchannelBindAddress(String address);

    /**
     * Sets the advertised host and persists it; empty restores "whatever the
     * client connected to". Re-advertised to every connected client immediately,
     * because a host that only reached clients on their next join would leave
     * everybody currently playing pointed at the old one.
     */
    void setLodBackchannelHost(String host);

    /** Turns the world-enter pregen on or off and persists it. */
    void setWorldEnterPregenEnabled(boolean enabled);

    /**
     * Whether the world-enter pregen builds Chunksmith's LOD data while the world is frozen:
     * AUTO (default) builds it when Distant Horizons or Voxy is installed, ON and OFF are fixed.
     * See {@code util.WorldEnterLod} for the measurement behind AUTO (mod_support #37). Only ever
     * switches LOD building OFF for that run; it cannot turn on what {@link #getLodMode()} has off.
     */
    default LodMode getWorldEnterLodMode() {
        return LodMode.AUTO;
    }

    /** Sets {@link #getWorldEnterLodMode()} and persists it. */
    default void setWorldEnterLodMode(LodMode mode) {
    }

    /** Sets how far the world-enter pregen reaches, in blocks, and persists it. */
    void setWorldEnterPregenRadius(long blocks);

    /** Sets the world-enter LOD horizon in blocks (0 = off) and persists it. */
    void setWorldEnterLodHorizon(long blocks);

    /** Sets the world-enter pregen centre from a spec. See {@link #getWorldEnterPregenCenter()}. */
    void setWorldEnterPregenCenter(String spec);

    /** Sets the world-enter pregen shape. See {@link #getWorldEnterPregenShape()}. */
    void setWorldEnterPregenShape(String shape);

    /** Sets the world-enter pregen dimensions. See {@link #getWorldEnterPregenDimensions()}. */
    void setWorldEnterPregenDimensions(String spec);

    /**
     * Whether a dedicated server carrying an LOD renderer logs the startup error about it (mod_support #62).
     * On by default; an operator who runs one on purpose can turn it off.
     */
    default boolean isServerRendererWarningEnabled() {
        return true;
    }

    /** Sets {@link #isServerRendererWarningEnabled()} and persists it. */
    default void setServerRendererWarningEnabled(boolean enabled) {
    }

    /** False where that error is never logged (Bukkit), so the setting is not offered there. */
    default boolean isServerRendererWarningSupported() {
        return false;
    }

    void reload();
}

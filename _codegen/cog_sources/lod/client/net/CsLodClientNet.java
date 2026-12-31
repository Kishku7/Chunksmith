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

package com.kishku7.chunksmith.lod.client.net;

import com.kishku7.chunksmith.lod.client.CsLodCache;
import com.kishku7.chunksmith.lod.client.CsLodClientConfig;
import com.kishku7.chunksmith.lod.client.CsLodClientSettings;
import com.kishku7.chunksmith.lod.client.CsLodManifest;
import com.kishku7.chunksmith.lod.client.CsLodDimension;
import com.kishku7.chunksmith.lod.client.CsLodDownloader;
import com.kishku7.chunksmith.lod.client.CsLodStore;
import com.kishku7.chunksmith.lod.CsLodStoreGeneration;
import com.kishku7.chunksmith.lod.xaero.XaeroTarget;
import com.kishku7.chunksmith.lod.client.Renderers;
import com.kishku7.chunksmith.lod.net.CsLodMessages;
import com.kishku7.chunksmith.lod.net.CsLodProtocol;
import com.kishku7.chunksmith.lod.net.CsLodRetry;
import com.kishku7.chunksmith.lod.net.CsLodSummary;
import com.kishku7.chunksmith.lod.client.ClientPlatform;
import java.util.Comparator;
import com.kishku7.chunksmith.lod.client.CsLodDiskBudget;
import com.kishku7.chunksmith.lod.LiveFeedLedger;
import com.kishku7.chunksmith.lod.LodSinks;
import com.kishku7.chunksmith.lod.LodSupport;
import net.minecraft.server.MinecraftServer;
import com.kishku7.chunksmith.lod.CsLodWorldId;
import com.kishku7.chunksmith.lod.legacy.CsLodLegacySettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.kishku7.chunksmith.lod.client.render.DhTarget;
import com.kishku7.chunksmith.lod.client.render.LodInjector;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.HashMap;

/**
 * Client side of the Chunksmith LOD protocol.
 *
 * <p>The client drives the exchange: on join it says hello, announcing which renderers it has and the
 * radius its renderer draws (the server follows that number); the server answers with store availability,
 * the backchannel port and a token; the client asks for the region index, diffs it against the local
 * store, fetches only what it lacks, hands it to the renderer, and keeps doing so as the player travels
 * ({@link #travelTick}).
 *
 * <p>An empty store at join is not the end of the session. The old client asked once, was told
 * "nothing here" and stood down for good, which broke the ordinary case: an operator starting an
 * hours-long pregen with players already connected. We keep asking on a backed-off clock
 * ({@link CsLodRetry}), and a Chunksmith server re-sends its hello the moment its store becomes
 * servable. No relog either way.
 *
 * <p>Loader-blind: channel registration, sends, join/disconnect/tick and the game directory all go through
 * {@link com.kishku7.chunksmith.lod.client.ClientPlatform}, one source for Fabric and NeoForge. Every
 * fetch goes over the HTTP backchannel if the server advertised a port; in-band is for when there is no
 * port, or when the advertised one turns out to be unreachable (firewalled), which we discover by trying
 * it and getting nothing back.
 */
public final class CsLodClientNet {

    private static final Logger LOGGER = LoggerFactory.getLogger("Chunksmith");

    /**
     * How far the player must travel before we ask what is now in range. Half a region: the server
     * indexes by region (512 blocks), so a shorter trigger cannot bring anything new into range, and a
     * much longer one lets the player outrun their own horizon.
     */
    private static final double REFRESH_MOVE_BLOCKS = 256.0;

    /** Never re-ask faster than this, however fast the player is moving (elytra, /tp, boats on ice). */
    private static final long MIN_REFRESH_MILLIS = 5_000L;

    /**
     * Re-handshake before the backchannel token can go stale. A token lives ten minutes, a session lives
     * hours: a travel refresh an hour on would present an expired one, 403 on every fetch, and drop
     * silently to the in-band fallback for the rest of the session. Three quarters of the lifetime, so it
     * is always replaced well before it dies.
     */
    private static final long TOKEN_REFRESH_MILLIS = CsLodProtocol.TOKEN_TTL_MILLIS / 4L * 3L;

    private static volatile CsLodDownloader downloader;
    private static volatile String token = "";
    private static volatile long tokenIssuedMillis;
    private static volatile int backchannelPort;
    /** What the server advertised, kept so a port we stopped using can be tried again at the next sync. */
    private static volatile int advertisedBackchannelPort;
    private static volatile String host = "";

    /**
     * Singleplayer only: the dimensions the world's store already had LOD for when this session's first
     * answer arrived. Null until then. Only these can hold anything voxy has not been fed directly.
     */
    private static volatile List<String> spPreexisting;

    /** Singleplayer only: dimensions whose one catch-up fetch this session has already been started. */
    private static final Set<String> SP_CAUGHT_UP = ConcurrentHashMap.newKeySet();

    private static volatile boolean spStoodDownTold;

    /**
     * What the server told us to fetch from, or empty when it named nothing. Kept apart from {@link
     * #host} rather than overwriting it, so a server that stops naming a host on a later hello falls
     * back to the connect address instead of keeping a stale override forever.
     */
    private static volatile String advertisedHost = "";

    /**
     * The server's id for the world we are pulling, or empty from a 3.x server. This is what the store
     * is keyed on; the address is only the fallback. See {@link #storeRoot()}.
     */
    private static volatile String worldId = "";

    /**
     * Regions the disk ceiling made us skip, per dimension, as the server last advertised them
     * (mod_support #30).
     *
     * <p>Held as ENTRIES rather than bare coordinates, and rebuilt from every index, so each one
     * carries the token the server currently claims for it. That is what lets {@link #summary} fold
     * them back out of the server's aggregate exactly; a stale token would put the two sides
     * permanently out of step, which is the failure mode the whole design is avoiding.
     */
    private static final Map<String, List<CsLodMessages.RegionEntry>> DECLINED = new HashMap<>();

    /**
     * Whether this connection has already told the player that the protocols disagree. Per
     * CONNECTION, not per session: reset() clears it on disconnect, so moving to a server that is
     * still on Chunksmith 3 says so again, but a re-hello on the same server does not repeat it.
     */
    private static boolean mismatchTold = false;

    /**
     * The dimension we are currently pulling for. always the one the player is actually in. This field held
     * {@code hello.dimensions().get(0)} in 3.1.0-beta-2 and never changed again, which is the failure
     * {@code CsLodDimension} documents. Now re-derived from the level ({@link #dimensionTick}); a dimension
     * change clears it and re-arms the exchange. Empty means "not pulling for anything".
     */
    private static volatile String activeDimension = "";

    /**
     * The dimension the player was in when we last looked. A difference from the level is the dimension
     * change; no reliable cross-loader, cross-version dimension-change event exists, and the level is
     * truth.
     */
    private static volatile String playerDimension = "";

    /** What the server told us it can serve. Re-read on every hello, so a later pregen shows up here. */
    private static volatile List<String> serverDimensions = List.of();

    /** The server answered and had nothing to give us -- yet. The state the old client could not leave. */
    private static volatile boolean awaitingStore;

    /** How long to wait before asking an empty-store server again. Backs off; reset on disconnect. */
    private static final CsLodRetry RETRY = new CsLodRetry();

    /**
     * What we told the server we can draw, cached from the first hello and re-used by every later one.
     * Not just an optimization: {@code Renderers.configuredRadiusBlocks()} reaches into voxy's config,
     * and the join handshake is the only place it is safe to do that (see {@link #hello}). A retry must
     * not go back and ask voxy again.
     */
    private static volatile boolean capsVoxy;
    private static volatile boolean capsDh;
    /** Xaero's World Map is installed and we are on a server: the far map is filled from the LOD store (5.0). */
    private static volatile boolean capsMap;
    private static volatile int capsRadius;

    /** One fetch at a time. A travel refresh must never race the join fetch, or itself. */
    private static final AtomicBoolean busy = new AtomicBoolean();

    /**
     * How long to wait for an answer to our hello before saying, once, that none came. See
     * {@link #silenceTick} for why the causes of silence are indistinguishable on the wire.
     */
    private static final long HELLO_TIMEOUT_MILLIS = 10_000L;

    /**
     * The entries of the last index the server gave us, the set the sync poll folds over (see
     * {@link #summary}). Deliberately the server's answer rather than a listing of our own store: the
     * server excludes regions its pregen is still writing, so folding our own directory would disagree on
     * every poll and pull a full index every interval for the entire length of a pregen.
     */
    private static volatile List<CsLodMessages.RegionEntry> lastIndex = List.of();

    /** When we last asked "has anything changed?". Reset by a real index; there is no point asking twice. */
    private static volatile long lastSyncMillis;

    /** When we said hello, and whether anything ever came back. For the one-shot silence notice. */
    private static volatile long helloSentMillis;
    private static volatile boolean helloAnswered;
    private static volatile boolean silenceReported;

    private static volatile double lastIndexX;
    private static volatile double lastIndexZ;
    private static volatile long lastIndexMillis;

    /** In-band fallback state: where the slices are being assembled, and for which dimension. */
    private static volatile Path inBandRoot;
    private static volatile String inBandDimension = "";
    private static volatile List<CsLodMessages.RegionEntry> inBandRegions = List.of();
    private static volatile CsLodManifest inBandManifest;
    private static final Map<String, ByteArrayOutputStream> PARTIAL = new HashMap<>();

    /**
     * An in-band request that has had no answer in this long is given up. A Bukkit/Paper server has no
     * in-band sender and drops the request without a word, and nothing else ever released the busy latch:
     * the client then never synced again for the rest of the session, so it never tried the backchannel
     * again either, even once that came back (mod_support #48). A mod server answers with its first slice
     * within a tick or two of the request, and with S2C_DONE when there is nothing to send.
     */
    static final long IN_BAND_STALL_MILLIS = 60_000L;
    private static volatile boolean inBandPending;
    private static volatile long inBandProgressMillis;
    private static boolean inBandStallTold;

    private CsLodClientNet() {
    }

    public static void register() {
        ClientPlatform.registerClientNetworking(CsLodClientNet::handle);
        ClientPlatform.onJoin(CsLodClientNet::hello);
        ClientPlatform.onDisconnect(CsLodClientNet::reset);
        ClientPlatform.onClientTick(CsLodClientNet::travelTick);
    }

    /**
     * Asks again for what is in range, as the player travels. The server filters its index by the radius we
     * announced, measured from wherever the player is standing, so the same request sent from somewhere else
     * comes back with a different answer. The index is a few hundred bytes and the diff means we ask only for
     * what is genuinely new; standing still costs nothing.
     */
    private static void travelTick() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        if (feedsMap()) {
            com.kishku7.chunksmith.lod.xaero.XaeroPrewarm.tick(player.getX(), player.getZ());
        }
        // Are we still in the dimension we think we are? Checked before anything else, and even while a
        // fetch is in flight. A fetch for the dimension the player has just left is what must be stopped.
        if (dimensionTick()) {
            return;
        }
        inBandStallTick();
        if (busy.get()) {
            return;
        }
        if (activeDimension.isEmpty()) {
            // Nothing to refresh yet, but if the server told us its store was empty (or had nothing for
            // the dimension we are in), keep asking; that may not be true any more.
            retryTick();
            silenceTick();
            return;
        }

        // The sync poll runs on its own clock, deliberately above every movement test below. Those only
        // fire once the player has travelled half a region, and a player who joins, walks to their base and
        // stays there used to get nothing more for the whole session. So we ask for two numbers (22 bytes
        // out, 34 back), never an index: an index every few minutes from every client rebuilds the memory bug.
        if (singleplayerLiveFeed()) {
            // Nothing to sync and nowhere to travel to that voxy is not already being fed. See serverHello.
            tellStoodDown();
            return;
        }
        syncTick();

        long now = System.currentTimeMillis();
        if (now - lastIndexMillis < MIN_REFRESH_MILLIS) {
            return;
        }
        double dx = player.getX() - lastIndexX;
        double dz = player.getZ() - lastIndexZ;
        if (dx * dx + dz * dz < REFRESH_MOVE_BLOCKS * REFRESH_MOVE_BLOCKS) {
            return;
        }
        // A refresh is due. If the token is getting old, renew it first and let the server's answer drive
        // this refresh. Stamp the clock before we send, or we re-send on every tick until the answer lands.
        if (backchannelPort != 0 && !token.isEmpty() && now - tokenIssuedMillis >= TOKEN_REFRESH_MILLIS) {
            lastIndexMillis = now;
            lastIndexX = player.getX();
            lastIndexZ = player.getZ();
            LOGGER.debug("Chunksmith: renewing the backchannel token before this travel refresh");
            sendHello(false);
            return;
        }
        requestIndex(activeDimension);
    }

    /**
     * Checks whether the player just changed dimension, and re-arms the whole exchange for the level they are
     * now in.
     *
     * @return true if the dimension changed (the caller must do nothing else this tick)
     */
    private static boolean dimensionTick() {
        String now = CsLodDimension.current();
        if (now.isEmpty()) {
            // Mid-change: the old level is gone and the new one is not up. Wait for the next tick.
            return false;
        }
        if (now.equals(playerDimension)) {
            return false;
        }

        String from = playerDimension;
        playerDimension = now;

        // Whatever we were pulling was for the level the player has just left: an index or download that
        // lands now describes somewhere they no longer are, and the injector will refuse it. Cancel the
        // in-flight fetch so we are not holding the busy latch against the dimension we are about to ask for.
        activeDimension = "";
        inBandPending = false;
        inBandRoot = null;
        inBandDimension = "";
        inBandRegions = List.of();
        inBandManifest = null;
        // The last index described the dimension the player has left. Folding a sync answer against it
        // would compare the Nether's summary with the overworld's regions.
        lastIndex = List.of();
        lastSyncMillis = 0L;
        PARTIAL.clear();
        CsLodDownloader current = downloader;
        if (current != null) {
            current.cancel();
        }
        if (busy.get()) {
            // Tell the server to stop too. An in-band drip-feed has no downloader to cancel, and left
            // running it would keep spending the gameplay connection on a dimension the player has left.
            send(CsLodMessages.cancel());
        }
        downloader = null;
        busy.set(false);
        lastIndexMillis = 0L;

        if (!capsVoxy && !capsDh && !capsMap) {
            // No renderer. hello() already said so; do not narrate a dimension change we will do nothing about.
            return true;
        }
        if (from.isEmpty()) {
            // First level of the session, so nothing has changed; we are just learning where we
            // started. hello() is already on its way; record it and let the normal handshake arm us.
            return true;
        }

        LOGGER.info("Chunksmith: the player moved from {} to {}. The LOD data for {} is a DIFFERENT world,"
                + " so asking the server what it has for {}", from, now, from, now);

        // Ask again. The hello is the message the server already answers on join, so this needs no new
        // packet: it comes back with a fresh token and serverHello() arms us for the dimension we are in.
        awaitingStore = false;
        RETRY.reset();
        sendHello(true);
        return true;
    }

    /**
     * "Has anything changed?" -- once per configured interval, whatever the player is doing. One poll, for
     * the store that started all this (340 regions, 1567 MB, a 4-region radius, 81 regions in range): 22
     * bytes out, 34 bytes back, and ~86 server-side syscalls on a background thread with ZERO bytes of file
     * content: one {@code openat} + ~3 {@code getdents64} + one {@code close} to list the 340 names, then
     * one {@code statx} per region actually in range (the name and radius tests both run before the stat).
     * mtime and size come out of that stat, and they are the freshness token now, against the whole-file
     * reads a 3.1.0-beta-3 index did on the server main thread; see {@code CsLodServerNet}.
     */
    private static void syncTick() {
        if (!CsLodClientConfig.isLoaded()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastSyncMillis < CsLodClientConfig.syncIntervalMillis()) {
            return;
        }
        // Stamp before sending, or a slow answer means we re-ask on every tick until it lands.
        lastSyncMillis = now;
        try {
            send(CsLodMessages.requestSummary(activeDimension));
        } catch (IOException e) {
            LOGGER.warn("Chunksmith: failed to ask the server for a LOD summary: {}", e.toString());
        }
    }

    /**
     * The server folded its in-range index to two numbers. Fold ours the same way and compare. Equal
     * means the server holds exactly the regions it last told us about, at exactly those versions, and we
     * hold every one: the 99% case, and it costs nothing. A difference means one of three things, and
     * all three have the same answer (pull the index and let the diff work it out): the server's store
     * grew, or we lost regions (deleted, truncated, a disk that lied), or a region we hold changed so its
     * recorded token no longer matches the advertised one. Runs off the game thread, a stat per region
     * of the last index, and the game thread never waits on a disk.
     */
    private static void summary(CsLodMessages.RegionSummary summary) {
        String dimension = summary.dimension();
        if (!dimension.equals(activeDimension)) {
            // The answer to a question we asked from a dimension we have since left. Drop it.
            return;
        }
        if (singleplayerLiveFeed()) {
            // Our own server telling us its store grew (a growth push): voxy already has it.
            return;
        }
        Path root = storeRoot();
        Path dir = CsLodStore.dimensionDir(root, dimension);
        if (dir == null) {
            LOGGER.warn("Chunksmith: server sent a malformed dimension id in a LOD summary; ignoring it");
            return;
        }
        List<CsLodMessages.RegionEntry> mine = lastIndex;

        Thread worker = new Thread(() -> {
            // The server's store is a different one from the one our cache was filled from: nothing we hold is its.
            if (checkGeneration(dimension, summary.generation(), false)) {
                Minecraft.getInstance().execute(() -> {
                    if (dimension.equals(activeDimension)) {
                        requestIndex(dimension);
                    }
                });
                return;
            }
            CsLodManifest manifest = CsLodManifest.open(root, dimension);
            if (manifest == null) {
                return;
            }
            CsLodSummary.Snapshot ours = manifest.fold(dir, mine);
            // Take what we deliberately declined back out of the server's numbers before comparing.
            // Without this a capped client mismatches on EVERY poll, pulls a full index each time and
            // never settles -- trading a disk problem for an endless-download one (mod_support #30).
            int theirCount = summary.count();
            long theirAggregate = summary.aggregate();
            for (CsLodMessages.RegionEntry skipped : declinedFor(dimension)) {
                theirCount--;
                theirAggregate = CsLodDiskBudget.foldOut(theirAggregate, skipped);
            }
            if (ours.count() == theirCount && ours.aggregate() == theirAggregate) {
                LOGGER.debug("Chunksmith: LOD sync, nothing has changed ({} regions of {})",
                        ours.count(), dimension);
                return;
            }
            LOGGER.debug("Chunksmith: LOD sync -- {} no longer matches the server (it has {} regions in my"
                            + " radius, I can vouch for {}). Pulling the index and fetching only the"
                            + " difference. No relog, and I did not have to move.",
                    dimension, summary.count(), ours.count());
            Minecraft.getInstance().execute(() -> {
                // Re-check on the game thread: the player may have walked through a portal while we statted.
                if (dimension.equals(activeDimension)) {
                    requestIndex(dimension);
                }
            });
        }, "chunksmith-lod-sync");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * We said hello and nothing came back. Say so once, at INFO. Two servers look identical from here and
     * neither sends anything that would tell them apart: one that does not run Chunksmith at all (normal,
     * nothing wrong), and one running 3.1.0-beta-3 or earlier, which sees our hello, refuses it as a
     * protocol it does not know, and replies with nothing. (Our own server deliberately answers an
     * out-of-date client's hello so it can name the mismatch. An old server does us no such favour.) A
     * Chunksmith 3 server from beta-4 onward also answers and names the mismatch itself, so it never
     * reaches this path -- see serverHello. INFO rather
     * than DEBUG because case 2 is a player who updated before the server did, staring at an empty horizon
     * with no explanation in their log; the line is worded to be true of both cases and does not guess.
     */
    private static void silenceTick() {
        if (helloAnswered || silenceReported || helloSentMillis == 0L || host.isEmpty()) {
            return;
        }
        // Every word below is about the LOD terrain the player expected to see. With no renderer our hello
        // went out to reach /cslod set rather than to ask for data (see hello()), so silence is not that
        // failure.
        if (!capsVoxy && !capsDh && !capsMap) {
            return;
        }
        if (System.currentTimeMillis() - helloSentMillis < HELLO_TIMEOUT_MILLIS) {
            return;
        }
        silenceReported = true;
        LOGGER.info("Chunksmith: no LOD data is being offered by this server (it did not answer our hello"
                        + " within {}s). Either it does not run Chunksmith at all -- which is normal, and"
                        + " nothing is wrong -- or it runs one old enough not to recognise our hello"
                        + " (3.1.0-beta-3 or earlier). A server on any later Chunksmith 3 DOES answer, and"
                        + " says so itself. If you expected LOD terrain here, the server and every client"
                        + " must both be on Chunksmith 4 or newer, which is what speaks LOD protocol v{}.",
                HELLO_TIMEOUT_MILLIS / 1000L, CsLodProtocol.VERSION);
    }

    /**
     * The server had nothing for us. Ask again on a backing-off clock: one ~10-byte packet at 15s, 30s,
     * 60s, then every two minutes, so joining before the pregen finishes does not cost the session.
     */
    private static void retryTick() {
        if (!awaitingStore) {
            return;
        }
            // Singleplayer. The world's own injector already draws these LODs directly, so this path would
            // be a duplicate, and a duplicate is the last thing that should be put on a timer.
        if (host.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!RETRY.due(now)) {
            return;
        }
        RETRY.attempted(now);
        // Loud for the first couple of minutes so the log shows we are still trying; quiet after that.
        String line = "Chunksmith: the server still has no LOD data (asked " + RETRY.attempts()
                + " more time(s)); asking again in " + RETRY.delayMillis() / 1000L + "s";
        if (RETRY.attempts() <= 3) {
            LOGGER.info(line);
        } else {
            LOGGER.debug(line);
        }
        sendHello(false);
    }

    /** Whether this session fills World Map: installed, on a server, and map-fill on at join. */
    public static boolean feedsMap() {
        return capsMap;
    }

    /**
     * Tells the server what we can render, and how far. The join handshake.
     *
     * <p>We say hello even with no renderer installed (3.4.0). {@code /cslod set} is a server command that
     * only relays to a client the server has heard from ({@code CsLodServerNet.hasLodClient}), so
     * returning here silently made the two settings in {@code config/chunksmith-lod.properties}
     * unreachable in-game for exactly the players most likely to be fiddling with them. The hello carries
     * {@code hasVoxy}/{@code hasDh} both false and the server answers with an empty hello and serves no
     * data. Loading the config here is load-bearing: {@link CsLodClientConfig} only learns where its file
     * lives from this call, and until it does a {@code /cslod set} would change the value in memory and
     * write no file at all.
     */
    private static void hello() {
        boolean voxy = Renderers.hasVoxy();
        boolean dh = Renderers.hasDh();
        Minecraft client = Minecraft.getInstance();
        if (client.getCurrentServer() != null) {
            host = client.getCurrentServer().ip;
            int colon = host.lastIndexOf(':');
            if (colon > 0) {
                host = host.substring(0, colon);
            }
        }
        // Read the renderers' radius at this point and nowhere earlier: this is the first moment both
        // renderers are up, and asking voxy sooner (e.g. from the init status line) class-loads its config
        // before voxy initializes and leaves voxy silently inert for the whole session. See VoxyRadius.
        // Cache it; every later hello re-uses these numbers rather than going back to voxy's config.
        capsVoxy = voxy;
        capsDh = dh;
        // A map mod draws from a server's LOD store only on a server: in singleplayer World Map builds its
        // map from the world's own chunk storage and never reads the region files we would write.
        // map-fill is read once per join, so a change mid-session never leaves the injector half switched.
        String loadedConfig = CsLodClientConfig.load(ClientPlatform.gameDir().resolve("config"));
        boolean map = Renderers.hasMap() && client.getCurrentServer() != null && CsLodClientConfig.mapFill();
        capsMap = map;
        capsRadius = Renderers.configuredRadiusBlocks();
        // The sync interval, with its floor applied in code (see CsLodClientConfig: "sync-interval-
        // seconds=1" must not become a poll storm against a server trying to run a pregen).
        LOGGER.info("Chunksmith: {}", loadedConfig);
        if (map) {
            capsRadius = Math.max(capsRadius, CsLodClientConfig.mapRadiusBlocks());
        }
        if (!voxy && !dh && !map) {
            LOGGER.info("Chunksmith: hello, no LOD renderer installed (voxy / Distant Horizons), so no"
                    + " LOD data will be requested or drawn. Saying hello anyway so that /cslod set can"
                    + " reach this client's settings.");
        } else {
            LOGGER.info("Chunksmith: saying hello with voxy={} dh={} map={} radius={} blocks", voxy, dh, map, capsRadius);
        }
        // Name the DH the player actually has, at join: we compile against the standalone
        // distanthorizonsapi artifact and support a wide range of DH releases. DhTarget hard-references DH
        // types, so only touch it when DH is really present.
        if (dh) {
            LOGGER.info("Chunksmith: feeding {}", DhTarget.version());
        }
        sendHello(true);
    }

    /**
     * Puts a hello on the wire. Three callers (the join handshake, an empty-store retry and a token renewal),
     * and the server answers every one identically with its current hello, which is why none of this needed a
     * new packet id. An older server answers a repeat hello exactly as it answered the first.
     */
    private static void sendHello(boolean first) {
        try {
            send(CsLodMessages.encode(new CsLodMessages.ClientHello(
                    CsLodProtocol.VERSION, capsVoxy, capsDh, capsRadius, capsMap)));
            if (first) {
                RETRY.started(System.currentTimeMillis());
                helloSentMillis = System.currentTimeMillis();
            }
        } catch (IOException e) {
            LOGGER.warn("Chunksmith: failed to say hello: " + e);
        }
    }

    private static void handle(byte[] data) {
        if (data.length == 0) {
            return;
        }
        try (DataInputStream in = CsLodMessages.reader(data)) {
            byte id = in.readByte();
            switch (id) {
                case CsLodProtocol.S2C_HELLO -> serverHello(CsLodMessages.decodeServerHello(in));
                case CsLodProtocol.S2C_SUMMARY -> summary(CsLodMessages.decodeRegionSummary(in));
                case CsLodProtocol.S2C_INDEX -> index(CsLodMessages.decodeRegionIndex(in));
                case CsLodProtocol.S2C_CHUNK -> slice(CsLodMessages.decodeRegionSlice(in));
                case CsLodProtocol.S2C_INVALIDATE -> invalidate(CsLodMessages.decodeInvalidate(in));
                case CsLodProtocol.S2C_CLIENT_SETTING ->
                        // A 3.x server asking us to change a client setting. Compat only -- see the class.
                        CsLodLegacySettings.handle(CsLodMessages.decodeClientSetting(in));
                case CsLodProtocol.S2C_DONE -> {
                    inBandPending = false;
                    LOGGER.info("Chunksmith: in-band transfer complete");
                    // One manifest write for the whole transfer, not one per region.
                    CsLodManifest manifest = inBandManifest;
                    if (manifest != null) {
                        try {
                            manifest.save();
                        } catch (IOException e) {
                            LOGGER.warn("Chunksmith: could not write the region manifest ({}); these"
                                    + " regions will be re-fetched next session", e.toString());
                        }
                    }
                    if (inBandRoot != null) {
                        injectAsync(inBandRoot, inBandDimension, inBandRegions);
                    } else {
                        busy.set(false);
                    }
                }
                default -> LOGGER.debug("Chunksmith: unhandled LOD message " + id);
            }
        } catch (IOException e) {
            LOGGER.warn("Chunksmith: malformed LOD message: " + e);
        }
    }

    private static void serverHello(CsLodMessages.ServerHello hello) {
        helloAnswered = true;
        // Report finished injections to this server only if it said it wants them (4.9.0). An older server
        // has no handler and would log every report as an unknown message id.
        LodInjector.setReportSink(hello.protocolVersion() == CsLodProtocol.VERSION && hello.acceptsInjectionReports()
                ? CsLodClientNet::sendInjectionReport : null);
        if (hello.protocolVersion() != CsLodProtocol.VERSION) {
            // The protocols cannot interoperate, so LOD is simply off in BOTH directions: we will not
            // fetch, and the server will not serve. Say it where the player will actually see it.
            //
            // This is the direction the launchers CREATE. Modrinth's update feed offers 4.x to anyone
            // on 3.x for the same loader and MC version, so a player can be auto-updated into this
            // state without touching their server. The mirror case (v4 server, v3 client) already
            // answers in chat through the legacy /cslod stub; this direction was log-only, which meant
            // the player simply saw distant terrain stop appearing and had nothing to act on.
            String line = "[chunksmith] LOD is off: this server speaks LOD protocol v"
                    + hello.protocolVersion() + " and this client speaks v" + CsLodProtocol.VERSION
                    + ". Chunksmith 4 changed the protocol, so the server and the client must BOTH"
                    + " be on Chunksmith 4 or newer for distant terrain to load."
                    + " Everything else in Chunksmith still works.";
            LOGGER.warn(line);
            if (!mismatchTold) {
                mismatchTold = true;
                chat(line);
            }
            return;
        }
        if (!capsVoxy && !capsDh && !capsMap) {
            // No renderer. Our hello was an introduction so /cslod set can reach us, and it has been
            // answered. Do not arm a dimension, request an index, or enter the empty-store retry loop
            // against a server that is quite right not to send us anything.
            LOGGER.debug("Chunksmith: the server answered our hello; with no renderer installed nothing"
                    + " will be fetched, but /cslod set can now reach this client");
            return;
        }
        if (host.isEmpty() && spPreexisting == null) {
            // What the store held when this session's first answer came back. Anything added after this is
            // being written by the pregen running now, which feeds voxy itself (see singleplayerLiveFeed).
            spPreexisting = hello.storeAvailable() ? List.copyOf(hello.dimensions()) : List.of();
        }
        if (!hello.storeAvailable() || hello.dimensions().isEmpty()) {
            // Not the end of the session: the operator has almost certainly not run the pregen yet, and
            // when they do we want the player to see it without being told to relog. (In singleplayer the
            // world's own injector covers this state, so retryTick stays out of it.)
            if (!awaitingStore) {
                awaitingStore = true;
                LOGGER.info("Chunksmith: the server has no pregenerated LOD data yet."
                        + " Staying connected and checking again (every {}s at first, then every {}s)"
                        + "; it will arrive on its own if the operator pregenerates, and you do NOT"
                        + " need to relog.",
                        CsLodRetry.FIRST_DELAY_MILLIS / 1000L, CsLodRetry.MAX_DELAY_MILLIS / 1000L);
            }
            return;
        }
        token = hello.token();
        tokenIssuedMillis = System.currentTimeMillis();
        backchannelPort = hello.backchannelPort();
        advertisedBackchannelPort = backchannelPort;
        // A server that names a host overrides the address we connected to. Almost no server does,
        // and the connect address is the better answer when none is named: it demonstrably reaches
        // this server from where this player is sitting. But it is wrong wherever the backchannel
        // lives at a different address from the game port -- a proxy in front, or a host that maps
        // extra ports onto another IP -- and until 3.16.0 there was no way for the server to say so
        // (mod_support #24). Empty from every 3.15.0 server and from every server that has not set
        // the key, which is why this reads as "override if named" rather than as a new requirement.
        advertisedHost = hello.advertisedHost() == null ? "" : hello.advertisedHost();
        // Refuse a malformed id rather than making a directory named after whatever arrived. Empty is
        // a 3.x server, which is not an error -- it is every server that existed before 4.0.0.
        String offered = hello.worldId() == null ? "" : hello.worldId();
        worldId = CsLodWorldId.isValid(offered) ? offered : "";
        serverDimensions = hello.dimensions();
        resumeMapPurges();
        if ((hello.capabilities() & CsLodProtocol.CAP_STORE_GENERATION) != 0) {
            discardAbsent(serverDimensions);
        }

        // The dimension is the one the player is standing in, NEVER the first one the server listed.
        // That single line was the 3.1.0-beta-2 bug; see the note on activeDimension.
        String mine = CsLodDimension.current();
        if (mine.isEmpty()) {
            // No level yet; still loading in. dimensionTick() re-hellos once there is a level to name.
            return;
        }
        playerDimension = mine;

        if (!serverDimensions.contains(mine)) {
        // The server has data, just not for the dimension we are in. Normal enough (most operators pregen
        // only the overworld), and not a reason to render another dimension's terrain here.
            if (!awaitingStore) {
                awaitingStore = true;
                LOGGER.info("Chunksmith: the server has LOD data for {}, but nothing for {}, the"
                                + " dimension you are in. Nothing will be drawn here (data from another"
                                + " dimension is NOT a substitute). Checking again as you play.",
                        serverDimensions, mine);
            }
            activeDimension = "";
            return;
        }

        if (awaitingStore) {
            LOGGER.info("Chunksmith: the server NOW has LOD data for {}. Fetching it (after {} check(s),"
                            + " with no relog)", mine, RETRY.attempts());
            awaitingStore = false;
            RETRY.reset();
        }

        // Announce only on the hello that arms us for this dimension. The later ones are token renewals,
        // and a renewal every few minutes of travel must not re-narrate the connection.
        boolean arming = activeDimension.isEmpty();
        if (backchannelPort == 0) {
            // The operator has not opened the port. Not an error: we ask in-band instead, which is much
            // slower (it rides the gameplay connection) but works everywhere.
            if (arming) {
                LOGGER.info("Chunksmith: server has LOD data for {} but no backchannel; using the in-band"
                        + " fallback (slower)", mine);
            }
        } else if (arming) {
            LOGGER.info("Chunksmith: server has LOD data for {}; backchannel on port {}",
                    mine, backchannelPort);
        }
        if (host.isEmpty()) {
            // Singleplayer. The first fetch of a dimension that already had LOD when we joined is a
            // catch-up: whatever voxy missed (the seconds before login, a session without voxy). Past
            // that, while this world's own server is feeding voxy as it generates, downloading from it
            // again would only re-send voxy what it already has.
            boolean catchUp = spPreexisting != null && spPreexisting.contains(mine)
                    && SP_CAUGHT_UP.add(mine);
            if (!catchUp && singleplayerLiveFeed()) {
                activeDimension = mine;
                tellStoodDown();
                return;
            }
        }
        activeDimension = mine;
        requestIndex(mine);
    }

    /**
     * True in singleplayer when the world's own server is putting LOD straight into voxy as it
     * generates (same process: the integrated server's sink). Then the download path is a second copy
     * of the same data -- in-band, on the slow path, and re-fetched whole every time a region grows,
     * which during a pregen is constantly (mod_support #45: 15,744 chunks re-sent into a heap at 90%).
     * Distant Horizons is not fed that way, so a player with DH keeps the download path.
     */
    private static boolean singleplayerLiveFeed() {
        return host.isEmpty() && capsVoxy && !capsDh && LodSinks.get().feedsRendererDirectly();
    }

    /**
     * Singleplayer only: drops the regions this world's own server already put into voxy, chunk by
     * chunk, as it generated them ({@link LiveFeedLedger}). What is left is what the catch-up is for.
     * Anywhere else -- a real server, or a world with no ledger -- the index passes through unchanged.
     */
    private static CsLodMessages.RegionIndex skipLiveFed(CsLodMessages.RegionIndex index) {
        if (!host.isEmpty() || index.regions().isEmpty()) {
            return index;
        }
        MinecraftServer own = Minecraft.getInstance().getSingleplayerServer();
        if (own == null) {
            return index;
        }
        Map<Long, Long> ledger = LiveFeedLedger.read(LodSupport.storeRootBase(own).resolve(index.dimension()));
        if (ledger.isEmpty()) {
            return index;
        }
        List<CsLodMessages.RegionEntry> keep = new ArrayList<>();
        for (CsLodMessages.RegionEntry region : index.regions()) {
            if (!LiveFeedLedger.vouches(ledger, region.regionX(), region.regionZ(), region.hash())) {
                keep.add(region);
            }
        }
        int skipped = index.regions().size() - keep.size();
        if (skipped > 0) {
            LOGGER.info("Chunksmith: single player -- {} of {} region(s) of {} were fed to voxy directly"
                            + " as they were generated; catching up on the other {}",
                    skipped, index.regions().size(), index.dimension(), keep.size());
        }
        return new CsLodMessages.RegionIndex(index.dimension(), keep);
    }

    private static void tellStoodDown() {
        if (!spStoodDownTold) {
            spStoodDownTold = true;
            LOGGER.info("Chunksmith: single player -- this world is feeding voxy directly as it generates,"
                    + " so the LOD download stands down (it would only send voxy what it already has)");
        }
    }

    /**
     * Where to fetch regions from: the host the server named, or failing that the address we
     * connected to. One place, so the reachability probe, the download and the log line can never
     * disagree about which of the two they meant.
     */
    private static String fetchHost() {
        String named = advertisedHost;
        return named.isEmpty() ? host : named;
    }

    /**
     * One discard at a time. The sync poll, the index handler, a reset notice and the hello can all notice the same stale
     * cache at once; run side by side they each deleted it, and the later pass could remove what the earlier one had
     * already started fetching again. Under this lock the later caller looks again and finds nothing left to do.
     */
    private static final Object DISCARD_LOCK = new Object();

    /** Whether {@link #checkGeneration} would discard the cache for this dimension. Touches nothing. */
    private static boolean generationMismatch(final String dimension, final long generation, final boolean force) {
        if (generation == 0L) {
            return false;
        }
        Path dir = CsLodStore.dimensionDir(storeRoot(), dimension);
        if (dir == null) {
            return false;
        }
        long known = CsLodStoreGeneration.recorded(dir);
        // Already adopted: a reset notice that arrives after the sync or index acted on the same new generation
        // must not discard what has since been fetched from it.
        if (known == generation) {
            return false;
        }
        if (force) {
            return true;
        }
        return known != 0L || (Files.isDirectory(dir) && CsLodStoreGeneration.hasRegions(dir));
    }

    /**
     * Compares the server's store generation with the one our cache for this dimension was filled from (5.0.0-alpha.5).
     * A different one means the server's store was reset or replaced, so every region we hold, the record of what we gave
     * the renderer, and the map tiles we wrote describe terrain that no longer exists: all of it is discarded and
     * fetched again. A cache with no recorded generation (one an older build made) cannot be vouched for either, so it is
     * discarded once. Returns true when it discarded anything.
     *
     * @param force true when the server said so outright ({@code S2C_INVALIDATE}), whatever we recorded
     */
    private static boolean checkGeneration(final String dimension, final long generation, final boolean force) {
        synchronized (DISCARD_LOCK) {
            return checkGenerationLocked(dimension, generation, force);
        }
    }

    private static boolean checkGenerationLocked(final String dimension, final long generation, final boolean force) {
        if (generation == 0L) {
            return false;   // an older server: it never sends one
        }
        Path dir = CsLodStore.dimensionDir(storeRoot(), dimension);
        if (dir == null) {
            return false;
        }
        long known = CsLodStoreGeneration.recorded(dir);
        if (!generationMismatch(dimension, generation, force)) {
            if (known != generation) {
                CsLodStoreGeneration.record(dir, generation);   // nothing cached yet: just remember whose store this is
            }
            return false;
        }
        discard(dimension, dir, "the server's LOD store for " + dimension + " is a different one from the store my cache for it"
                + " came from (was " + (known == 0L ? "unrecorded" : Long.toHexString(known)) + ", now "
                + Long.toHexString(generation) + ")");
        CsLodStoreGeneration.record(dir, generation);
        return true;
    }

    /**
     * Throws away everything held for one dimension: the cached regions, the record of what the renderer was given, and
     * the map tiles Chunksmith wrote (never the ones the player explored). Distant Horizons cannot be emptied from
     * outside, so it keeps its copy until the store's chunks replace it.
     */
    private static void discard(final String dimension, final Path dir, final String why) {
        LodInjector.stop();
        LodInjector.reset();
        cancel();
        downloader = null;
        lastIndex = List.of();
        long removed = deleteTree(dir);
        LOGGER.info("Chunksmith: {}, so I discarded {} cached file(s) and the record of what I gave the renderer."
                        + " Distant Horizons keeps its own copy: chunks the store re-sends replace it.",
                why, Math.max(removed, 0L));
        if (Renderers.hasMap()) {
            purgeMap(dimension, dir);
        }
    }

    /** Removes the map tiles we drew for a dimension, once World Map is ready to take it. */
    private static void purgeMap(final String dimension, final Path dir) {
        Object connection = Minecraft.getInstance().getConnection();
        XaeroTarget.purgeWhenReady(Minecraft.getInstance(), dimension, dir, () -> Minecraft.getInstance().getConnection() == connection,
                tiles -> LOGGER.info("Chunksmith: cleared {} Xaero region file(s) I had drawn for {} from the old store.",
                        tiles, dimension));
    }

    /** Finishes map removals an earlier session asked for but left before World Map could take them. */
    private static void resumeMapPurges() {
        Path root = storeRoot();
        if (!Renderers.hasMap() || !Files.isDirectory(root)) {
            return;
        }
        try (var children = Files.newDirectoryStream(root)) {
            for (Path child : children) {
                String name = child.getFileName().toString();
                Path dir = CsLodStore.dimensionDir(root, name);
                if (dir != null && XaeroTarget.purgeOwed(dir)) {
                    purgeMap(name, dir);
                }
            }
        } catch (IOException e) {
            LOGGER.debug("Chunksmith: could not look for unfinished map removals: {}", e.toString());
        }
    }

    /**
     * A server that tags its stores (alpha.5 and later) listed the dimensions it has data for. A dimension we hold a cache
     * of that is NOT on that list has no store any more, which is a reset with nothing yet regenerated, so what we hold is
     * from a store that is gone. Runs off the game thread.
     */
    private static void discardAbsent(final List<String> serverHas) {
        Thread worker = new Thread(() -> {
            Path root = storeRoot();
            if (!Files.isDirectory(root)) {
                return;
            }
            try (var children = Files.newDirectoryStream(root)) {
                for (Path child : children) {
                    String name = child.getFileName().toString();
                    Path dir = CsLodStore.dimensionDir(root, name);
                    if (dir == null || serverHas.contains(name) || !Files.isDirectory(dir)) {
                        continue;
                    }
                    synchronized (DISCARD_LOCK) {
                        if (CsLodStoreGeneration.hasRegions(dir) || Files.exists(dir.resolve(".injected"))) {
                            discard(name, dir, "the server no longer has an LOD store for " + name);
                        }
                    }
                }
            } catch (IOException e) {
                LOGGER.debug("Chunksmith: could not look for stale LOD caches: {}", e.toString());
            }
        }, "chunksmith-lod-stale");
        worker.setDaemon(true);
        worker.start();
    }

    /** The server reset the LOD store of a dimension and told us so. */
    private static void invalidate(final CsLodMessages.Invalidate notice) {
        final String dimension = notice.dimension();
        if (CsLodStore.dimensionDir(storeRoot(), dimension) == null) {
            LOGGER.warn("Chunksmith: server sent a malformed dimension id in a LOD reset; ignoring it");
            return;
        }
        Thread worker = new Thread(() -> {
            checkGeneration(dimension, notice.generation(), true);
            Minecraft.getInstance().execute(() -> {
                if (dimension.equals(activeDimension)) {
                    requestIndex(dimension);
                }
            });
        }, "chunksmith-lod-invalidate");
        worker.setDaemon(true);
        worker.start();
    }

    /** Asks what is in range right now, and remembers where we asked from. */
    private static void requestIndex(String dimension) {
        if (!busy.compareAndSet(false, true)) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            lastIndexX = player.getX();
            lastIndexZ = player.getZ();
        }
        lastIndexMillis = System.currentTimeMillis();
        try {
            send(CsLodMessages.requestIndex(dimension));
        } catch (IOException e) {
            busy.set(false);
            LOGGER.warn("Chunksmith: failed to request the region index: {}", e.toString());
        }
    }

    private static void index(CsLodMessages.RegionIndex advertised) {
        Path root = storeRoot();
        // The dimension is server-supplied and becomes a filesystem path in every transport below. Gate it
        // once at the top too, and free the busy latch we took to get here.
        if (CsLodStore.dimensionDir(root, advertised.dimension()) == null) {
            LOGGER.warn("Chunksmith: server sent a malformed dimension id; ignoring the region index");
            busy.set(false);
            return;
        }
        // Before anything is diffed against the cache: if the server's store changed identity, the cache is empty now.
        // The discard deletes files, so it runs off this thread and the index is handled again once it is done.
        if (generationMismatch(advertised.dimension(), advertised.generation(), false)) {
            Thread purge = new Thread(() -> {
                checkGeneration(advertised.dimension(), advertised.generation(), false);
                Minecraft.getInstance().execute(() -> index(advertised));
            }, "chunksmith-lod-purge");
            purge.setDaemon(true);
            purge.start();
            return;
        }
        // Keep what the server ADVERTISED, not what we went on to fetch. The sync poll folds our copy
        // against this list and subtracts whatever the ceiling declined (see summary()); recording the
        // trimmed list instead would make the two sides disagree about what was even offered. It also
        // carries each region's freshness token to the injector -- a region whose token has moved must
        // be re-injected, not skipped as "already drawn". Bare coordinates, as we used to carry, would
        // throw those away.
        lastIndex = advertised.regions();
        lastSyncMillis = System.currentTimeMillis();

        // The client's own disk ceiling. Off by default, so for almost everyone this returns exactly
        // what came in. Final because a lambda below captures it.
        final CsLodMessages.RegionIndex index = skipLiveFed(applyDiskBudget(advertised, root));
        if (index.regions().isEmpty()) {
            // Nothing left to fetch once the ceiling (or, in singleplayer, the ledger) had its say. Not
            // an error, and not silence: both log why.
            busy.set(false);
            return;
        }

        String fetchHost = fetchHost();
        if (backchannelPort == 0 || token.isEmpty() || fetchHost.isEmpty()) {
            inBand(index, root);
            return;
        }

        downloader = new CsLodDownloader(root);
        // Read once. reset() zeroes the field when the session ends, and a worker that re-read it after a
        // long download logged "the backchannel on port 0" (mod_support #48).
        final int port = backchannelPort;

        // Off the game thread: a download must never make the game stutter. Injection follows on the same thread.
        final boolean[] handedOff = {false};
        Thread worker = new Thread(() -> {
            try {
                // One cheap probe before we queue anything: an advertised-but-unreachable port costs a
                // full connect timeout per region, ~30s of dead air on a 9-region store before the
                // fallback fires, and it scales with the store. A single socket answers the same question
                // in 2s.
                if (!reachable(fetchHost, port)) {
                    LOGGER.warn("Chunksmith: the backchannel on port {} is advertised but unreachable;"
                            + " falling back to the in-band channel (slower)", port);
                    backchannelPort = 0;
                    handedOff[0] = true;
                    Minecraft.getInstance().execute(() -> inBand(index, root));
                    return;
                }

                CsLodDownloader current = downloader;
                current.download(fetchHost, port, token, index,
                        line -> LOGGER.info("Chunksmith: {}", line));

                // Cancelled means the session ended (or the player stopped it). Falling back then started
                // an in-band transfer on a connection that was closing, which is what #48's log ended on.
                if (current.wasCancelled()) {
                    return;
                }

                // Backstop: the port answered a socket but every fetch still failed (a proxy that accepts
                // and drops, a server that dies mid-transfer, requests that hang to their timeout). The
                // downloader stops after the first dead batch rather than trying every region, so this
                // fires within about a minute. Drop to the in-band channel, which rides a connection we
                // know works, and say why.
                if (current.fetched() == 0 && current.failed() > 0) {
                    LOGGER.warn("Chunksmith: the backchannel on port {} accepted a connection but"
                                    + " served nothing ({} regions failed); falling back to the in-band"
                                    + " channel (slower) and trying the backchannel again at the next sync",
                            port, current.failed());
                    // The port stays as advertised. Zeroing it made one bad minute last the whole session,
                    // and on a Bukkit/Paper server, which has no in-band channel, that meant no LOD at all
                    // even after the backchannel recovered.
                    handedOff[0] = true;
                    Minecraft.getInstance().execute(() -> inBand(index, root));
                    return;
                }

                // Almost every player is on this path. It injects inline here rather than through
                // injectAsync (we are already off the game thread, and the download has to finish first),
                // and that difference is what made the 3.3.0 stop-flag bug invisible: the mod_support #16
                // fix added an arm() to injectAsync, the in-band fallback, and this call site never got
                // one. A third injection call site must go through injectRegions and nowhere else.
                LodInjector.injectRegions(
                        root, index.dimension(), index.regions(),
                        line -> LOGGER.info("Chunksmith: {}", line));
            } finally {
                // Handing off to in-band hands the latch over too: inBand() and its transfer release it
                // (S2C_DONE -> injection, a send failure, or the stall check). Releasing it here as well
                // let the next sync start a SECOND in-band transfer of the same regions while the first
                // was still landing; the two interleaved their slices and the injector read a corrupt
                // region ("incorrect header check", seen on the #48 gate with 4.5.0).
                if (!handedOff[0]) {
                    busy.set(false);
                }
            }
        }, "chunksmith-lod-client");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * Gives up an in-band request the server is not answering, and puts the advertised backchannel back so
     * the next sync tries it again. Releasing the latch is the whole fix: the sync poll already notices that
     * we hold less than the server has, and asks again.
     */
    private static void inBandStallTick() {
        if (!inBandPending || !inBandStalled(inBandProgressMillis, System.currentTimeMillis())) {
            return;
        }
        inBandPending = false;
        if (!inBandStallTold) {
            inBandStallTold = true;
            LOGGER.warn("Chunksmith: the server sent no in-band LOD data in {}s (a Bukkit/Paper server cannot"
                    + " send LOD that way, only over its backchannel port); stopping, and the backchannel will be"
                    + " tried again at the next sync", IN_BAND_STALL_MILLIS / 1000);
        }
        if (backchannelPort == 0) {
            backchannelPort = advertisedBackchannelPort;
        }
        inBandRoot = null;
        inBandDimension = "";
        inBandRegions = List.of();
        inBandManifest = null;
        PARTIAL.clear();
        busy.set(false);
    }

    /** The in-band stall rule, pure so it is testable. */
    static boolean inBandStalled(long lastProgressMillis, long nowMillis) {
        return nowMillis - lastProgressMillis >= IN_BAND_STALL_MILLIS;
    }

    /** Can we actually open a socket to the advertised backchannel? Two seconds, once, off the game thread. */
    private static boolean reachable(String address, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(address, port), 2_000);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * The slow path: ask for the regions down the game connection. Used when the server never opened a
     * backchannel port, or advertised one we cannot reach. Asks only for what we are actually missing,
     * exactly as the fast path does; the cache rule does not change just because the transport did.
     */
    private static void inBand(CsLodMessages.RegionIndex index, Path root) {
        inBandRoot = root;
        inBandDimension = index.dimension();
        inBandRegions = index.regions();

        // The manifest is the cache check on both transports, and it is where each region's freshness
        // token is recorded as the slices land, so the next index can tell what we hold.
        CsLodManifest manifest = CsLodManifest.open(root, index.dimension());
        inBandManifest = manifest;

        List<CsLodMessages.RegionEntry> wanted = new ArrayList<>();
        for (CsLodMessages.RegionEntry entry : index.regions()) {
            if (!CsLodCache.have(root, index.dimension(), manifest, entry)) {
                wanted.add(entry);
            }
        }
        LOGGER.info("Chunksmith: in-band fetch. {} regions within my radius, {} already cached,"
                        + " {} to fetch (this is the slow path)",
                index.regions().size(), index.regions().size() - wanted.size(), wanted.size());
        if (wanted.isEmpty()) {
            injectAsync(root, index.dimension(), index.regions());
            return;
        }
        try {
            inBandProgressMillis = System.currentTimeMillis();
            inBandPending = true;
            send(CsLodMessages.requestRegions(index.dimension(), wanted));
        } catch (IOException e) {
            inBandPending = false;
            busy.set(false);
            LOGGER.warn("Chunksmith: failed to request in-band regions: {}", e.toString());
        }
    }

    /**
     * Reassembles an in-band region file, slice by slice. Written to a .part file and moved into place only
     * when the last slice lands, so a transfer cut off half way can never be mistaken for a cached region on
     * the next join.
     */
    private static void slice(CsLodMessages.RegionSlice slice) {
        Path root = inBandRoot;
        if (root == null) {
            return;
        }
        inBandProgressMillis = System.currentTimeMillis();
        String key = slice.regionX() + "." + slice.regionZ();
        ByteArrayOutputStream buffer =
                PARTIAL.computeIfAbsent(key, ignored -> new ByteArrayOutputStream());
        buffer.writeBytes(slice.data());

        if (!slice.last()) {
            return;
        }
        PARTIAL.remove(key);
        try {
            // slice.dimension() is a distinct wire value, so gate it here too (D20: every consumer validates).
            Path dimDir = CsLodStore.dimensionDir(root, slice.dimension());
            if (dimDir == null) {
                LOGGER.warn("Chunksmith: dropping an in-band slice with a malformed dimension id");
                return;
            }
            Path target = dimDir.resolve("r." + slice.regionX() + "." + slice.regionZ() + ".cslod");
            Files.createDirectories(target.getParent());
            Path temp = target.resolveSibling(target.getFileName() + ".part");
            Files.write(temp, buffer.toByteArray());
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);

            // Record what the server said about the region just assembled. The in-band request echoes
            // coordinates only, so the token has to come from the index that prompted the fetch.
            CsLodManifest manifest = inBandManifest;
            CsLodMessages.RegionEntry advertised = advertised(slice.regionX(), slice.regionZ());
            if (manifest != null && advertised != null) {
                manifest.put(slice.regionX(), slice.regionZ(), advertised.hash(), Files.size(target));
            }
        } catch (IOException e) {
            LOGGER.warn("Chunksmith: failed to store in-band region {}: {}", key, e.toString());
        }
    }

    /** Returns what the server told us about this region in the index that prompted the in-band fetch. */
    private static CsLodMessages.RegionEntry advertised(int regionX, int regionZ) {
        for (CsLodMessages.RegionEntry entry : inBandRegions) {
            if (entry.regionX() == regionX && entry.regionZ() == regionZ) {
                return entry;
            }
        }
        return null;
    }

    /** Hands the new regions to the renderers, off the game thread. */
    private static void injectAsync(final Path root, final String dimension,
                                    final List<CsLodMessages.RegionEntry> regions) {
        // Nothing to arm: the injector reads the current session generation when it starts (LodInjector.SESSION).
        Thread worker = new Thread(() -> {
            try {
                LodInjector.injectRegions(root, dimension, regions,
                        line -> LOGGER.info("Chunksmith: {}", line));
            } finally {
                busy.set(false);
            }
        }, "chunksmith-lod-inject");
        worker.setDaemon(true);
        worker.start();
    }

    public static void cancel() {
        CsLodDownloader current = downloader;
        if (current != null) {
            current.cancel();
            send(CsLodMessages.cancel());
        }
    }

    public static String describe() {
        CsLodDownloader current = downloader;
        return current == null ? "idle" : current.describe();
    }

    /**
     * Replays everything in range into the renderers, without a relog.
     *
     * <p>Does NOT walk the store itself. It clears the injected-region bookkeeping and asks the server
     * for the index again, so the replay goes through the SAME path a travel refresh uses -- the one
     * that re-checks each region against the level it is being pushed into. That guard has caught two
     * shipped bugs (1089 overworld chunks into the End, and the overworld store into the Nether in
     * 3.1.0-beta-2); a second replay path would be a second chance to reintroduce them.
     *
     * @return false when there is nothing to replay into, i.e. no dimension is active
     */
    public static boolean reinjectNow() {
        if (activeDimension.isEmpty()) {
            return false;
        }
        LodInjector.reset();
        requestIndex(activeDimension);
        return true;
    }
    /**
     * Trims an index to what the client's disk ceiling allows, and remembers the rest.
     *
     * <p>Returns the index unchanged when there is no ceiling, which is the default and therefore the
     * path almost every player is on.
     */
    private static CsLodMessages.RegionIndex applyDiskBudget(final CsLodMessages.RegionIndex index,
                                                             final Path root) {
        long budget = CsLodClientConfig.maxDiskBytes();
        String dimension = index.dimension();
        if (budget <= 0L) {
            synchronized (DECLINED) {
                DECLINED.remove(dimension);
            }
            return index;
        }

        Path dir = CsLodStore.dimensionDir(root, dimension);
        CsLodDiskBudget.Split split =
                CsLodDiskBudget.apply(index.regions(), sizeOnDisk(dir), budget);

        synchronized (DECLINED) {
            if (split.declined().isEmpty()) {
                DECLINED.remove(dimension);
            } else {
                DECLINED.put(dimension, List.copyOf(split.declined()));
            }
        }
        if (split.cappedAnything()) {
            LOGGER.info("Chunksmith: disk ceiling reached for {} -- keeping {} region(s), skipping {}"
                            + " ({} MB). Nearest terrain is kept first; raise or clear it with"
                            + " /csclient set {} <mb>.",
                    dimension, split.keep().size(), split.declined().size(),
                    split.declinedBytes() / (1024L * 1024L), CsLodClientConfig.KEY_MAX_DISK_MB);
        }
        return new CsLodMessages.RegionIndex(dimension, split.keep());
    }

    private static List<CsLodMessages.RegionEntry> declinedFor(final String dimension) {
        synchronized (DECLINED) {
            return DECLINED.getOrDefault(dimension, List.of());
        }
    }

    private static long sizeOnDisk(final Path dir) {
        if (dir == null || !Files.isDirectory(dir)) {
            return 0L;
        }
        try (var walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).mapToLong(path -> {
                try {
                    return Files.size(path);
                } catch (IOException e) {
                    return 0L;
                }
            }).sum();
        } catch (IOException e) {
            // Unknown is not zero: pretending the store is empty would let the ceiling be blown past
            // on the one pass where we could not measure it.
            return Long.MAX_VALUE;
        }
    }

    /** Where this client keeps the store for whatever it is connected to. */
    public static Path storePath() {
        return storeRoot();
    }

    /**
     * The {@code /csclient status} readout, one "label: value" per entry.
     *
     * <p>Built here rather than exposed as a dozen getters: every field it reads is private static
     * state on this class, and handing them out one by one would invite a caller to sample them at
     * different moments and print a state the client was never actually in.
     */
    public static List<String> status() {
        List<String> out = new ArrayList<>();
        Path store = storeRoot();
        String fetch = fetchHost();

        // Single player is not a degenerate case of multiplayer here: the whole transport half of
        // this panel is the multiplayer LOD CLIENT, and on an integrated server none of it runs.
        // Printed unconditionally it reads as a broken feature -- mod_support #20's reporter sent a
        // screenshot of exactly that, asking whether the command was working. Say which mode this
        // is, then print only the fields that mean something in it.
        boolean multiplayer = !host.isEmpty();
        out.add("mode:         " + (multiplayer
                ? "multiplayer (receiving LOD from a server)"
                : "single player -- the renderer builds LOD locally as Chunksmith generates;"
                        + " nothing is downloaded, so the transport fields below are omitted"));
        out.add("server:       " + (multiplayer ? host : "(not connected)"));
        if (!advertisedHost.isEmpty() && !advertisedHost.equals(host)) {
            out.add("fetching from: " + fetch + " (server advertised it)");
        }
        // Three different reasons the id can be absent, and they are not interchangeable: nobody to
        // ask, a server too old to answer, or an answer we refused. Saying "3.x server" in
        // singleplayer sends someone looking for a server that does not exist.
        String idLine;
        if (!worldId.isEmpty()) {
            idLine = worldId;
        } else if (host.isEmpty()) {
            idLine = "(not connected -- nothing to key a store on)";
        } else {
            idLine = "(none -- this server predates 4.0.0, so the store is keyed by address)";
        }
        out.add("world id:     " + idLine);
        out.add("store:        " + store);
        out.add("dimension:    " + (activeDimension.isEmpty() ? "(none)" : activeDimension));

        if (multiplayer) {
            long[] counted = countStore(store);
            out.add("regions:      " + counted[0] + " file(s) on disk");
            out.add("size:         " + (counted[1] / 1024L) + " KB");
        }

        if (multiplayer) {
            out.add("transport:    " + (backchannelPort == 0
                    ? "in-band (no backchannel)"
                    : "backchannel " + backchannelPort));
            out.add("token:        " + (token.isEmpty() ? "none" : "held"));
        }
        out.add("renderers:    voxy=" + (capsVoxy ? "yes" : "no") + " dh=" + (capsDh ? "yes" : "no") + " map=" + (capsMap ? "yes" : "no"));
        // The depth throttleLodDrainTo is measured against. Shown because a user tuning that
        // knob otherwise has no way to tell whether the barrier can engage on their machine at
        // all -- it only fires once this passes throttleMaxLodQueue.
        out.add("queue:        " + LodSinks.get().queueDepth()
                + " chunk(s) awaiting the renderer");
        out.add("radius:       " + (capsRadius <= 0 ? "(unknown)" : capsRadius + " blocks"));
        if (multiplayer) {
            out.add("injected:     " + LodInjector.describe());
            out.add("download:     " + describe());
        }
        for (CsLodClientSettings.Setting setting : CsLodClientSettings.all()) {
            out.add(setting.name() + ": " + setting.read());
        }

        // Anything left over from before 4.0.0 changed the key. Worth naming: it is disk nobody is
        // using and nothing else will ever mention it.
        List<String> orphans = legacyStores(store);
        if (!orphans.isEmpty()) {
            out.add("pre-4.0 stores: " + String.join(", ", orphans) + " (unused; /csclient reset clears them)");
        }
        return out;
    }

    /** {@code [file count, total bytes]}. Cheap enough for a command; it stats, it does not read. */
    private static long[] countStore(final Path store) {
        if (!Files.isDirectory(store)) {
            return new long[] {0L, 0L};
        }
        long files = 0L;
        long bytes = 0L;
        try (var walk = Files.walk(store)) {
            for (Path path : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                files++;
                try {
                    bytes += Files.size(path);
                } catch (IOException ignored) {
                    // A file that vanished mid-walk is not worth failing a status readout over.
                }
            }
        } catch (IOException e) {
            return new long[] {-1L, -1L};
        }
        return new long[] {files, bytes};
    }

    /**
     * Directories under {@code chunksmith/lod} that are not the current store and are not shaped like
     * a world id, i.e. stores keyed by address before 4.0.0. Named, never adopted -- see
     * {@link #storeRoot()} for why adopting one would defeat the point of keying on the world.
     */
    private static List<String> legacyStores(final Path current) {
        List<String> out = new ArrayList<>();
        Path lod = ClientPlatform.gameDir().resolve("chunksmith").resolve("lod");
        if (!Files.isDirectory(lod)) {
            return out;
        }
        try (var entries = Files.list(lod)) {
            for (Path path : (Iterable<Path>) entries.filter(Files::isDirectory)::iterator) {
                String name = path.getFileName().toString();
                if (!path.equals(current) && !CsLodWorldId.isValid(name)) {
                    out.add(name);
                }
            }
        } catch (IOException ignored) {
            // Best effort. A status line is not worth an error.
        }
        return out;
    }

    /**
     * Puts this client back where it was before it first saw this server: the store goes, every
     * counter and cache goes, and the handshake runs again. No relog.
     *
     * <p>Deletes the WHOLE key, every dimension, not just the one in play. A per-dimension reset
     * would leave a regenerated world half-fixed, which is the case anyone typing this is most
     * likely trying to escape.
     *
     * <p>What it CANNOT do is clear the renderer. Distant Horizons and voxy own their databases and
     * {@code LodSupport} states plainly that we never touch them, so terrain already handed over
     * stays until the renderer is cleared on its own terms. The caller says so out loud.
     *
     * @return how many files were removed, or -1 if the store could not be walked
     */
    public static long resetAll() {
        Path store = storeRoot();
        LodInjector.stop();
        LodInjector.reset();
        long removed = deleteTree(store);
        // Drop every scrap of session state, then re-arm. reset() already covers the download
        // bookkeeping; what it does not do is make the server talk to us again, which hello() does.
        reset();
        hello();
        return removed;
    }

    private static long deleteTree(final Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0L;
        }
        long removed = 0L;
        try (var walk = Files.walk(dir)) {
            List<Path> paths = new ArrayList<>();
            walk.forEach(paths::add);
            // Deepest first, so a directory is empty by the time it is removed.
            paths.sort(Comparator.reverseOrder());
            for (Path path : paths) {
                try {
                    if (Files.deleteIfExists(path)) {
                        removed++;
                    }
                } catch (IOException e) {
                    LOGGER.warn("Chunksmith: could not remove {} during reset: {}", path, e.toString());
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Chunksmith: could not walk {} during reset: {}", dir, e.toString());
            return -1L;
        }
        return removed;
    }

    private static void reset() {
        cancel();
        downloader = null;
        token = "";
        tokenIssuedMillis = 0L;
        backchannelPort = 0;
        advertisedBackchannelPort = 0;
        inBandPending = false;
        inBandStallTold = false;
        host = "";
        advertisedHost = "";
        worldId = "";
        activeDimension = "";
        playerDimension = "";
        serverDimensions = List.of();
        awaitingStore = false;
        RETRY.reset();
        capsVoxy = false;
        capsDh = false;
        capsMap = false;
        capsRadius = 0;
        LodInjector.setReportSink(null);
        busy.set(false);
        lastIndexMillis = 0L;
        lastSyncMillis = 0L;
        lastIndex = List.of();
        helloSentMillis = 0L;
        helloAnswered = false;
        mismatchTold = false;
        silenceReported = false;
        inBandRoot = null;
        inBandDimension = "";
        inBandRegions = List.of();
        inBandManifest = null;
        PARTIAL.clear();
        spPreexisting = null;
        SP_CAUGHT_UP.clear();
        spStoodDownTold = false;
        // Signal first, then clear. A worker may be mid-store right now, and reset() only clears the
        // bookkeeping; it does not reach the thread (mod_support #16).
        LodInjector.stop();
        LodInjector.reset();
    }

    /**
     * The client's own store, at {@code chunksmith/lod/<key>}.
     *
     * <p>The key is the server's WORLD id where it gives one. Keying on the address was wrong in two
     * ways that shared a cause (mod_support #28, #29): the port is stripped, so two servers on one
     * host shared a directory and overwrote each other's regions, and nothing identified the world at
     * all, so a regenerated world went on serving the terrain it replaced until somebody deleted the
     * folder by hand.
     *
     * <p>A 3.x server sends no id and falls back to the old address key. That also means a store
     * written before 4.0.0 is ORPHANED rather than migrated -- adopting it would mean asserting the
     * old bytes belong to this world, which is the exact assumption #29 exists to break. The cost is
     * one re-download on upgrade; {@code /csclient status} lists what was left behind and
     * {@code /csclient reset} removes it.
     */
    private static Path storeRoot() {
        Path lod = ClientPlatform.gameDir().resolve("chunksmith").resolve("lod");
        if (!worldId.isEmpty()) {
            return lod.resolve(worldId);
        }
        String key = host.isEmpty() ? "unknown" : host.replaceAll("[^a-zA-Z0-9._-]", "_");
        return lod.resolve(key);
    }

    /**
     * One line into the local player's chat, for callers outside this package. Exists so
     * {@code CsLodLegacySettings} does not have to carry its own copy of the MC 26 chat seam below;
     * one branch, one place.
     */
    public static void chat(final String line) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            say(player, Component.literal(line));
        }
    }


    /**
     * Prints one line into the local player's chat. This is the only version-conditional code in the class,
     * and it lives here rather than at each call site so there is one branch instead of six. MC 26 split
     * {@code Player.displayClientMessage(Component, boolean)} into {@code sendSystemMessage} /
     * {@code sendOverlayMessage}; the reasoning, the source citations and the two dodges that do not work are
     * in {@code compat.client_chat_statement}.
     */
    private static void say(LocalPlayer player, Component line) {
        //[[[cog
        // import cog, compat
        // cog.outl(compat.client_chat_statement(mcver, "player", "line"))
        //]]]
        //[[[end]]]
    }

    private static void send(byte[] data) {
        ClientPlatform.sendToServer(data);
    }

    /**
     * Sends the server a finished-injection report. Injection runs on a worker thread, so the send goes
     * through the game thread like every other outbound message here.
     */
    private static void sendInjectionReport(CsLodMessages.InjectionReport report) {
        try {
            byte[] data = CsLodMessages.encode(report);
            net.minecraft.client.Minecraft.getInstance().execute(() -> send(data));
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("Chunksmith: could not send an injection report: " + e);
        }
    }
}

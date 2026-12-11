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

package com.kishku7.chunksmith.lod.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which regions we have already handed to a renderer, remembered across sessions.
 *
 * <p>{@link InjectedRegions} answers "have I drawn this version of this region?" for one session and is
 * thrown away on disconnect, so a join starts from nothing: every region in range is claimed, decoded
 * and pushed again into a renderer that already persisted it: voxy keeps its own database, Distant
 * Horizons its own sqlite. That was minutes of CPU on every world join, on a large pregenerated world on
 * a two-core machine (mod_support #15). This is the on-disk half: a sidecar per dimension recording the
 * token of the version of each region we last injected, which a join seeds {@link InjectedRegions} from.
 *
 * <p>It records the token, not the coordinates alone, because a pregen does not only create new regions,
 * it keeps growing the ones the player is standing on. A region whose token has moved must be
 * re-injected or the terrain under the player's feet freezes at whatever it was the first time they
 * joined.
 *
 * <p>The first line is {@code #epoch=<renderers>|<store version>}; a mismatch discards the whole file
 * and everything is injected again. That covers the otherwise silent and permanent case of a player who
 * had voxy, injected everything, then installed Distant Horizons. What it cannot see is the player
 * emptying the renderer's own database (nothing we can read says voxy's storage was reset), so there
 * is {@code reinject-on-join} in {@code config/chunksmith-lod.properties}, and deleting these files by
 * hand does the same.
 *
 * <p>Format: one line per region, {@code x,z=token}, plain ASCII, written atomically via a {@code .part}
 * file and a move. Malformed lines are skipped. Every failure mode here ends at "inject it again":
 * re-injecting costs CPU, but skipping costs the player terrain.
 *
 * <p>Thread-safe. The injector writes it off the game thread while the network handler may be reading.
 */
public final class InjectedIndex {

    /** The sidecar's name, inside the dimension directory, next to the regions it describes. */
    static final String FILE_NAME = ".injected";

    /** First line of the file. Not a comment to be skipped, an assertion about who this record is for. */
    private static final String EPOCH_PREFIX = "#epoch=";

    private final Path file;
    private final String epoch;
    private final Map<Long, Long> entries = new ConcurrentHashMap<>();

    private InjectedIndex(Path file, String epoch) {
        this.file = file;
        this.epoch = epoch;
    }

    /**
     * Opens (or starts) the injected-index for one dimension of one store. A malformed dimension id returns
     * null and the caller must refuse the whole operation.
     *
     * @param epoch  identifies the renderer set this record was made for; a mismatch discards the file
     * @param ignore true to start empty regardless of what is on disk ({@code reinject-on-join})
     */
    public static InjectedIndex open(final Path storeRoot, final String dimension, final String epoch,
                                     final boolean ignore) {
        Path dir = CsLodStore.dimensionDir(storeRoot, dimension);
        if (dir == null) {
            return null;
        }
        InjectedIndex index = new InjectedIndex(dir.resolve(FILE_NAME), epoch);
        if (!ignore) {
            index.load();
        }
        return index;
    }

    /**
     * Returns the epoch string for a renderer set. Built from the renderers present, because that is the one change
     * that would otherwise make us skip (forever and silently) data a newly-installed renderer has never
     * been given.
     */
    public static String epochFor(boolean voxy, boolean dh, int storeVersion) {
        return epochFor(voxy, dh, false, storeVersion);
    }

    /**
     * The epoch with a map mod counted among the consumers (5.0). A map-less epoch is unchanged, so an existing
     * record stays valid; adding or removing World Map changes it, because a region voxy already has is not on
     * the map until the map has been given it.
     */
    public static String epochFor(boolean voxy, boolean dh, boolean map, int storeVersion) {
        return (voxy ? "voxy" : "-") + "+" + (dh ? "dh" : "-") + (map ? "+map" : "") + "|v" + storeVersion;
    }

    private static final String DH_FEED_FIX = "|dhfix";

    /**
     * The epoch for one dimension. The Nether's map record is told apart from the 5.0.0-alpha.1 one, which skipped a
     * bedrock-roofed Nether and still recorded its regions as injected: without a new epoch they would never be fed.
     */
    public static String epochFor(boolean voxy, boolean dh, boolean map, String dimension, int storeVersion) {
        String epoch = epochFor(voxy, dh, map, storeVersion);
        epoch = map && "minecraft_the_nether".equals(dimension) ? epoch + "|caves" : epoch;
        // Builds before 5.1.1 wrote map files that World Map below 26.3 set aside unread, yet recorded them as given.
        epoch = map ? epoch + "|map68" : epoch;
        // DH_FEED_FIX: earlier builds recorded a region as injected even when Distant Horizons had closed under it
        // or had not started yet, so a record written by them can claim terrain DH never received. A new epoch makes
        // every upgrader's DH-enabled record be discarded once, on the first join, and the data is fed again.
        return dh ? epoch + DH_FEED_FIX : epoch;
    }

    /** Records that this version of this region has been injected. Call after the region is really in. */
    public void put(int regionX, int regionZ, long token) {
        this.entries.put(key(regionX, regionZ), token);
    }

    /** Removes a region, because it was released or it failed half way. The next join re-injects it. */
    public void remove(int regionX, int regionZ) {
        this.entries.remove(key(regionX, regionZ));
    }

    /** How many regions this record claims. */
    public int size() {
        return this.entries.size();
    }

    /** Every remembered region, as {@code {x, z, token}} triples. Used to seed the session's claim set. */
    public List<long[]> entries() {
        List<long[]> out = new ArrayList<>(this.entries.size());
        for (Map.Entry<Long, Long> entry : this.entries.entrySet()) {
            long packed = entry.getKey();
            out.add(new long[] { (int) (packed >> 32), (int) packed, entry.getValue() });
        }
        return out;
    }

    /**
     * Writes the record out, atomically. See the class doc. Failure is survivable and only logged; we
     * re-inject next session, which is the behaviour this class replaces. Slow, not wrong.
     */
    public void save() throws IOException {
        List<String> lines = new ArrayList<>(this.entries.size() + 1);
        lines.add(EPOCH_PREFIX + this.epoch);
        for (Map.Entry<Long, Long> entry : this.entries.entrySet()) {
            long packed = entry.getKey();
            lines.add((int) (packed >> 32) + "," + (int) packed + "=" + entry.getValue());
        }
        Files.createDirectories(this.file.getParent());
        Path temp = this.file.resolveSibling(FILE_NAME + ".part");
        Files.write(temp, lines, StandardCharsets.US_ASCII);
        Files.move(temp, this.file, StandardCopyOption.REPLACE_EXISTING);
    }

    /**
     * Reads whatever is there. A missing file means only that we cannot vouch for anything and will
     * inject it all once. A file whose epoch does not match ours is discarded whole. Keeping the half
     * that might still apply would mean deciding which renderer each line was for, and the file does not
     * record that.
     */
    private void load() {
        if (!Files.isRegularFile(this.file)) {
            return;
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(this.file, StandardCharsets.US_ASCII);
        } catch (IOException e) {
            // Unreadable record == no record. We re-inject; we never guess in the direction of skipping.
            return;
        }
        if (lines.isEmpty() || !lines.get(0).equals(EPOCH_PREFIX + this.epoch)) {
            return;
        }
        for (int i = 1; i < lines.size(); i++) {
            parse(lines.get(i));
        }
    }

    /** Parses one line of the form {@code x,z=token}. Anything else is skipped in silence. */
    private void parse(String line) {
        int equals = line.indexOf('=');
        if (equals <= 0) {
            return;
        }
        String[] coords = line.substring(0, equals).split(",", -1);
        if (coords.length != 2) {
            return;
        }
        try {
            this.entries.put(
                    key(Integer.parseInt(coords[0].trim()), Integer.parseInt(coords[1].trim())),
                    Long.parseLong(line.substring(equals + 1).trim()));
        } catch (NumberFormatException ignored) {
            // A line we cannot read is a region we cannot vouch for. Re-inject it; do not crash over it.
        }
    }

    private static long key(int regionX, int regionZ) {
        return ((long) regionX << 32) | (regionZ & 0xFFFFFFFFL);
    }
}

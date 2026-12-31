package com.kishku7.chunksmith.util;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Times Chunksmith's own work on the server thread, tick by tick, to answer one question about a lagging
 * server: was it us?
 *
 * <p>A line is logged when Chunksmith's calls add up to 50 ms or more between two tick ends, and when a whole
 * tick cycle runs long, whatever Chunksmith's share of it was. Only time inside the timed entry points is
 * counted: an indirect cost, such as garbage collection, shows as a long cycle with a small share.
 *
 * <p>Everything here belongs to the server thread. A call from any other thread is ignored.
 */
public final class ServerThreadBudget {

    static final long OWN_LIMIT_NANOS = 50_000_000L;
    static final long CYCLE_LIMIT_NANOS = 600_000_000L;
    static final long QUIET_NANOS = 5_000_000_000L;

    private static final Logger LOGGER = LoggerFactory.getLogger("Chunksmith");
    private static final int MAX_DEPTH = 16;

    private static final long[] STARTS = new long[MAX_DEPTH];
    private static final long[] CHILDREN = new long[MAX_DEPTH];
    /** Label to {nanos, calls}, since the last tick end. */
    private static final Map<String, long[]> SPENT = new LinkedHashMap<>();

    static LongSupplier clock = System::nanoTime;
    private static volatile Thread serverThread;
    private static int depth;
    private static long tickStarted;
    private static long lastTickEnd;
    private static long lastQuietReport;
    private static boolean reported;
    private static int unreported;

    private ServerThreadBudget() {
    }

    /** Call as a server tick starts. The calling thread is taken to be the server thread. */
    public static void tickStart() {
        serverThread = Thread.currentThread();
        tickStarted = clock.getAsLong();
    }

    /** Opens a timed section. Pass the answer to {@link #end} from a finally block. */
    public static boolean begin() {
        if (Thread.currentThread() != serverThread || depth >= MAX_DEPTH) {
            return false;
        }
        STARTS[depth] = clock.getAsLong();
        CHILDREN[depth] = 0L;
        depth++;
        return true;
    }

    /** Closes a timed section. A section nested in another is counted once, under its own label. */
    public static void end(String label, boolean timed) {
        if (!timed) {
            return;
        }
        depth--;
        long elapsed = clock.getAsLong() - STARTS[depth];
        long[] entry = SPENT.computeIfAbsent(label, key -> new long[2]);
        entry[0] += elapsed - CHILDREN[depth];
        entry[1]++;
        if (depth > 0) {
            CHILDREN[depth - 1] += elapsed;
        }
    }

    /**
     * Call as a server tick ends.
     *
     * @param dedicated whether to judge the length of the whole cycle: an integrated server stops ticking while
     *                  the game is paused, which is not lag
     */
    public static void tickEnd(boolean dedicated) {
        String line = report(dedicated);
        if (line != null) {
            LOGGER.warn(line);
        }
    }

    static String report(boolean dedicated) {
        long now = clock.getAsLong();
        long cycle = lastTickEnd == 0L ? 0L : now - lastTickEnd;
        long tick = tickStarted == 0L ? 0L : now - tickStarted;
        lastTickEnd = now;
        long own = 0L;
        for (long[] entry : SPENT.values()) {
            own += entry[0];
        }
        boolean longCycle = dedicated && cycle >= CYCLE_LIMIT_NANOS;
        String line = null;
        if (longCycle || own >= OWN_LIMIT_NANOS) {
            if (!longCycle && reported && now - lastQuietReport < QUIET_NANOS) {
                unreported++;
            } else {
                line = describe(cycle, tick, own);
                if (!longCycle) {
                    lastQuietReport = now;
                    reported = true;
                }
            }
        }
        SPENT.clear();
        return line;
    }

    private static String describe(long cycle, long tick, long own) {
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT,
                "Chunksmith tick timer: %.0f ms since the last tick ended (%.0f ms inside this tick);"
                        + " Chunksmith used %.1f ms of it on the server thread",
                cycle / 1.0e6D, tick / 1.0e6D, own / 1.0e6D));
        String separator = ": ";
        for (Map.Entry<String, long[]> entry : SPENT.entrySet()) {
            out.append(separator).append(String.format(Locale.ROOT, "%s %.1f ms x%d",
                    entry.getKey(), entry.getValue()[0] / 1.0e6D, entry.getValue()[1]));
            separator = ", ";
        }
        if (unreported > 0) {
            out.append(" (").append(unreported).append(" similar tick(s) not logged)");
            unreported = 0;
        }
        return out.toString();
    }

    /** For tests. */
    static void forget() {
        SPENT.clear();
        serverThread = null;
        depth = 0;
        tickStarted = 0L;
        lastTickEnd = 0L;
        lastQuietReport = 0L;
        reported = false;
        unreported = 0;
    }
}

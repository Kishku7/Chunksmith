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

package com.kishku7.chunksmith.util;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Says WHAT the server thread is spending its time on while a run is struggling, as a measurement.
 *
 * <p>Why this exists. On 2026-12-17 a Kishcraft-Main pre-gen auto-paused at 2% and never came back.
 * The server was running a data pack tick function over about 11,000 entities, roughly 30 seconds a
 * tick, and the only thing the log said was "tick running far behind target". The operator had to be
 * told what the server thread was doing by taking thread dumps by hand. The same shape had already
 * cost an evening on another server (faster-paths again). This class takes those samples itself.
 *
 * <p>The rule that shapes everything below: <b>a wrong reason is worse than no reason.</b> So it
 * reports only what it measured -- how many stack samples of the server thread fell in which
 * category -- and it names a cause only when one category holds a clear majority of the samples.
 * Otherwise it says the cause was not identified, and prints the counts. It never says WHICH data
 * pack, command or mod beyond what a stack frame actually shows, and it says plainly that it cannot.
 *
 * <p>What it can and cannot see. Brigadier ({@code com.mojang.brigadier}) is never obfuscated, so
 * command execution is recognised on every loader and Minecraft version. The Minecraft class names
 * used for chunk work are the readable (Mojang-mapped) ones; on a build whose Minecraft classes are
 * renamed they fall into "Minecraft code, names not readable on this version" instead of being
 * guessed at. There is a single {@code Server thread} on vanilla, Fabric, Forge, NeoForge and Paper;
 * on a platform without one (Folia) the report says it is not available.
 */
public final class ServerThreadProfile {

    /** Time between two samples of the server thread. */
    public static final long SAMPLE_INTERVAL_MS = 200L;

    /** The newest samples kept: 300 at 200 ms is the last minute. */
    public static final int MAX_SAMPLES = 300;

    /** Stack frames read per sample. Deep enough to get past the mixin and executor wrappers. */
    public static final int STACK_DEPTH = 64;

    /** A category must hold at least this share of the samples before it is called the cause. */
    public static final double CONFIDENT_SHARE = 0.70D;

    /** Fewer samples than this are too few to say anything. */
    public static final int MIN_SAMPLES = 20;

    /** The sampler stops by itself if nothing has said "still struggling" for this long. */
    private static final long IDLE_STOP_MS = 5_000L;

    public static final String LABEL_COMMANDS = "commands";
    public static final String LABEL_CHUNKSMITH = "Chunksmith";
    public static final String LABEL_WAITING = "waiting";
    public static final String LABEL_CHUNKS = "chunks";
    public static final String LABEL_MOD_PREFIX = "mod code: ";
    public static final String LABEL_MINECRAFT = "Minecraft other";
    public static final String LABEL_UNREADABLE = "Minecraft unreadable";
    public static final String LABEL_EMPTY = "no stack";

    private static final Object LOCK = new Object();
    private static final ArrayDeque<StackTraceElement[]> RING = new ArrayDeque<>();
    private static Thread sampler;
    private static volatile long lastNoted;
    private static volatile Thread serverThread;

    private ServerThreadProfile() {
    }

    /**
     * Tells the profile whether the server is struggling right now. Called every pass of the run's
     * control loop. Struggling starts a background sampler; recovering stops it and drops the samples,
     * so a report only ever describes the CURRENT struggle.
     */
    public static void noteStruggling(boolean struggling) {
        if (!struggling) {
            synchronized (LOCK) {
                RING.clear();
                lastNoted = 0L;
            }
            return;
        }
        lastNoted = System.currentTimeMillis();
        synchronized (LOCK) {
            if (sampler != null && sampler.isAlive()) {
                return;
            }
            sampler = new Thread(ServerThreadProfile::runSampler, "Chunksmith-lag-sampler");
            sampler.setDaemon(true);
            sampler.start();
        }
    }

    private static void runSampler() {
        ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        while (System.currentTimeMillis() - lastNoted < IDLE_STOP_MS) {
            StackTraceElement[] stack = sampleOnce(bean);
            if (stack != null) {
                synchronized (LOCK) {
                    RING.addLast(stack);
                    while (RING.size() > MAX_SAMPLES) {
                        RING.removeFirst();
                    }
                }
            }
            try {
                Thread.sleep(SAMPLE_INTERVAL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** The server thread's current stack, or null when it cannot be found or read. */
    // getId() is deprecated from Java 19, but threadId() does not exist on the Java 17 targets.
    @SuppressWarnings("deprecation")
    private static StackTraceElement[] sampleOnce(ThreadMXBean bean) {
        try {
            Thread thread = findServerThread();
            if (thread == null) {
                return null;
            }
            ThreadInfo info = bean.getThreadInfo(thread.getId(), STACK_DEPTH);
            return info == null ? null : info.getStackTrace();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Thread findServerThread() {
        Thread cached = serverThread;
        if (cached != null && cached.isAlive()) {
            return cached;
        }
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if ("Server thread".equals(thread.getName())) {
                serverThread = thread;
                return thread;
            }
        }
        return null;
    }

    /** Whether this platform has a single server thread this class can sample. */
    public static boolean available() {
        return findServerThread() != null;
    }

    /** The report for the samples taken during the current struggle. */
    public static Report reportNow() {
        List<StackTraceElement[]> copy;
        synchronized (LOCK) {
            copy = new ArrayList<>(RING);
        }
        return analyse(copy, SAMPLE_INTERVAL_MS);
    }

    /**
     * Samples the server thread for {@code millis} on the calling thread and reports. For the manual
     * {@code /cs debug lag} command: it works on a healthy server too, which is how the classifier
     * is checked against a server that is NOT struggling.
     */
    public static Report sampleFor(long millis) {
        List<StackTraceElement[]> samples = new ArrayList<>();
        ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        long end = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < end) {
            StackTraceElement[] stack = sampleOnce(bean);
            if (stack != null) {
                samples.add(stack);
            }
            try {
                Thread.sleep(SAMPLE_INTERVAL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return analyse(samples, SAMPLE_INTERVAL_MS);
    }

    // ---------------------------------------------------------------------------------------------
    // Classification. Pure, so a test can feed it stacks it wrote by hand.
    // ---------------------------------------------------------------------------------------------

    /** Frames from these packages are plumbing, not a cause: never named as "another mod's code". */
    private static final String[] PLUMBING = {
            "java.", "javax.", "jdk.", "sun.", "com.sun.", "net.minecraft.", "com.mojang.", "it.unimi.",
            "com.google.", "org.slf4j.", "org.apache.", "io.netty.", "net.fabricmc.", "net.neoforged.",
            "net.minecraftforge.", "cpw.mods.", "org.spongepowered.", "org.objectweb.", "org.joml.",
            "com.llamalad7.", "org.lwjgl.", "kotlin.", "scala.",
    };

    /** Mojang-mapped chunk machinery, and the two big chunk-system replacements. */
    private static final String[] CHUNK_CLASSES = {
            "net.minecraft.server.level.ChunkMap", "net.minecraft.server.level.ServerChunkCache",
            "net.minecraft.server.level.ChunkHolder", "net.minecraft.server.level.GenerationChunkHolder",
            "net.minecraft.server.level.ThreadedLevelLightEngine", "net.minecraft.server.level.DistanceManager",
            "net.minecraft.world.level.chunk.", "net.minecraft.world.level.levelgen.",
            "net.minecraft.world.level.lighting.", "net.minecraft.world.level.chunk.storage.",
            "com.ishland.", "ca.spottedleaf.moonrise.",
    };

    /**
     * Puts one stack sample in exactly one category, by the first rule that matches, most telling
     * first. Chunksmith comes first on purpose: if our own code is on the stack the honest answer is
     * "this may be us".
     */
    public static String classify(StackTraceElement[] stack) {
        if (stack == null || stack.length == 0) {
            return LABEL_EMPTY;
        }
        for (StackTraceElement frame : stack) {
            if (frame.getClassName().startsWith("com.kishku7.chunksmith.")) {
                return LABEL_CHUNKSMITH;
            }
        }
        for (StackTraceElement frame : stack) {
            String cls = frame.getClassName();
            if (cls.startsWith("com.mojang.brigadier.") || cls.startsWith("net.minecraft.commands.")
                    || cls.startsWith("net.minecraft.server.commands.")
                    || cls.equals("net.minecraft.server.ServerFunctionManager")) {
                return LABEL_COMMANDS;
            }
        }
        if (isParked(stack[0])) {
            return LABEL_WAITING;
        }
        for (StackTraceElement frame : stack) {
            String cls = frame.getClassName();
            for (String prefix : CHUNK_CLASSES) {
                if (cls.startsWith(prefix)) {
                    return LABEL_CHUNKS;
                }
            }
        }
        for (StackTraceElement frame : stack) {
            String cls = frame.getClassName();
            if (!isPlumbing(cls)) {
                return LABEL_MOD_PREFIX + packageHead(cls);
            }
        }
        for (StackTraceElement frame : stack) {
            if (isObfuscated(frame.getClassName())) {
                return LABEL_UNREADABLE;
            }
        }
        return LABEL_MINECRAFT;
    }

    private static boolean isParked(StackTraceElement top) {
        String cls = top.getClassName();
        String method = top.getMethodName();
        return ("jdk.internal.misc.Unsafe".equals(cls) && method.startsWith("park"))
                || ("java.util.concurrent.locks.LockSupport".equals(cls) && method.startsWith("park"))
                || ("java.lang.Thread".equals(cls) && method.startsWith("sleep"))
                || ("java.lang.Object".equals(cls) && "wait".equals(method))
                || ("java.lang.Thread".equals(cls) && "yield".equals(method));
    }

    private static boolean isPlumbing(String cls) {
        for (String prefix : PLUMBING) {
            if (cls.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /** True for an intermediary-named Minecraft class such as {@code net.minecraft.class_2991}. */
    private static boolean isObfuscated(String cls) {
        return cls.startsWith("net.minecraft.class_") || cls.startsWith("net.minecraft.") && cls.contains(".class_");
    }

    private static String packageHead(String cls) {
        String[] parts = cls.split("\\.");
        int keep = Math.min(3, Math.max(1, parts.length - 1));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < keep; i++) {
            if (i > 0) {
                out.append('.');
            }
            out.append(parts[i]);
        }
        return out.toString();
    }

    // ---------------------------------------------------------------------------------------------
    // Report.
    // ---------------------------------------------------------------------------------------------

    /** What a set of samples says. {@link #cause()} is null unless one category held a clear majority. */
    public static final class Report {
        private final int total;
        private final long intervalMs;
        private final Map<String, Integer> counts;
        private final List<String> topFrames;
        private final String cause;

        Report(int total, long intervalMs, Map<String, Integer> counts, List<String> topFrames, String cause) {
            this.total = total;
            this.intervalMs = intervalMs;
            this.counts = counts;
            this.topFrames = topFrames;
            this.cause = cause;
        }

        public int samples() {
            return total;
        }

        public String cause() {
            return cause;
        }

        public Map<String, Integer> counts() {
            return counts;
        }

        /**
         * The same lines made safe for {@code Sender.sendMessagePrefixed}, which runs its text through
         * {@code String.format}: a bare percent sign in the report would throw. Found by the first live test.
         */
        public List<String> senderLines() {
            List<String> out = new ArrayList<>();
            for (String line : lines()) {
                out.add(line.replace("%", "%%"));
            }
            return out;
        }

        /** The report as plain lines for the log and the console: the measurement first, then the reading of it. */
        public List<String> lines() {
            List<String> out = new ArrayList<>();
            if (total == 0) {
                out.add("Server thread profile: no samples. This platform has no single 'Server thread' to sample,"
                        + " so no reason can be given for the slowdown.");
                return out;
            }
            out.add(String.format(Locale.ROOT, "Server thread profile: %d samples over about %ds, what the server thread"
                            + " was doing: %s.", total, Math.round(total * intervalMs / 1000.0D), distribution()));
            if (total < MIN_SAMPLES) {
                out.add("Too few samples to say what is slowing the server down (cause not identified).");
                return out;
            }
            if (cause == null) {
                out.add("No single cause held " + Math.round(CONFIDENT_SHARE * 100) + "% of the samples, so the cause"
                        + " is NOT identified. Chunksmith does not guess.");
            } else {
                out.add(explain(cause));
            }
            if (!topFrames.isEmpty()) {
                out.add((cause == null ? "Most common top frames in the largest share: " : "Most common top frames: ")
                        + String.join("; ", topFrames) + ".");
            }
            return out;
        }

        private String distribution() {
            StringBuilder out = new StringBuilder();
            int shown = 0;
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                if (shown++ > 0) {
                    out.append(", ");
                }
                out.append(String.format(Locale.ROOT, "%d%% %s (%d)", Math.round(100.0D * e.getValue() / total),
                        e.getKey(), e.getValue()));
                if (shown == 5) {
                    break;
                }
            }
            return out.toString();
        }

        private String explain(String label) {
            int n = counts.get(label);
            String share = Math.round(100.0D * n / total) + "% of the samples (" + n + " of " + total + ")";
            switch (label) {
                case LABEL_COMMANDS:
                    return "Cause: " + share + " were inside command execution (a data pack function, a command block"
                            + " or a scheduled command), not chunk work and not Chunksmith. That names the KIND of load,"
                            + " not which pack or command: look for a data pack with a tick function, or profile with"
                            + " spark.";
                case LABEL_CHUNKSMITH:
                    return "Cause: " + share + " were inside Chunksmith's own code on the server thread. This one may be us.";
                case LABEL_WAITING:
                    return "Finding: " + share + " found the server thread waiting for work, so the server thread is not the"
                            + " bottleneck. Look at disk speed and at the chunk and worker threads instead.";
                case LABEL_CHUNKS:
                    return "Cause: " + share + " were inside chunk loading, generation, saving or lighting (Minecraft's own"
                            + " or a chunk-system mod's).";
                case LABEL_UNREADABLE:
                    return "Cause: " + share + " were inside Minecraft code whose class names are not readable on this"
                            + " version, so what it was doing is not identified.";
                case LABEL_MINECRAFT:
                    return "Cause: " + share + " were inside Minecraft's own code, but not commands or chunk work. What it"
                            + " was doing is not identified beyond that.";
                default:
                    return "Cause: " + share + " were inside code from the package '"
                            + label.substring(LABEL_MOD_PREFIX.length()) + "', which is not Minecraft's. That is the code"
                            + " on the stack, so check which mod uses that package.";
            }
        }
    }

    /** Counts the samples, finds a confident cause if there is one, and keeps the top frames as evidence. */
    public static Report analyse(List<StackTraceElement[]> samples, long intervalMs) {
        Map<String, Integer> tally = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> frames = new LinkedHashMap<>();
        for (StackTraceElement[] stack : samples) {
            String label = classify(stack);
            tally.merge(label, 1, Integer::sum);
            if (stack != null && stack.length > 0) {
                String top = shortFrame(evidenceFrame(stack));
                frames.computeIfAbsent(label, k -> new LinkedHashMap<>()).merge(top, 1, Integer::sum);
            }
        }
        List<Map.Entry<String, Integer>> ordered = new ArrayList<>(tally.entrySet());
        ordered.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        Map<String, Integer> sorted = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : ordered) {
            sorted.put(e.getKey(), e.getValue());
        }
        int total = samples.size();
        String cause = null;
        List<String> top = new ArrayList<>();
        if (total >= MIN_SAMPLES && !ordered.isEmpty()) {
            Map.Entry<String, Integer> lead = ordered.get(0);
            if (lead.getValue() >= CONFIDENT_SHARE * total && !LABEL_EMPTY.equals(lead.getKey())) {
                cause = lead.getKey();
            }
        }
        if (!ordered.isEmpty() && total >= MIN_SAMPLES && !LABEL_EMPTY.equals(ordered.get(0).getKey())) {
            // Evidence, not a claim: the commonest top frames of the LARGEST share, named or not.
            String leadLabel = ordered.get(0).getKey();
            List<Map.Entry<String, Integer>> fs = new ArrayList<>(frames.getOrDefault(leadLabel, Map.of()).entrySet());
            fs.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
            for (int i = 0; i < Math.min(3, fs.size()); i++) {
                top.add(fs.get(i).getKey() + " x" + fs.get(i).getValue());
            }
        }
        return new Report(total, intervalMs, sorted, top, cause);
    }

    /**
     * The frame worth showing: the first one that is not JDK or library plumbing. The very top frame of a
     * busy thread is usually a regex or a hash map, which says nothing about what asked for it.
     */
    private static StackTraceElement evidenceFrame(StackTraceElement[] stack) {
        for (StackTraceElement frame : stack) {
            String cls = frame.getClassName();
            if (!(cls.startsWith("java.") || cls.startsWith("javax.") || cls.startsWith("jdk.")
                    || cls.startsWith("sun.") || cls.startsWith("it.unimi.") || cls.startsWith("com.google."))) {
                return frame;
            }
        }
        return stack[0];
    }

    private static String shortFrame(StackTraceElement frame) {
        String cls = frame.getClassName();
        int dot = cls.lastIndexOf('.');
        return (dot >= 0 ? cls.substring(dot + 1) : cls) + "." + frame.getMethodName();
    }
}

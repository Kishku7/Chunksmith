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

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The slow-tick report must NEVER name a cause it did not measure. The tests that matter most are
 * the ones where the answer is "not identified": a wrong reason is worse than none.
 */
public class ServerThreadProfileTest {

    private static StackTraceElement f(String cls, String method) {
        return new StackTraceElement(cls, method, "X.java", 1);
    }

    /** What a server thread looks like deep inside a data pack tick function, as seen on 26.4. */
    private static StackTraceElement[] commandStack() {
        return new StackTraceElement[] {
                f("net.minecraft.commands.CommandSourceStack", "withEntity"),
                f("net.minecraft.server.commands.ExecuteCommand", "lambda$run"),
                f("com.mojang.brigadier.context.ContextChain", "runExecutable"),
                f("net.minecraft.server.ServerFunctionManager", "tick"),
                f("net.minecraft.server.MinecraftServer", "tickServer"),
                f("net.minecraft.server.MinecraftServer", "runServer"),
                f("java.lang.Thread", "run"),
        };
    }

    private static StackTraceElement[] idleStack() {
        return new StackTraceElement[] {
                f("jdk.internal.misc.Unsafe", "park"),
                f("java.util.concurrent.locks.LockSupport", "parkNanos"),
                f("net.minecraft.util.thread.BlockableEventLoop", "waitForTasks"),
                f("net.minecraft.server.MinecraftServer", "runServer"),
                f("java.lang.Thread", "run"),
        };
    }

    private static StackTraceElement[] chunkStack() {
        return new StackTraceElement[] {
                f("net.minecraft.world.level.chunk.ChunkAccess", "getBlockState"),
                f("net.minecraft.server.level.ChunkMap", "tick"),
                f("net.minecraft.server.MinecraftServer", "tickServer"),
                f("java.lang.Thread", "run"),
        };
    }

    private static StackTraceElement[] modStack(String pkg) {
        return new StackTraceElement[] {
                f(pkg + ".SomeThing", "update"),
                f("net.minecraft.server.MinecraftServer", "tickServer"),
                f("java.lang.Thread", "run"),
        };
    }

    private static List<StackTraceElement[]> many(int n, StackTraceElement[] stack) {
        List<StackTraceElement[]> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(stack);
        }
        return out;
    }

    @Test
    public void dataPackFunctionLoadIsNamedAsCommands() {
        ServerThreadProfile.Report report = ServerThreadProfile.analyse(many(100, commandStack()), 200L);
        assertEquals(ServerThreadProfile.LABEL_COMMANDS, report.cause());
        String text = String.join("\n", report.lines());
        assertTrue(text, text.contains("100% of the samples (100 of 100)"));
        assertTrue(text, text.contains("not which pack"));
        assertTrue(text, text.contains("CommandSourceStack.withEntity x100"));
    }

    @Test
    public void commandExecutionIsRecognisedWithoutReadableMinecraftNames() {
        // Brigadier is never obfuscated, so this must hold on a build whose Minecraft classes are renamed.
        StackTraceElement[] stack = {
                f("net.minecraft.class_2168", "method_9228"),
                f("com.mojang.brigadier.CommandDispatcher", "execute"),
                f("net.minecraft.class_2991", "method_12905"),
        };
        assertEquals(ServerThreadProfile.LABEL_COMMANDS, ServerThreadProfile.classify(stack));
    }

    @Test
    public void healthyIdleServerIsWaitingNotCommands() {
        ServerThreadProfile.Report report = ServerThreadProfile.analyse(many(60, idleStack()), 200L);
        assertEquals(ServerThreadProfile.LABEL_WAITING, report.cause());
    }

    @Test
    public void chunkWorkIsNeverBlamedOnCommands() {
        ServerThreadProfile.Report report = ServerThreadProfile.analyse(many(60, chunkStack()), 200L);
        assertEquals(ServerThreadProfile.LABEL_CHUNKS, report.cause());
    }

    @Test
    public void chunksmithOnTheStackIsReportedAsUsFirst() {
        StackTraceElement[] stack = {
                f("net.minecraft.world.level.chunk.ChunkAccess", "getBlockState"),
                f("com.kishku7.chunksmith.util.ChunkSettleSupport", "pump"),
                f("net.minecraft.commands.Commands", "performCommand"),
        };
        assertEquals(ServerThreadProfile.LABEL_CHUNKSMITH, ServerThreadProfile.classify(stack));
    }

    @Test
    public void anotherModIsNamedByPackageOnly() {
        ServerThreadProfile.Report report =
                ServerThreadProfile.analyse(many(50, modStack("com.example.slowmod.tick")), 200L);
        assertEquals("mod code: com.example.slowmod", report.cause());
        String text = String.join("\n", report.lines());
        assertTrue(text, text.contains("package 'com.example.slowmod'"));
        assertTrue(text, text.contains("check which mod uses that package"));
    }

    @Test
    public void evidenceFrameSkipsJdkPlumbing() {
        StackTraceElement[] stack = {
                f("java.util.regex.Pattern$BmpCharPropertyGreedy", "match"),
                f("it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap", "putAll"),
                f("net.minecraft.server.commands.AttributeCommand", "removeModifier"),
                f("com.mojang.brigadier.context.ContextChain", "runExecutable"),
        };
        List<StackTraceElement[]> samples = many(60, stack);
        String text = String.join("\n", ServerThreadProfile.analyse(samples, 200L).lines());
        assertTrue(text, text.contains("AttributeCommand.removeModifier x60"));
        assertTrue(text, !text.contains("Pattern$BmpCharPropertyGreedy.match"));
    }

    @Test
    public void senderLinesCarryNoBarePercentSign() {
        // The sender runs its text through String.format: a bare percent sign throws. A live test caught it.
        ServerThreadProfile.Report report = ServerThreadProfile.analyse(many(100, commandStack()), 200L);
        for (String line : report.senderLines()) {
            String formatted = String.format(line);
            assertNotNull(formatted);
        }
        assertTrue(String.join("", report.lines()).contains("100%"));
    }

    @Test
    public void aSplitServerHasNoIdentifiedCause() {
        List<StackTraceElement[]> samples = new ArrayList<>();
        samples.addAll(many(40, commandStack()));
        samples.addAll(many(35, chunkStack()));
        samples.addAll(many(25, idleStack()));
        ServerThreadProfile.Report report = ServerThreadProfile.analyse(samples, 200L);
        assertNull(report.cause());
        String text = String.join("\n", report.lines());
        assertTrue(text, text.contains("NOT identified"));
        assertTrue(text, text.contains("does not guess"));
        // Evidence is still printed for the largest share, but it is not called a cause.
        assertTrue(text, text.contains("Most common top frames in the largest share"));
        assertTrue(text, !text.contains("Cause:"));
    }

    @Test
    public void justUnderTheThresholdIsNotACause() {
        List<StackTraceElement[]> samples = new ArrayList<>();
        samples.addAll(many(69, commandStack()));
        samples.addAll(many(31, chunkStack()));
        assertNull(ServerThreadProfile.analyse(samples, 200L).cause());
        List<StackTraceElement[]> exact = new ArrayList<>();
        exact.addAll(many(70, commandStack()));
        exact.addAll(many(30, chunkStack()));
        assertEquals(ServerThreadProfile.LABEL_COMMANDS, ServerThreadProfile.analyse(exact, 200L).cause());
    }

    @Test
    public void tooFewSamplesSayNothingAboutTheCause() {
        ServerThreadProfile.Report report = ServerThreadProfile.analyse(many(5, commandStack()), 200L);
        assertNull(report.cause());
        assertTrue(String.join("\n", report.lines()).contains("Too few samples"));
    }

    @Test
    public void noSamplesSaysThePlatformCannotBeSampled() {
        ServerThreadProfile.Report report = ServerThreadProfile.analyse(new ArrayList<>(), 200L);
        assertNull(report.cause());
        assertTrue(String.join("\n", report.lines()).contains("no reason can be given"));
    }

    @Test
    public void unreadableMinecraftNamesAreNotGuessedAt() {
        StackTraceElement[] stack = {
                f("net.minecraft.class_3218", "method_18765"),
                f("net.minecraft.server.MinecraftServer", "tickServer"),
        };
        assertEquals(ServerThreadProfile.LABEL_UNREADABLE, ServerThreadProfile.classify(stack));
    }

    @Test
    public void emptyStacksNeverBecomeACause() {
        List<StackTraceElement[]> samples = many(60, new StackTraceElement[0]);
        ServerThreadProfile.Report report = ServerThreadProfile.analyse(samples, 200L);
        assertNull(report.cause());
        assertNotNull(report.lines());
    }
}

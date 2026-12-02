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

import com.kishku7.chunksmith.lod.net.CsLodChannel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * The CLIENT-side platform facade for Forge 1.21.1 and later (Forge 52+).
 *
 * <p>Same job as the 1.20.1 facade: the channel is built once by {@link CsLodChannel}, this class installs the
 * client sink and exposes the events the loader-blind client code needs. What differs is the event bus: Forge
 * 61 (MC 1.21.11) moved to EventBus 7, where each event class carries its own {@code BUS} and the shared
 * {@code MinecraftForge.EVENT_BUS} is gone.
 *
 * <p>Shared source; canonical location: _codegen/cog_sources/lod/client. Edit only there; the per-cell copy
 * under gen/ is overwritten by cog-gen on every build.
 */
public final class ClientPlatform {

    private ClientPlatform() {
    }

    /** Forge hands the client bootstrap nothing it needs. Kept so the entrypoints have one shape. */
    public static void bootstrap(Object bus) {
    }

    public static boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }

    public static Path gameDir() {
        return FMLPaths.GAMEDIR.get();
    }

    /** Runs an action once the client is far enough up to talk to other mods' APIs: immediately here, because
     *  {@code LodClientInit} is a client-only subscriber whose handler is {@code FMLClientSetupEvent}. */
    public static void onClientSetup(Runnable action) {
        action.run();
    }

    /** Installs the client sink. The channel itself was built once, by {@code CsLodChannel}. */
    public static void registerClientNetworking(Consumer<byte[]> onPayload) {
        CsLodChannel.setClientSink(onPayload);
    }

    /** Sends raw protocol bytes to the connected server. Silently does nothing on servers without our channel. */
    public static void sendToServer(byte[] data) {
        ClientPacketListener listener = Minecraft.getInstance().getConnection();
        if (listener == null || !CsLodChannel.isRemotePresent(listener.getConnection())) {
            return;
        }
        CsLodChannel.sendToServer(data);
    }

    //[[[cog
    // import cog, compat
    // if compat.forge_new_eventbus(mcver):
    //     join = "ClientPlayerNetworkEvent.LoggingIn.BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> action.run());"
    //     leave = "ClientPlayerNetworkEvent.LoggingOut.BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> action.run());"
    //     tick = "TickEvent.ClientTickEvent.Post.BUS.addListener((TickEvent.ClientTickEvent.Post event) -> action.run());"
    // else:
    //     join = "MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> action.run());"
    //     leave = "MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> action.run());"
    //     tick = "MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent.Post event) -> action.run());"
    // cog.outl("    public static void onJoin(Runnable action) {")
    // cog.outl("        " + join)
    // cog.outl("    }")
    // cog.outl("")
    // cog.outl("    public static void onDisconnect(Runnable action) {")
    // cog.outl("        " + leave)
    // cog.outl("    }")
    // cog.outl("")
    // cog.outl("    public static void onClientTick(Runnable action) {")
    // cog.outl("        " + tick)
    // cog.outl("    }")
    //]]]
    public static void onJoin(Runnable action) {
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> action.run());
    }

    public static void onDisconnect(Runnable action) {
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> action.run());
    }

    public static void onClientTick(Runnable action) {
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent.Post event) -> action.run());
    }
    //[[[end]]]
}

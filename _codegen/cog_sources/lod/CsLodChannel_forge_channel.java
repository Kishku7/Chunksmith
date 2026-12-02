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


package com.kishku7.chunksmith.lod.net;

import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
//[[[cog
// import cog, compat
// cog.outl(compat.identifier_import(mcver))
// if compat.forge_new_eventbus(mcver):
//     cog.outl("import net.minecraftforge.eventbus.api.listener.SubscribeEvent;")
// else:
//     cog.outl("import net.minecraftforge.eventbus.api.SubscribeEvent;")
//]]]
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.SubscribeEvent;
//[[[end]]]
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;

import java.util.function.Consumer;

/**
 * The in-band channel seam for Forge 1.21.1 and later (Forge 52+).
 *
 * <p>Forge 52 rebuilt its network layer around {@link ChannelBuilder}: the {@code NetworkRegistry} builder and
 * the supplier-shaped {@code NetworkEvent.Context} of Forge 47 are gone, so the 1.20.1 implementation
 * ({@code CsLodChannel_forge_simplechannel}) does not compile here. The wire is unchanged: channel
 * {@code chunksmith:lod}, one raw length-prefixed byte block.
 *
 * <p>The channel is {@code optional()}: a player who does not run Chunksmith must still be able to join a
 * Chunksmith server, and the reverse. A required channel makes the server refuse every client without it.
 *
 * <p>It must be built while the network registry is still open, hence the mod-bus {@code @EventBusSubscriber}
 * on this class: FML class-loads every subscriber during mod construction, and the static initializer below
 * runs then.
 *
 * <p>Shared source: canonical location _codegen/cog_sources/lod; the gen/ copy is overwritten each build.
 */
@Mod.EventBusSubscriber(modid = "chunksmith", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CsLodChannel {

    private static final int PROTOCOL = 1;

    //[[[cog
    // import cog, compat
    // cog.outl("private static final SimpleChannel CHANNEL = ChannelBuilder")
    // cog.outl("        .named(%s)" % compat.make_id_expr(mcver, "CsLodProtocol.NAMESPACE", "CsLodProtocol.CHANNEL"))
    // cog.outl("        .networkProtocolVersion(PROTOCOL)")
    // cog.outl("        .optional()")
    // cog.outl("        .simpleChannel();")
    //]]]
    private static final SimpleChannel CHANNEL = ChannelBuilder
            .named(ResourceLocation.fromNamespaceAndPath(CsLodProtocol.NAMESPACE, CsLodProtocol.CHANNEL))
            .networkProtocolVersion(PROTOCOL)
            .optional()
            .simpleChannel();
    //[[[end]]]

    static {
        registerMessages();
    }

    // Forge 61 deprecates both messageBuilder overloads and offers no replacement for a one-message channel
    // short of rebuilding it on the payload API; the deprecated form still works, so it is suppressed here only.
    //[[[cog
    // import cog, compat
    // if compat.forge_new_eventbus(mcver):
    //     cog.outl('@SuppressWarnings("deprecation")')
    //     cog.outl("private static void registerMessages() {")
    //     cog.outl("    CHANNEL.messageBuilder(Message.class)")
    // else:
    //     cog.outl("private static void registerMessages() {")
    //     cog.outl("    CHANNEL.messageBuilder(Message.class, 0)")
    //]]]
    private static void registerMessages() {
        CHANNEL.messageBuilder(Message.class, 0)
    //[[[end]]]
                .encoder(Message::encode)
                .decoder(Message::new)
                .consumerMainThread(Message::handle)
                .add();
    }

    /**
     * Where an inbound message goes when it came from a server, set by the client half at client setup,
     * {@code null} everywhere else. {@code Message.handle} runs on both sides but its body names no client
     * class; on a dedicated server nothing ever sets this and {@code lod.client.*} is never class-loaded.
     */
    private static volatile Consumer<byte[]> clientSink;

    private CsLodChannel() {
    }

    /** No-op: the channel is built by the static initializer. Kept so the call site is identical on every cell. */
    public static void register() {
    }

    //[[[cog
    // import cog, compat
    // if compat.forge_new_eventbus(mcver):
    //     cog.outl("/**")
    //     cog.outl(" * EventBus 7 (Forge 61) refuses a subscriber class that has no listener, and this class has none of its own:")
    //     cog.outl(" * it only has to be loaded during mod construction so the static initializer builds the channel. This")
    //     cog.outl(" * listener gives the scan something to find; it does nothing.")
    //     cog.outl(" */")
    //     cog.outl("@SubscribeEvent")
    //     cog.outl("public static void onCommonSetup(FMLCommonSetupEvent event) {")
    //     cog.outl("}")
    //]]]
    //[[[end]]]

    /** Sets the client-side receive sink. Called by the client bootstrap only. */
    public static void setClientSink(Consumer<byte[]> sink) {
        clientSink = sink;
    }

    public static void send(ServerPlayer player, byte[] data) {
        CHANNEL.send(new Message(data), PacketDistributor.PLAYER.with(player));
    }

    /** Whether the connected server speaks our channel. Client-side use only. */
    public static boolean isRemotePresent(Connection connection) {
        return CHANNEL.isRemotePresent(connection);
    }

    /** Sends raw protocol bytes to the connected server. Client-side use only. */
    public static void sendToServer(byte[] data) {
        CHANNEL.send(new Message(data), PacketDistributor.SERVER.noArg());
    }

    /** The one and only in-band message: a raw byte block. */
    public static final class Message {

        private final byte[] data;

        Message(byte[] data) {
            this.data = data;
        }

        Message(FriendlyByteBuf buf) {
            this.data = buf.readByteArray();
        }

        void encode(FriendlyByteBuf buf) {
            buf.writeByteArray(this.data);
        }

        void handle(CustomPayloadEvent.Context context) {
            final ServerPlayer sender = context.getSender();
            if (sender != null) {
                CsLodServerNet.receive(sender, this.data);
            } else {
                // No sender: this came from a server, so we are the client. Drain into the sink the client half
                // installed; null on a dedicated server, where this branch cannot be reached.
                final Consumer<byte[]> sink = clientSink;
                if (sink != null) {
                    sink.accept(this.data);
                }
            }
            context.setPacketHandled(true);
        }
    }

    /** Forge's logout event is a game-bus event and this class is on the mod bus, so it gets its own subscriber. */
    @Mod.EventBusSubscriber(modid = "chunksmith")
    public static final class Disconnects {

        private Disconnects() {
        }

        /** Drops the player's backchannel token when they log out. */
        @SubscribeEvent
        public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
            CsLodServerNet.onDisconnect(event.getEntity().getUUID());
        }
    }
}

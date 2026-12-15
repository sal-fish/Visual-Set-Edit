package com.sal_fish.visual_set_edit.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record C2SRequestRegistryDataPacket(String registryType) implements CustomPacketPayload {

    public static final Type<C2SRequestRegistryDataPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("visual_set_edit", "request_registry_data"));

    public static final StreamCodec<FriendlyByteBuf, C2SRequestRegistryDataPacket> STREAM_CODEC =
            StreamCodec.ofMember(C2SRequestRegistryDataPacket::encode, C2SRequestRegistryDataPacket::decode);

    public static void encode(C2SRequestRegistryDataPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.registryType);
    }

    public static C2SRequestRegistryDataPacket decode(FriendlyByteBuf buf) {
        return new C2SRequestRegistryDataPacket(buf.readUtf());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SRequestRegistryDataPacket msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            var player = ctx.player();
            if (player != null) {
                var list = RegistryDataServer.getRegistryIds(player.getServer(), msg.registryType);
                PacketDistributor.sendToPlayer(
                        (net.minecraft.server.level.ServerPlayer) player,
                        new S2CResponseRegistryDataPacket(msg.registryType, list)
                );
            }
        });
    }
}
package com.sal_fish.visual_set_edit.network;

import com.sal_fish.visual_set_edit.gui.RegistryDataCache;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

public record S2CResponseRegistryDataPacket(String registryType, List<ResourceLocation> ids) implements CustomPacketPayload {

    public static final Type<S2CResponseRegistryDataPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("visual_set_edit", "response_registry_data"));

    public static final StreamCodec<FriendlyByteBuf, S2CResponseRegistryDataPacket> STREAM_CODEC =
            StreamCodec.ofMember(S2CResponseRegistryDataPacket::encode, S2CResponseRegistryDataPacket::decode);

    public static void encode(S2CResponseRegistryDataPacket msg, FriendlyByteBuf buf) {
        buf.writeUtf(msg.registryType);
        buf.writeVarInt(msg.ids.size());
        for (ResourceLocation id : msg.ids) {
            buf.writeResourceLocation(id);
        }
    }

    public static S2CResponseRegistryDataPacket decode(FriendlyByteBuf buf) {
        String type = buf.readUtf();
        int size = buf.readVarInt();
        List<ResourceLocation> ids = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            ids.add(buf.readResourceLocation());
        }
        return new S2CResponseRegistryDataPacket(type, ids);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(S2CResponseRegistryDataPacket msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> RegistryDataCache.put(msg.registryType, msg.ids));
    }
}
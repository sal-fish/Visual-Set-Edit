package com.sal_fish.visual_set_edit.network;

import com.sal_fish.visual_set_edit.VisualSetEdit;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

public record S2COpenGuiPacket() implements CustomPacketPayload {

    public static final Type<S2COpenGuiPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("visual_set_edit", "open_gui"));

    public static final StreamCodec<FriendlyByteBuf, S2COpenGuiPacket> STREAM_CODEC =
            StreamCodec.unit(new S2COpenGuiPacket());

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(S2COpenGuiPacket msg, IPayloadContext ctx) {
        ctx.enqueueWork(VisualSetEdit.clientProxy::openPresetListScreen);
    }
}
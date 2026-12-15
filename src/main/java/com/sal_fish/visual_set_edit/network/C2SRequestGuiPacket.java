package com.sal_fish.visual_set_edit.network;

import com.sal_fish.visual_set_edit.config.VseConfig;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

// 客户端按快捷键请求打开 GUI，是否放行由服务端判定
public record C2SRequestGuiPacket() implements CustomPacketPayload {

    public static final Type<C2SRequestGuiPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("visual_set_edit", "request_gui"));

    public static final StreamCodec<FriendlyByteBuf, C2SRequestGuiPacket> STREAM_CODEC =
            StreamCodec.unit(new C2SRequestGuiPacket());

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SRequestGuiPacket msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof net.minecraft.server.level.ServerPlayer sender)) return;
            if (!VseConfig.ALLOW_KEYBIND_GUI.get()) return;
            if (!sender.hasPermissions(2)) return;
            PacketDistributor.sendToPlayer(sender, new S2COpenGuiPacket());
        });
    }
}

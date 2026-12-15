package com.sal_fish.visual_set_edit.network;

import com.sal_fish.visual_set_edit.data.ConditionStateCache;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

// 服务端算好的条件成立状态
public record S2CConditionStatePacket(int total, byte[] bits) implements CustomPacketPayload {

    public static final Type<S2CConditionStatePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("visual_set_edit", "condition_state"));

    public static final StreamCodec<FriendlyByteBuf, S2CConditionStatePacket> STREAM_CODEC =
            StreamCodec.ofMember(S2CConditionStatePacket::encode, S2CConditionStatePacket::decode);

    public static void encode(S2CConditionStatePacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.total);
        buf.writeByteArray(msg.bits);
    }

    public static S2CConditionStatePacket decode(FriendlyByteBuf buf) {
        int total = buf.readVarInt();
        byte[] bits = buf.readByteArray();
        return new S2CConditionStatePacket(total, bits);
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(S2CConditionStatePacket msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ConditionStateCache.update(msg.total, msg.bits));
    }
}

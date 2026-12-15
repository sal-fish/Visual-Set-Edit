package com.sal_fish.visual_set_edit.network;

import com.google.common.reflect.TypeToken;
import com.sal_fish.visual_set_edit.VisualSetEdit;
import com.sal_fish.visual_set_edit.config.PresetManager;
import com.sal_fish.visual_set_edit.data.Preset;
import com.sal_fish.visual_set_edit.event.SetEventHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public record C2SUpdatePresetPacket(List<Preset> presets) implements CustomPacketPayload {

    public static final Type<C2SUpdatePresetPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("visual_set_edit", "update_preset"));

    public static final StreamCodec<FriendlyByteBuf, C2SUpdatePresetPacket> STREAM_CODEC =
            StreamCodec.ofMember(C2SUpdatePresetPacket::encode, C2SUpdatePresetPacket::decode);

    public static void encode(C2SUpdatePresetPacket msg, FriendlyByteBuf buf) {
        try {
            String json = PresetManager.GSON.toJson(msg.presets);
            byte[] compressed = compress(json);
            buf.writeByteArray(compressed);
        } catch (IOException e) {
            throw new RuntimeException("Failed to compress packet data", e);
        }
    }

    public static C2SUpdatePresetPacket decode(FriendlyByteBuf buf) {
        try {
            byte[] compressed = buf.readByteArray();
            String json = decompress(compressed);
            List<Preset> list = PresetManager.GSON.fromJson(json,
                    new TypeToken<List<Preset>>() {}.getType());
            return new C2SUpdatePresetPacket(list);
        } catch (Exception e) {
            VisualSetEdit.LOGGER.error("Invalid C2SUpdatePresetPacket received", e);
            return new C2SUpdatePresetPacket(List.of());
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(C2SUpdatePresetPacket msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player().hasPermissions(2)) {
                PresetManager.savePresets(msg.presets);
                PacketDistributor.sendToAllPlayers(new S2CSyncPresetsPacket(msg.presets));
                // 预设换了但服务端已激活的相位不会自己重算，不推一把会一直挂着旧效果
                if (ctx.player() instanceof ServerPlayer sender) {
                    for (ServerPlayer player : sender.getServer().getPlayerList().getPlayers()) {
                        SetEventHandler.forceReevaluate(player);
                    }
                }
            }
        });
    }

    private static byte[] compress(String str) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(baos)) {
            gzip.write(str.getBytes(StandardCharsets.UTF_8));
        }
        return baos.toByteArray();
    }

    private static String decompress(byte[] bytes) throws IOException {
        ByteArrayInputStream bais = new ByteArrayInputStream(bytes);
        try (GZIPInputStream gzip = new GZIPInputStream(bais)) {
            return new String(gzip.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
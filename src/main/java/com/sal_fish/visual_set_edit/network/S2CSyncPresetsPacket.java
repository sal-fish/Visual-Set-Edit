package com.sal_fish.visual_set_edit.network;

import com.google.gson.reflect.TypeToken;
import com.sal_fish.visual_set_edit.VisualSetEdit;
import com.sal_fish.visual_set_edit.config.PresetManager;
import com.sal_fish.visual_set_edit.data.Preset;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public record S2CSyncPresetsPacket(List<Preset> presets) implements CustomPacketPayload {

    public static final Type<S2CSyncPresetsPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("visual_set_edit", "sync_presets"));

    public static final StreamCodec<FriendlyByteBuf, S2CSyncPresetsPacket> STREAM_CODEC =
            StreamCodec.ofMember(S2CSyncPresetsPacket::encode, S2CSyncPresetsPacket::decode);

    public static void encode(S2CSyncPresetsPacket msg, FriendlyByteBuf buf) {
        try {
            String json = PresetManager.GSON.toJson(msg.presets);
            byte[] compressed = compress(json);
            buf.writeByteArray(compressed);
        } catch (IOException e) {
            throw new RuntimeException("Failed to compress S2C sync packet", e);
        }
    }

    public static S2CSyncPresetsPacket decode(FriendlyByteBuf buf) {
        try {
            byte[] compressed = buf.readByteArray();
            String json = decompress(compressed);
            List<Preset> list = PresetManager.GSON.fromJson(json,
                    new TypeToken<List<Preset>>(){}.getType());
            return new S2CSyncPresetsPacket(list);
        } catch (Exception e) {
            VisualSetEdit.LOGGER.error("Failed to decode S2CSyncPresetsPacket", e);
            return new S2CSyncPresetsPacket(List.of());
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(S2CSyncPresetsPacket msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> PresetManager.clientCachePresets(msg.presets));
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
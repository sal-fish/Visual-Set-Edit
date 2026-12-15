package com.sal_fish.visual_set_edit.network;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public class VsePacketHandler {

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> {
            PayloadRegistrar registrar = event.registrar("1");

            // 服务端 → 客户端
            registrar.playToClient(
                    S2CSyncPresetsPacket.TYPE,
                    S2CSyncPresetsPacket.STREAM_CODEC,
                    S2CSyncPresetsPacket::handle
            );

            // 客户端 → 服务端
            registrar.playToServer(
                    C2SUpdatePresetPacket.TYPE,
                    C2SUpdatePresetPacket.STREAM_CODEC,
                    C2SUpdatePresetPacket::handle
            );

            // 服务端 → 客户端
            registrar.playToClient(
                    S2COpenGuiPacket.TYPE,
                    S2COpenGuiPacket.STREAM_CODEC,
                    S2COpenGuiPacket::handle
            );

            // 客户端 → 服务端
            registrar.playToServer(
                    C2SRequestRegistryDataPacket.TYPE,
                    C2SRequestRegistryDataPacket.STREAM_CODEC,
                    C2SRequestRegistryDataPacket::handle
            );

            // 客户端 → 服务端：快捷键请求打开 GUI
            registrar.playToServer(
                    C2SRequestGuiPacket.TYPE,
                    C2SRequestGuiPacket.STREAM_CODEC,
                    C2SRequestGuiPacket::handle
            );

            // 服务端 → 客户端
            registrar.playToClient(
                    S2CResponseRegistryDataPacket.TYPE,
                    S2CResponseRegistryDataPacket.STREAM_CODEC,
                    S2CResponseRegistryDataPacket::handle
            );

            // 服务端 → 客户端
            registrar.playToClient(
                    S2CConditionStatePacket.TYPE,
                    S2CConditionStatePacket.STREAM_CODEC,
                    S2CConditionStatePacket::handle
            );
        });
    }
}
package com.sal_fish.visual_set_edit.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

// 连接远程服务器时客户端没有 MinecraftServer，改用当前世界的注册表
@OnlyIn(Dist.CLIENT)
public final class ClientRegistryAccess {

    private ClientRegistryAccess() {}

    public static RegistryAccess get() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null ? minecraft.level.registryAccess() : null;
    }
}

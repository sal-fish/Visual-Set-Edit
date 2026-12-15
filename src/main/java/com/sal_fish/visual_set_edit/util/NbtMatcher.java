package com.sal_fish.visual_set_edit.util;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.sal_fish.visual_set_edit.client.ClientRegistryAccess;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;

public class NbtMatcher {

    private static final String CUSTOM_DATA_ID = "minecraft:custom_data";

    public static boolean equals(CompoundTag a, CompoundTag b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        return a.equals(b);
    }

    public static CompoundTag toTag(ItemStack stack) {
        CompoundTag out = new CompoundTag();
        if (stack == null || stack.isEmpty()) return out;

        DataComponentPatch patch = stack.getComponentsPatch();
        if (patch.isEmpty()) return out;

        DynamicOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, registryAccess());

        Tag encoded = DataComponentPatch.CODEC.encodeStart(ops, patch).result().orElse(null);
        if (encoded instanceof CompoundTag compound) {
            out.merge(compound);
        } else {
            encodeEach(ops, patch, out);
        }

        Tag raw = out.get(CUSTOM_DATA_ID);
        if (raw instanceof CompoundTag compound) {
            CompoundTag custom = compound.copy();
            out.remove(CUSTOM_DATA_ID);
            out.merge(custom);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static void encodeEach(DynamicOps<Tag> ops, DataComponentPatch patch, CompoundTag out) {
        for (Map.Entry<DataComponentType<?>, Optional<?>> entry : patch.entrySet()) {
            DataComponentType<?> type = entry.getKey();
            Optional<?> value = entry.getValue();
            if (value.isEmpty()) continue;

            ResourceLocation id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
            if (id == null) continue;

            DataResult<Tag> result;
            try {
                result = ((Codec<Object>) type.codecOrThrow()).encodeStart(ops, value.get());
            } catch (Exception e) {
                VseLog.warnOnce("nbt_component_skip:" + id, "物品组件 {} 无法序列化，已跳过", id);
                continue;
            }
            Tag tag = result.result().orElse(null);
            if (tag == null) {
                VseLog.warnOnce("nbt_component_skip:" + id, "物品组件 {} 无法序列化，已跳过", id);
                continue;
            }
            out.put(id.toString(), tag);
        }
    }

    // 组件 codec（如附魔的 RegistryFixedCodec）需要 RegistryOps 才能解析注册表引用
    private static RegistryAccess registryAccess() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) return server.registryAccess();

        if (FMLLoader.getDist() == Dist.CLIENT) {
            RegistryAccess client = ClientRegistryAccess.get();
            if (client != null) return client;
        }
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    // 按物品对象身份缓存组件 tag。仅在单次同步调用内使用（如一次 tooltip 渲染），
    // 跨帧复用会读到组件被原地修改前的旧值。
    public static final class Cache {

        private final Map<ItemStack, CompoundTag> tags = new IdentityHashMap<>();

        public CompoundTag get(ItemStack stack) {
            CompoundTag cached = tags.get(stack);
            if (cached != null) return cached;
            CompoundTag tag = toTag(stack);
            tags.put(stack, tag);
            return tag;
        }
    }
}

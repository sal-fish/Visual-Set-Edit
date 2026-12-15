package com.sal_fish.visual_set_edit.data;

import com.google.gson.annotations.Expose;
import com.sal_fish.visual_set_edit.lang.Localizable;
import com.sal_fish.visual_set_edit.util.NbtMatcher;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public class SlotCondition implements Localizable {
    private static final Map<String, CompoundTag> EXACT_NBT_CACHE = new ConcurrentHashMap<>();

    public static void clearNbtCache() {
        EXACT_NBT_CACHE.clear();
    }

    @Expose public String slot;
    @Expose public String itemId;      // "modid:item" or null for any
    @Expose public String tagId;       // "modid:tag"   or null for any
    @Expose public NbtMatchRule nbtRule = NbtMatchRule.IGNORE;
    @Expose public Map<String, Object> nbtKeys;
    @Expose public int durabilityMinPercent = 0;
    @Expose public int durabilityMaxPercent = 100;
    @Expose public int minCount = 1;
    @Expose public String exactNbt;
    @Expose public String customDisplayText = ""; // 新增：自定义显示文本
    @Expose public String translationKey;
    /** null = 老存档，按有没有键推断；false = 明确用纯文本 */
    @Expose public Boolean localized;

    // tagId / itemId 运行时不变（只在加载与 GUI 保存时写），这里缓存解析结果，
    // 免得客户端 tooltip 每帧、服务端每次求值都重新 parse。字符串本身充当"缓存是否有效"的标记
    private transient String tagKeySource;
    private transient TagKey<Item> tagKeyCache;
    private transient String itemIdSource;
    private transient ResourceLocation itemRlCache;

    private TagKey<Item> cachedTagKey() {
        if (!Objects.equals(tagKeySource, tagId)) {
            ResourceLocation rl = (tagId == null || tagId.isEmpty()) ? null : ResourceLocation.tryParse(tagId);
            tagKeyCache = rl == null ? null : TagKey.create(Registries.ITEM, rl);
            tagKeySource = tagId;
        }
        return tagKeyCache;
    }

    private ResourceLocation cachedItemRl() {
        if (!Objects.equals(itemIdSource, itemId)) {
            itemRlCache = (itemId == null || itemId.isEmpty()) ? null : ResourceLocation.tryParse(itemId);
            itemIdSource = itemId;
        }
        return itemRlCache;
    }

    public boolean matches(ItemStack stack) {
        return matches(stack, null);
    }

    public boolean matches(ItemStack stack, NbtMatcher.Cache tagCache) {
        if (stack == null || stack.isEmpty()) return false;

        if (stack.getCount() < minCount) return false;

        // Tag 匹配优先
        if (tagId != null && !tagId.isEmpty()) {
            TagKey<Item> tagKey = cachedTagKey();
            if (tagKey == null) return false;
            if (!stack.is(tagKey)) return false;
        }
        // 再 itemId 匹配
        else if (itemId != null && !itemId.isEmpty()) {
            ResourceLocation req = cachedItemRl();
            ResourceLocation has = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (req != null && !req.equals(has)) return false;
        }
        // 两者都为空 → 匹配任意物品

        // 耐久检查
        if (stack.isDamageableItem()) {
            int max = stack.getMaxDamage();
            if (max > 0) {
                int cur = max - stack.getDamageValue();
                int percent = cur * 100 / max;
                if (percent < durabilityMinPercent || percent > durabilityMaxPercent) return false;
            }
        }

        // NBT 检查
        if (nbtRule == NbtMatchRule.EXACT) {
            if (exactNbt != null && !exactNbt.isEmpty()) {
                CompoundTag stackTag = tagOf(stack, tagCache);
                if (stackTag.isEmpty()) return false;
                CompoundTag savedTag = getParsedExactNbt(exactNbt);
                if (savedTag != null) {
                    return savedTag.equals(stackTag);
                }
                // 解析失败回退：字符串直接比较
                return stackTag.toString().equals(exactNbt);
            }
            CompoundTag stackTag = tagOf(stack, tagCache);
            CompoundTag comp = NbtMatcher.toTag(stack.getItem().getDefaultInstance());
            if (stackTag.isEmpty() && comp.isEmpty()) return true;
            if (stackTag.isEmpty() || comp.isEmpty()) return false;
            return stackTag.equals(comp);
        } else if (nbtRule == NbtMatchRule.CUSTOM_KEYS && nbtKeys != null) {
            CompoundTag tag = tagOf(stack, tagCache);
            if (tag.isEmpty()) return false;
            for (Map.Entry<String, Object> e : nbtKeys.entrySet()) {
                if (!tag.contains(e.getKey())) return false;
                if (!Objects.requireNonNull(tag.get(e.getKey())).getAsString().equals(String.valueOf(e.getValue())))
                    return false;
            }
        }
        return true;
    }

    private static CompoundTag tagOf(ItemStack stack, NbtMatcher.Cache tagCache) {
        return tagCache != null ? tagCache.get(stack) : NbtMatcher.toTag(stack);
    }

    private static CompoundTag getParsedExactNbt(String nbt) {
        if (EXACT_NBT_CACHE.containsKey(nbt)) return EXACT_NBT_CACHE.get(nbt);
        try {
            CompoundTag parsed = net.minecraft.nbt.TagParser.parseTag(nbt);
            EXACT_NBT_CACHE.put(nbt, parsed);
            return parsed;
        } catch (Exception e) {
            EXACT_NBT_CACHE.put(nbt, null);
            return null;
        }
    }

    // ---- Localizable：槽位描述可以走本地化键 ----

    @Override
    public String getPlainText() {
        return customDisplayText;
    }

    @Override
    public void setPlainText(String text) {
        customDisplayText = text;
    }

    @Override
    public String getTranslationKey() {
        return translationKey;
    }

    @Override
    public void setTranslationKey(String key) {
        translationKey = key;
    }

    @Override
    public Boolean getLocalizedFlag() {
        return localized;
    }

    @Override
    public void setLocalizedFlag(Boolean flag) {
        localized = flag;
    }
}
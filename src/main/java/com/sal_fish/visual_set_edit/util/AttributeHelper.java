package com.sal_fish.visual_set_edit.util;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

public class AttributeHelper {
    /**
     * 写入（或更新）VSE 托管的永久 modifier。
     *
     * @return true = 真的改动过属性；false = 属性不存在，或同 id 的 modifier 数值/运算都没变（无需重建）
     */
    public static boolean applyModifier(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id, double amount, AttributeModifier.Operation op) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) return false;
        AttributeModifier old = instance.getModifier(id);
        if (old != null) {
            // 数值、运算都没变就不动：重建会触发属性重算与同步，动态属性每秒一次基本是空转
            if (old.amount() == amount && old.operation() == op) {
                return false;
            }
            instance.removeModifier(id);
        }
        instance.addPermanentModifier(new AttributeModifier(id, amount, op));
        return true;
    }

    public static void removeModifier(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) instance.removeModifier(id);
    }

    public static void preserveHealthRatio(LivingEntity entity, float oldMaxHealth, float oldHealth) {
        if (!entity.isAlive()) return;
        float newMax = entity.getMaxHealth();
        if (oldMaxHealth > 0 && newMax > 0 && newMax != oldMaxHealth) {
            float scaled = oldHealth * newMax / oldMaxHealth;
            entity.setHealth(Math.min(Math.max(scaled, 1.0f), newMax));
        }
    }
}
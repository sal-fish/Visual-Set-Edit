package com.sal_fish.visual_set_edit.data.effect;

import com.google.gson.annotations.Expose;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

import java.util.Optional;
import java.util.UUID;

public class PotionEffectEntry extends EffectEntry {
    @Expose public String target = "SELF";
    @Expose public String mobEffectId;
    @Expose public int amplifier = 0;
    @Expose public int durationSeconds = -1; // -1 = infinite
    @Expose public boolean showParticles = true;
    @Expose public int cooldownSeconds = 0;
    @Expose public String uniqueId;

    public PotionEffectEntry() {
        this.type = "potion";
        this.uniqueId = UUID.randomUUID().toString();
    }

    public void ensureUniqueId() {
        if (uniqueId == null || uniqueId.isEmpty()) {
            uniqueId = UUID.randomUUID().toString();
        }
    }

    @Override
    public void initAfterLoad() {
        ensureUniqueId();
    }

    @Override
    public void resetUniqueId() {
        this.uniqueId = UUID.randomUUID().toString();
    }

    @Override
    public void apply(LivingEntity entity) {
        if ("IMMUNE".equals(target)) return;
        if (!"SELF".equals(target)) return;

        Optional<Holder.Reference<MobEffect>> effectHolder = getEffectHolder();
        if (effectHolder.isEmpty()) return;
        Holder<MobEffect> effect = effectHolder.get();

        boolean isInfinite = (durationSeconds == -1);

        if (isInfinite) {
            if (entity.hasEffect(effect)) return;
        } else {
            MobEffectInstance current = entity.getEffect(effect);
            if (current != null) {
                if (current.getAmplifier() >= amplifier && current.getDuration() > 20) return;
                entity.removeEffect(effect);
            }

            if (cooldownSeconds > 0) {
                ensureUniqueId();
                long lastApplied = entity.getPersistentData().getLong("vse_cd_" + uniqueId);
                long now = entity.level().getGameTime();
                long cooldownTicks = cooldownSeconds * 20L;
                if (lastApplied > 0 && (now - lastApplied) < cooldownTicks) {
                    return;
                }
            }
        }

        int duration = isInfinite ? MobEffectInstance.INFINITE_DURATION
                : (durationSeconds <= 0 ? 60 : durationSeconds * 20);
        entity.addEffect(new MobEffectInstance(effect, duration, amplifier, false, this.showParticles), null);

        if (!isInfinite && cooldownSeconds > 0) {
            ensureUniqueId();
            entity.getPersistentData().putLong("vse_cd_" + uniqueId, entity.level().getGameTime());
        }
    }

    @Override
    public void remove(LivingEntity entity) {
        if ("IMMUNE".equals(target)) return;
        if (!"SELF".equals(target)) return;

        if (durationSeconds == -1) {
            Optional<Holder.Reference<MobEffect>> effectHolder = getEffectHolder();
            effectHolder.ifPresent(entity::removeEffect);
        }
    }

    // 被光环等容器内嵌时用：只留效果名和等级，不带 [自身]、时长这些由容器决定的字眼
    @Override
    public String getShortDisplayText() {
        if (mobEffectId == null || mobEffectId.isEmpty()) return "";
        Optional<Holder.Reference<MobEffect>> effectHolder = getEffectHolder();
        String name = effectHolder
                .map(effect -> Component.translatable(effect.value().getDescriptionId()).getString())
                .orElse(mobEffectId);
        return Component.translatable("visual_set_edit.gui.effect.potion.display", name, amplifier + 1).getString();
    }

    @Override
    public String getDisplayText() {
        Optional<Holder.Reference<MobEffect>> effectHolder = getEffectHolder();
        String name = effectHolder
                .map(effect -> Component.translatable(effect.value().getDescriptionId()).getString())
                .orElse(mobEffectId);

        // 目标
        String targetText = switch (target) {
            case "SELF" -> Component.translatable("visual_set_edit.gui.effect.potion.target.self").getString();
            case "ATTACK_TARGET" -> Component.translatable("visual_set_edit.gui.effect.potion.target.attack_target").getString();
            case "IMMUNE" -> Component.translatable("visual_set_edit.gui.effect.potion.target.immune").getString();
            default -> target;
        };

        // 持续时间
        String durationText;
        if (durationSeconds == -1) {
            durationText = Component.translatable("visual_set_edit.gui.effect.potion.duration.infinite").getString();
        } else {
            durationText = Component.translatable("visual_set_edit.gui.effect.potion.duration.seconds", durationSeconds).getString();
        }

        // 冷却
        String cooldownText = "";
        if (cooldownSeconds > 0) {
            cooldownText = Component.translatable("visual_set_edit.gui.effect.potion.cooldown.seconds", cooldownSeconds).getString();
        }

        // 免疫模式特殊显示
        if ("IMMUNE".equals(target)) {
            return Component.translatable("visual_set_edit.gui.effect.potion.immune.display", name).getString();
        }

        // 普通模式完整显示
        if (cooldownText.isEmpty()) {
            return Component.translatable("visual_set_edit.gui.effect.potion.display.full",
                    name, amplifier + 1, targetText, durationText).getString();
        } else {
            return Component.translatable("visual_set_edit.gui.effect.potion.display.full_cooldown",
                    name, amplifier + 1, targetText, durationText, cooldownText).getString();
        }
    }

    private Optional<Holder.Reference<MobEffect>> getEffectHolder() {
        ResourceLocation rl = ResourceLocation.tryParse(mobEffectId);
        if (rl == null) return Optional.empty();
        return BuiltInRegistries.MOB_EFFECT.getHolder(rl);
    }
}
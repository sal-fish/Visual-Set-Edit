package com.sal_fish.visual_set_edit.data.effect;

import com.google.gson.annotations.Expose;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 光环：阶段激活期间向持有者半径内的生物派发内嵌载荷
// CONTINUOUS 每 20 tick 续期一次，靠短时长自衰减；INSTANT 每 N 秒派发一次
// 两种模式都不记目标集合，省掉掉线/卸载/换维度的清理
public class AuraEffectEntry extends EffectEntry {
    @Expose public String payloadType = "potion";   // potion, command
    // 内嵌载荷，序列化时由 EffectEntryAdapter 递归处理
    @Expose public EffectEntry payload;
    @Expose public String mode = "CONTINUOUS";      // CONTINUOUS, INSTANT
    @Expose public double radius = 4.0;
    // 目标：7 种并列的确定方式，互斥
    @Expose public String targetMode = "ALL";
    @Expose public int intervalSeconds = 1;         // 仅 INSTANT 有效
    @Expose public List<String> entityTypeIds = new ArrayList<>();  // 仅 ENTITY_ID 有效
    @Expose public List<String> entityTags = new ArrayList<>();     // 仅 ENTITY_TAG 有效（运行时 tag）
    @Expose public String uniqueId;

    public static final List<String> TARGET_MODES =
            List.of("ALL", "MONSTER", "PLAYER", "FRIENDLY", "TAMED", "ENTITY_ID", "ENTITY_TAG");

    private static final int REFRESH_TICKS = 20;    // 与 SetEventHandler 的求值块对齐
    private static final int LINGER_TICKS = 40;     // 留两个周期，避免边界抖动断档
    private static final int INSTANT_TICKS = 1;

    // 计时器不能进存档：非 transient 字段会进 contentSignature，每秒变化会让整套阶段重建
    private transient int timer;

    public AuraEffectEntry() {
        this.type = "aura";
        this.uniqueId = UUID.randomUUID().toString();
    }

    public void ensureUniqueId() {
        if (uniqueId == null || uniqueId.isEmpty()) {
            uniqueId = UUID.randomUUID().toString();
        }
    }

    @Override
    public void initAfterLoad() {
        // 载荷以实际类型为准，payloadType 只是给界面用的标签
        if (!(payload instanceof CommandEffectEntry) && !(payload instanceof PotionEffectEntry)) {
            payload = new PotionEffectEntry();
        }
        payloadType = payload instanceof CommandEffectEntry ? "command" : "potion";
        payload.initAfterLoad();

        if (!"CONTINUOUS".equals(mode) && !"INSTANT".equals(mode)) mode = "CONTINUOUS";
        if (targetMode == null || !TARGET_MODES.contains(targetMode)) targetMode = "ALL";
        if (entityTypeIds == null) entityTypeIds = new ArrayList<>();
        if (entityTags == null) entityTags = new ArrayList<>();
        if (intervalSeconds < 1) intervalSeconds = 1;
        if (Double.isNaN(radius) || radius < 0) radius = 0;
        ensureUniqueId();
    }

    @Override
    public void resetUniqueId() {
        this.uniqueId = UUID.randomUUID().toString();
        if (payload != null) payload.resetUniqueId();
    }

    // 光环自己不作用于持有者，载荷全部派发给周围
    @Override
    public void apply(LivingEntity entity) {}

    @Override
    public void remove(LivingEntity entity) {}

    // 由 SetEventHandler 每 20 tick 调一次
    public void update(LivingEntity owner, int elapsedTicks) {
        timer += elapsedTicks;
        int need = "INSTANT".equals(mode) ? Math.max(1, intervalSeconds) * 20 : REFRESH_TICKS;
        if (timer < need) return;
        timer %= need;
        applyToNearby(owner);
    }

    public void applyToNearby(LivingEntity owner) {
        if (owner == null || owner.level().isClientSide || payload == null) return;

        double r = Math.max(0, radius);
        double r2 = r * r;
        List<LivingEntity> targets = owner.level().getEntitiesOfClass(LivingEntity.class,
                owner.getBoundingBox().inflate(r),
                e -> e.distanceToSqr(owner) <= r2 && matchesTarget(owner, e));
        if (targets.isEmpty()) return;

        if (payload instanceof PotionEffectEntry pot) {
            applyPotion(owner, targets, pot);
        } else if (payload instanceof CommandEffectEntry cmd) {
            // 指令以持有者为执行者，%target% 替换成目标 uuid
            for (LivingEntity target : targets) cmd.executeCommands(owner, cmd.commands, target);
        }
    }

    private void applyPotion(LivingEntity owner, List<LivingEntity> targets, PotionEffectEntry pot) {
        if (pot.mobEffectId == null || pot.mobEffectId.isEmpty()) return;

        ResourceLocation effectId = ResourceLocation.tryParse(pot.mobEffectId);
        MobEffect effect = effectId == null ? null : BuiltInRegistries.MOB_EFFECT.get(effectId);
        if (effect == null) return;
        Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect);

        int amplifier = Math.max(0, pot.amplifier);
        int duration = "INSTANT".equals(mode) ? INSTANT_TICKS : LINGER_TICKS;

        for (LivingEntity target : targets) {
            MobEffectInstance current = target.getEffect(holder);
            // 已有更强的就不覆盖，避免把高级 buff 打回低级
            if (current != null && current.getAmplifier() > amplifier) continue;
            target.addEffect(new MobEffectInstance(holder, duration, amplifier, false, pot.showParticles), owner);
        }
    }

    private boolean matchesTarget(LivingEntity owner, LivingEntity target) {
        if (target == owner || !target.isAlive() || target.isSpectator()) return false;
        return switch (targetMode == null ? "ALL" : targetMode) {
            case "MONSTER" -> target instanceof Enemy;
            case "PLAYER" -> target instanceof Player;
            case "FRIENDLY" -> !(target instanceof Enemy) && !(target instanceof Player);
            case "TAMED" -> target instanceof TamableAnimal tame
                    && tame.isTame() && owner.getUUID().equals(tame.getOwnerUUID());
            case "ENTITY_ID" -> matchesEntityId(target);
            // 运行时 tag，命中任意一个即可
            case "ENTITY_TAG" -> entityTags != null && !entityTags.isEmpty()
                    && target.getTags().stream().anyMatch(entityTags::contains);
            default -> true;    // ALL：除自己以外的所有活体
        };
    }

    private boolean matchesEntityId(LivingEntity target) {
        if (entityTypeIds == null || entityTypeIds.isEmpty()) return false;
        ResourceLocation typeKey = BuiltInRegistries.ENTITY_TYPE.getKey(target.getType());
        return typeKey != null && entityTypeIds.contains(typeKey.toString());
    }

    @Override
    public String getDisplayText() {
        String distance = String.valueOf(Math.round(radius));
        String payloadText = payload != null ? payload.getShortDisplayText() : "";
        return Component.translatable("visual_set_edit.gui.effect.aura.display",
                distance, targetText(), payloadText).getString();
    }

    // 指定 id / tag 时直接显示内容，否则显示方式的翻译
    private String targetText() {
        if ("ENTITY_ID".equals(targetMode)) {
            return entityTypeIds == null || entityTypeIds.isEmpty()
                    ? Component.translatable("visual_set_edit.gui.effect.aura.target_mode.ENTITY_ID").getString()
                    : String.join(", ", entityTypeIds);
        }
        if ("ENTITY_TAG".equals(targetMode)) {
            return entityTags == null || entityTags.isEmpty()
                    ? Component.translatable("visual_set_edit.gui.effect.aura.target_mode.ENTITY_TAG").getString()
                    : "#" + String.join(", #", entityTags);
        }
        return Component.translatable("visual_set_edit.gui.effect.aura.target_mode."
                + (targetMode == null ? "ALL" : targetMode)).getString();
    }
}

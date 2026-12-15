package com.sal_fish.visual_set_edit.data.effect;

import com.google.gson.annotations.Expose;
import com.sal_fish.visual_set_edit.api.FormulaContext;
import com.sal_fish.visual_set_edit.api.FormulaParam;
import com.sal_fish.visual_set_edit.api.FormulaSpec;
import com.sal_fish.visual_set_edit.event.ActiveSetTracker;
import com.sal_fish.visual_set_edit.util.AttributeHelper;
import com.sal_fish.visual_set_edit.util.ExpressionEvaluator;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class DynamicAttributeEffectEntry extends EffectEntry {

    public enum VariableType {
        GAME_TIME, DAY_TIME, DISTANCE_TO_SPAWN, POS_Y,
        HEALTH, HEALTH_PERCENT, FOOD, FOOD_PERCENT, XP_LEVEL, EQUIPPED_DURATION,
        KILL_COUNT_SINCE_EQUIP,
        ATTRIBUTE_VALUE,
        SCOREBOARD_VALUE,
        POTION_LEVEL
    }

    @Expose public String attributeId;
    @Expose public AttributeModifier.Operation operation = AttributeModifier.Operation.ADD_VALUE;
    @Expose public VariableType variableType = VariableType.GAME_TIME;
    // 公式 id：内置沿用原枚举名（LINEAR 等），外部附属 mod 建议写成 <modid>:<name>
    @Expose public String formulaType = FormulaRegistry.defaultId();
    @Expose public double[] coefficients;
    @Expose public double base = 2.0;
    @Expose public double clipMinX = Double.NaN;
    @Expose public double clipMaxX = Double.NaN;
    @Expose public String uniqueId;
    @Expose public String sourceAttributeId = "";
    @Expose public String scoreboardObjective = "";
    @Expose public String sourcePotionId = "";
    // 各数值框原始输入串，支持 %属性id% 与算术；null/空 = 用对应数值字段
    @Expose public String[] coeffExpressions;
    @Expose public String baseExpression;
    @Expose public String clipMinExpression;
    @Expose public String clipMaxExpression;

    private transient Long startTick = null;

    // 属性与 modifier id 解析缓存：这两个对象每秒每效果都要用一次，避免重复 parse
    private transient String cachedAttributeId;
    private transient Attribute cachedAttribute;
    private transient boolean cachedAttributeResolved;
    private transient String cachedModifierIdSource;
    private transient ResourceLocation cachedModifierId;

    private Attribute resolvedAttribute() {
        if (!cachedAttributeResolved || !Objects.equals(cachedAttributeId, attributeId)) {
            cachedAttributeId = attributeId;
            ResourceLocation rl = attributeId != null ? ResourceLocation.tryParse(attributeId) : null;
            cachedAttribute = rl != null ? BuiltInRegistries.ATTRIBUTE.get(rl) : null;
            cachedAttributeResolved = true;
        }
        return cachedAttribute;
    }

    private ResourceLocation modifierId() {
        if (cachedModifierId == null || !Objects.equals(cachedModifierIdSource, uniqueId)) {
            cachedModifierId = getModifierId();
            cachedModifierIdSource = uniqueId;
        }
        return cachedModifierId;
    }

    public DynamicAttributeEffectEntry() {
        this.type = "dynamic_attribute";
        this.uniqueId = UUID.randomUUID().toString();
        this.coefficients = new double[]{0, 0};
    }

    private ResourceLocation getModifierId() {
        return ResourceLocation.fromNamespaceAndPath("visual_set_edit", uniqueId);
    }

    public void ensureUniqueId() {
        if (uniqueId == null || uniqueId.isEmpty()) {
            uniqueId = UUID.randomUUID().toString();
        }
    }

    @Override
    public void initAfterLoad() {
        ensureUniqueId();
        if (formulaType == null || formulaType.isBlank()) {
            formulaType = FormulaRegistry.defaultId();
        }
        ensureCoefficientLength();
        if (sourceAttributeId == null) {
            sourceAttributeId = "";
        }
        if (scoreboardObjective == null) {
            scoreboardObjective = "";
        }
        if (sourcePotionId == null) {
            sourcePotionId = "";
        }
    }

    // 系数数组按公式参数表补齐；只加长不截断，切回少参公式时已填的值不丢
    private void ensureCoefficientLength() {
        int need = FormulaRegistry.paramsOf(formulaType).size();
        if (coefficients == null) {
            coefficients = need > 0 ? new double[need] : new double[]{0, 0};
        } else if (need > coefficients.length) {
            coefficients = Arrays.copyOf(coefficients, need);
        }
    }

    @Override
    public void resetUniqueId() {
        this.uniqueId = UUID.randomUUID().toString();
    }

    @Override
    public void apply(LivingEntity entity) {
        ensureUniqueId();
        if (variableType == VariableType.EQUIPPED_DURATION) {
            String key = "vse_dyn_start_" + uniqueId;
            if (entity.getPersistentData().contains(key)) {
                startTick = entity.getPersistentData().getLong(key);
            } else {
                startTick = entity.level().getGameTime();
                entity.getPersistentData().putLong(key, startTick);
            }
        }
        if (variableType == VariableType.KILL_COUNT_SINCE_EQUIP) {
            String key = "vse_dynamic_kill_" + uniqueId;
            if (!entity.getPersistentData().contains(key)) {
                entity.getPersistentData().putInt(key, 0);
            }
        }
        updateModifier(entity);
    }

    @Override
    public void remove(LivingEntity entity) {
        ensureUniqueId();
        Attribute attr = resolvedAttribute();
        if (attr != null) {
            Holder<Attribute> holder = BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attr);
            AttributeHelper.removeModifier(entity, holder, modifierId());
        }
        // 将当前起始游戏刻存入持久化，以便下次恢复（脱下、退出重进等）
        if (variableType == VariableType.EQUIPPED_DURATION && startTick != null) {
            entity.getPersistentData().putLong("vse_dyn_start_" + uniqueId, startTick);
        }
        startTick = null;
        // 击杀计数不删除，保持累积
    }

    // 清除佩戴计时起点，下次穿上从 0 重新计时
    public void clearWearTimer(LivingEntity entity) {
        entity.getPersistentData().remove("vse_dyn_start_" + uniqueId);
        startTick = null;
    }

    public void updateModifier(LivingEntity entity) {
        Attribute attr = resolvedAttribute();
        if (attr == null) return;
        Holder<Attribute> holder = BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attr);
        double x = getCurrentVariable(entity);
        double y = evaluate(entity, x);
        boolean isMaxHealth = attr == Attributes.MAX_HEALTH.value();
        float oldMax = isMaxHealth ? entity.getMaxHealth() : 0;
        float oldHealth = isMaxHealth ? entity.getHealth() : 0;
        AttributeHelper.applyModifier(entity, holder, modifierId(), y, operation);
        if (isMaxHealth) {
            // 对称保比例：上限被改写时等比缩放血量
            AttributeHelper.preserveHealthRatio(entity, oldMax, oldHealth);
        } else if (entity.getHealth() > entity.getMaxHealth()) {
            entity.setHealth(entity.getMaxHealth());
        }
        if (variableType == VariableType.EQUIPPED_DURATION && startTick != null) {
            entity.getPersistentData().putLong("vse_dyn_start_" + uniqueId, startTick);
        }
    }

    public double getCurrentVariable(LivingEntity entity) {
        double raw;
        switch (variableType) {
            case GAME_TIME -> raw = entity.level().getGameTime() / 20.0;
            case DAY_TIME -> raw = (entity.level().getDayTime() % 24000) / 20.0;
            case DISTANCE_TO_SPAWN -> {
                var spawnPos = entity.level().getSharedSpawnPos();
                raw = Math.sqrt(entity.distanceToSqr(spawnPos.getX(), spawnPos.getY(), spawnPos.getZ()));
            }
            case POS_Y -> raw = entity.getY();
            case HEALTH -> raw = entity.getHealth();
            case HEALTH_PERCENT -> {
                float max = entity.getMaxHealth();
                raw = max > 0 ? (entity.getHealth() / max) * 100.0 : 0;
            }
            case FOOD -> raw = (entity instanceof Player player) ? player.getFoodData().getFoodLevel() : 0;
            case FOOD_PERCENT -> {
                raw = (entity instanceof Player player) ? (player.getFoodData().getFoodLevel() / 20.0) * 100.0 : 0;
            }
            case XP_LEVEL -> raw = (entity instanceof Player player) ? player.experienceLevel : 0;
            case EQUIPPED_DURATION -> {
                if (startTick == null) startTick = entity.level().getGameTime();
                raw = (entity.level().getGameTime() - startTick) / 20.0;
            }
            case KILL_COUNT_SINCE_EQUIP -> raw = entity.getPersistentData().getInt("vse_dynamic_kill_" + uniqueId);
            case ATTRIBUTE_VALUE -> {
                if (sourceAttributeId == null || sourceAttributeId.isEmpty()) {
                    raw = 0;
                } else {
                    ResourceLocation srcRl = ResourceLocation.tryParse(sourceAttributeId);
                    Attribute srcAttr = srcRl != null ? BuiltInRegistries.ATTRIBUTE.get(srcRl) : null;
                    if (srcAttr == null) {
                        raw = 0;
                    } else {
                        Holder<Attribute> srcHolder = BuiltInRegistries.ATTRIBUTE.wrapAsHolder(srcAttr);
                        AttributeInstance instance = entity.getAttribute(srcHolder);
                        raw = instance != null ? instance.getValue() : 0;
                    }
                }
            }
            case SCOREBOARD_VALUE -> {
                if (scoreboardObjective == null || scoreboardObjective.isEmpty()) {
                    raw = 0;
                } else {
                    var scoreboard = entity.level().getScoreboard();
                    var objective = scoreboard.getObjective(scoreboardObjective);
                    if (objective == null) {
                        raw = 0;
                    } else {
                        raw = scoreboard.getOrCreatePlayerScore(
                                net.minecraft.world.scores.ScoreHolder.forNameOnly(entity.getScoreboardName()),
                                objective).get();
                    }
                }
            }
            case POTION_LEVEL -> {
                if (sourcePotionId == null || sourcePotionId.isEmpty()) {
                    raw = 0;
                } else {
                    ResourceLocation potionRl = ResourceLocation.tryParse(sourcePotionId);
                    var effectHolder = potionRl != null
                            ? BuiltInRegistries.MOB_EFFECT.getHolder(potionRl)
                            : java.util.Optional.<Holder.Reference<MobEffect>>empty();
                    if (effectHolder.isEmpty()) {
                        raw = 0;
                    } else {
                        MobEffectInstance instance = entity.getEffect(effectHolder.get());
                        if (instance == null) {
                            raw = 0; // 玩家当前没有该药水效果，视为 0 级
                        } else {
                            raw = instance.getAmplifier() + 1; // amplifier 从 0 起，等级 = amplifier + 1
                        }
                    }
                }
            }
            default -> raw = 0;
        }
        double clipMin = resolveClip(entity, clipMinExpression, clipMinX);
        double clipMax = resolveClip(entity, clipMaxExpression, clipMaxX);
        if (!Double.isNaN(clipMin) && raw < clipMin) raw = clipMin;
        if (!Double.isNaN(clipMax) && raw > clipMax) raw = clipMax;
        return raw;
    }

    public double evaluate(LivingEntity entity, double x) {
        if (coefficients == null) return 0;
        FormulaSpec spec = FormulaRegistry.get(formulaType);
        // 公式未注册（附属 mod 被移除）时按 0 处理，不抛异常，也不影响同阶段其他效果
        if (spec == null || spec.handler() == null) return 0;
        return spec.handler().evaluate(new EvalContext(entity, x, spec));
    }

    // 把系数解析、底数解析和变量值交给公式处理器，处理器只负责数学部分
    private final class EvalContext implements FormulaContext {

        private final LivingEntity entity;
        private final double x;
        private final FormulaSpec spec;

        private EvalContext(LivingEntity entity, double x, FormulaSpec spec) {
            this.entity = entity;
            this.x = x;
            this.spec = spec;
        }

        @Override
        public double x() {
            return x;
        }

        @Override
        public double param(int index) {
            return paramOr(index, 0);
        }

        @Override
        public double paramOr(int index, double def) {
            List<FormulaParam> params = spec.params();
            if (index < 0 || index >= params.size()) return def;
            return resolveCoeff(entity, index, params.get(index).defaultValue());
        }

        @Override
        public int paramCount() {
            return spec.params().size();
        }

        @Override
        public double base() {
            return resolveBase(entity);
        }

        @Override
        public LivingEntity entity() {
            return entity;
        }
    }

    // 系数：优先表达式，未填/失败回落数值字段
    private double resolveCoeff(LivingEntity entity, int index, double def) {
        double legacy = coefficients != null && index < coefficients.length ? coefficients[index] : def;
        if (coeffExpressions == null || index >= coeffExpressions.length) return legacy;
        String expr = coeffExpressions[index];
        return ExpressionEvaluator.resolve(entity, expr, legacy);
    }

    // 底数：为空/失败回落 base
    private double resolveBase(LivingEntity entity) {
        return ExpressionEvaluator.resolve(entity, baseExpression, base);
    }

    // 截至值：未填用老数值字段；填了但失败 → NaN
    private double resolveClip(LivingEntity entity, String expression, double legacy) {
        if (expression == null || expression.isBlank()) return legacy;
        return ExpressionEvaluator.resolve(entity, expression, Double.NaN);
    }

    public static void incrementKillCount(LivingEntity entity, DynamicAttributeEffectEntry entry) {
        if (entry.variableType == VariableType.KILL_COUNT_SINCE_EQUIP) {
            String key = "vse_dynamic_kill_" + entry.uniqueId;
            int count = entity.getPersistentData().getInt(key);
            entity.getPersistentData().putInt(key, count + 1);
        }
    }

    public static void transferDynamicData(Player oldPlayer, Player newPlayer) {
        for (var active : ActiveSetTracker.getActivePhases(oldPlayer)) {
            for (EffectEntry entry : active.phase().effects) {
                if (entry instanceof DynamicAttributeEffectEntry dynEff) {
                    String startKey = "vse_dyn_start_" + dynEff.uniqueId;
                    if (oldPlayer.getPersistentData().contains(startKey)) {
                        long savedTick = oldPlayer.getPersistentData().getLong(startKey);
                        newPlayer.getPersistentData().putLong(startKey, savedTick);
                    }
                    if (dynEff.variableType == VariableType.KILL_COUNT_SINCE_EQUIP) {
                        String killKey = "vse_dynamic_kill_" + dynEff.uniqueId;
                        if (oldPlayer.getPersistentData().contains(killKey)) {
                            int count = oldPlayer.getPersistentData().getInt(killKey);
                            newPlayer.getPersistentData().putInt(killKey, count);
                        }
                    }
                }
            }
        }
    }

    @Override
    public String getDisplayText() {
        Attribute attribute = resolvedAttribute();
        String name = attribute != null ? Component.translatable(attribute.getDescriptionId()).getString() : attributeId;

        if (Minecraft.getInstance().player != null) {
            AttributeInstance instance = null;
            if (attribute != null) {
                Holder<Attribute> holder = BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attribute);
                instance = Minecraft.getInstance().player.getAttribute(holder);
            }
            if (instance != null) {
                AttributeModifier mod = instance.getModifier(modifierId());
                if (mod != null) {
                    double currentAmount = mod.amount();
                    return Component.translatable("visual_set_edit.gui.effect.dynamic_attribute.current", name, String.format("%.2f", currentAmount)).getString();
                }
            }
        }

        String varName;
        if (variableType == VariableType.ATTRIBUTE_VALUE && !sourceAttributeId.isEmpty()) {
            ResourceLocation srcRl = ResourceLocation.tryParse(sourceAttributeId);
            Attribute srcAttr = srcRl != null ? BuiltInRegistries.ATTRIBUTE.get(srcRl) : null;
            varName = srcAttr != null ? Component.translatable(srcAttr.getDescriptionId()).getString() : sourceAttributeId;
        } else if (variableType == VariableType.SCOREBOARD_VALUE) {
            varName = scoreboardObjective.isEmpty()
                    ? Component.translatable("visual_set_edit.gui.effect.dynamic_attribute.var.SCOREBOARD_VALUE").getString()
                    : scoreboardObjective;
        } else if (variableType == VariableType.POTION_LEVEL) {
            MobEffect sourceEffect = null;
            if (!sourcePotionId.isEmpty()) {
                ResourceLocation potionRl = ResourceLocation.tryParse(sourcePotionId);
                var effectHolder = potionRl != null
                        ? BuiltInRegistries.MOB_EFFECT.getHolder(potionRl)
                        : java.util.Optional.<Holder.Reference<MobEffect>>empty();
                if (effectHolder.isPresent()) sourceEffect = effectHolder.get().value();
            }
            varName = sourceEffect != null
                    ? Component.translatable(sourceEffect.getDescriptionId()).getString()
                    : Component.translatable("visual_set_edit.gui.effect.dynamic_attribute.var.POTION_LEVEL").getString();
        } else {
            varName = Component.translatable("visual_set_edit.gui.effect.dynamic_attribute.var." + variableType.name()).getString();
        }

        return Component.translatable("visual_set_edit.gui.effect.dynamic_attribute.display", name, varName).getString();
    }
}

package com.sal_fish.visual_set_edit.data.condition;

import com.google.gson.annotations.Expose;
import com.sal_fish.visual_set_edit.api.ConditionFieldSpec;
import com.sal_fish.visual_set_edit.util.ExpressionEvaluator;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public class PlayerStateCondition extends Condition {
    @Expose public String field;
    @Expose public String comparator;
    @Expose public String value;
    @Expose public int effectAmplifier = -1; // 仅 HAS_EFFECT 使用：要求的药水等级（amplifier），-1 = 不要求等级

    public PlayerStateCondition() { this.type = "player_state"; }

    @Override
    public boolean requiresPlayer() {
        ConditionFieldSpec spec = ConditionFieldRegistry.get("player_state", field);
        if (spec != null) return ConditionFieldRegistry.requiresPlayer(spec);
        return "FOOD".equals(field) || "XP_LEVEL".equals(field) || "FLYING".equals(field);
    }

    @Override
    public boolean test(LivingEntity entity) {
        // 布尔字段不看 value，先于表达式分支处理：旧存档里残留的 value 不会干扰判定
        Boolean booleanField = testBooleanField(entity);
        if (booleanField != null) return booleanField;
        if (ExpressionEvaluator.looksLikeExpression(value)) {
            double target = ExpressionEvaluator.resolveThreshold(entity, value);
            return Double.isFinite(target) && testDynamic(entity, target);
        }
        try {
            return switch (field) {
                case "HEALTH" -> comparePercentageOrAbsolute(
                        (int) entity.getHealth(), entity.getMaxHealth(), comparator, value);
                case "FOOD" -> entity instanceof Player player &&
                        comparePercentageOrAbsolute(
                                player.getFoodData().getFoodLevel(), 20, comparator, value);
                case "ARMOR" -> compareAbsolute(entity.getArmorValue(), comparator, value);
                case "XP_LEVEL" -> entity instanceof Player player &&
                        compareAbsolute(player.experienceLevel, comparator, value);
                case "HAS_EFFECT" -> {
                    ResourceLocation rl = ResourceLocation.tryParse(value == null ? "" : value.trim());
                    var effectHolder = rl != null
                            ? BuiltInRegistries.MOB_EFFECT.getHolder(rl)
                            : java.util.Optional.<Holder.Reference<MobEffect>>empty();
                    if (effectHolder.isEmpty()) yield false;
                    boolean has = entity.hasEffect(effectHolder.get());
                    boolean matched;
                    if (effectAmplifier < 0) {
                        matched = has;
                    } else {
                        MobEffectInstance inst = has ? entity.getEffect(effectHolder.get()) : null;
                        matched = inst != null && compareAbsolute(
                                inst.getAmplifier(), levelOperator(comparator), String.valueOf(effectAmplifier));
                    }
                    // 不等号对整个判定取反
                    yield "NEQ".equals(comparator) != matched;
                }
                case "FALL_DISTANCE" -> compareAbsolute((int) entity.fallDistance, comparator, value);
                case "TAG" -> {
                    boolean hasTag = entity.getTags().contains(value);
                    yield "NEQ".equals(comparator) != hasTag;
                }
                case "IS_HURT" -> {
                    int windowSec = 0;
                    float threshold = 0;
                    if (value != null && !value.isEmpty()) {
                        String[] parts = value.split(",");
                        if (parts.length >= 1 && !parts[0].isEmpty()) {
                            windowSec = Integer.parseInt(parts[0].trim());
                        }
                        if (parts.length >= 2 && !parts[1].isEmpty()) {
                            threshold = Float.parseFloat(parts[1].trim());
                        }
                    }

                    Long lastHurt = com.sal_fish.visual_set_edit.event.SetEventHandler.getLastHurtTick(entity);
                    if (lastHurt == null) yield false;

                    // 时间窗口检查
                    if (windowSec > 0) {
                        long currentTick = entity.level().getGameTime();
                        if ((currentTick - lastHurt) > windowSec * 20L) yield false;
                    }

                    // 伤害阈值检查
                    if (threshold > 0) {
                        Float amount = com.sal_fish.visual_set_edit.event.SetEventHandler.getLastHurtAmount(entity);
                        if (amount == null || amount < threshold) yield false;
                    }

                    yield true;
                }
                default -> ConditionFieldRegistry.test("player_state", entity, field, comparator, value);
            };
        } catch (NumberFormatException e) {
            return false;
        }
    }

    // 布尔状态字段：不看 value，只认 NEQ 取反。返回 null 表示不是布尔字段
    private Boolean testBooleanField(LivingEntity entity) {
        return switch (field == null ? "" : field) {
            case "SUBMERGED" -> comparedBoolean(entity.isInWaterOrBubble(), comparator);
            case "ON_GROUND" -> comparedBoolean(entity.onGround(), comparator);
            case "ON_FIRE" -> comparedBoolean(entity.isOnFire(), comparator);
            case "IN_LAVA" -> comparedBoolean(entity.isInLava(), comparator);
            case "SNEAKING" -> comparedBoolean(entity.isCrouching(), comparator);
            case "SPRINTING" -> comparedBoolean(entity.isSprinting(), comparator);
            case "SWIMMING" -> comparedBoolean(entity.isSwimming(), comparator);
            case "ON_WALL" -> comparedBoolean(entity.onClimbable(), comparator);
            case "FLYING" -> comparedBoolean(entity instanceof Player player && player.getAbilities().flying, comparator);
            case "SLEEPING" -> comparedBoolean(entity.isSleeping(), comparator);
            case "RIDING" -> comparedBoolean(entity.isPassenger(), comparator);
            default -> null;
        };
    }

    // 布尔比较：只有 NEQ 取反，其余比较符一律按"是"处理
    private static boolean comparedBoolean(boolean actual, String comparator) {
        return "NEQ".equals(comparator) != actual;
    }

    // 布尔字段集合，供 GUI 判断是否只给 EQ / NEQ 两档比较符
    public static final java.util.Set<String> BOOLEAN_FIELDS = java.util.Set.of(
            "SUBMERGED", "ON_GROUND", "ON_FIRE", "IN_LAVA",
            "SNEAKING", "SPRINTING", "SWIMMING", "ON_WALL",
            "FLYING", "SLEEPING", "RIDING");

    // 仅数值型字段，按绝对值比较（不再套 "50%" 百分比语义）
    private boolean testDynamic(LivingEntity entity, double target) {
        float t = (float) target;
        return switch (field) {
            case "HEALTH" -> compareFloat(entity.getHealth(), comparator, t);
            case "FOOD" -> entity instanceof Player player &&
                    compareFloat(player.getFoodData().getFoodLevel(), comparator, t);
            case "ARMOR" -> compareFloat(entity.getArmorValue(), comparator, t);
            case "XP_LEVEL" -> entity instanceof Player player &&
                    compareFloat(player.experienceLevel, comparator, t);
            case "FALL_DISTANCE" -> compareFloat(entity.fallDistance, comparator, t);
            default -> ConditionFieldRegistry.testDynamic("player_state", entity, field, comparator, t);
        };
    }

    //工具方法
    /** 支持 "50%" 格式的百分比比较，也支持纯数字的绝对值比较 */
    private boolean comparePercentageOrAbsolute(int current, float max, String comp, String val) {
        if (val.endsWith("%")) {
            int percent = Integer.parseInt(val.substring(0, val.length() - 1));
            float currentPercent = (max > 0) ? (current / max) * 100 : 0;
            return compareFloat(currentPercent, comp, percent);
        } else {
            return compareAbsolute(current, comp, val);
        }
    }

    /** 整数绝对值比较 */
    private boolean compareAbsolute(int actual, String comp, String val) {
        int target = Integer.parseInt(val);
        return switch (comp) {
            case "EQ" -> actual == target;
            case "NEQ" -> actual != target;
            case "GT" -> actual > target;
            case "LT" -> actual < target;
            case "GTE" -> actual >= target;
            case "LTE" -> actual <= target;
            default -> false;
        };
    }

    /** 浮点数比较，用于百分比 */
    private boolean compareFloat(float actual, String comp, float target) {
        return switch (comp) {
            case "EQ" -> actual == target;
            case "NEQ" -> actual != target;
            case "GT" -> actual > target;
            case "LT" -> actual < target;
            case "GTE" -> actual >= target;
            case "LTE" -> actual <= target;
            default -> false;
        };
    }

    // 不等号只对整句取反，等级比较恒按"等于"；其余比较符原样使用，未知值按等于处理
    private static String levelOperator(String comparator) {
        if ("NEQ".equals(comparator)) return "EQ";
        return switch (comparator == null ? "" : comparator) {
            case "GT", "GTE", "LT", "LTE" -> comparator;
            default -> "EQ";
        };
    }

    // 等级比较符的显示符号
    private static String operatorSymbol(String comparator) {
        return ConditionText.op(comparator);
    }

    // 药水效果名走原版描述键，取不到时回退 id
    private static String effectDisplayName(String rawId) {
        if (rawId == null) return "";
        String trimmed = rawId.trim();
        if (trimmed.isEmpty()) return "";
        ResourceLocation id = ResourceLocation.tryParse(trimmed);
        if (id == null) return trimmed;
        MobEffect effect = BuiltInRegistries.MOB_EFFECT.get(id);
        return effect != null
                ? Component.translatable(effect.getDescriptionId()).getString()
                : id.toString();
    }

    @Override
    public String getDisplayText() {
        ConditionFieldSpec spec = ConditionFieldRegistry.get("player_state", field);
        if (spec != null) return ConditionFieldRegistry.describe(spec, comparator, value);

        String name = ConditionText.field("player_state", field);
        boolean negate = "NEQ".equals(comparator);

        // 布尔状态按「是 / 否」显示，不再露出 == true 这种写法
        if (field != null && BOOLEAN_FIELDS.contains(field)) {
            return negate
                    ? ConditionText.tr("visual_set_edit.tooltip.cond.negate", "不" + name, name)
                    : name;
        }

        if ("HAS_EFFECT".equals(field)) {
            String effect = effectDisplayName(value);
            if (effect.isEmpty()) {
                return negate
                        ? ConditionText.tr("visual_set_edit.tooltip.cond.effect.any.not", "不拥有任何药水效果")
                        : ConditionText.tr("visual_set_edit.tooltip.cond.effect.any", "拥有任意药水效果");
            }
            // effectAmplifier = -1 表示不看等级；>= 0 时按存储值 +1 显示成游戏内等级
            if (effectAmplifier < 0) {
                return negate
                        ? ConditionText.tr("visual_set_edit.tooltip.cond.effect.not",
                        "不拥有 " + effect + " 效果", effect)
                        : ConditionText.tr("visual_set_edit.tooltip.cond.effect",
                        "拥有 " + effect + " 效果", effect);
            }
            // 等级比较统一按 levelOperator：不等号是整句取反，不再对等级取反
            String level = String.valueOf(effectAmplifier + 1);
            String levelOp = operatorSymbol(levelOperator(comparator));
            return negate
                    ? ConditionText.tr("visual_set_edit.tooltip.cond.effect.level.not",
                    "不拥有 " + effect + " 效果（等级 " + levelOp + level + "）",
                    effect, levelOp, level)
                    : ConditionText.tr("visual_set_edit.tooltip.cond.effect.level",
                    "拥有 " + effect + " 效果（等级 " + levelOp + level + "）",
                    effect, levelOp, level);
        }

        if ("IS_HURT".equals(field)) {
            String[] parts = value == null ? new String[0] : value.split(",");
            String window = parts.length > 0 ? parts[0].trim() : "";
            String threshold = parts.length > 1 ? parts[1].trim() : "";
            if (!window.isEmpty() && !threshold.isEmpty()) {
                return ConditionText.tr("visual_set_edit.tooltip.cond.hurt.threshold",
                        "最近 " + window + " 秒内受击，单次伤害 ≥ " + threshold, window, threshold);
            }
            if (!window.isEmpty()) {
                return ConditionText.tr("visual_set_edit.tooltip.cond.hurt",
                        "最近 " + window + " 秒内受击", window);
            }
            if (!threshold.isEmpty()) {
                return ConditionText.tr("visual_set_edit.tooltip.cond.hurt.amount",
                        "受击伤害 ≥ " + threshold, threshold);
            }
            return ConditionText.tr("visual_set_edit.tooltip.cond.hurt.any", "最近受击");
        }

        if ("TAG".equals(field)) {
            String tag = value == null ? "" : value.trim();
            return negate
                    ? ConditionText.tr("visual_set_edit.tooltip.cond.tag.not",
                    "不带标签 " + tag, tag)
                    : ConditionText.tr("visual_set_edit.tooltip.cond.tag",
                    "带有标签 " + tag, tag);
        }

        String val = value == null ? "" : value.trim();
        if (val.isEmpty()) return name;
        return name + " " + ConditionText.op(comparator) + " " + val;
    }
}

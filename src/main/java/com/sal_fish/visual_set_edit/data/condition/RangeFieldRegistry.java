package com.sal_fish.visual_set_edit.data.condition;

import com.sal_fish.visual_set_edit.integration.IModIntegration;
import com.sal_fish.visual_set_edit.integration.IntegrationManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.ToDoubleFunction;

// 区间条件的字段表：GUI 字段下拉与判定共用同一张表，避免界面与求值各写一套导致漂移
public final class RangeFieldRegistry {

    // getter 抛异常或返回 NaN 时，该条件按不成立处理（缺整合包依赖的情况走这条）
    public record Field(String id, ToDoubleFunction<LivingEntity> getter,
                        boolean requiresPlayer, BooleanSupplier available) {
        public boolean isAvailable() {
            return available == null || available.getAsBoolean();
        }
    }

    private static final Map<String, Field> BY_ID = new LinkedHashMap<>();

    static {
        field("HEALTH", LivingEntity::getHealth, false, null);
        field("HEALTH_PERCENT", e -> {
            float max = e.getMaxHealth();
            return max > 0 ? e.getHealth() / (double) max * 100.0 : 0.0;
        }, false, null);
        field("MAX_HEALTH", LivingEntity::getMaxHealth, false, null);
        field("ARMOR", LivingEntity::getArmorValue, false, null);
        field("ARMOR_TOUGHNESS", e -> e.getAttributeValue(Attributes.ARMOR_TOUGHNESS), false, null);
        field("ABSORPTION", LivingEntity::getAbsorptionAmount, false, null);
        // 饥饿值 / 饱和度 / 经验等级只有玩家有，非玩家按 0 处理（与快照哈希口径一致）
        field("FOOD", e -> e instanceof Player p ? p.getFoodData().getFoodLevel() : 0.0, true, null);
        field("SATURATION", e -> e instanceof Player p ? p.getFoodData().getSaturationLevel() : 0.0, true, null);
        field("AIR", LivingEntity::getAirSupply, false, null);
        field("XP_LEVEL", e -> e instanceof Player p ? p.experienceLevel : 0.0, true, null);
        field("FALL_DISTANCE", e -> e.fallDistance, false, null);
        field("X", LivingEntity::getX, false, null);
        field("Y", LivingEntity::getY, false, null);
        field("Z", LivingEntity::getZ, false, null);
        // 当日时间取模到 [0, 24000)，不做跨午夜环绕：min 必须不大于 max，跨零点请用复合条件
        field("TIME_OF_DAY", e -> {
            long t = e.level().getDayTime() % 24000L;
            return (double) (t < 0 ? t + 24000L : t);
        }, false, null);
        field("DAY_COUNT", e -> (double) (e.level().getDayTime() / 24000L), false, null);
        field("HORIZONTAL_SPEED", e -> {
            Vec3 v = e.getDeltaMovement();
            return Math.sqrt(v.x * v.x + v.z * v.z);
        }, false, null);
        field("VERTICAL_SPEED", e -> e.getDeltaMovement().y, false, null);
        // 法力：铁魔法未加载时该字段既不进下拉，求值也返回 NaN（条件不成立）
        field("MANA", e -> {
            if (!IntegrationManager.isIronSpellsLoaded()) return Double.NaN;
            IModIntegration is = IntegrationManager.getIronSpells();
            return is != null ? is.getMana(e) : Double.NaN;
        }, false, IntegrationManager::isIronSpellsLoaded);
    }

    private static void field(String id, ToDoubleFunction<LivingEntity> getter,
                              boolean requiresPlayer, BooleanSupplier available) {
        BY_ID.put(id, new Field(id, getter, requiresPlayer, available));
    }

    private RangeFieldRegistry() {}

    // 未注册或该字段在当前环境不可用时返回 null
    public static Field get(String id) {
        if (id == null) return null;
        Field f = BY_ID.get(id);
        return f != null && f.isAvailable() ? f : null;
    }

    // 当前环境可用的字段 id，顺序即下拉顺序
    public static List<String> ids() {
        List<String> ids = new ArrayList<>();
        for (Field f : BY_ID.values()) {
            if (f.isAvailable()) ids.add(f.id());
        }
        return ids;
    }
}

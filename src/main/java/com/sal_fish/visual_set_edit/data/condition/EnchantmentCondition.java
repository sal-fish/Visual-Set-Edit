package com.sal_fish.visual_set_edit.data.condition;

import com.google.gson.annotations.Expose;
import com.sal_fish.visual_set_edit.api.SlotProvider;
import com.sal_fish.visual_set_edit.data.SlotProviderRegistry;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// 附魔条件：读取指定槽位的物品，按设定附魔的等级比较
public class EnchantmentCondition extends Condition {

    @Expose public String slot = "MAINHAND";
    @Expose public String enchantmentId = "";
    /** -1 = 任意等级（只判断有无）；>= 0 时要求先拥有该附魔再比等级 */
    @Expose public int level = -1;
    @Expose public String comparator = "EQ";

    public EnchantmentCondition() { this.type = "enchantment"; }

    @Override
    public boolean test(LivingEntity entity) {
        Holder<Enchantment> enchantment = resolveEnchantment(entity, enchantmentId);
        if (enchantment == null) return false;
        // 槽位里任一物品满足即通过（curios 同类型可能有多格）
        for (ItemStack stack : stacksInSlot(entity, slot)) {
            int actual = stack.getEnchantmentLevel(enchantment);
            if (matches(actual, comparator, level)) return true;
        }
        return false;
    }

    /**
     * 等级判定。
     * target = -1 表示「任意等级」：EQ / 未知比较符 = 拥有该附魔（等级不限），NEQ = 不拥有该附魔，
     * GT / GTE = 拥有（实际等级必然大于 -1），LT / LTE = 永不成立。
     * target >= 0 时一律先要求拥有该附魔，再按比较符比等级。
     */
    static boolean matches(int actual, String comparator, int target) {
        boolean has = actual > 0;
        String op = comparator == null ? "" : comparator;
        if (target < 0) {
            return switch (op) {
                case "NEQ" -> !has;
                case "LT", "LTE" -> false;
                default -> has;
            };
        }
        if (!has) return false;
        return switch (op) {
            case "NEQ" -> actual != target;
            case "GT" -> actual > target;
            case "GTE" -> actual >= target;
            case "LT" -> actual < target;
            case "LTE" -> actual <= target;
            default -> actual == target;
        };
    }

    // 1.21 起附魔是数据驱动注册表，只能从世界的 registryAccess 里取 Holder
    private static Holder<Enchantment> resolveEnchantment(LivingEntity entity, String rawId) {
        if (entity == null || rawId == null) return null;
        String trimmed = rawId.trim();
        if (trimmed.isEmpty()) return null;
        ResourceLocation id = ResourceLocation.tryParse(trimmed);
        if (id == null) return null;

        var access = entity.level().registryAccess();
        var registry = access.registry(Registries.ENCHANTMENT);
        if (registry.isEmpty()) return null;
        Registry<Enchantment> reg = registry.get();
        return reg.getHolder(id).orElse(null);
    }

    // 取槽位里的全部物品：原版槽位单件，provider 槽位走注册表（:any 遍历该来源全部槽位）
    private static List<ItemStack> stacksInSlot(LivingEntity entity, String slotKey) {
        if (entity == null || slotKey == null || slotKey.isEmpty()) return Collections.emptyList();

        String providerId = SlotProviderRegistry.providerIdOf(slotKey);
        if (providerId != null) {
            SlotProvider provider = SlotProviderRegistry.get(providerId);
            if (provider == null) return Collections.emptyList();

            if (SlotProviderRegistry.isAnyKey(slotKey)) {
                List<ItemStack> all = new ArrayList<>();
                List<String> ids = provider.slotIds(entity);
                if (ids != null) {
                    for (String id : ids) {
                        List<ItemStack> found = provider.stacks(entity, id);
                        if (found != null) all.addAll(found);
                    }
                }
                return all;
            }

            List<ItemStack> found = provider.stacks(entity, SlotProviderRegistry.slotIdOf(slotKey));
            return found != null ? found : Collections.emptyList();
        }

        ItemStack stack = switch (slotKey) {
            case "HEAD" -> entity.getItemBySlot(EquipmentSlot.HEAD);
            case "CHEST" -> entity.getItemBySlot(EquipmentSlot.CHEST);
            case "LEGS" -> entity.getItemBySlot(EquipmentSlot.LEGS);
            case "FEET" -> entity.getItemBySlot(EquipmentSlot.FEET);
            case "MAINHAND" -> entity.getItemBySlot(EquipmentSlot.MAINHAND);
            case "OFFHAND" -> entity.getItemBySlot(EquipmentSlot.OFFHAND);
            default -> ItemStack.EMPTY;
        };
        return stack.isEmpty() ? Collections.emptyList() : List.of(stack);
    }

    // 槽位显示名：原版 6 槽 → curios / 第三方来源 → 任意槽位
    public static String slotDisplayName(String slotKey) {
        if (slotKey == null || slotKey.isEmpty()) return "?";
        String providerId = SlotProviderRegistry.providerIdOf(slotKey);
        if (providerId != null) {
            String slotId = SlotProviderRegistry.slotIdOf(slotKey);
            if (SlotProviderRegistry.isAnyKey(slotKey)) {
                String any = Component.translatable("visual_set_edit.slot.any").getString();
                return "curios".equals(providerId) ? any : any + " (" + providerId + ")";
            }
            SlotProvider provider = SlotProviderRegistry.get(providerId);
            String displayKey = provider != null ? provider.slotDisplayName(slotId) : null;
            if (displayKey != null) return Component.translatable(displayKey).getString();
            if ("curios".equals(providerId)) {
                return Component.translatable("curios.identifier." + slotId).getString();
            }
            return providerId + ":" + slotId;
        }
        return Component.translatable("visual_set_edit.slot." + slotKey.toLowerCase()).getString();
    }

    // 附魔名走原版描述键（enchantment.<ns>.<path>），取不到回退 id
    public static String enchantmentDisplayName(String rawId) {
        return ConditionText.entry("enchantment", rawId);
    }

    @Override
    public String getDisplayText() {
        String slotName = slotDisplayName(slot);
        String enchName = enchantmentDisplayName(enchantmentId);
        if (enchName.isEmpty()) return slotName;

        String op = comparator == null ? "" : comparator;
        if (level < 0) {
            return switch (op) {
                case "NEQ" -> ConditionText.tr("visual_set_edit.tooltip.cond.enchant.not",
                        slotName + " 没有 " + enchName, slotName, enchName);
                case "LT", "LTE" -> ConditionText.tr("visual_set_edit.tooltip.cond.enchant.never",
                        slotName + " 永不成立", slotName);
                default -> ConditionText.tr("visual_set_edit.tooltip.cond.enchant",
                        slotName + " 带有 " + enchName, slotName, enchName);
            };
        }
        return ConditionText.tr("visual_set_edit.tooltip.cond.enchant.level",
                slotName + " 带有 " + enchName + "（等级 " + ConditionText.op(op) + level + "）",
                slotName, enchName, ConditionText.op(op), String.valueOf(level));
    }
}

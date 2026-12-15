package com.sal_fish.visual_set_edit.data.condition;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * 条件在物品 tooltip 与条件列表里的显示文本。
 * 翻译键分三层查找：tooltip 专用句式 → GUI 字段名 → 原始 id，
 * 缺翻译时 Component.translatable 会原样回显 key（且不套参数），据此判断并逐层回退。
 */
public final class ConditionText {

    private ConditionText() {}

    // 缺键时原样回显 key，此时返回 fallback（fallback 可以是 null，表示没有可用文案）
    public static String tr(String key, String fallback, Object... args) {
        String text = Component.translatable(key, args).getString();
        return text.equals(key) ? fallback : text;
    }

    // 字段名：tooltip 专用键 → GUI 字段键 → 原始 id；字段缺失时用 ? 占位，避免出现空名词句
    public static String field(String condType, String fieldId) {
        String id = fieldId == null ? "" : fieldId;
        if (id.isEmpty()) return "?";

        String tipKey = "visual_set_edit.tooltip.cond.field." + condType + "." + id;
        String tip = Component.translatable(tipKey).getString();
        if (!tip.equals(tipKey)) return tip;

        String guiKey = "visual_set_edit.gui.condition.field." + condType + "." + id;
        String gui = Component.translatable(guiKey).getString();
        return gui.equals(guiKey) ? id : gui;
    }

    // 比较符符号，未知值按等号
    public static String op(String comparator) {
        return switch (comparator == null ? "" : comparator) {
            case "NEQ" -> "≠";
            case "GT" -> ">";
            case "GTE" -> "≥";
            case "LT" -> "<";
            case "LTE" -> "≤";
            default -> "=";
        };
    }

    // 数值：整数值不带小数点（10 而不是 10.0），与区间边界显示同一口径
    public static String num(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return String.valueOf(v);
        if (v == Math.floor(v) && Math.abs(v) < 1.0e15) return String.valueOf((long) v);
        return String.valueOf(v);
    }

    // 枚举值（天气等固定档）：tooltip 专用键 → GUI 键 → 原值
    public static String enumValue(String path, String id) {
        String value = id == null ? "" : id;

        String tipKey = "visual_set_edit.tooltip.cond." + path + "." + value;
        String tip = Component.translatable(tipKey).getString();
        if (!tip.equals(tipKey)) return tip;

        String guiKey = "visual_set_edit.gui.condition." + path + "." + value;
        String gui = Component.translatable(guiKey).getString();
        return gui.equals(guiKey) ? value : gui;
    }

    // 注册表条目名：社区资源包惯例键 <kind>.<命名空间>.<路径> → VSE 自带兜底键 → 原始 id
    public static String entry(String kind, String rawId) {
        if (rawId == null) return "";
        String trimmed = rawId.trim();
        if (trimmed.isEmpty()) return trimmed;

        ResourceLocation id = ResourceLocation.tryParse(trimmed);
        if (id == null) return trimmed;

        // 结构/群系等指南针类资源包用的正是这套键，路径里的 / 要换成 .
        String suffix = id.getNamespace() + "." + id.getPath().replace('/', '.');
        String communityKey = kind + "." + suffix;
        String community = Component.translatable(communityKey).getString();
        if (!community.equals(communityKey)) return community;

        String ownKey = "visual_set_edit.name." + kind + "." + suffix;
        String own = Component.translatable(ownKey).getString();
        return own.equals(ownKey) ? id.toString() : own;
    }
}

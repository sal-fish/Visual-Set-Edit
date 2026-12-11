package com.sal_fish.visual_set_edit.data.condition;

import com.google.gson.annotations.Expose;
import net.minecraft.world.entity.LivingEntity;

/**
 * 区间条件：字段取值落在 [min, max] 内则通过。
 * comparator 只取 EQ / NEQ —— EQ 表示「在区间内通过」，NEQ 表示「在区间外通过」。
 * min / max 为 null 表示该侧无边界（单边区间）；两侧都为 null 时条件恒成立。
 * 上下限填反（min > max）不报错，判定时按小值/大值归一。
 */
public class RangeCondition extends Condition {
    @Expose public String field;
    @Expose public String comparator = "EQ";
    @Expose public Double min;
    @Expose public Double max;

    public RangeCondition() { this.type = "range"; }

    @Override
    public boolean requiresPlayer() {
        RangeFieldRegistry.Field f = RangeFieldRegistry.get(field);
        return f != null && f.requiresPlayer();
    }

    @Override
    public boolean test(LivingEntity entity) {
        RangeFieldRegistry.Field f = RangeFieldRegistry.get(field);
        if (f == null) return false;

        double actual;
        try {
            actual = f.getter().applyAsDouble(entity);
        } catch (Throwable t) {
            // 缺少联动模组、属性未注册等异常情况：按不成立处理
            return false;
        }
        if (Double.isNaN(actual)) return false;

        boolean inside = inRange(actual, min, max);
        return "NEQ".equals(comparator) ? !inside : inside;
    }

    // 闭区间判定；null 视为该侧无穷；min > max 时自动归一
    public static boolean inRange(double actual, Double min, Double max) {
        double lo = min != null ? min : Double.NEGATIVE_INFINITY;
        double hi = max != null ? max : Double.POSITIVE_INFINITY;
        if (lo > hi) {
            double swap = lo;
            lo = hi;
            hi = swap;
        }
        return actual >= lo && actual <= hi;
    }

    // 输入框文本转边界值：空串、非法数字、NaN、无穷一律视为「该侧无边界」
    public static Double parseBound(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;
        try {
            double v = Double.parseDouble(s);
            return Double.isFinite(v) ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // 边界显示：整数值不带小数点（10 而不是 10.0），null 显示为空
    public static String formatBound(Double v) {
        return v == null ? "" : ConditionText.num(v);
    }

    @Override
    public String getDisplayText() {
        String name = ConditionText.field("range", field);
        boolean negate = "NEQ".equals(comparator);

        // 两侧都不设边界：不取反时恒成立，取反后恒不成立，两条都如实说明
        if (min == null && max == null) {
            return negate
                    ? ConditionText.tr("visual_set_edit.tooltip.cond.range.never",
                    name + " 永不成立", name)
                    : ConditionText.tr("visual_set_edit.tooltip.cond.range.any",
                    name + " 任意", name);
        }

        // 上下限填反时按小值/大值归一，与判定口径保持一致（原来显示会照抄填反的顺序）
        double a = min != null ? min : max;
        double b = max != null ? max : min;
        double low = Math.min(a, b);
        double high = Math.max(a, b);

        if (min != null && max != null) {
            String loText = ConditionText.num(low);
            String hiText = ConditionText.num(high);
            return negate
                    ? ConditionText.tr("visual_set_edit.tooltip.cond.range.both.negate",
                    name + " 不在 " + loText + " ~ " + hiText, name, loText, hiText)
                    : ConditionText.tr("visual_set_edit.tooltip.cond.range.both",
                    name + " " + loText + " ~ " + hiText, name, loText, hiText);
        }

        String bound = ConditionText.num(min != null ? low : high);
        if (min != null) {
            // 只有下限：成立是"不低于"，取反后是"低于"
            return negate
                    ? ConditionText.tr("visual_set_edit.tooltip.cond.range.lt",
                    name + " < " + bound, name, bound)
                    : ConditionText.tr("visual_set_edit.tooltip.cond.range.gte",
                    name + " ≥ " + bound, name, bound);
        }
        // 只有上限：成立是"不高于"，取反后是"高于"
        return negate
                ? ConditionText.tr("visual_set_edit.tooltip.cond.range.gt",
                name + " > " + bound, name, bound)
                : ConditionText.tr("visual_set_edit.tooltip.cond.range.lte",
                name + " ≤ " + bound, name, bound);
    }
}

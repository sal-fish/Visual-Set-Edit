package com.sal_fish.visual_set_edit.api;

import net.minecraft.network.chat.Component;

// 公式参数描述：key 是界面上显示的名字，defaultValue 是系数缺位时的回落值
public final class FormulaParam {

    private final String key;
    private final Component label;
    private final double defaultValue;

    private FormulaParam(String key, Component label, double defaultValue) {
        this.key = key == null ? "" : key;
        this.label = label;
        this.defaultValue = defaultValue;
    }

    // 显示名用 key 本身，缺省值 0
    public static FormulaParam of(String key) {
        return new FormulaParam(key, null, 0);
    }

    // 显示名用 key 本身
    public static FormulaParam of(String key, double defaultValue) {
        return new FormulaParam(key, null, defaultValue);
    }

    // 自定义显示名；外部 mod 要本地化参数名时传 Component.translatable
    public static FormulaParam of(String key, Component label, double defaultValue) {
        return new FormulaParam(key, label, defaultValue);
    }

    // 参数名，也用于界面控件的叙述文本
    public String key() { return key; }

    // 系数数组缺位或解析失败时的回落值
    public double defaultValue() { return defaultValue; }

    // 界面标签；未指定时回落到 key
    public Component label() {
        return label != null ? label : Component.literal(key);
    }
}

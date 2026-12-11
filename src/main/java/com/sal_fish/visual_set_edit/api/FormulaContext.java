package com.sal_fish.visual_set_edit.api;

import net.minecraft.world.entity.LivingEntity;

// 求值上下文：系数已由 VSE 解析过 %属性id% 与四则运算，公式只需做纯数学
public interface FormulaContext {

    // 变量的当前值，已按 clipMin / clipMax 裁剪
    double x();

    // 第 index 个系数的解析结果；越界或解析失败时取该参数的缺省值
    double param(int index);

    // 与 param 相同，越界时返回 def
    double paramOr(int index, double def);

    // 本公式声明的参数个数
    int paramCount();

    // 底数；只有声明了 baseRowBefore 的内置公式有意义，其余返回 0
    double base();

    // 持有该效果的实体，服务端求值，客户端界面取当前值时不保证非空
    LivingEntity entity();
}

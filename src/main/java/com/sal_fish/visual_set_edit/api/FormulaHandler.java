package com.sal_fish.visual_set_edit.api;

// 公式求值：只做数学运算，不要在这里改实体状态或挂效果
@FunctionalInterface
public interface FormulaHandler {

    double evaluate(FormulaContext ctx);
}

package com.sal_fish.visual_set_edit.api;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

// 公式描述：id + 显示名 + 参数表 + 求值器，外部通过 VseApi.registerFormula 注册
public final class FormulaSpec {

    private final String id;
    private final Component displayName;
    private final List<FormulaParam> params;
    private final int baseRowBefore;
    private final BooleanSupplier available;
    private final FormulaHandler handler;

    private FormulaSpec(String id, Component displayName, List<FormulaParam> params,
                        int baseRowBefore, BooleanSupplier available, FormulaHandler handler) {
        this.id = id;
        this.displayName = displayName;
        this.params = params;
        this.baseRowBefore = baseRowBefore;
        this.available = available;
        this.handler = handler;
    }

    public static Builder builder(String id) {
        return new Builder(id);
    }

    // 存入预设 JSON 的 formulaType 值；内置沿用 LINEAR 这类大写名，外部建议 <modid>:<name>
    public String id() { return id; }

    // 下拉里显示的名字
    public Component displayName() { return displayName; }

    // 参数表：索引即 coefficients[] 的下标，界面按此生成对应数量的输入框
    public List<FormulaParam> params() { return params; }

    // 底数行插在第几个参数之前；-1 表示没有底数行。内置指数/对数公式为 1
    public int baseRowBefore() { return baseRowBefore; }

    // 依赖判定，为 null 视为始终可用；只影响下拉候选，不影响已存数据的求值
    public BooleanSupplier available() { return available; }

    public FormulaHandler handler() { return handler; }

    public static final class Builder {

        private final String id;
        private Component displayName;
        private final List<FormulaParam> params = new ArrayList<>();
        private int baseRowBefore = -1;
        private BooleanSupplier available;
        private FormulaHandler handler;

        private Builder(String id) {
            this.id = id;
        }

        public Builder displayName(Component displayName) {
            this.displayName = displayName;
            return this;
        }

        // 追加一个参数，缺省值 0
        public Builder param(String key) {
            params.add(FormulaParam.of(key));
            return this;
        }

        // 追加一个参数
        public Builder param(String key, double defaultValue) {
            params.add(FormulaParam.of(key, defaultValue));
            return this;
        }

        // 追加一个参数，自定义显示名
        public Builder param(FormulaParam param) {
            if (param != null) params.add(param);
            return this;
        }

        // 底数行位置，见 baseRowBefore()
        public Builder baseRowBefore(int index) {
            this.baseRowBefore = index;
            return this;
        }

        // 依赖判定，例如 () -> ModList.get().isLoaded("xxx")
        public Builder available(BooleanSupplier available) {
            this.available = available;
            return this;
        }

        public Builder handler(FormulaHandler handler) {
            this.handler = handler;
            return this;
        }

        public FormulaSpec build() {
            String safeId = id == null ? "" : id;
            Component name = displayName != null ? displayName : Component.literal(safeId);
            return new FormulaSpec(safeId, name,
                    Collections.unmodifiableList(new ArrayList<>(params)),
                    baseRowBefore, available, handler);
        }
    }
}

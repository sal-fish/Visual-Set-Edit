package com.sal_fish.visual_set_edit.data.effect;

import com.sal_fish.visual_set_edit.api.FormulaParam;
import com.sal_fish.visual_set_edit.api.FormulaSpec;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// 公式注册表：内置 11 种 + 外部注册，双端可用
public final class FormulaRegistry {

    private static final String LANG_PREFIX = "visual_set_edit.gui.effect.dynamic_attribute.formula.";
    private static final String DEFAULT_ID = "LINEAR";

    // BY_ID 保持注册顺序，决定下拉顺序；BY_UPPER 只做大小写不敏感的兜底查找
    private static final Map<String, FormulaSpec> BY_ID = new LinkedHashMap<>();
    private static final Map<String, FormulaSpec> BY_UPPER = new HashMap<>();

    private static final List<FormulaParam> FALLBACK_PARAMS = List.of(
            FormulaParam.of("a"), FormulaParam.of("b"));

    static {
        // a·x + b
        register(FormulaSpec.builder("LINEAR")
                .displayName(Component.translatable(LANG_PREFIX + "LINEAR"))
                .param("a", 0).param("b", 0)
                .handler(ctx -> ctx.param(0) * ctx.x() + ctx.param(1))
                .build());

        // a·x² + b·x + c
        register(FormulaSpec.builder("QUADRATIC")
                .displayName(Component.translatable(LANG_PREFIX + "QUADRATIC"))
                .param("a", 0).param("b", 0).param("c", 0)
                .handler(ctx -> {
                    double x = ctx.x();
                    return ctx.param(0) * x * x + ctx.param(1) * x + ctx.param(2);
                })
                .build());

        // a·base^x + c，底数行插在 c 之前
        register(FormulaSpec.builder("EXPONENTIAL")
                .displayName(Component.translatable(LANG_PREFIX + "EXPONENTIAL"))
                .param("a", 1).param("c", 0)
                .baseRowBefore(1)
                .handler(ctx -> ctx.param(0) * Math.pow(ctx.base(), ctx.x()) + ctx.param(1))
                .build());

        // a·log_base(x) + c
        register(FormulaSpec.builder("LOGARITHMIC")
                .displayName(Component.translatable(LANG_PREFIX + "LOGARITHMIC"))
                .param("a", 1).param("c", 0)
                .baseRowBefore(1)
                .handler(ctx -> {
                    double base = ctx.base();
                    if (base <= 0 || base == 1) return 0;
                    return ctx.param(0) * (Math.log(ctx.x()) / Math.log(base)) + ctx.param(1);
                })
                .build());

        // a·x^k + c
        register(FormulaSpec.builder("POWER")
                .displayName(Component.translatable(LANG_PREFIX + "POWER"))
                .param("a", 0).param("k", 1).param("c", 0)
                .handler(ctx -> ctx.param(0) * Math.pow(ctx.x(), ctx.param(1)) + ctx.param(2))
                .build());

        // a·floor(x/b) + c
        register(FormulaSpec.builder("STEP")
                .displayName(Component.translatable(LANG_PREFIX + "STEP"))
                .param("a", 0).param("b", 1).param("c", 0)
                .handler(ctx -> {
                    double step = ctx.param(1);
                    if (step <= 0) return ctx.param(2);
                    return ctx.param(0) * Math.floor(ctx.x() / step) + ctx.param(2);
                })
                .build());

        // a/(1+e^(-b(x-c))) + d
        register(FormulaSpec.builder("SIGMOID")
                .displayName(Component.translatable(LANG_PREFIX + "SIGMOID"))
                .param("a", 1).param("b", 1).param("c", 0).param("d", 0)
                .handler(ctx -> {
                    double x = ctx.x();
                    return ctx.param(0) / (1 + Math.exp(-ctx.param(1) * (x - ctx.param(2)))) + ctx.param(3);
                })
                .build());

        // a·sin(2π(x-p)/T) + c
        register(FormulaSpec.builder("SINE")
                .displayName(Component.translatable(LANG_PREFIX + "SINE"))
                .param("a", 0).param("T", 1).param("p", 0).param("c", 0)
                .handler(ctx -> {
                    double period = ctx.param(1);
                    if (period <= 0) return ctx.param(3);
                    return ctx.param(0) * Math.sin(2 * Math.PI * (ctx.x() - ctx.param(2)) / period) + ctx.param(3);
                })
                .build());

        // a·(2/π)·asin(sin(2π(x-p)/T)) + c
        register(FormulaSpec.builder("TRIANGLE")
                .displayName(Component.translatable(LANG_PREFIX + "TRIANGLE"))
                .param("a", 0).param("T", 1).param("p", 0).param("c", 0)
                .handler(ctx -> {
                    double period = ctx.param(1);
                    if (period <= 0) return ctx.param(3);
                    double s = Math.sin(2 * Math.PI * (ctx.x() - ctx.param(2)) / period);
                    return ctx.param(0) * (2 / Math.PI) * Math.asin(s) + ctx.param(3);
                })
                .build());

        // ±a + c
        register(FormulaSpec.builder("SQUARE")
                .displayName(Component.translatable(LANG_PREFIX + "SQUARE"))
                .param("a", 0).param("T", 1).param("p", 0).param("c", 0)
                .handler(ctx -> {
                    double period = ctx.param(1);
                    if (period <= 0) return ctx.param(3);
                    double s = Math.sin(2 * Math.PI * (ctx.x() - ctx.param(2)) / period);
                    return (s >= 0 ? ctx.param(0) : -ctx.param(0)) + ctx.param(3);
                })
                .build());

        // a·(2·frac(u)-1) + c
        register(FormulaSpec.builder("SAWTOOTH")
                .displayName(Component.translatable(LANG_PREFIX + "SAWTOOTH"))
                .param("a", 0).param("T", 1).param("p", 0).param("c", 0)
                .handler(ctx -> {
                    double period = ctx.param(1);
                    if (period <= 0) return ctx.param(3);
                    double u = (ctx.x() - ctx.param(2)) / period;
                    return ctx.param(0) * (2 * (u - Math.floor(u)) - 1) + ctx.param(3);
                })
                .build());
    }

    private FormulaRegistry() {}

    // 注册一个公式；id 为空、handler 为 null 或 id 已被占用时直接返回
    public static void register(FormulaSpec spec) {
        if (spec == null || spec.id().isEmpty() || spec.handler() == null) return;
        if (BY_ID.containsKey(spec.id())) return;
        BY_ID.put(spec.id(), spec);
        BY_UPPER.putIfAbsent(spec.id().toUpperCase(Locale.ROOT), spec);
    }

    // 按 id 取公式；先精确匹配，再大小写不敏感兜底（防止手改 JSON 写成小写）
    public static FormulaSpec get(String id) {
        if (id == null || id.isEmpty()) return null;
        FormulaSpec spec = BY_ID.get(id);
        return spec != null ? spec : BY_UPPER.get(id.toUpperCase(Locale.ROOT));
    }

    public static boolean contains(String id) {
        return get(id) != null;
    }

    // 下拉候选：按注册顺序返回当前可用的公式 id
    public static List<String> availableIds() {
        List<String> ids = new ArrayList<>();
        for (FormulaSpec spec : BY_ID.values()) {
            if (spec.available() == null || spec.available().getAsBoolean()) ids.add(spec.id());
        }
        return ids;
    }

    // 下拉显示名；未注册的 id 直接显示原文，便于识别缺了哪个附属 mod
    public static Component displayName(String id) {
        FormulaSpec spec = get(id);
        if (spec != null) return spec.displayName();
        return Component.literal(id == null ? "" : id);
    }

    // 参数表；公式未注册时回落两参数，保证界面始终能出输入框
    public static List<FormulaParam> paramsOf(String id) {
        FormulaSpec spec = get(id);
        return spec != null ? spec.params() : FALLBACK_PARAMS;
    }

    public static String defaultId() {
        return DEFAULT_ID;
    }
}

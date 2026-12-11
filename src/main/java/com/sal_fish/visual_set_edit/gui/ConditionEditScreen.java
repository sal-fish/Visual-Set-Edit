package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.api.ConditionFieldSpec;
import com.sal_fish.visual_set_edit.api.PickerScreenFactory;
import com.sal_fish.visual_set_edit.data.condition.*;
import com.sal_fish.visual_set_edit.data.SlotCondition;
import com.sal_fish.visual_set_edit.data.NbtMatchRule;
import com.sal_fish.visual_set_edit.integration.IntegrationManager;
import com.sal_fish.visual_set_edit.lang.TextValue;
import com.sal_fish.visual_set_edit.util.ExpressionEvaluator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

public class ConditionEditScreen extends Screen {

    // 候选不超过这个数量时保留原地循环按钮，超过改成列表点选
    private static final int INLINE_OPTION_LIMIT = 6;
    private final Consumer<Condition> onSave;
    private final Screen returnTo;

    private String condType = ConditionTypeRegistry.defaultId();
    private String field = "";
    private String comparator = "EQ";
    private String value = "";

    private String invSlot = "HEAD";
    private String invItemId = null;
    private String invTagId = null;
    private NbtMatchRule invNbtRule = NbtMatchRule.IGNORE;
    private int invDurMin = 0;
    private int invDurMax = 100;

    private String compOp = "AND";

    private String isField = "MANA";
    private String isComparator = "EQ";
    private double isValue = 0;
    private String isValueRaw = null;   // 数值框原始文本；null = 未编辑

    private String attrId = "";
    private String attrComparator = "GTE";
    private double attrValue = 0;
    private String attrValueRaw = null;
    private EditBox attrValueEdit;
    private Button selectAttrButton;

    private String sbObjective = "";
    private String sbComparator = "GTE";
    private double sbValue = 0;
    private String sbValueRaw = null;
    private EditBox sbValueEdit;
    private Button selectSbButton;

    // 脚下方块（environment.ON_BLOCK）：模式二选一，BLOCK 用 blockId，TAG 用 blockTagId
    private String onBlockMode = "BLOCK";
    private String onBlockId = null;
    private String onBlockTagId = null;
    private EditBox onBlockIdEdit, onBlockTagEdit;

    // 结构（environment.STRUCTURE）：模式二选一，STRUCTURE 用 structureId，TAG 用 structureTagId
    private String structureMode = "STRUCTURE";
    private String structureId = null;
    private String structureTagId = null;
    private EditBox structureIdEdit, structureTagEdit;

    // 区间条件（range）：下限 / 上限是纯数值，比较符只取 EQ（落在区间内）/ NEQ（落在区间外）
    private String rangeField = "";
    private String rangeMinRaw = "";
    private String rangeMaxRaw = "";
    private EditBox rangeMinEdit, rangeMaxEdit;
    // 边界只接受数字；允许输入过程中的 "-" / "." 中间态，保存时解析失败按该侧无边界处理
    private static final java.util.function.Predicate<String> RANGE_NUMBER_ONLY =
            s -> s.isEmpty() || s.matches("-?\\d*\\.?\\d*");

    private EditBox valueEdit, invDurMinEdit, invDurMaxEdit, isValueEdit;
    private Button invSlotButton, invItemButton;
    private EditBox invTagEdit;

    // 附魔条件（enchantment）：槽位 + 附魔 + 等级 + 比较符，等级 -1 = 任意等级（只判有无）
    private String enchSlot = "MAINHAND";
    private String enchantmentId = "";
    private int enchLevel = -1;
    private String enchComparator = "EQ";
    private Button enchSlotButton, enchSelectButton;
    private EditBox enchLevelEdit;

    private final TextValue conditionTextValue = new TextValue();
    private LocalizedTextField customTextField;
    private int playerStateEffectAmplifier = -1;  // HAS_EFFECT 条件要求的效果等级（-1 = 任意）
    private EditBox effectLevelEdit;

    private final List<Condition> tempChildren = new ArrayList<>();
    private final List<PlaceholderSuggestor> suggestors = new ArrayList<>();

    public ConditionEditScreen(Consumer<Condition> onSave, Screen returnTo) {
        this(onSave, returnTo, null);
    }

    public ConditionEditScreen(Consumer<Condition> onSave, Screen returnTo, Condition existing) {
        super(Component.translatable("visual_set_edit.gui.edit_condition"));
        this.onSave = onSave;
        this.returnTo = returnTo;
        if (existing != null) {
            loadFromExisting(existing);
        }
    }

    private void loadFromExisting(Condition c) {
        condType = c.type != null ? c.type : ConditionTypeRegistry.defaultId();
        conditionTextValue.loadFrom(c);
        ConditionEditorRegistry.getOrDefault(condType).loadFrom(this, c);
    }

    // 优先表达式，其次固定值
    private static String rawOf(String expression, double value) {
        return (expression != null && !expression.isBlank()) ? expression : String.valueOf(value);
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = width / 2;
        int totalWidth = 160;
        int rowHeight = 18;
        int spacing = 3;
        int y = 30;

        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.type"), font));
        y += rowHeight;
        List<String> types = ConditionTypeRegistry.availableIds();
        if (!types.contains(condType)) condType = ConditionTypeRegistry.defaultId();
        // 类型候选会随附属 mod 增长，走列表点选而不是原地循环
        Button typeButton = Button.builder(
                        Component.translatable("visual_set_edit.gui.condition.type." + condType), btn -> {
                            if (minecraft == null) return;
                            minecraft.setScreen(new StringListScreen(this,
                                    Component.translatable("visual_set_edit.gui.type"),
                                    types,
                                    s -> Component.translatable("visual_set_edit.gui.condition.type." + s),
                                    picked -> condType = picked));
                        })
                .pos(centerX - totalWidth / 2, y).size(totalWidth, rowHeight).build();
        addRenderableWidget(typeButton);
        y += rowHeight + spacing;

        ConditionEditorRegistry.Editor editor = ConditionEditorRegistry.get(condType);
        if (editor != null) {
            editor.buildFields(this, centerX, y, totalWidth, rowHeight, spacing);
        }

        suggestors.clear();
        addSuggestor(valueEdit);
        addSuggestor(isValueEdit);
        addSuggestor(attrValueEdit);
        addSuggestor(sbValueEdit);
    }

    private void addSuggestor(EditBox box) {
        if (box != null && children().contains(box)) suggestors.add(new PlaceholderSuggestor(box));
    }

    void buildCommonFields(int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        // 值输入区每次重建都会换控件，旧引用必须清掉
        valueEdit = null;

        List<String> fieldOptions = getFieldOptions();
        if (!fieldOptions.isEmpty()) {
            if (field.isEmpty() || !fieldOptions.contains(field)) {
                field = fieldOptions.get(0);
            }
            addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.field"), font));
            y += rowHeight;
            // 字段候选最多到 19 项（player_state / range），走列表点选
            Button fieldButton = Button.builder(fieldDisplay(field), btn -> {
                        if (minecraft == null) return;
                        minecraft.setScreen(new StringListScreen(this,
                                Component.translatable("visual_set_edit.gui.condition.field"),
                                fieldOptions,
                                this::fieldDisplay,
                                picked -> field = picked));
                    })
                    .pos(centerX - totalWidth / 2, y).size(totalWidth, rowHeight).build();
            addRenderableWidget(fieldButton);
            y += rowHeight + spacing;
        }

        // 脚下方块走专用输入区：没有比较符，也没有单一的 value
        if ("environment".equals(condType) && "ON_BLOCK".equals(field)) {
            buildOnBlockFields(centerX, y, totalWidth, rowHeight, spacing);
            return;
        }

        // 结构同样是二选一（结构 / 结构 Tag），走专用输入区
        if ("environment".equals(condType) && "STRUCTURE".equals(field)) {
            buildStructureFields(centerX, y, totalWidth, rowHeight, spacing);
            return;
        }

        // 布尔状态字段只有"是 / 否"，没有比较符和数值框
        if ("player_state".equals(condType) && field != null && PlayerStateCondition.BOOLEAN_FIELDS.contains(field)) {
            buildBooleanFieldRow(centerX, y, totalWidth, rowHeight, spacing);
            return;
        }

        // 外部注册的字段走独立分支，内置字段逻辑不受影响
        ConditionFieldSpec registeredField = ConditionFieldRegistry.get(condType, field);
        if (registeredField != null) {
            y = buildRegisteredFieldValue(registeredField, centerX, y, totalWidth, rowHeight, spacing);
            y += 6;
            y = buildCustomDisplayField(centerX, y, totalWidth, rowHeight, spacing);
            saveButton(centerX, y, totalWidth, rowHeight);
            return;
        }

        // 比较符部分：IS_HURT 和 TAG 不需要通用比较符，HAS_EFFECT 另有适用比较符
        if (!"IS_HURT".equals(field) && !"TAG".equals(field) && !isHasEffect()) {
            addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.comparator"), font));
            y += rowHeight;
            CycleButton<String> comparatorButton = CycleButton.<String>builder(s -> Component.translatable("visual_set_edit.gui.condition.comparator." + s))
                    .withValues("EQ", "NEQ", "GT", "LT", "GTE", "LTE")
                    .displayOnlyValue()
                    .withInitialValue(comparator)
                    .create(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                            Component.translatable("visual_set_edit.gui.condition.comparator"), (btn, val) -> comparator = val);
            addRenderableWidget(comparatorButton);
            y += rowHeight + spacing;
        } else if ("IS_HURT".equals(field)) {
            comparator = ""; // IS_HURT 不比较
        }

        // 值输入区域
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.value"), font));
        y += rowHeight;

        if ("WEATHER".equals(field)) {
            CycleButton<String> weatherButton = CycleButton.<String>builder(s ->
                            Component.translatable("visual_set_edit.gui.condition.weather." + s))
                    .withValues("RAIN", "THUNDER", "CLEAR")
                    .displayOnlyValue()
                    .withInitialValue(value.isEmpty() ? "RAIN" : value)
                    .create(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                            Component.translatable("visual_set_edit.gui.condition.value"), (btn, val) -> value = val);
            addRenderableWidget(weatherButton);
            y += rowHeight + spacing;
        } else if ("IS_HURT".equals(field)) {
            // 时间窗口输入
            addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.value.hurt_window"), font));
            y += rowHeight;
            String[] parts = value.split(",");
            String windowText = parts.length > 0 ? parts[0].trim() : "";
            EditBox windowEdit = new EditBox(font, centerX - totalWidth / 2, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.value.hurt_window"));
            windowEdit.setMaxLength(10);
            windowEdit.setValue(windowText);
            windowEdit.setResponder(s -> {
                String[] p = value.split(",");
                String threshold = p.length > 1 ? p[1].trim() : "";
                value = s.trim() + "," + threshold;
            });
            addRenderableWidget(windowEdit);
            y += rowHeight + spacing;

            // 伤害阈值输入
            addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.value.hurt_threshold"), font));
            y += rowHeight;
            String thresholdText = parts.length > 1 ? parts[1].trim() : "";
            EditBox thresholdEdit = new EditBox(font, centerX - totalWidth / 2, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.value.hurt_threshold"));
            thresholdEdit.setMaxLength(10);
            thresholdEdit.setValue(thresholdText);
            thresholdEdit.setResponder(s -> {
                String[] p = value.split(",");
                String window = p.length > 0 ? p[0].trim() : "";
                value = window + "," + s.trim();
            });
            addRenderableWidget(thresholdEdit);
            y += rowHeight + spacing;
        } else if ("TAG".equals(field)) {
            addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.comparator"), font));
            y += rowHeight;
            CycleButton<String> tagComparatorButton = CycleButton.<String>builder(s -> Component.translatable("visual_set_edit.gui.condition.comparator." + s))
                    .withValues("EQ", "NEQ")
                    .displayOnlyValue()
                    .withInitialValue(comparator.isEmpty() ? "EQ" : comparator)
                    .create(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                            Component.translatable("visual_set_edit.gui.condition.comparator"), (btn, val) -> comparator = val);
            addRenderableWidget(tagComparatorButton);
            y += rowHeight + spacing;

            addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.tag_name"), font));
            y += rowHeight;
            valueEdit = new EditBox(font, centerX - totalWidth / 2, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.tag_name"));
            valueEdit.setMaxLength(256);
            valueEdit.setValue(value);
            valueEdit.setResponder(s -> value = s);
            addRenderableWidget(valueEdit);
            y += rowHeight + spacing;
        } else {
            boolean needListButton = "DIMENSION".equals(field) || "BIOME".equals(field) || isHasEffect();
            int editWidth = needListButton ? totalWidth - 22 : totalWidth;

            valueEdit = new EditBox(font, centerX - totalWidth / 2, y, editWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.value"));
            valueEdit.setMaxLength(5201314);
            valueEdit.setValue(value);

            // 百分比提示
            if (condType.equals("player_state") && (field.equals("HEALTH") || field.equals("FOOD"))) {
                String hint = Component.translatable("visual_set_edit.gui.condition.value.percent_hint").getString();
                valueEdit.setResponder(s -> {
                    if (s.isEmpty()) {
                        valueEdit.setSuggestion(hint);
                    } else {
                        valueEdit.setSuggestion("");
                    }
                    value = s;
                });
                if (value.isEmpty()) {
                    valueEdit.setSuggestion(hint);
                }
            } else {
                valueEdit.setResponder(s -> value = s);
            }

            addRenderableWidget(valueEdit);

            if (needListButton) {
                Button listButton = Button.builder(Component.literal("📦"),
                        btn -> {
                            assert minecraft != null;
                            Screen listScreen = switch (field) {
                                case "DIMENSION" -> new DimensionListScreen(this, rl -> {
                                    value = rl.toString();
                                    if (valueEdit != null) valueEdit.setValue(value);
                                });
                                case "BIOME" -> new BiomeListScreen(this, rl -> {
                                    value = rl.toString();
                                    if (valueEdit != null) valueEdit.setValue(value);
                                });
                                case "HAS_EFFECT" -> new MobEffectListScreen(this, rl -> {
                                    value = rl.toString();
                                    if (valueEdit != null) valueEdit.setValue(value);
                                });
                                default -> null;
                            };
                            if (listScreen != null) {
                                minecraft.setScreen(listScreen);
                            }
                        }).pos(centerX - totalWidth / 2 + editWidth + 2, y).size(20, rowHeight).build();
                addRenderableWidget(listButton);
            }
            y += rowHeight + spacing;

            // HAS_EFFECT：比较符 + 效果等级
            if (isHasEffect()) {
                addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                        Component.translatable("visual_set_edit.gui.condition.comparator"), font));
                y += rowHeight;
                // 非法取值一律归到等于
                if (!"NEQ".equals(comparator) && !"GT".equals(comparator) && !"GTE".equals(comparator)
                        && !"LT".equals(comparator) && !"LTE".equals(comparator)) {
                    comparator = "EQ";
                }
                CycleButton<String> effectComparatorButton = CycleButton.<String>builder(s ->
                                Component.translatable("visual_set_edit.gui.condition.comparator." + s))
                        .withValues("EQ", "NEQ", "GT", "GTE", "LT", "LTE")
                        .displayOnlyValue()
                        .withInitialValue(comparator)
                        .create(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                                Component.translatable("visual_set_edit.gui.condition.comparator"),
                                (btn, val) -> comparator = val);
                addRenderableWidget(effectComparatorButton);
                y += rowHeight + spacing;

                addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                        Component.translatable("visual_set_edit.gui.condition.value.effect_level"), font));
                y += rowHeight;
                effectLevelEdit = new EditBox(font, centerX - totalWidth / 2, y, totalWidth, rowHeight,
                        Component.translatable("visual_set_edit.gui.condition.value.effect_level"));
                effectLevelEdit.setMaxLength(4);
                effectLevelEdit.setValue(String.valueOf(playerStateEffectAmplifier));
                effectLevelEdit.setResponder(s -> {
                    try { playerStateEffectAmplifier = Integer.parseInt(s); } catch (Exception ignored) {}
                });
                addRenderableWidget(effectLevelEdit);
                y += rowHeight + spacing;
            }
        }
        y += 6;

        y = buildCustomDisplayField(centerX, y, totalWidth, rowHeight, spacing);
        saveButton(centerX, y, totalWidth, rowHeight);
    }

    // 外部注册字段的取值控件
    private int buildRegisteredFieldValue(ConditionFieldSpec spec, int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        int x = centerX - totalWidth / 2;
        boolean optionsForm = spec.valueForm() == ConditionFieldSpec.ValueForm.OPTIONS;

        if (optionsForm) {
            comparator = "";
        } else {
            addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.comparator"), font));
            y += rowHeight;
            CycleButton<String> comparatorButton = CycleButton.<String>builder(s ->
                            Component.translatable("visual_set_edit.gui.condition.comparator." + s))
                    .withValues("EQ", "NEQ", "GT", "LT", "GTE", "LTE")
                    .displayOnlyValue()
                    .withInitialValue(comparator.isEmpty() ? "EQ" : comparator)
                    .create(x, y, totalWidth, rowHeight,
                            Component.translatable("visual_set_edit.gui.condition.comparator"),
                            (btn, val) -> comparator = val);
            addRenderableWidget(comparatorButton);
            y += rowHeight + spacing;
        }

        addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.value"), font));
        y += rowHeight;

        if (optionsForm) {
            List<String> options = spec.options();
            // 空选项会让 CycleButton 抛 IllegalStateException，这里只画标签
            if (!options.isEmpty()) {
                String init = options.contains(value) ? value : options.get(0);
                value = init;
                Function<String, Component> renderer = spec.optionRenderer() != null
                        ? spec.optionRenderer() : Component::literal;
                // 附属 mod 的选项数量不可控，多了就改列表点选
                if (options.size() <= INLINE_OPTION_LIMIT) {
                    CycleButton<String> optionButton = CycleButton.<String>builder(renderer)
                            .withValues(options)
                            .displayOnlyValue()
                            .withInitialValue(init)
                            .create(x, y, totalWidth, rowHeight,
                                    Component.translatable("visual_set_edit.gui.condition.value"),
                                    (btn, val) -> value = val);
                    addRenderableWidget(optionButton);
                } else {
                    Button optionButton = Button.builder(renderer.apply(init), btn -> {
                                if (minecraft == null) return;
                                minecraft.setScreen(new StringListScreen(this,
                                        Component.translatable("visual_set_edit.gui.condition.value"),
                                        options, renderer, picked -> value = picked));
                            })
                            .pos(x, y).size(totalWidth, rowHeight).build();
                    addRenderableWidget(optionButton);
                }
            }
            return y + rowHeight + spacing;
        }

        boolean withPicker = spec.valueForm() == ConditionFieldSpec.ValueForm.PICKER;
        int editWidth = withPicker ? totalWidth - 22 : totalWidth;
        valueEdit = new EditBox(font, x, y, editWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.value"));
        valueEdit.setMaxLength(5201314);
        valueEdit.setValue(value);
        valueEdit.setResponder(s -> value = s);
        addRenderableWidget(valueEdit);

        if (withPicker) {
            PickerScreenFactory factory = PickerScreenRegistry.get(spec.pickerId());
            if (factory != null) {
                Button listButton = Button.builder(Component.literal("📦"), btn ->
                        Minecraft.getInstance().setScreen(factory.create(this, picked -> {
                            value = picked;
                            if (valueEdit != null) valueEdit.setValue(picked);
                        }))
                ).pos(x + editWidth + 2, y).size(20, rowHeight).build();
                addRenderableWidget(listButton);
            }
        }
        return y + rowHeight + spacing;
    }

    //脚下方块（environment 的 ON_BLOCK 字段）
    // 结构（environment.STRUCTURE）：结构 / 结构 Tag 二选一，与脚下方块同一套布局
    void buildStructureFields(int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        int x = centerX - totalWidth / 2;
        int editWidth = totalWidth - 22;
        // 只构建当前模式的输入行，先让上一轮的框引用失效，避免 responder 误改已移除的控件
        structureIdEdit = null;
        structureTagEdit = null;

        addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.structure.mode"), font));
        y += rowHeight;
        CycleButton<String> modeButton = CycleButton.<String>builder(s ->
                        Component.translatable("visual_set_edit.gui.condition.structure.mode." + s))
                .withValues("STRUCTURE", "TAG")
                .displayOnlyValue()
                .withInitialValue(structureMode)
                .create(x, y, totalWidth, rowHeight,
                        Component.translatable("visual_set_edit.gui.condition.structure.mode"), (btn, val) -> {
                            if (!val.equals(structureMode)) {
                                // 二选一：切模式直接丢弃另一侧
                                structureMode = val;
                                if ("TAG".equals(structureMode)) structureId = null;
                                else structureTagId = null;
                                init();
                            }
                        });
        addRenderableWidget(modeButton);
        y += rowHeight + spacing;

        if ("TAG".equals(structureMode)) {
            // 结构 tag
            addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.structure.tag"), font));
            y += rowHeight;
            structureTagEdit = new EditBox(font, x, y, editWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.structure.tag"));
            structureTagEdit.setMaxLength(5201314);
            structureTagEdit.setValue(structureTagId != null ? structureTagId : "");
            structureTagEdit.setResponder(s -> structureTagId = s.trim().isEmpty() ? null : s.trim());
            addRenderableWidget(structureTagEdit);
            addRenderableWidget(Button.builder(
                    Component.translatable("visual_set_edit.gui.condition.structure.pick"),
                    b -> {
                        assert minecraft != null;
                        minecraft.setScreen(new StructureTagListScreen(this, tagId -> {
                            structureTagId = tagId;
                            if (structureTagEdit != null) structureTagEdit.setValue(tagId);
                        }));
                    }).pos(x + editWidth + 2, y).size(20, rowHeight).build());
        } else {
            // 结构
            addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.structure.id"), font));
            y += rowHeight;
            structureIdEdit = new EditBox(font, x, y, editWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.structure.id"));
            structureIdEdit.setMaxLength(5201314);
            structureIdEdit.setValue(structureId != null ? structureId : "");
            structureIdEdit.setResponder(s -> structureId = s.trim().isEmpty() ? null : s.trim());
            addRenderableWidget(structureIdEdit);
            addRenderableWidget(Button.builder(
                    Component.translatable("visual_set_edit.gui.condition.structure.pick"),
                    b -> {
                        assert minecraft != null;
                        minecraft.setScreen(new StructureListScreen(this, rl -> {
                            structureId = rl.toString();
                            if (structureIdEdit != null) structureIdEdit.setValue(structureId);
                        }));
                    }).pos(x + editWidth + 2, y).size(20, rowHeight).build());
        }
        y += rowHeight + spacing + 6;

        y = buildCustomDisplayField(centerX, y, totalWidth, rowHeight, spacing);
        saveButton(centerX, y, totalWidth, rowHeight);
    }

    void buildOnBlockFields(int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        int x = centerX - totalWidth / 2;
        int editWidth = totalWidth - 22;
        // 只构建当前模式的输入行，先让上一轮的框引用失效，避免 responder 误改已移除的控件
        onBlockIdEdit = null;
        onBlockTagEdit = null;

        // 匹配方式：方块 / Tag
        addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.on_block.mode"), font));
        y += rowHeight;
        CycleButton<String> modeButton = CycleButton.<String>builder(s ->
                        Component.translatable("visual_set_edit.gui.condition.on_block.mode." + s))
                .withValues("BLOCK", "TAG")
                .displayOnlyValue()
                .withInitialValue(onBlockMode)
                .create(x, y, totalWidth, rowHeight,
                        Component.translatable("visual_set_edit.gui.condition.on_block.mode"), (btn, val) -> {
                            if (!val.equals(onBlockMode)) {
                                // 二选一：切模式直接丢弃另一侧
                                onBlockMode = val;
                                if ("TAG".equals(onBlockMode)) onBlockId = null;
                                else onBlockTagId = null;
                                init();
                            }
                        });
        addRenderableWidget(modeButton);
        y += rowHeight + spacing;

        if ("TAG".equals(onBlockMode)) {
            // 方块 tag
            addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.on_block.tag"), font));
            y += rowHeight;
            onBlockTagEdit = new EditBox(font, x, y, editWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.on_block.tag"));
            onBlockTagEdit.setMaxLength(5201314);
            onBlockTagEdit.setValue(onBlockTagId != null ? onBlockTagId : "");
            onBlockTagEdit.setResponder(s -> onBlockTagId = s.trim().isEmpty() ? null : s.trim());
            addRenderableWidget(onBlockTagEdit);
            addRenderableWidget(Button.builder(
                    Component.translatable("visual_set_edit.gui.condition.on_block.pick"),
                    b -> {
                        assert minecraft != null;
                        minecraft.setScreen(new BlockTagListScreen(this, tagId -> {
                            onBlockTagId = tagId;
                            if (onBlockTagEdit != null) onBlockTagEdit.setValue(tagId);
                        }));
                    }).pos(x + editWidth + 2, y).size(20, rowHeight).build());
        } else {
            // 方块
            addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.on_block.block"), font));
            y += rowHeight;
            onBlockIdEdit = new EditBox(font, x, y, editWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.on_block.block"));
            onBlockIdEdit.setMaxLength(5201314);
            onBlockIdEdit.setValue(onBlockId != null ? onBlockId : "");
            onBlockIdEdit.setResponder(s -> onBlockId = s.trim().isEmpty() ? null : s.trim());
            addRenderableWidget(onBlockIdEdit);
            addRenderableWidget(Button.builder(
                    Component.translatable("visual_set_edit.gui.condition.on_block.pick"),
                    b -> {
                        assert minecraft != null;
                        minecraft.setScreen(new BlockListScreen(this, rl -> {
                            onBlockId = rl.toString();
                            if (onBlockIdEdit != null) onBlockIdEdit.setValue(onBlockId);
                        }));
                    }).pos(x + editWidth + 2, y).size(20, rowHeight).build());
        }
        y += rowHeight + spacing + 6;

        y = buildCustomDisplayField(centerX, y, totalWidth, rowHeight, spacing);
        saveButton(centerX, y, totalWidth, rowHeight);
    }

    //布尔状态字段：只给「是 / 否」，没有比较符和数值框
    void buildBooleanFieldRow(int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.comparator"), font));
        y += rowHeight;
        CycleButton<String> boolButton = CycleButton.<String>builder(s ->
                        Component.translatable("visual_set_edit.gui.condition.comparator." + s))
                .withValues("EQ", "NEQ")
                .displayOnlyValue()
                .withInitialValue("NEQ".equals(comparator) ? "NEQ" : "EQ")
                .create(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                        Component.translatable("visual_set_edit.gui.condition.comparator"), (btn, val) -> comparator = val);
        addRenderableWidget(boolButton);
        y += rowHeight + spacing;

        y = buildCustomDisplayField(centerX, y, totalWidth, rowHeight, spacing);
        saveButton(centerX, y, totalWidth, rowHeight);
    }

    //区间条件
    void buildRangeFields(int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        int x = centerX - totalWidth / 2;
        // 两个数值框每次重建都换控件，旧引用必须先失效
        rangeMinEdit = null;
        rangeMaxEdit = null;

        List<String> fieldOptions = RangeFieldRegistry.ids();
        if (!fieldOptions.isEmpty()) {
            if (rangeField == null || rangeField.isEmpty() || !fieldOptions.contains(rangeField)) {
                rangeField = fieldOptions.get(0);
            }
            addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.field"), font));
            y += rowHeight;
            // 19 个字段，走列表点选
            Button fieldButton = Button.builder(rangeFieldDisplay(rangeField), btn -> {
                        if (minecraft == null) return;
                        minecraft.setScreen(new StringListScreen(this,
                                Component.translatable("visual_set_edit.gui.condition.field"),
                                fieldOptions,
                                this::rangeFieldDisplay,
                                picked -> rangeField = picked));
                    })
                    .pos(x, y).size(totalWidth, rowHeight).build();
            addRenderableWidget(fieldButton);
            y += rowHeight + spacing;
        }

        // 比较符只给 == / ≠：等于 = 落在区间内通过，不等于 = 落在区间外通过
        addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.comparator"), font));
        y += rowHeight;
        CycleButton<String> comparatorButton = CycleButton.<String>builder(s ->
                        Component.translatable("visual_set_edit.gui.condition.comparator." + s))
                .withValues("EQ", "NEQ")
                .displayOnlyValue()
                .withInitialValue("NEQ".equals(comparator) ? "NEQ" : "EQ")
                .create(x, y, totalWidth, rowHeight,
                        Component.translatable("visual_set_edit.gui.condition.comparator"), (btn, val) -> comparator = val);
        addRenderableWidget(comparatorButton);
        y += rowHeight + spacing;

        // 下限 / 上限共用一行：左框下限、右框上限。拆成两行会把保存按钮顶出屏幕（本屏没有滚动）
        int boxGap = 14;
        int boxWidth = (totalWidth - boxGap) / 2;
        rangeMinEdit = new EditBox(font, x, y, boxWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.range.min"));
        rangeMinEdit.setMaxLength(32);
        rangeMinEdit.setFilter(RANGE_NUMBER_ONLY);
        rangeMinEdit.setValue(rangeMinRaw);
        // 空值时的占位提示，填写后不占宽度
        rangeMinEdit.setHint(Component.translatable("visual_set_edit.gui.condition.range.min"));
        rangeMinEdit.setResponder(s -> rangeMinRaw = s.trim());
        addRenderableWidget(rangeMinEdit);

        addRenderableWidget(new StringWidget(x + boxWidth + 1, y, boxGap - 2, rowHeight,
                Component.literal("~"), font));

        rangeMaxEdit = new EditBox(font, x + boxWidth + boxGap, y, totalWidth - boxWidth - boxGap, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.range.max"));
        rangeMaxEdit.setMaxLength(32);
        rangeMaxEdit.setFilter(RANGE_NUMBER_ONLY);
        rangeMaxEdit.setValue(rangeMaxRaw);
        rangeMaxEdit.setHint(Component.translatable("visual_set_edit.gui.condition.range.max"));
        rangeMaxEdit.setResponder(s -> rangeMaxRaw = s.trim());
        addRenderableWidget(rangeMaxEdit);
        y += rowHeight + spacing + 6;

        y = buildCustomDisplayField(centerX, y, totalWidth, rowHeight, spacing);
        saveButton(centerX, y, totalWidth, rowHeight);
    }

    //库存条件
    void buildInventoryFields(int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        // 槽位选择
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.inventory.slot"), font));
        y += rowHeight;
        invSlotButton = Button.builder(getSlotButtonText(),
                btn -> {
                    assert minecraft != null;
                    minecraft.setScreen(new SlotSelectionScreen(this, invSlot, newSlot -> {
                        invSlot = newSlot;
                        invSlotButton.setMessage(getSlotButtonText());
                    }));
                }).pos(centerX - totalWidth / 2, y).size(totalWidth, rowHeight).build();
        addRenderableWidget(invSlotButton);
        y += rowHeight + spacing;

        // 物品选择按钮
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.inventory.item"), font));
        y += rowHeight;
        invItemButton = Button.builder(getItemButtonText(),
                btn -> {
                    assert minecraft != null;
                    minecraft.setScreen(new ItemListScreen(this, invSlot, rl -> {
                        invItemId = rl.toString();
                        invTagId = null; // 互斥
                        invTagEdit.setValue("");
                        invItemButton.setMessage(getItemButtonText());
                    }));
                }).pos(centerX - totalWidth / 2, y).size(totalWidth, rowHeight).build();
        invItemButton.active = (invTagId == null || invTagId.isEmpty());
        addRenderableWidget(invItemButton);
        y += rowHeight + spacing;

        // Tag 输入
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.inventory.tag"), font));
        y += rowHeight;
        int tagEditWidth = totalWidth - 22;
        invTagEdit = new EditBox(font, centerX - totalWidth / 2, y, tagEditWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.inventory.tag"));
        invTagEdit.setMaxLength(5201314);
        invTagEdit.setValue(invTagId != null ? invTagId : "");
        invTagEdit.setResponder(s -> {
            invTagId = s.trim().isEmpty() ? null : s.trim();
            invItemButton.active = (invTagId == null);
            if (invTagId != null) invItemId = null;
            invItemButton.setMessage(getItemButtonText());
        });
        addRenderableWidget(invTagEdit);

        Button tagSelectButton = Button.builder(Component.literal("📦"),
                btn -> {
                    assert minecraft != null;
                    minecraft.setScreen(new TagListScreen(this, tagId -> {
                        invTagId = tagId;
                        invTagEdit.setValue(tagId);
                        invItemButton.active = false;
                        invItemId = null;
                        invItemButton.setMessage(getItemButtonText());
                    }));
                }).pos(centerX - totalWidth / 2 + tagEditWidth + 2, y).size(20, rowHeight).build();
        addRenderableWidget(tagSelectButton);
        y += rowHeight + spacing;

        // 耐久范围
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.inventory.min_durability"), font));
        y += rowHeight;
        invDurMinEdit = new EditBox(font, centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.inventory.min_durability"));
        invDurMinEdit.setMaxLength(5201314);
        invDurMinEdit.setValue(String.valueOf(invDurMin));
        invDurMinEdit.setResponder(s -> { try { invDurMin = Integer.parseInt(s); } catch (Exception ignored) {} });
        addRenderableWidget(invDurMinEdit);
        y += rowHeight + spacing;

        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.inventory.max_durability"), font));
        y += rowHeight;
        invDurMaxEdit = new EditBox(font, centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.inventory.max_durability"));
        invDurMaxEdit.setValue(String.valueOf(invDurMax));
        invDurMaxEdit.setResponder(s -> { try { invDurMax = Integer.parseInt(s); } catch (Exception ignored) {} });
        addRenderableWidget(invDurMaxEdit);
        y += rowHeight + spacing + 6;

        y = buildCustomDisplayField(centerX, y, totalWidth, rowHeight, spacing);
        saveButton(centerX, y, totalWidth, rowHeight);
    }

    //附魔条件：槽位 → 附魔 → 等级 → 比较符（等级夹在附魔与比较符之间，符合编辑顺序）
    void buildEnchantmentFields(int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        int x = centerX - totalWidth / 2;

        // 槽位选择（含 curios 与第三方来源）
        addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.enchantment.slot"), font));
        y += rowHeight;
        enchSlotButton = Button.builder(Component.literal(EnchantmentCondition.slotDisplayName(enchSlot)),
                btn -> {
                    assert minecraft != null;
                    minecraft.setScreen(new SlotSelectionScreen(this, enchSlot, newSlot -> {
                        enchSlot = newSlot;
                        enchSlotButton.setMessage(Component.literal(EnchantmentCondition.slotDisplayName(enchSlot)));
                    }));
                }).pos(x, y).size(totalWidth, rowHeight).build();
        addRenderableWidget(enchSlotButton);
        y += rowHeight + spacing;

        // 附魔选择
        addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.enchantment.enchantment"), font));
        y += rowHeight;
        enchSelectButton = Button.builder(getEnchantmentButtonText(),
                btn -> {
                    assert minecraft != null;
                    minecraft.setScreen(new EnchantmentListScreen(this, rl -> {
                        enchantmentId = rl.toString();
                        enchSelectButton.setMessage(getEnchantmentButtonText());
                    }));
                }).pos(x, y).size(totalWidth, rowHeight).build();
        addRenderableWidget(enchSelectButton);
        y += rowHeight + spacing;

        // 等级：-1 = 任意等级（只判有无）
        addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.enchantment.level"), font));
        y += rowHeight;
        enchLevelEdit = new EditBox(font, x, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.enchantment.level"));
        enchLevelEdit.setMaxLength(5);
        enchLevelEdit.setFilter(s -> s.isEmpty() || s.matches("-?\\d*"));
        enchLevelEdit.setValue(String.valueOf(enchLevel));
        enchLevelEdit.setHint(Component.translatable("visual_set_edit.gui.condition.enchantment.level_hint"));
        enchLevelEdit.setResponder(s -> {
            try {
                enchLevel = Integer.parseInt(s.trim());
            } catch (Exception ignored) {
                // 只输入 "-" 这类中间态时保留上一次的有效值
            }
        });
        addRenderableWidget(enchLevelEdit);
        y += rowHeight + spacing;

        // 比较符
        addRenderableWidget(new StringWidget(x, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.comparator"), font));
        y += rowHeight;
        CycleButton<String> comparatorButton = CycleButton.<String>builder(s ->
                        Component.translatable("visual_set_edit.gui.condition.comparator." + s))
                .withValues("EQ", "NEQ", "GT", "LT", "GTE", "LTE")
                .displayOnlyValue()
                .withInitialValue(enchComparator)
                .create(x, y, totalWidth, rowHeight,
                        Component.translatable("visual_set_edit.gui.condition.comparator"), (btn, val) -> enchComparator = val);
        addRenderableWidget(comparatorButton);
        y += rowHeight + spacing + 6;

        y = buildCustomDisplayField(centerX, y, totalWidth, rowHeight, spacing);
        saveButton(centerX, y, totalWidth, rowHeight);
    }

    private Component getEnchantmentButtonText() {
        if (enchantmentId == null || enchantmentId.isEmpty()) {
            return Component.translatable("visual_set_edit.gui.click_select_item");
        }
        String name = EnchantmentCondition.enchantmentDisplayName(enchantmentId);
        return Component.literal(name.isEmpty() ? enchantmentId : name);
    }

    //铁魔法条件
    void buildIronSpellFields(int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        List<String> isFieldOpts = List.of("MANA", "MANA_PERCENT", "CASTING");
        if (isField == null || isField.isEmpty() || !isFieldOpts.contains(isField)) {
            isField = isFieldOpts.get(0);
        }
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.field"), font));
        y += rowHeight;
        CycleButton<String> isFieldButton = CycleButton.<String>builder(s -> Component.translatable("visual_set_edit.gui.condition.field.iron_spell." + s))
                .withValues(isFieldOpts)
                .displayOnlyValue()
                .withInitialValue(isField)
                .create(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                        Component.translatable("visual_set_edit.gui.condition.field"), (btn, val) -> {
                            isField = val;
                            init();
                        });
        addRenderableWidget(isFieldButton);
        y += rowHeight + spacing;

        if (!"CASTING".equals(isField)) {
            addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.comparator"), font));
            y += rowHeight;
            CycleButton<String> isComparatorButton = CycleButton.<String>builder(s -> Component.translatable("visual_set_edit.gui.condition.comparator." + s))
                    .withValues("EQ", "NEQ", "GT", "LT", "GTE", "LTE")
                    .displayOnlyValue()
                    .withInitialValue(isComparator)
                    .create(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                            Component.translatable("visual_set_edit.gui.condition.comparator"), (btn, val) -> isComparator = val);
            addRenderableWidget(isComparatorButton);
            y += rowHeight + spacing;

            addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.value"), font));
            y += rowHeight;
            isValueEdit = new EditBox(font, centerX - totalWidth / 2, y, totalWidth, rowHeight,
                    Component.translatable("visual_set_edit.gui.condition.value"));
            isValueEdit.setMaxLength(5201314);
            isValueEdit.setValue(isValueRaw != null ? isValueRaw : String.valueOf(isValue));
            isValueEdit.setResponder(s -> isValueRaw = s);
            addRenderableWidget(isValueEdit);
            y += rowHeight + spacing;
        }
        y += 6;
        y = buildCustomDisplayField(centerX, y, totalWidth, rowHeight, spacing);
        saveButton(centerX, y, totalWidth, rowHeight);
    }
    //属性条件
    void buildAttributeConditionFields(int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        // 属性选择按钮
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.attribute"), font));
        y += rowHeight;
        selectAttrButton = Button.builder(getAttrButtonText(), btn -> {
            assert minecraft != null;
            minecraft.setScreen(new AttributeListScreen(this, rl -> {
                attrId = rl.toString();
                selectAttrButton.setMessage(getAttrButtonText());
            }));
        }).pos(centerX - totalWidth / 2, y).size(totalWidth, rowHeight).build();
        addRenderableWidget(selectAttrButton);
        y += rowHeight + spacing;

        // 比较符
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.comparator"), font));
        y += rowHeight;
        CycleButton<String> comparatorBtn = CycleButton.<String>builder(s -> Component.translatable("visual_set_edit.gui.condition.comparator." + s))
                .withValues("EQ", "NEQ", "GT", "LT", "GTE", "LTE")
                .displayOnlyValue()
                .withInitialValue(attrComparator)
                .create(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                        Component.translatable("visual_set_edit.gui.condition.comparator"), (btn, val) -> attrComparator = val);
        addRenderableWidget(comparatorBtn);
        y += rowHeight + spacing;

        // 数值输入
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.value"), font));
        y += rowHeight;
        attrValueEdit = new EditBox(font, centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.value"));
        attrValueEdit.setMaxLength(5201314);
        attrValueEdit.setValue(attrValueRaw != null ? attrValueRaw : String.valueOf(attrValue));
        attrValueEdit.setResponder(s -> attrValueRaw = s);
        addRenderableWidget(attrValueEdit);
        y += rowHeight + spacing;

        y = buildCustomDisplayField(centerX, y, totalWidth, rowHeight, spacing);
        saveButton(centerX, y, totalWidth, rowHeight);
    }

    //计分板条件
    void buildScoreboardConditionFields(int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        // 计分板选择按钮
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.scoreboard.objective"), font));
        y += rowHeight;
        selectSbButton = Button.builder(getSbButtonText(), btn -> {
            assert minecraft != null;
            minecraft.setScreen(new ScoreboardObjectiveListScreen(this, name -> {
                sbObjective = name;
                selectSbButton.setMessage(getSbButtonText());
            }));
        }).pos(centerX - totalWidth / 2, y).size(totalWidth, rowHeight).build();
        addRenderableWidget(selectSbButton);
        y += rowHeight + spacing;

        // 比较符
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.comparator"), font));
        y += rowHeight;
        CycleButton<String> comparatorBtn = CycleButton.<String>builder(s -> Component.translatable("visual_set_edit.gui.condition.comparator." + s))
                .withValues("EQ", "NEQ", "GT", "LT", "GTE", "LTE")
                .displayOnlyValue()
                .withInitialValue(sbComparator)
                .create(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                        Component.translatable("visual_set_edit.gui.condition.comparator"), (btn, val) -> sbComparator = val);
        addRenderableWidget(comparatorBtn);
        y += rowHeight + spacing;

        // 数值输入
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.value"), font));
        y += rowHeight;
        sbValueEdit = new EditBox(font, centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.value"));
        sbValueEdit.setMaxLength(5201314);
        sbValueEdit.setValue(sbValueRaw != null ? sbValueRaw : String.valueOf(sbValue));
        sbValueEdit.setResponder(s -> sbValueRaw = s);
        addRenderableWidget(sbValueEdit);
        y += rowHeight + spacing;

        y = buildCustomDisplayField(centerX, y, totalWidth, rowHeight, spacing);
        saveButton(centerX, y, totalWidth, rowHeight);
    }

    //复合条件
    void buildCompositeFields(int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.composite.op"), font));
        y += rowHeight;
        CycleButton<String> compOpButton = CycleButton.<String>builder(s -> Component.translatable("visual_set_edit.gui.condition.composite.op." + s))
                .withValues("AND", "OR", "NOT")
                .displayOnlyValue()
                .withInitialValue(compOp)
                .create(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                        Component.translatable("visual_set_edit.gui.condition.composite.op"), (btn, val) -> compOp = val);
        addRenderableWidget(compOpButton);
        y += rowHeight + spacing;

        // 子条件列表
        addRenderableWidget(new StringWidget(centerX - totalWidth / 2, y, totalWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.composite.children"), font));
        y += rowHeight;

        for (int i = 0; i < tempChildren.size(); i++) {
            Condition child = tempChildren.get(i);
            int index = i;
            String text = child.getFinalDisplayText();
            addRenderableWidget(Button.builder(Component.literal(text), btn -> {
                assert minecraft != null;
                minecraft.setScreen(new ConditionEditScreen(edited -> {
                    tempChildren.set(index, edited);
                    minecraft.setScreen(this);
                }, this, child));
            }).pos(centerX - totalWidth / 2, y).size(totalWidth - 22, rowHeight).build());

            addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.delete"),
                    btn -> {
                        tempChildren.remove(index);
                        init();
                    }).pos(centerX - totalWidth / 2 + totalWidth - 20, y).size(20, rowHeight).build());
            y += rowHeight + 2;
        }

        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.add_child_condition"),
                btn -> {
                    assert minecraft != null;
                    minecraft.setScreen(new ConditionEditScreen(child -> {
                        tempChildren.add(child);
                        minecraft.setScreen(this);
                    }, this));
                }).pos(centerX - totalWidth / 2, y).size(totalWidth, rowHeight).build());
        y += rowHeight + 6;

        y = buildCustomDisplayField(centerX, y, totalWidth, rowHeight, spacing);
        saveButton(centerX, y, totalWidth, rowHeight);
    }

    //自定义显示文本（与效果系统一致，优先于自动生成的描述）
    public int buildCustomDisplayField(int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        // 一行要装下「模式 + 输入框 + 语言」，比其它行宽一些
        int rowWidth = Math.max(totalWidth, 240);
        addRenderableWidget(new StringWidget(centerX - rowWidth / 2, y, rowWidth, rowHeight,
                Component.translatable("visual_set_edit.gui.condition.custom_display_text"), font));
        y += rowHeight;
        if (customTextField == null) {
            customTextField = new LocalizedTextField(this::addRenderableWidget,
                    conditionTextValue, "cond",
                    Component.translatable("visual_set_edit.gui.condition.custom_display_text"));
        }
        customTextField.build(font, centerX, y, rowWidth, rowHeight);
        y += rowHeight + spacing;
        return y;
    }

    // 保存按钮；各类型编辑界面在字段渲染完后调用。外部自定义编辑器也用它收尾，必须在 init() 内调用
    public void saveButton(int centerX, int y, int totalWidth, int rowHeight) {
        addRenderableWidget(Button.builder(
                Component.translatable("visual_set_edit.gui.save"),
                b -> {
                    Condition c = createCondition();
                    if (c != null) {
                        onSave.accept(c);
                        assert minecraft != null;
                        minecraft.setScreen(returnTo);
                    }
                }
        ).pos(centerX - totalWidth / 2, y).size(totalWidth, rowHeight).build());
    }

    private Condition createCondition() {
        ConditionEditorRegistry.Editor editor = ConditionEditorRegistry.getOrDefault(condType);
        return applyCustomDisplay(editor.create(this));
    }

    Font fieldFont() {
        return font;
    }

    public void attachField(AbstractWidget widget) {
        addRenderableWidget(widget);
    }

    // 条件编辑界面注册
    static void registerEditors() {
        ConditionEditorRegistry.register("environment", new ConditionEditorRegistry.Editor() {
            @Override
            public void buildFields(ConditionEditScreen screen, int centerX, int y, int totalWidth, int rowHeight, int spacing) {
                screen.buildCommonFields(centerX, y, totalWidth, rowHeight, spacing);
            }

            @Override
            public void loadFrom(ConditionEditScreen screen, Condition entry) {
                if (!(entry instanceof EnvironmentCondition env)) return;
                screen.field = env.field;
                screen.comparator = env.comparator;
                screen.value = env.value;
                // 脚下方块：tag 优先推导模式，避免界面显示与求值口径不一致
                boolean hasTag = env.blockTagId != null && !env.blockTagId.isBlank();
                screen.onBlockMode = hasTag ? "TAG" : "BLOCK";
                screen.onBlockId = hasTag ? null : env.blockId;
                screen.onBlockTagId = hasTag ? env.blockTagId : null;
                // 结构同理：tag 优先推导模式
                boolean hasStructTag = env.structureTagId != null && !env.structureTagId.isBlank();
                screen.structureMode = hasStructTag ? "TAG" : "STRUCTURE";
                screen.structureId = hasStructTag ? null : env.structureId;
                screen.structureTagId = hasStructTag ? env.structureTagId : null;
            }

            @Override
            public Condition create(ConditionEditScreen screen) {
                EnvironmentCondition e = new EnvironmentCondition();
                e.field = screen.field;
                e.comparator = screen.comparator;
                e.value = screen.value; // 天气下拉直接更新了 value 字段
                if (screen.valueEdit != null) e.value = screen.valueEdit.getValue(); // 覆盖以保证最新值
                // 脚下方块按模式只写一侧，另一侧保持 null
                if ("ON_BLOCK".equals(screen.field)) {
                    // 没有比较关系，落盘不带 value/comparator，避免脏字段
                    e.value = null;
                    e.comparator = null;
                    if ("TAG".equals(screen.onBlockMode)) {
                        e.blockTagId = screen.onBlockTagId != null && !screen.onBlockTagId.isBlank()
                                ? screen.onBlockTagId.trim() : null;
                        e.blockId = null;
                    } else {
                        e.blockId = screen.onBlockId != null && !screen.onBlockId.isBlank()
                                ? screen.onBlockId.trim() : null;
                        e.blockTagId = null;
                    }
                }
                // 结构同样只写一侧
                if ("STRUCTURE".equals(screen.field)) {
                    e.value = null;
                    e.comparator = null;
                    if ("TAG".equals(screen.structureMode)) {
                        e.structureTagId = screen.structureTagId != null && !screen.structureTagId.isBlank()
                                ? screen.structureTagId.trim() : null;
                        e.structureId = null;
                    } else {
                        e.structureId = screen.structureId != null && !screen.structureId.isBlank()
                                ? screen.structureId.trim() : null;
                        e.structureTagId = null;
                    }
                }
                return e;
            }
        });

        ConditionEditorRegistry.register("player_state", new ConditionEditorRegistry.Editor() {
            @Override
            public void buildFields(ConditionEditScreen screen, int centerX, int y, int totalWidth, int rowHeight, int spacing) {
                screen.buildCommonFields(centerX, y, totalWidth, rowHeight, spacing);
            }

            @Override
            public void loadFrom(ConditionEditScreen screen, Condition entry) {
                if (!(entry instanceof PlayerStateCondition ps)) return;
                screen.field = ps.field;
                screen.comparator = ps.comparator;
                screen.value = ps.value;
                screen.playerStateEffectAmplifier = ps.effectAmplifier;
            }

            @Override
            public Condition create(ConditionEditScreen screen) {
                PlayerStateCondition p = new PlayerStateCondition();
                p.field = screen.field;
                p.comparator = screen.comparator;
                p.value = screen.valueEdit != null ? screen.valueEdit.getValue() : screen.value;
                p.effectAmplifier = screen.effectLevelEdit != null ? screen.playerStateEffectAmplifier : -1;
                // 布尔状态字段没有数值：比较符规范成 EQ/NEQ，value 不留残留
                if (screen.field != null && PlayerStateCondition.BOOLEAN_FIELDS.contains(screen.field)) {
                    p.comparator = "NEQ".equals(screen.comparator) ? "NEQ" : "EQ";
                    p.value = null;
                }
                return p;
            }
        });

        ConditionEditorRegistry.register("inventory", new ConditionEditorRegistry.Editor() {
            @Override
            public void buildFields(ConditionEditScreen screen, int centerX, int y, int totalWidth, int rowHeight, int spacing) {
                screen.buildInventoryFields(centerX, y, totalWidth, rowHeight, spacing);
            }

            @Override
            public void loadFrom(ConditionEditScreen screen, Condition entry) {
                if (!(entry instanceof InventoryCondition inv)) return;
                screen.invSlot = inv.slot != null ? inv.slot : "HEAD";
                if (inv.itemCondition != null) {
                    screen.invItemId = inv.itemCondition.itemId;
                    screen.invTagId = inv.itemCondition.tagId;
                    screen.invNbtRule = inv.itemCondition.nbtRule;
                    screen.invDurMin = inv.itemCondition.durabilityMinPercent;
                    screen.invDurMax = inv.itemCondition.durabilityMaxPercent;
                }
            }

            @Override
            public Condition create(ConditionEditScreen screen) {
                InventoryCondition ic = new InventoryCondition();
                ic.slot = screen.invSlot;
                SlotCondition sc = new SlotCondition();
                sc.itemId = screen.invItemId;
                sc.tagId = screen.invTagId;
                sc.nbtRule = screen.invNbtRule;
                try { sc.durabilityMinPercent = Integer.parseInt(screen.invDurMinEdit.getValue()); } catch (Exception ignored) {}
                try { sc.durabilityMaxPercent = Integer.parseInt(screen.invDurMaxEdit.getValue()); } catch (Exception ignored) {}
                ic.itemCondition = sc;
                return ic;
            }
        });

        ConditionEditorRegistry.register("enchantment", new ConditionEditorRegistry.Editor() {
            @Override
            public void buildFields(ConditionEditScreen screen, int centerX, int y, int totalWidth, int rowHeight, int spacing) {
                screen.buildEnchantmentFields(centerX, y, totalWidth, rowHeight, spacing);
            }

            @Override
            public void loadFrom(ConditionEditScreen screen, Condition entry) {
                if (!(entry instanceof EnchantmentCondition ec)) return;
                screen.enchSlot = ec.slot != null && !ec.slot.isEmpty() ? ec.slot : "MAINHAND";
                screen.enchantmentId = ec.enchantmentId != null ? ec.enchantmentId : "";
                screen.enchLevel = ec.level;
                screen.enchComparator = ec.comparator != null ? ec.comparator : "EQ";
            }

            @Override
            public Condition create(ConditionEditScreen screen) {
                EnchantmentCondition ec = new EnchantmentCondition();
                ec.slot = screen.enchSlot;
                ec.enchantmentId = screen.enchantmentId;
                ec.level = screen.enchLevel;
                // 输入框可能停在 "-" 这类中间态，解析失败时沿用最后一次有效值
                if (screen.enchLevelEdit != null) {
                    try {
                        ec.level = Integer.parseInt(screen.enchLevelEdit.getValue().trim());
                    } catch (Exception ignored) {}
                }
                ec.comparator = screen.enchComparator;
                return ec;
            }
        });

        ConditionEditorRegistry.register("iron_spell", new ConditionEditorRegistry.Editor() {
            @Override
            public void buildFields(ConditionEditScreen screen, int centerX, int y, int totalWidth, int rowHeight, int spacing) {
                screen.buildIronSpellFields(centerX, y, totalWidth, rowHeight, spacing);
            }

            @Override
            public void loadFrom(ConditionEditScreen screen, Condition entry) {
                if (!(entry instanceof IronSpellCondition is)) return;
                screen.isField = is.field;
                screen.isComparator = is.comparator;
                screen.isValue = is.value;
                screen.isValueRaw = rawOf(is.valueExpression, is.value);
            }

            @Override
            public Condition create(ConditionEditScreen screen) {
                IronSpellCondition is = new IronSpellCondition();
                is.field = screen.isField;
                is.comparator = screen.isComparator;
                String raw = (screen.isValueRaw != null ? screen.isValueRaw : String.valueOf(screen.isValue)).trim();
                if (ExpressionEvaluator.looksLikeExpression(raw)) {
                    is.valueExpression = raw;
                    is.value = screen.isValue;
                } else {
                    try { is.value = Double.parseDouble(raw); } catch (Exception ignored) {}
                }
                return is;
            }
        });

        ConditionEditorRegistry.register("attribute", new ConditionEditorRegistry.Editor() {
            @Override
            public void buildFields(ConditionEditScreen screen, int centerX, int y, int totalWidth, int rowHeight, int spacing) {
                screen.buildAttributeConditionFields(centerX, y, totalWidth, rowHeight, spacing);
            }

            @Override
            public void loadFrom(ConditionEditScreen screen, Condition entry) {
                if (!(entry instanceof AttributeCondition attrCond)) return;
                screen.attrId = attrCond.attributeId;
                screen.attrComparator = attrCond.comparator;
                screen.attrValue = attrCond.value;
                screen.attrValueRaw = rawOf(attrCond.valueExpression, attrCond.value);
            }

            @Override
            public Condition create(ConditionEditScreen screen) {
                AttributeCondition ac = new AttributeCondition();
                ac.attributeId = screen.attrId;
                ac.comparator = screen.attrComparator;
                String raw = (screen.attrValueRaw != null ? screen.attrValueRaw : String.valueOf(screen.attrValue)).trim();
                if (ExpressionEvaluator.looksLikeExpression(raw)) {
                    ac.valueExpression = raw;
                    ac.value = screen.attrValue;
                } else {
                    try { ac.value = Double.parseDouble(raw); } catch (Exception ignored) {}
                }
                return ac;
            }
        });

        ConditionEditorRegistry.register("scoreboard", new ConditionEditorRegistry.Editor() {
            @Override
            public void buildFields(ConditionEditScreen screen, int centerX, int y, int totalWidth, int rowHeight, int spacing) {
                screen.buildScoreboardConditionFields(centerX, y, totalWidth, rowHeight, spacing);
            }

            @Override
            public void loadFrom(ConditionEditScreen screen, Condition entry) {
                if (!(entry instanceof ScoreboardCondition sbCond)) return;
                screen.sbObjective = sbCond.objective != null ? sbCond.objective : "";
                screen.sbComparator = sbCond.comparator != null ? sbCond.comparator : "GTE";
                screen.sbValue = sbCond.value;
                screen.sbValueRaw = rawOf(sbCond.valueExpression, sbCond.value);
            }

            @Override
            public Condition create(ConditionEditScreen screen) {
                ScoreboardCondition sbc = new ScoreboardCondition();
                sbc.objective = screen.sbObjective;
                sbc.comparator = screen.sbComparator;
                String raw = (screen.sbValueRaw != null ? screen.sbValueRaw : String.valueOf(screen.sbValue)).trim();
                if (ExpressionEvaluator.looksLikeExpression(raw)) {
                    sbc.valueExpression = raw;
                    sbc.value = screen.sbValue;
                } else {
                    try { sbc.value = Double.parseDouble(raw); } catch (Exception ignored) {}
                }
                return sbc;
            }
        });

        ConditionEditorRegistry.register("range", new ConditionEditorRegistry.Editor() {
            @Override
            public void buildFields(ConditionEditScreen screen, int centerX, int y, int totalWidth, int rowHeight, int spacing) {
                screen.buildRangeFields(centerX, y, totalWidth, rowHeight, spacing);
            }

            @Override
            public void loadFrom(ConditionEditScreen screen, Condition entry) {
                if (!(entry instanceof RangeCondition rc)) return;
                screen.rangeField = rc.field != null ? rc.field : "";
                screen.comparator = rc.comparator != null ? rc.comparator : "EQ";
                screen.rangeMinRaw = RangeCondition.formatBound(rc.min);
                screen.rangeMaxRaw = RangeCondition.formatBound(rc.max);
            }

            @Override
            public Condition create(ConditionEditScreen screen) {
                RangeCondition rc = new RangeCondition();
                rc.field = screen.rangeField;
                // 只有「在区间内 / 在区间外」两种语义，其余脏值一律归到 EQ
                rc.comparator = "NEQ".equals(screen.comparator) ? "NEQ" : "EQ";
                // 框里可能是输到一半的 "-" / "."，解析失败即当该侧无边界
                rc.min = RangeCondition.parseBound(
                        screen.rangeMinEdit != null ? screen.rangeMinEdit.getValue() : screen.rangeMinRaw);
                rc.max = RangeCondition.parseBound(
                        screen.rangeMaxEdit != null ? screen.rangeMaxEdit.getValue() : screen.rangeMaxRaw);
                return rc;
            }
        });

        ConditionEditorRegistry.register("composite", new ConditionEditorRegistry.Editor() {
            @Override
            public void buildFields(ConditionEditScreen screen, int centerX, int y, int totalWidth, int rowHeight, int spacing) {
                screen.buildCompositeFields(centerX, y, totalWidth, rowHeight, spacing);
            }

            @Override
            public void loadFrom(ConditionEditScreen screen, Condition entry) {
                if (!(entry instanceof CompositeCondition comp)) return;
                screen.compOp = comp.op;
                // 编辑缓冲在这里初始化，不能靠"空"反推是否已初始化
                screen.tempChildren.clear();
                if (comp.children != null) screen.tempChildren.addAll(comp.children);
            }

            @Override
            public Condition create(ConditionEditScreen screen) {
                CompositeCondition cc = new CompositeCondition();
                cc.op = screen.compOp;
                cc.children = new ArrayList<>(screen.tempChildren);
                return cc;
            }
        });
    }

    private Condition applyCustomDisplay(Condition c) {
        if (c != null) {
            conditionTextValue.applyTo(c);
        }
        return c;
    }

    private boolean isHasEffect() {
        return condType.equals("player_state") && "HAS_EFFECT".equals(field);
    }

    // 字段的显示文本：内置字段走 lang，外部注册字段优先用 FieldSpec 提供的文本。
    // 按钮和选择屏共用这一处，避免两边各写一套导致显示不一致
    private Component fieldDisplay(String fieldId) {
        ConditionFieldSpec ext = ConditionFieldRegistry.get(condType, fieldId);
        if (ext != null && ext.displayText() != null) return ext.displayText().get();
        return Component.translatable("visual_set_edit.gui.condition.field." + condType + "." + fieldId);
    }

    private Component rangeFieldDisplay(String fieldId) {
        return Component.translatable("visual_set_edit.gui.condition.field.range." + fieldId);
    }

    private List<String> getFieldOptions() {
        List<String> base = switch (condType) {
            case "environment" -> {
                List<String> options = new ArrayList<>(List.of("LIGHT_SKY", "LIGHT_BLOCK", "DIMENSION", "BIOME", "STRUCTURE", "Y", "ON_BLOCK", "WEATHER",
                        "MOON_PHASE", "TIME", "TEMPERATURE"));
                if (IntegrationManager.isL2HostilityLoaded()) {
                    options.add("L2H_CHUNK_DIFFICULTY");
                    options.add("L2H_PLAYER_DIFFICULTY");
                }
                yield options;
            }
            case "player_state" -> List.of("HEALTH", "FOOD", "ARMOR", "XP_LEVEL", "HAS_EFFECT",
                    "FALL_DISTANCE", "SUBMERGED", "ON_FIRE", "IN_LAVA", "SNEAKING", "SPRINTING", "SWIMMING",
                    "ON_GROUND", "ON_WALL", "FLYING", "SLEEPING", "RIDING","IS_HURT", "TAG");
            default -> List.of();
        };
        // 外部注册的字段追加在内置字段之后
        List<String> registered = ConditionFieldRegistry.fieldIdsOf(condType);
        if (registered.isEmpty()) return base;
        List<String> all = new ArrayList<>(base);
        all.addAll(registered);
        return all;
    }

    private Component getSlotButtonText() {
        return Component.translatable("visual_set_edit.slot." + invSlot.toLowerCase());
    }

    private Component getItemButtonText() {
        if (invItemId != null && !invItemId.isEmpty()) {
            return Component.literal(invItemId);
        }
        return Component.translatable("visual_set_edit.gui.click_select_item");
    }

    private Component getAttrButtonText() {
        if (attrId == null || attrId.isEmpty()) {
            return Component.translatable("visual_set_edit.gui.click_select_item");
        }
        ResourceLocation rl = ResourceLocation.tryParse(attrId);
        if (rl != null) {
            Attribute attr = ForgeRegistries.ATTRIBUTES.getValue(rl);
            if (attr != null) {
                return Component.translatable(attr.getDescriptionId());
            }
        }
        return Component.literal(attrId);
    }

    private Component getSbButtonText() {
        if (sbObjective == null || sbObjective.isEmpty()) {
            return Component.translatable("visual_set_edit.gui.click_select_item");
        }
        return Component.literal(sbObjective);
    }

    @Override
    public void render(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partial);
        for (PlaceholderSuggestor suggestor : suggestors) {
            suggestor.render(graphics, mouseX, mouseY);
        }
        graphics.drawCenteredString(font, Component.translatable("visual_set_edit.gui.edit_condition"),
                width / 2, 10, 0xFFFFFF);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        for (PlaceholderSuggestor suggestor : suggestors) {
            if (suggestor.keyPressed(keyCode)) return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        for (PlaceholderSuggestor suggestor : suggestors) {
            if (suggestor.mouseClicked(mouseX, mouseY)) return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollDelta) {
        for (PlaceholderSuggestor suggestor : suggestors) {
            if (suggestor.mouseScrolled(mouseX, mouseY, scrollDelta)) return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollDelta);
    }

    @Override
    public void onClose() {
        assert minecraft != null;
        minecraft.setScreen(returnTo);
    }
}
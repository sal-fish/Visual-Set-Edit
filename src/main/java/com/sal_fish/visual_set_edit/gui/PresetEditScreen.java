package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.data.Preset;
import com.sal_fish.visual_set_edit.data.SetPhase;
import com.sal_fish.visual_set_edit.lang.VseLang;
import com.sal_fish.visual_set_edit.network.VsePacketHandler;
import com.sal_fish.visual_set_edit.network.C2SUpdatePresetPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public class PresetEditScreen extends Screen {
    private final Preset preset;
    private final List<Preset> allPresets;
    private final Screen parent;
    private LocalizedTextField nameField;
    private int selectedPhase = -1;
    private boolean showTooltip;
    private int phaseScrollOffset = 0;

    private static final int PHASE_LIST_TOP = 190;
    private static final int PHASE_LIST_ROW_HEIGHT = 12;
    private static final int PHASE_LIST_X_START = 10;
    private static final int PHASE_LIST_X_END = 300;

    private int getMaxVisiblePhases() {
        return Math.max(1, (height - 30 - PHASE_LIST_TOP) / PHASE_LIST_ROW_HEIGHT);
    }

    public PresetEditScreen(Preset preset, List<Preset> allPresets, Screen parent) {
        super(Component.translatable("visual_set_edit.gui.preset_edit.title", preset.displayText()));
        this.preset = preset;
        this.allPresets = allPresets;
        this.parent = parent;
        this.showTooltip = preset.showTooltip;
    }

    @Override
    protected void init() {
        int x = width / 2 - 120;
        // 名称：模式（纯文本/本地化）+ 输入框 + 语言（键/en_us/zh_cn/...）
        if (nameField == null) {
            nameField = new LocalizedTextField(this::addRenderableWidget,
                    preset, "preset", Component.translatable("visual_set_edit.gui.name"));
        }
        // 比其它按钮宽一些，保证输入框还有可用宽度
        nameField.build(font, width / 2, 35, 300, 20);

        // 添加阶段
        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.add_phase"), b -> {
            nameField.commit();
            SetPhase phase = new SetPhase();
            phase.fallbackName = Component.translatable("visual_set_edit.gui.phase_added", preset.phases.size() + 1).getString();
            preset.phases.add(phase);
            selectedPhase = preset.phases.size() - 1;
        }).pos(x, 60).size(120, 20).build());

        // 编辑选中阶段
        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.edit_selected"), b -> {
            if (selectedPhase >= 0 && selectedPhase < preset.phases.size()) {
                nameField.commit();
                assert minecraft != null;
                minecraft.setScreen(new PhaseEditScreen(preset, selectedPhase, this));
            }
        }).pos(x + 125, 60).size(115, 20).build());

        // 删除选中阶段
        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.delete_selected"), b -> {
            nameField.commit();
            if (selectedPhase >= 0 && selectedPhase < preset.phases.size()) {
                preset.phases.remove(selectedPhase);
                if (selectedPhase >= preset.phases.size()) selectedPhase = preset.phases.size() - 1;
            }
        }).pos(x, 85).size(120, 20).build());

        // 返回按钮
        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.back"), b -> {
            nameField.commit();
            preset.showTooltip = showTooltip;
            assert minecraft != null;
            minecraft.setScreen(parent);
        }).pos(x + 125, 85).size(115, 20).build());

        // 保存到服务器
        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.save_to_server"), b -> {
            nameField.commit();
            preset.showTooltip = showTooltip;
            // 本地化译文攒在内存里，保存套装时统一落盘
            VseLang.flush();
            VsePacketHandler.INSTANCE.sendToServer(new C2SUpdatePresetPacket(allPresets));
        }).pos(x, 110).size(240, 20).build());

        // 工具提示开关
        addRenderableWidget(CycleButton.<Boolean>builder(b ->
                        Component.translatable("visual_set_edit.gui.show_tooltip.state",
                                b ? Component.translatable("visual_set_edit.gui.tooltip.on").getString()
                                        : Component.translatable("visual_set_edit.gui.tooltip.off").getString()))
                .withValues(true, false)
                .displayOnlyValue()
                .withInitialValue(showTooltip)
                .create(x, 135, 240, 20,
                        Component.translatable("visual_set_edit.gui.show_tooltip"),
                        (btn, val) -> showTooltip = val));

        // 编辑自定义提示
        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.edit_tooltip"),
                b -> {
                    nameField.commit();
                    assert minecraft != null;
                    minecraft.setScreen(new TooltipEditScreen(preset, this));
                }).pos(x, 160).size(240, 20).build());
    }

    @Override
    public void render(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partial);
        graphics.drawCenteredString(font, Component.translatable("visual_set_edit.gui.preset_edit.title", preset.displayText()), width / 2, 10, 0xFFFFFF);

        int maxVisible = getMaxVisiblePhases();
        int maxOffset = Math.max(0, preset.phases.size() - maxVisible);
        if (phaseScrollOffset > maxOffset) phaseScrollOffset = maxOffset;

        int y = PHASE_LIST_TOP;
        int end = Math.min(preset.phases.size(), phaseScrollOffset + maxVisible);
        for (int i = phaseScrollOffset; i < end; i++) {
            SetPhase phase = preset.phases.get(i);
            int color = i == selectedPhase ? 0xFFAA00 : 0xAAAAAA;
            graphics.drawString(font, phase.displayText() + " (" + phase.requiredCount + ")", PHASE_LIST_X_START, y, color);
            y += PHASE_LIST_ROW_HEIGHT;
        }

        // 滚动条
        if (preset.phases.size() > maxVisible) {
            int listHeight = maxVisible * PHASE_LIST_ROW_HEIGHT;
            int scrollBarX = width - 5;
            int scrollBarHeight = Math.max(4, (int) ((float) maxVisible / preset.phases.size() * listHeight));
            int scrollBarY = PHASE_LIST_TOP + (int) ((float) phaseScrollOffset / maxOffset * (listHeight - scrollBarHeight));
            graphics.fill(scrollBarX, PHASE_LIST_TOP, scrollBarX + 3, PHASE_LIST_TOP + listHeight, 0xFFAAAAAA);
            graphics.fill(scrollBarX, scrollBarY, scrollBarX + 3, scrollBarY + scrollBarHeight, 0xFFFFFFFF);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollDelta) {
        if (mouseY >= PHASE_LIST_TOP && mouseY <= height - 30) {
            int maxOffset = Math.max(0, preset.phases.size() - getMaxVisiblePhases());
            int newOffset = phaseScrollOffset - (int) Math.signum(scrollDelta);
            phaseScrollOffset = Math.max(0, Math.min(maxOffset, newOffset));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollDelta);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (x >= PHASE_LIST_X_START && x <= PHASE_LIST_X_END
                && y >= PHASE_LIST_TOP && y < PHASE_LIST_TOP + getMaxVisiblePhases() * PHASE_LIST_ROW_HEIGHT) {
            int index = phaseScrollOffset + (int) ((y - PHASE_LIST_TOP) / PHASE_LIST_ROW_HEIGHT);
            if (index >= 0 && index < preset.phases.size()) {
                selectedPhase = index;
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public void onClose() {
        nameField.commit();
        preset.showTooltip = showTooltip;
        assert minecraft != null;
        minecraft.setScreen(parent);
    }
}
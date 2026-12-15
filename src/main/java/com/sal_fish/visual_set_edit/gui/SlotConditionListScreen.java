package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.data.SetPhase;
import com.sal_fish.visual_set_edit.data.SlotCondition;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public class SlotConditionListScreen extends Screen {
    private final SetPhase phase;
    private final Screen parent;
    private int scrollOffset = 0;

    public SlotConditionListScreen(SetPhase phase, Screen parent) {
        super(Component.translatable("visual_set_edit.gui.slot_conditions_title"));
        this.phase = phase;
        this.parent = parent;
    }

    @Override
    protected void init() {
        int x = width / 2 - 100;
        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.add_slot"), b -> {
            SlotCondition newCond = new SlotCondition();
            newCond.slot = "HEAD";
            phase.slotConditions.add(newCond);
            assert minecraft != null;
            minecraft.setScreen(new SlotConditionEditScreen(phase, phase.slotConditions.size() - 1, this));
        }).pos(x, 40).size(200, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.back"), b -> {
            assert minecraft != null;
            minecraft.setScreen(parent);
        }).pos(x, height - 30).size(200, 20).build());

        scrollOffset = 0;
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g, mouseX, mouseY, partial);
        g.pose().pushPose();
        g.pose().translate(0, -scrollOffset, 0);
        for (var renderable : this.renderables) {
            renderable.render(g, mouseX, mouseY + scrollOffset, partial);
        }
        g.pose().popPose();
        g.drawCenteredString(font, title, width / 2, 5, 0xFFFFFF);
        int y = 70 - scrollOffset;
        for (int i = 0; i < phase.slotConditions.size(); i++) {
            SlotCondition cond = phase.slotConditions.get(i);
            String matchDesc;
            if (cond.tagId != null && !cond.tagId.isEmpty()) {
                matchDesc = "tag:" + cond.tagId;
            } else if (cond.itemId != null && !cond.itemId.isEmpty()) {
                matchDesc = cond.itemId;
            } else {
                matchDesc = "*";
            }
            String info = cond.slot + ": " + matchDesc;
            g.drawString(font, info, 10, y, 0xFFFFFF);
            y += 12;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int y = 70 - scrollOffset;
        for (int i = 0; i < phase.slotConditions.size(); i++) {
            if (mouseX >= 10 && mouseX <= 210 && mouseY >= y && mouseY <= y + 10) {
                assert minecraft != null;
                minecraft.setScreen(new SlotConditionEditScreen(phase, i, this));
                return true;
            }
            y += 12;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int totalHeight = 70 + phase.slotConditions.size() * 12;
        int maxScroll = Math.max(0, totalHeight - height + 40);
        scrollOffset = (int) Math.max(0, Math.min(maxScroll, scrollOffset - scrollY * 20));
        return true;
    }

    @Override
    public void onClose() {
        assert minecraft != null;
        minecraft.setScreen(parent);
    }
}
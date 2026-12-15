package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.lang.Localizable;
import com.sal_fish.visual_set_edit.lang.TextValue;
import com.sal_fish.visual_set_edit.lang.VseLang;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Map;

/**
 * 单条文本编辑屏，支持「纯文本 / 本地化」两种模式。
 * <p>
 * 编辑在草稿上做：取消时连 pending 缓冲一起回滚，避免半截译文留在内存里。
 */
public class TextInputScreen extends Screen {
    private final Screen parent;
    private final Localizable target;
    private final String kind;
    private final TextValue draft = new TextValue();
    private final Map<String, Map<String, String>> pendingSnapshot;
    private LocalizedTextField field;
    private boolean saved;

    /**
     * @param kind 自动生成键时用的类型前缀（preset / phase / slot / cond / effect）
     */
    public TextInputScreen(Screen parent, Localizable target, String kind) {
        super(Component.translatable("visual_set_edit.gui.edit_text"));
        this.parent = parent;
        this.target = target;
        this.kind = kind;
        this.draft.loadFrom(target);
        this.pendingSnapshot = VseLang.snapshotPending();
    }

    @Override
    protected void init() {
        int totalWidth = 240;
        int centerX = width / 2;
        if (field == null) {
            field = new LocalizedTextField(this::addRenderableWidget,
                    draft, kind, Component.translatable("visual_set_edit.gui.edit_text"));
        }
        field.build(font, centerX, 40, totalWidth, 20);

        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.save"), btn -> {
            field.commit();
            draft.applyTo(target);
            saved = true;
            if (minecraft != null) minecraft.setScreen(parent);
        }).pos(centerX - 100, 70).size(95, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.cancel"), btn -> {
            // 取消：数据对象本来就没动，回滚 pending 后返回
            // （按钮切界面不会走 onClose，所以这里要显式回滚）
            VseLang.restorePending(pendingSnapshot);
            if (minecraft != null) minecraft.setScreen(parent);
        }).pos(centerX + 5, 70).size(95, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        renderBackground(graphics, mouseX, mouseY, partial);
        for (var renderable : this.renderables) {
            renderable.render(graphics, mouseX, mouseY, partial);
        }
        graphics.drawCenteredString(font, Component.translatable("visual_set_edit.gui.edit_text"),
                this.width / 2, 20, 0xFFFFFF);
    }

    @Override
    public void onClose() {
        if (!saved) VseLang.restorePending(pendingSnapshot);
        if (minecraft != null) minecraft.setScreen(parent);
    }
}

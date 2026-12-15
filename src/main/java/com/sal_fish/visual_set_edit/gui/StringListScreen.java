package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.util.SearchUtil;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

// 通用字符串选择屏：给一组候选值和显示文本映射，点选后回调并返回父屏。
// 用来替代候选过多的 CycleButton。
public class StringListScreen extends Screen {

    // ScrollableSelectionList.Entry 要一个 ResourceLocation，这里只作占位，真实值走 rawId
    private static final ResourceLocation PLACEHOLDER =
            ResourceLocation.fromNamespaceAndPath("visual_set_edit", "list_entry");

    private final Screen parent;
    private final List<String> values;
    private final Function<String, Component> renderer;
    private final Consumer<String> onPick;
    private ScrollableSelectionList list;
    private EditBox searchField;

    public StringListScreen(Screen parent, Component title, List<String> values,
                            Function<String, Component> renderer, Consumer<String> onPick) {
        super(title);
        this.parent = parent;
        this.values = values;
        this.renderer = renderer;
        this.onPick = onPick;
    }

    @Override
    protected void init() {
        int listWidth = width - 40;
        int listHeight = height - 80;
        list = new ScrollableSelectionList(minecraft, 20, 40, listWidth, listHeight, 18, entry -> {
            onPick.accept(entry.getRawId());
            if (minecraft != null) {
                // setScreen 会重新 init 父屏，父屏按已保存的字段值重建控件
                minecraft.setScreen(parent);
            }
        });
        addWidget(list);

        searchField = new EditBox(font, 20, 20, listWidth, 20,
                Component.translatable("visual_set_edit.gui.search"));
        searchField.setMaxLength(5201314);
        searchField.setResponder(this::updateList);
        addRenderableWidget(searchField);
        updateList("");
    }

    private void updateList(String filter) {
        list.clearAllEntries();
        for (String value : values) {
            String display = displayOf(value);
            if (!filter.isEmpty()
                    && !SearchUtil.contains(display, filter)
                    && !SearchUtil.contains(value, filter)) {
                continue;
            }
            list.addEntry(new ScrollableSelectionList.Entry(
                    Component.literal(display), PLACEHOLDER, value, null));
        }
    }

    // 显示文本与值相同时不重复附带 ID，避免出现「HEALTH (HEALTH)」
    private String displayOf(String value) {
        String text = renderer != null ? renderer.apply(value).getString() : value;
        return text.equals(value) ? text : text + " (" + value + ")";
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        renderBackground(graphics, mouseX, mouseY, partial);
        // list 通过 addWidget 加入，不在 renderables 里，需要手动绘制
        list.render(graphics, mouseX, mouseY, partial);
        for (var renderable : this.renderables) {
            renderable.render(graphics, mouseX, mouseY, partial);
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}

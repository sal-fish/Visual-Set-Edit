package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.util.SearchUtil;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.function.Consumer;

// 结构 tag 列表：结构注册表是数据包注册表，客户端不一定全量持有，所以复用服务端同步通道
public class StructureTagListScreen extends Screen {
    private final Screen parent;
    private final Consumer<String> callback;
    private ScrollableSelectionList list;
    private EditBox searchField;
    private boolean requested;

    public StructureTagListScreen(Screen parent, Consumer<String> callback) {
        super(Component.translatable("visual_set_edit.gui.select_structure_tag"));
        this.parent = parent;
        this.callback = callback;
    }

    @Override
    protected void init() {
        int listWidth = width - 20;
        int listHeight = height - 60;
        list = new ScrollableSelectionList(minecraft, 10, 30, listWidth, listHeight, 16, entry -> {
            callback.accept(entry.getId().toString());
            if (minecraft != null) {
                minecraft.setScreen(parent);
            }
        });
        addWidget(list);

        searchField = new EditBox(font, 10, 10, listWidth, 16, Component.translatable("visual_set_edit.gui.search"));
        searchField.setMaxLength(5201314);
        addRenderableWidget(searchField);
        searchField.setResponder(this::updateList);
        updateList("");
    }

    private void updateList(String filter) {
        list.clearAllEntries();
        List<ResourceLocation> cached = RegistryListHelper.getRegistryIds("structure_tag");
        if (cached.isEmpty() && !requested) {
            RegistryListHelper.requestIfNeeded("structure_tag");
            requested = true;
        }

        if (cached.isEmpty()) {
            list.addEntry(new ScrollableSelectionList.Entry(
                    Component.translatable("visual_set_edit.gui.loading"),
                    ResourceLocation.fromNamespaceAndPath("vse", "loading"), null));
            return;
        }

        cached.stream()
                .sorted(ResourceLocation::compareNamespaced)
                .forEach(tagId -> {
                    // 显示即 id，搜索匹配同一串，看到什么就能搜到什么
                    if (!filter.isEmpty() && !SearchUtil.contains(tagId.toString(), filter)) return;
                    list.addEntry(new ScrollableSelectionList.Entry(
                            Component.literal(tagId.toString()), tagId, null));
                });
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        if (requested) {
            List<ResourceLocation> cached = RegistryListHelper.getRegistryIds("structure_tag");
            if (!cached.isEmpty()) {
                requested = false;
                updateList(searchField.getValue());
            }
        }
        renderBackground(graphics, mouseX, mouseY, partial);
        list.render(graphics, mouseX, mouseY, partial);
        searchField.render(graphics, mouseX, mouseY, partial);
        for (var renderable : this.renderables) {
            renderable.render(graphics, mouseX, mouseY, partial);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (searchField != null && !searchField.isMouseOver(x, y)) {
            searchField.setFocused(false);
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}

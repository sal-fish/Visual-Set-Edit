package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.util.SearchUtil;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Consumer;

public class StructureListScreen extends Screen {
    private final Screen parent;
    private final Consumer<ResourceLocation> callback;
    private ScrollableSelectionList list;
    private EditBox searchField;
    private boolean requested;

    public StructureListScreen(Screen parent, Consumer<ResourceLocation> callback) {
        super(Component.translatable("visual_set_edit.gui.select_structure"));
        this.parent = parent;
        this.callback = callback;
    }

    @Override
    protected void init() {
        int listWidth = width - 20;
        int listHeight = height - 60;
        list = new ScrollableSelectionList(minecraft, listWidth, listHeight, 30, 16, entry -> {
            callback.accept(entry.getId());
            assert minecraft != null;
            minecraft.setScreen(parent);
        });
        addWidget(list);

        searchField = new EditBox(font, 10, 10, listWidth, 16, Component.translatable("visual_set_edit.gui.search"));
        addRenderableWidget(searchField);
        searchField.setResponder(this::updateList);
        updateList("");
    }

    private void updateList(String filter) {
        list.clearAllEntries();
        List<ResourceLocation> cached = RegistryListHelper.getRegistryIds("structure");
        if (cached.isEmpty() && !requested) {
            RegistryListHelper.requestIfNeeded("structure");
            requested = true;
        }

        if (cached.isEmpty()) {
            list.addEntry(new ScrollableSelectionList.Entry(
                    Component.translatable("visual_set_edit.gui.loading"),
                    new ResourceLocation("vse", "loading"), null));
            return;
        }

        cached.stream()
                .sorted(ResourceLocation::compareNamespaced)
                .forEach(loc -> {
                    // 结构指南针同一套键：结构.<命名空间>.<路径>，路径里的 / 换成 .，这样不用自己写词条
                    String translationKey = "structure." + loc.getNamespace() + "." + loc.getPath().replace('/', '.');
                    Component displayName = Component.translatable(translationKey);
                    if (displayName.getString().equals(translationKey)) {
                        displayName = Component.literal(loc.toString());
                    }
                    // 搜索同时命中显示名和 id：显示的是中文名时，只匹配 id 等于搜不到自己看到的东西
                    if (!filter.isEmpty()
                            && !SearchUtil.contains(displayName.getString(), filter)
                            && !SearchUtil.contains(loc.toString(), filter)) return;
                    list.addEntry(new ScrollableSelectionList.Entry(displayName, loc, null));
                });
    }

    @Override
    public void render(@NotNull GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        if (requested) {
            List<ResourceLocation> cached = RegistryListHelper.getRegistryIds("structure");
            if (!cached.isEmpty()) {
                requested = false;
                updateList(searchField.getValue());
            }
        }
        renderBackground(graphics);
        list.render(graphics, mouseX, mouseY, partial);
        searchField.render(graphics, mouseX, mouseY, partial);
        super.render(graphics, mouseX, mouseY, partial);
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
        assert minecraft != null;
        minecraft.setScreen(parent);
    }
}
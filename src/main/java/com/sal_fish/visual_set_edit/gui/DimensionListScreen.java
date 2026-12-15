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

public class DimensionListScreen extends Screen {
    private final Screen parent;
    private final Consumer<ResourceLocation> callback;
    private ScrollableSelectionList list;
    private EditBox searchField;
    private boolean requested;

    public DimensionListScreen(Screen parent, Consumer<ResourceLocation> callback) {
        super(Component.translatable("visual_set_edit.gui.select_dimension"));
        this.parent = parent;
        this.callback = callback;
    }

    @Override
    protected void init() {
        int listWidth = width - 20;
        int listHeight = height - 60;
        int listX = (width - listWidth) / 2;
        list = new ScrollableSelectionList(minecraft, listX, 30, listWidth, listHeight, 16, entry -> {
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
        List<ResourceLocation> cached = RegistryListHelper.getRegistryIds("dimension");
        if (cached.isEmpty() && !requested) {
            RegistryListHelper.requestIfNeeded("dimension");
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
                .forEach(dimLocation -> {
                    String dimId = dimLocation.toString();
                    if (!filter.isEmpty() && !SearchUtil.contains(dimId, filter)) return;

                    String translationKey = "dimension." + dimLocation.getNamespace() + "." + dimLocation.getPath();
                    Component displayName = Component.translatable(translationKey);
                    if (displayName.getString().equals(translationKey)) {
                        displayName = Component.literal(dimId);
                    }
                    list.addEntry(new ScrollableSelectionList.Entry(displayName, dimLocation, null));
                });
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partial) {
        if (requested) {
            List<ResourceLocation> cached = RegistryListHelper.getRegistryIds("dimension");
            if (!cached.isEmpty()) {
                requested = false;
                updateList(searchField.getValue());
            }
        }
        renderBackground(g, mouseX, mouseY, partial);
        list.render(g, mouseX, mouseY, partial);
        for (var renderable : this.renderables) {
            renderable.render(g, mouseX, mouseY, partial);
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
        assert minecraft != null;
        minecraft.setScreen(parent);
    }
}
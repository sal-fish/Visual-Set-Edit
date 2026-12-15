package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.util.SearchUtil;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

import java.util.Comparator;
import java.util.function.Consumer;

public class TagListScreen extends Screen {
    private final Screen parent;
    private final Consumer<String> callback;
    private ScrollableSelectionList list;
    private EditBox searchField;

    public TagListScreen(Screen parent, Consumer<String> callback) {
        super(Component.translatable("visual_set_edit.gui.select_tag"));
        this.parent = parent;
        this.callback = callback;
    }

    @Override
    protected void init() {
        int listWidth = width - 20;
        int listHeight = height - 60;
        int listX = (width - listWidth) / 2;
        list = new ScrollableSelectionList(minecraft, listX, 30, listWidth, listHeight, 16, entry -> {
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
        BuiltInRegistries.ITEM.getTagNames()
                .sorted(Comparator.comparing(tagKey -> tagKey.location().toString()))
                .forEach(tagKey -> {
                    String tagId = tagKey.location().toString();
                    if (!filter.isEmpty() && !SearchUtil.contains(tagId, filter)) return;
                    list.addEntry(new ScrollableSelectionList.Entry(
                            Component.literal(tagId),
                            tagKey.location(),
                            null
                    ));
                });
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partial) {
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
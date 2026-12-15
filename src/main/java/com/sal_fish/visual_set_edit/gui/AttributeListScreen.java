package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.util.SearchUtil;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.Comparator;
import java.util.Objects;
import java.util.function.Consumer;

public class AttributeListScreen extends Screen {
    private final Screen parent;
    private final Consumer<ResourceLocation> callback;
    private ScrollableSelectionList list;
    private EditBox searchField;

    public AttributeListScreen(Screen parent, Consumer<ResourceLocation> callback) {
        super(Component.translatable("visual_set_edit.gui.select_attribute"));
        this.parent = parent;
        this.callback = callback;
    }

    @Override
    protected void init() {
        int listWidth = width - 40;
        int listHeight = height - 80;
        int listX = (width - listWidth) / 2;
        list = new ScrollableSelectionList(minecraft, listX, 40, listWidth, listHeight, 18, entry -> {
            callback.accept(entry.getId());
            if (minecraft != null) {
                minecraft.setScreen(parent);
            }
        });
        addWidget(list);

        searchField = new EditBox(font, 20, 20, listWidth, 20, Component.translatable("visual_set_edit.gui.search"));
        addRenderableWidget(searchField);
        searchField.setMaxLength(5201314);
        searchField.setResponder(this::updateList);
        updateList("");
    }

    private void updateList(String filter) {
        list.clearAllEntries();
        Language lang = Language.getInstance();

        BuiltInRegistries.ATTRIBUTE.stream()
                .sorted(Comparator.comparing(attr -> Objects.requireNonNull(BuiltInRegistries.ATTRIBUTE.getKey(attr)).toString()))
                .forEach(attr -> {
                    ResourceLocation rl = BuiltInRegistries.ATTRIBUTE.getKey(attr);
                    String registeredName = rl != null ? rl.toString() : null;
                    String translatedName = Component.translatable(attr.getDescriptionId()).getString();

                    if (registeredName != null && (SearchUtil.contains(registeredName, filter) || SearchUtil.contains(translatedName, filter))) {
                        list.addEntry(new ScrollableSelectionList.Entry(
                                Component.literal(translatedName + " (" + registeredName + ")"),
                                rl, null
                        ));
                    }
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
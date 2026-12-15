package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.data.condition.ConditionText;
import com.sal_fish.visual_set_edit.util.SearchUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.Comparator;
import java.util.Optional;
import java.util.function.Consumer;

public class EnchantmentListScreen extends Screen {
    private final Screen parent;
    private final Consumer<ResourceLocation> callback;
    private ScrollableSelectionList list;
    private EditBox searchField;

    public EnchantmentListScreen(Screen parent, Consumer<ResourceLocation> callback) {
        super(Component.translatable("visual_set_edit.gui.select_enchantment"));
        this.parent = parent;
        this.callback = callback;
    }

    @Override
    protected void init() {
        int listWidth = width - 40;
        int listHeight = height - 80;
        list = new ScrollableSelectionList(minecraft, 20, 40, listWidth, listHeight, 18, entry -> {
            callback.accept(entry.getId());
            if (minecraft != null) {
                minecraft.setScreen(parent);
            }
        });
        addWidget(list);

        searchField = new EditBox(font, 20, 20, listWidth, 20, Component.translatable("visual_set_edit.gui.search"));
        searchField.setMaxLength(5201314);
        addRenderableWidget(searchField);
        searchField.setResponder(this::updateList);
        updateList("");
    }

    // 1.21 起附魔是数据驱动注册表，客户端只能从当前世界的 registryAccess 取
    private void updateList(String filter) {
        list.clearAllEntries();

        Minecraft minecraft = Minecraft.getInstance();
        RegistryAccess access = minecraft.level != null ? minecraft.level.registryAccess() : null;
        if (access == null) return;
        Optional<Registry<Enchantment>> registry = access.registry(Registries.ENCHANTMENT);
        if (registry.isEmpty()) return;

        Registry<Enchantment> reg = registry.get();
        reg.keySet().stream()
                .sorted(Comparator.comparing(ResourceLocation::toString))
                .forEach(rl -> {
                    String registeredName = rl.toString();
                    String translatedName = ConditionText.entry("enchantment", registeredName);
                    if (SearchUtil.contains(registeredName, filter) || SearchUtil.contains(translatedName, filter)) {
                        list.addEntry(new ScrollableSelectionList.Entry(
                                Component.literal(translatedName + " (" + registeredName + ")"),
                                rl, null));
                    }
                });
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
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

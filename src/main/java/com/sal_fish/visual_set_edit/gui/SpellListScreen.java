package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.util.SearchUtil;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.Comparator;
import java.util.function.Consumer;

public class SpellListScreen extends Screen {
    private static final ResourceLocation ALL = ResourceLocation.fromNamespaceAndPath("visual_set_edit", "all");

    private final Screen parent;
    private final Consumer<ResourceLocation> callback;
    private final boolean allOption;
    private ScrollableSelectionList list;
    private EditBox searchField;

    public SpellListScreen(Screen parent, Consumer<ResourceLocation> callback) {
        this(parent, callback, false);
    }

    public SpellListScreen(Screen parent, Consumer<ResourceLocation> callback, boolean allOption) {
        super(Component.translatable("visual_set_edit.gui.select_spell"));
        this.parent = parent;
        this.callback = callback;
        this.allOption = allOption;
    }

    @Override
    protected void init() {
        int listWidth = width - 40;
        int listHeight = height - 80;
        int listX = (width - listWidth) / 2;
        list = new ScrollableSelectionList(minecraft, listX, 40, listWidth, listHeight, 18, entry -> {
            callback.accept(ALL.equals(entry.getId()) ? null : entry.getId());
            if (minecraft != null) {
                minecraft.setScreen(parent);
            }
        });
        addWidget(list);

        searchField = new EditBox(font, 20, 20, listWidth, 20,
                Component.translatable("visual_set_edit.gui.search"));
        addRenderableWidget(searchField);
        searchField.setMaxLength(5201314);
        searchField.setResponder(this::updateList);
        updateList("");
    }

    private void updateList(String filter) {
        list.clearAllEntries();
        // 选了"全部"时回调传 null，调用侧据此把 spellId 清空
        if (allOption) {
            list.addEntry(new ScrollableSelectionList.Entry(
                    Component.translatable("visual_set_edit.gui.effect.spell_level_boost.all_spells"),
                    ALL,
                    null
            ));
        }
        Registry<AbstractSpell> spellRegistry = SpellRegistry.REGISTRY;
        if (spellRegistry == null) return;

        spellRegistry.stream()
                .sorted(Comparator.comparing(AbstractSpell::getSpellName))
                .filter(spell -> {
                    if (filter.isEmpty()) return true;
                    String name = Component.translatable(spell.getComponentId()).getString();
                    return SearchUtil.contains(name, filter) || SearchUtil.contains(spell.getSpellName(), filter);
                })
                .forEach(spell -> {
                    ResourceLocation id = spellRegistry.getKey(spell);
                    String displayName = Component.translatable(spell.getComponentId()).getString();
                    int min = spell.getMinLevel();
                    int max = spell.getMaxLevel();
                    String levelInfo = (min == max) ? String.valueOf(min) : min + "~" + max;
                    String fullText = displayName + " (" + levelInfo + ") (" + id + ")";
                    list.addEntry(new ScrollableSelectionList.Entry(
                            Component.literal(fullText),
                            id,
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
    public void onClose() {
        assert minecraft != null;
        minecraft.setScreen(parent);
    }
}

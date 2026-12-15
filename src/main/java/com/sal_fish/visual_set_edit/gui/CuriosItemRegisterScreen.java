package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.config.CuriosItemMappingManager;
import com.sal_fish.visual_set_edit.data.SlotProviderRegistry;
import com.sal_fish.visual_set_edit.integration.IModIntegration;
import com.sal_fish.visual_set_edit.integration.IntegrationManager;
import com.sal_fish.visual_set_edit.util.NbtMatcher;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class CuriosItemRegisterScreen extends Screen {

    private final Screen parent;
    private final String initialItemId;
    private String editingNbt;
    // 进入编辑时是否命中注册表里的已有条目
    private boolean editingExistingEntry;

    private String selectedItemId = null;
    private final List<String> selectedSlots = new ArrayList<>();
    private ScrollableSelectionList slotList;

    private boolean canQuickEquip = true;
    private boolean canRemove = true;

    private String capturedNbt = "";

    public CuriosItemRegisterScreen(Screen parent) {
        this(parent, null, null);
    }

    public CuriosItemRegisterScreen(Screen parent, String initialItemId) {
        this(parent, initialItemId, null);
    }

    public CuriosItemRegisterScreen(Screen parent, String initialItemId, String editingNbt) {
        super(Component.translatable("visual_set_edit.gui.curios_register.title"));
        this.parent = parent;
        this.initialItemId = initialItemId;
        this.editingNbt = editingNbt;
        if (initialItemId != null) {
            this.selectedItemId = initialItemId;
            loadEntryForEditing(initialItemId, editingNbt);
        }
    }

    private void loadEntryForEditing(String itemId, String nbt) {
        selectedSlots.clear();
        List<CuriosItemMappingManager.RegisteredEntry> entries =
                CuriosItemMappingManager.getEntries(itemId);

        CuriosItemMappingManager.RegisteredEntry target = null;
        if (nbt != null) {
            for (CuriosItemMappingManager.RegisteredEntry e : entries) {
                if (Objects.equals(e.nbt, nbt)) {
                    target = e;
                    break;
                }
            }
        } else {
            for (CuriosItemMappingManager.RegisteredEntry e : entries) {
                if (e.nbt == null) {
                    target = e;
                    break;
                }
            }
            if (target == null && !entries.isEmpty()) {
                target = entries.getFirst();
            }
        }

        if (target != null) {
            editingExistingEntry = true;
            selectedSlots.addAll(target.slots);
            canQuickEquip = target.canQuickEquip;
            canRemove = target.canRemove;
            capturedNbt = target.nbt != null ? target.nbt : "";
            editingNbt = target.nbt;
        } else {
            editingExistingEntry = false;
            capturedNbt = (nbt != null) ? nbt : "";
            editingNbt = (nbt != null && !nbt.isEmpty()) ? nbt : null;
            canQuickEquip = true;
            canRemove = true;
        }
    }

    // 当前编辑条目在注册表里的索引；-1 表示不是编辑已有条目
    private int editingEntryIndex() {
        if (selectedItemId == null || !editingExistingEntry) return -1;
        List<CuriosItemMappingManager.RegisteredEntry> entries =
                CuriosItemMappingManager.getEntries(selectedItemId);
        for (int i = 0; i < entries.size(); i++) {
            CuriosItemMappingManager.RegisteredEntry e = entries.get(i);
            boolean match = editingNbt != null ? Objects.equals(e.nbt, editingNbt) : e.nbt == null;
            if (match) return i;
        }
        return -1;
    }

    @Override
    protected void init() {
        clearWidgets();

        int centerX = width / 2 - 100;
        int y = 30;
        int halfWidth = 99;

        Button selectItemButton = Button.builder(
                getItemButtonText(),
                btn -> {
                    assert minecraft != null;
                    minecraft.setScreen(new ItemListScreen(this, "", rl -> {
                        selectedItemId = rl.toString();
                        editingNbt = null;
                        loadEntryForEditing(selectedItemId, null);
                        minecraft.setScreen(this);
                    }));
                }
        ).pos(centerX, y).size(halfWidth, 20).build();
        addRenderableWidget(selectItemButton);

        Button captureNbtButton = Button.builder(
                Component.translatable("visual_set_edit.gui.curios_register.capture_nbt"),
                btn -> {
                    assert minecraft != null;
                    String initialNbt = capturedNbt;
                    if (minecraft.player != null) {
                        ItemStack held = minecraft.player.getMainHandItem();
                        if (!held.isEmpty()) {
                            ResourceLocation key = BuiltInRegistries.ITEM.getKey(held.getItem());
                            if (key != null) {
                                selectedItemId = key.toString();
                                CompoundTag tag = NbtMatcher.toTag(held);
                                initialNbt = tag.isEmpty() ? "" : tag.toString();
                                selectItemButton.setMessage(getItemButtonText());
                            }
                        }
                    }
                    minecraft.setScreen(new FullNbtEditScreen(this, initialNbt, editedNbt -> {
                        capturedNbt = (editedNbt != null) ? editedNbt : "";
                        editingNbt = capturedNbt.isEmpty() ? null : capturedNbt;
                        loadEntryForEditing(selectedItemId, editingNbt);
                        minecraft.setScreen(this);
                        init();
                    }));
                }
        ).pos(centerX + halfWidth + 2, y).size(halfWidth, 20).build();
        addRenderableWidget(captureNbtButton);

        y += 22;

        if (selectedItemId != null && IntegrationManager.isCuriosLoaded()) {
            int listWidth = 200;
            int listHeight = Math.min(6 * 22, height - y - 100);
            int listX = (width - listWidth) / 2;
            slotList = new ScrollableSelectionList(minecraft, listX, y, listWidth, listHeight, 20,
                    entry -> {
                        if (entry instanceof SlotEntry slotEntry) {
                            String fullSlotId = slotEntry.fullSlotId;
                            if (selectedSlots.contains(fullSlotId)) {
                                selectedSlots.remove(fullSlotId);
                            } else {
                                selectedSlots.add(fullSlotId);
                            }
                            slotList.setSelected(null);
                        }
                    });
            addWidget(slotList);

            List<String> allSlots = IntegrationManager.getCurios().getExtraSlots();
            for (String slotId : allSlots) {
                String fullSlotId = "curios:" + slotId;
                slotList.addEntry(new SlotEntry(fullSlotId));
            }
            slotList.addEntry(new SlotEntry(IModIntegration.ANY_CURIOS_SLOT));
            y += listHeight + 5;
        }

        Button quickEquipButton = Button.builder(
                Component.translatable("visual_set_edit.gui.curios_register.quick_equip").append(": ")
                        .append(Component.translatable(canQuickEquip ? "options.on" : "options.off")),
                btn -> {
                    canQuickEquip = !canQuickEquip;
                    btn.setMessage(Component.translatable("visual_set_edit.gui.curios_register.quick_equip").append(": ")
                            .append(Component.translatable(canQuickEquip ? "options.on" : "options.off")));
                }
        ).pos(centerX, y).size(200, 20).build();
        addRenderableWidget(quickEquipButton);
        y += 22;

        Button canRemoveButton = Button.builder(
                Component.translatable("visual_set_edit.gui.curios_register.can_remove").append(": ")
                        .append(Component.translatable(canRemove ? "options.on" : "options.off")),
                btn -> {
                    canRemove = !canRemove;
                    btn.setMessage(Component.translatable("visual_set_edit.gui.curios_register.can_remove").append(": ")
                            .append(Component.translatable(canRemove ? "options.on" : "options.off")));
                }
        ).pos(centerX, y).size(200, 20).build();
        addRenderableWidget(canRemoveButton);
        y += 22;

        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.save"),
                btn -> {
                    if (selectedItemId != null) {
                        // 只操作当前编辑的那条，该物品的其他 NBT 条目不受影响
                        int editingIndex = editingEntryIndex();
                        if (selectedSlots.isEmpty()) {
                            // 取消全部勾选 = 删除当前条目
                            if (editingIndex >= 0) {
                                CuriosItemMappingManager.removeEntry(selectedItemId, editingIndex);
                            }
                        } else {
                            // 替换当前条目，不存在则新增
                            if (editingIndex >= 0) {
                                CuriosItemMappingManager.removeEntry(selectedItemId, editingIndex);
                            }
                            CuriosItemMappingManager.addEntry(
                                    selectedItemId,
                                    new ArrayList<>(selectedSlots),
                                    canQuickEquip,
                                    canRemove,
                                    (editingNbt == null || editingNbt.isEmpty()) ? null : editingNbt
                            );
                        }
                    }
                    assert minecraft != null;
                    minecraft.setScreen(parent);
                }).pos(centerX, y).size(200, 20).build());
        y += 25;

        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.curios_registered.button"),
                btn -> {
                    assert minecraft != null;
                    minecraft.setScreen(new RegisteredItemsScreen(this));
                }).pos(centerX, y).size(200, 20).build());
        y += 25;

        addRenderableWidget(Button.builder(Component.translatable("visual_set_edit.gui.back"),
                btn -> {
                    assert minecraft != null;
                    minecraft.setScreen(parent);
                }).pos(centerX, y).size(200, 20).build());
    }

    private Component getItemButtonText() {
        if (selectedItemId != null && !selectedItemId.isEmpty()) {
            ResourceLocation rl = ResourceLocation.tryParse(selectedItemId);
            if (rl != null) {
                Item item = BuiltInRegistries.ITEM.get(rl);
                if (item != null) {
                    return Component.translatable(item.getDescriptionId());
                }
            }
            return Component.literal(selectedItemId);
        }
        return Component.translatable("visual_set_edit.gui.click_select_item");
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g, mouseX, mouseY, partial);
        if (slotList != null) {
            slotList.render(g, mouseX, mouseY, partial);
        }
        for (var renderable : this.renderables) {
            renderable.render(g, mouseX, mouseY, partial);
        }
        g.drawCenteredString(font, Component.translatable("visual_set_edit.gui.curios_register.title"),
                width / 2, 10, 0xFFFFFF);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (slotList != null && slotList.isMouseOver(mouseX, mouseY)) {
            if (slotList.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (slotList != null && slotList.isMouseOver(mouseX, mouseY)) {
            return slotList.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        assert minecraft != null;
        minecraft.setScreen(parent);
    }

    public String getInitialItemId() {
        return initialItemId;
    }

    private class SlotEntry extends ScrollableSelectionList.Entry {
        final String fullSlotId;

        SlotEntry(String fullSlotId) {
            super(Component.literal(fullSlotId), ResourceLocation.fromNamespaceAndPath("vse", "slot"), null);
            this.fullSlotId = fullSlotId;
        }

        @Override
        public @NotNull Component getNarration() {
            return Component.literal(fullSlotId);
        }

        @Override
        public void render(@NotNull GuiGraphics graphics, int index, int top, int left, int rowWidth, int rowHeight,
                           int mouseX, int mouseY, boolean hovered, float partialTick) {
            String slotId = fullSlotId.startsWith("curios:") ? fullSlotId.substring(7) : fullSlotId;
            boolean checked = selectedSlots.contains(fullSlotId);
            String prefix = checked ? "[✔] " : "[ ] ";
            String text;
            if (fullSlotId.equals(IModIntegration.ANY_CURIOS_SLOT)) {
                text = prefix + Component.translatable("visual_set_edit.slot.any").getString();
            } else {
                // 槽位翻译名可能重名，补上槽位键区分
                text = prefix + Component.translatable("curios.identifier." + slotId).getString()
                        + " (" + fullSlotId + ")";
            }
            graphics.drawString(font, text, left, top + (rowHeight - 8) / 2, 0xFFFFFF);
        }

        @Override
        public boolean mouseClicked(double pMouseX, double pMouseY, int pButton) {
            return true;
        }
    }
}
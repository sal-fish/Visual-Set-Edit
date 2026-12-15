package com.sal_fish.visual_set_edit.client;

import com.sal_fish.visual_set_edit.config.CuriosItemMappingManager;
import com.sal_fish.visual_set_edit.config.CuriosItemMappingManager.RegisteredEntry;
import com.sal_fish.visual_set_edit.integration.IModIntegration;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(value = Dist.CLIENT)
public class CuriosTooltipHandler {

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) return;

        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (key == null) return;
        String itemId = key.toString();

        List<RegisteredEntry> matchingEntries = CuriosItemMappingManager.getMatchingEntries(itemId, stack);
        if (matchingEntries.isEmpty()) return;

        List<String> slotIds = new ArrayList<>();
        boolean anySlot = false;
        for (RegisteredEntry entry : matchingEntries) {
            for (String slot : entry.slots) {
                if (IModIntegration.ANY_CURIOS_SLOT.equals(slot)) {
                    anySlot = true;
                    break;
                }
            }
            if (anySlot) break;
        }
        if (anySlot) {
            slotIds.add(IModIntegration.ANY_CURIOS_SLOT);
        } else {
            for (RegisteredEntry entry : matchingEntries) {
                for (String slot : entry.slots) {
                    String cleaned = slot.startsWith("curios:") ? slot.substring(7) : slot;
                    if (!slotIds.contains(cleaned)) {
                        slotIds.add(cleaned);
                    }
                }
            }
        }
        if (slotIds.isEmpty()) return;

        MutableComponent slotsTooltip = Component.translatable("curios.tooltip.slot")
                .append(" ")
                .withStyle(ChatFormatting.GOLD);

        for (int i = 0; i < slotIds.size(); i++) {
            String id = slotIds.get(i);
            MutableComponent type = IModIntegration.ANY_CURIOS_SLOT.equals(id)
                    ? Component.translatable("visual_set_edit.slot.any")
                    : Component.translatable("curios.identifier." + id);
            if (i < slotIds.size() - 1) {
                type = type.append(", ");
            }
            type = type.withStyle(ChatFormatting.YELLOW);
            slotsTooltip.append(type);
        }

        event.getToolTip().add(1, slotsTooltip);
    }
}
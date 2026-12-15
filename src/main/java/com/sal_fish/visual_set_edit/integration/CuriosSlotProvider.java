package com.sal_fish.visual_set_edit.integration;

import com.sal_fish.visual_set_edit.api.SlotProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class CuriosSlotProvider implements SlotProvider {

    public static final String ID = "curios";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<String> slotIds(LivingEntity entity) {
        Set<String> slotIds = CuriosApi.getSlots().keySet();
        return slotIds == null ? Collections.emptyList() : new ArrayList<>(slotIds);
    }

    @Override
    public List<ItemStack> stacks(LivingEntity entity, String slotId) {
        if (entity == null) return Collections.emptyList();
        Optional<ICurioStacksHandler> handler = CuriosApi.getCuriosInventory(entity)
                .flatMap(h -> h.getStacksHandler(slotId));
        if (handler.isEmpty()) return Collections.emptyList();

        IDynamicStackHandler stacks = handler.get().getStacks();
        int slots = stacks.getSlots();
        if (slots <= 0) return Collections.emptyList();

        List<ItemStack> result = new ArrayList<>();
        for (int i = 0; i < slots; i++) {
            ItemStack stack = stacks.getStackInSlot(i);
            if (stack != null && !stack.isEmpty()) result.add(stack);
        }
        return result;
    }
}

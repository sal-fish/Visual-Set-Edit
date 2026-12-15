package com.sal_fish.visual_set_edit.integration;

import com.sal_fish.visual_set_edit.VisualSetEdit;
import com.sal_fish.visual_set_edit.config.CuriosItemMappingManager;
import com.sal_fish.visual_set_edit.config.CuriosItemMappingManager.RegisteredEntry;
import com.sal_fish.visual_set_edit.data.effect.EffectEntry;
import com.sal_fish.visual_set_edit.data.effect.SlotCountEffectEntry;
import com.sal_fish.visual_set_edit.event.ActiveSetTracker;
import com.sal_fish.visual_set_edit.event.SetEventHandler;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.CuriosCapability;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.event.CurioCanEquipEvent;
import top.theillusivec4.curios.api.type.capability.ICurio;
import top.theillusivec4.curios.api.type.capability.ICurioItem;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import javax.annotation.Nonnull;
import java.util.*;

public class CuriosIntegration implements IModIntegration {

    @Override
    public boolean isLoaded() { return true; }

    @Override
    public void onInitialize() {
        NeoForge.EVENT_BUS.addListener(this::onCurioCanEquip);
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        // 为所有已注册物品一次性注册能力，传入所有物品实例
        event.registerItem(CuriosCapability.ITEM, (stack, ctx) -> {
            if (stack.isEmpty()) return null;
            ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (key == null) return null;
            String itemId = key.toString();

            List<RegisteredEntry> matching = CuriosItemMappingManager.getMatchingEntries(itemId, stack);
            if (matching.isEmpty()) return null;

            RegisteredEntry first = matching.get(0);
            ICurioItem curioItem = new VseCurioItem(first.canQuickEquip, first.canRemove);

            return new ICurio() {
                @Override
                public ItemStack getStack() { return stack; }

                @Override
                public void curioTick(SlotContext slotContext) { curioItem.curioTick(slotContext, stack); }

                @Override
                public void onEquip(SlotContext slotContext, ItemStack prevStack) { curioItem.onEquip(slotContext, prevStack, stack); }

                @Override
                public void onUnequip(SlotContext slotContext, ItemStack newStack) { curioItem.onUnequip(slotContext, newStack, stack); }

                @Override
                public boolean canEquip(SlotContext slotContext) { return curioItem.canEquip(slotContext, stack); }

                @Override
                public boolean canUnequip(SlotContext slotContext) { return curioItem.canUnequip(slotContext, stack); }

                @Override
                public List<Component> getSlotsTooltip(List<Component> tooltips, Item.TooltipContext context) {
                    return curioItem.getSlotsTooltip(tooltips, context, stack);
                }

                @Override
                public boolean canEquipFromUse(SlotContext slotContext) { return curioItem.canEquipFromUse(slotContext, stack); }

                @Override
                public void onEquipFromUse(SlotContext slotContext) { curioItem.onEquipFromUse(slotContext, stack); }

                @Nonnull
                @Override
                public SoundInfo getEquipSound(SlotContext slotContext) { return curioItem.getEquipSound(slotContext, stack); }

                @Override
                public void curioBreak(SlotContext slotContext) { curioItem.curioBreak(slotContext, stack); }

                @Override
                public boolean canSync(SlotContext slotContext) { return curioItem.canSync(slotContext, stack); }

                @Nonnull
                @Override
                public CompoundTag writeSyncData(SlotContext slotContext) { return curioItem.writeSyncData(slotContext, stack); }

                @Override
                public void readSyncData(SlotContext slotContext, CompoundTag compound) { curioItem.readSyncData(slotContext, compound, stack); }

                @Nonnull
                @Override
                public DropRule getDropRule(SlotContext slotContext, DamageSource source, boolean recentlyHit) {
                    return curioItem.getDropRule(slotContext, source, recentlyHit, stack);
                }

                @Override
                public List<Component> getAttributesTooltip(List<Component> tooltips, Item.TooltipContext context) {
                    return curioItem.getAttributesTooltip(tooltips, context, stack);
                }

                @Override
                public boolean makesPiglinsNeutral(SlotContext slotContext) { return curioItem.makesPiglinsNeutral(slotContext, stack); }

                @Override
                public boolean canWalkOnPowderedSnow(SlotContext slotContext) { return curioItem.canWalkOnPowderedSnow(slotContext, stack); }

                @Override
                public boolean isEnderMask(SlotContext slotContext, EnderMan enderMan) { return curioItem.isEnderMask(slotContext, enderMan, stack); }
            };
        }, BuiltInRegistries.ITEM.stream().toArray(Item[]::new));
    }

    private void onCurioCanEquip(CurioCanEquipEvent event) {
        ItemStack stack = event.getStack();
        if (stack.isEmpty()) return;
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (key == null) return;
        String itemId = key.toString();

        List<RegisteredEntry> matching = CuriosItemMappingManager.getMatchingEntries(itemId, stack);
        if (matching.isEmpty()) return;

        String targetSlot = event.getSlotContext().identifier();

        // 检查任意槽位条目
        for (RegisteredEntry entry : matching) {
            for (String allowed : entry.slots) {
                if (IModIntegration.ANY_CURIOS_SLOT.equals(allowed)) {
                    event.setEquipResult(TriState.TRUE);
                    SetEventHandler.forceReevaluate(event.getEntity());
                    return;
                }
            }
        }

        // 检查具体槽位
        for (RegisteredEntry entry : matching) {
            for (String allowed : entry.slots) {
                String normalized = allowed.startsWith("curios:") ? allowed.substring(7) : allowed;
                if (targetSlot.equals(normalized)) {
                    event.setEquipResult(TriState.TRUE);
                    break;
                }
            }
            if (event.getEquipResult() == TriState.TRUE) break;
        }
        SetEventHandler.forceReevaluate(event.getEntity());
    }

    // 移除实体上残留的本模组槽位修饰符，保留仍在激活列表中的；保留项先摘后挂，清掉 Curios 从存档恢复的缓存副本
    public static void cleanupSlotModifiers(LivingEntity entity) {
        if (!IntegrationManager.isCuriosLoaded()) return;

        Set<String> keep = new HashSet<>();
        List<SlotCountEffectEntry> active = new ArrayList<>();
        for (var activePhase : ActiveSetTracker.getActivePhases(entity)) {
            for (EffectEntry entry : activePhase.phase().effects) {
                if (entry instanceof SlotCountEffectEntry slot) {
                    slot.ensureUniqueId();
                    keep.add(slot.uniqueId);
                    active.add(slot);
                }
            }
        }

        for (SlotCountEffectEntry slot : active) {
            String realSlotId = slot.slotId.startsWith("curios:") ? slot.slotId.substring(7) : slot.slotId;
            slot.remove(entity);
            CuriosApi.getCuriosInventory(entity).ifPresent(handler ->
                    handler.getStacksHandler(realSlotId).ifPresent(ICurioStacksHandler::clearCachedModifiers));
            slot.apply(entity);
        }

        CuriosApi.getCuriosInventory(entity).ifPresent(handler -> {
            for (Map.Entry<String, ICurioStacksHandler> e : handler.getCurios().entrySet()) {
                for (ResourceLocation id : new ArrayList<>(e.getValue().getModifiers().keySet())) {
                    if (!VisualSetEdit.MODID.equals(id.getNamespace())) continue;
                    if (keep.contains(id.getPath())) continue;
                    handler.removeSlotModifier(e.getKey(), id);
                }
            }
        });
    }

    @Override public double getMana(LivingEntity player) { return 0; }
    @Override public double getManaPercent(LivingEntity player) { return 0; }
    @Override public boolean isCasting(LivingEntity player) { return false; }
    @Override public void tryCastActiveSpell(LivingEntity player) {}

    @Override public List<String> getExtraSlots() { return new ArrayList<>(CuriosApi.getSlots(false).keySet()); }

    @Override public ItemStack getSlotStack(LivingEntity entity, String slotId) {
        List<ItemStack> stacks = getSlotStacks(entity, slotId);
        return stacks.isEmpty() ? ItemStack.EMPTY : stacks.get(0);
    }

    @Override public List<ItemStack> getSlotStacks(LivingEntity entity, String slotId) {
        Optional<ICuriosItemHandler> handler = CuriosApi.getCuriosInventory(entity);
        return handler.flatMap(h -> h.getStacksHandler(slotId))
                .map(stacksHandler -> {
                    IDynamicStackHandler stacks = stacksHandler.getStacks();
                    List<ItemStack> result = new ArrayList<>();
                    for (int i = 0; i < stacks.getSlots(); i++) {
                        ItemStack stack = stacks.getStackInSlot(i);
                        if (!stack.isEmpty()) result.add(stack);
                    }
                    return result;
                })
                .orElse(Collections.emptyList());
    }

    @Override public boolean canItemGoInSlot(String slotId, ItemStack stack) {
        if (stack.isEmpty()) return false;
        SlotContext ctx = new SlotContext(slotId, null, 0, false, true);
        return CuriosApi.isStackValid(ctx, stack);
    }

    @Override public boolean isAnyCuriosSlot(String slotId) {
        return IModIntegration.ANY_CURIOS_SLOT.equals(slotId);
    }

    @Override public Map<String, List<ItemStack>> getAllEquippedStacks(LivingEntity entity) {
        Map<String, List<ItemStack>> result = new HashMap<>();
        Optional<ICuriosItemHandler> handler = CuriosApi.getCuriosInventory(entity);
        if (handler.isEmpty()) return result;

        for (String slotId : getExtraSlots()) {
            var stacksHandler = handler.get().getStacksHandler(slotId).orElse(null);
            if (stacksHandler == null) continue;
            IDynamicStackHandler stacks = stacksHandler.getStacks();
            List<ItemStack> nonEmpty = new ArrayList<>();
            for (int i = 0; i < stacks.getSlots(); i++) {
                ItemStack stack = stacks.getStackInSlot(i);
                if (!stack.isEmpty()) {
                    nonEmpty.add(stack);
                }
            }
            if (!nonEmpty.isEmpty()) {
                result.put(slotId, nonEmpty);
            }
        }
        return result;
    }
}
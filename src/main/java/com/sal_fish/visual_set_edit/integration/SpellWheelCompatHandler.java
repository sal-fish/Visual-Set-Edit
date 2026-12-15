package com.sal_fish.visual_set_edit.integration;

import com.sal_fish.visual_set_edit.config.PresetManager;
import com.sal_fish.visual_set_edit.data.Preset;
import com.sal_fish.visual_set_edit.data.SetPhase;
import com.sal_fish.visual_set_edit.data.effect.EffectEntry;
import com.sal_fish.visual_set_edit.data.effect.IronSpellEffectEntry;
import com.sal_fish.visual_set_edit.event.ActiveSetTracker;
import com.sal_fish.visual_set_edit.tooltip.TooltipRenderer;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class SpellWheelCompatHandler {

    // 注入法术用的独立槽位名，不能与装备槽重名，否则会顶掉物品自带法术的选中记录
    private static final String VSE_SLOT = "vse";
    private static final Map<UUID, String> lastActiveSignature = new HashMap<>();
    private static final int CHECK_INTERVAL_TICKS = 20; // 每 1 秒检测一次套装状态变化

    public static void init() {
        NeoForge.EVENT_BUS.register(new SpellWheelCompatHandler());
    }

    // 把当前激活阶段提供的法术注入铁魔法自己的轮盘
    @SubscribeEvent
    public void onSpellSelection(SpellSelectionManager.SpellSelectionEvent event) {
        Player player = event.getEntity();
        if (player == null) return;

        // 客户端按本地缓存的预设判定，服务端用 tick 维护的激活相位，两端顺序一致
        List<SetPhase> activePhases = new ArrayList<>();
        if (player.level().isClientSide) {
            for (Preset preset : PresetManager.clientPresets) {
                for (SetPhase phase : preset.phases) {
                    if (TooltipRenderer.isPhaseActiveClient(player, phase)) activePhases.add(phase);
                }
            }
        } else {
            for (ActiveSetTracker.ActivePhase active : ActiveSetTracker.getActivePhases(player)) {
                activePhases.add(active.phase());
            }
        }

        int index = 0;
        for (SetPhase phase : activePhases) {
            for (EffectEntry entry : phase.effects) {
                if (!(entry instanceof IronSpellEffectEntry spellEffect)) continue;
                if (spellEffect.spellId == null || spellEffect.spellId.isEmpty()) continue;
                ResourceLocation rl = ResourceLocation.tryParse(spellEffect.spellId);
                if (rl == null) continue;
                AbstractSpell spell = SpellRegistry.REGISTRY.get(rl);
                if (spell == null) continue;
                int level = Math.max(1, spellEffect.spellLevel);
                event.addSelectionOption(new SpellData(spell, level), VSE_SLOT, index++);
            }
        }
    }

    @SubscribeEvent
    public void onEntityTick(EntityTickEvent.Post event) {
        if (!event.getEntity().level().isClientSide) return;
        if (!(event.getEntity() instanceof Player player)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player != player) return;
        if (player.tickCount % CHECK_INTERVAL_TICKS != 0) return;

        String signature = computeActiveSetSignature(player);
        UUID uid = player.getUUID();
        String last = lastActiveSignature.get(uid);
        if (!Objects.equals(last, signature)) {
            lastActiveSignature.put(uid, signature);
            refreshSpellSelectionManager();
        }
    }

    private static void refreshSpellSelectionManager() {
        try {
            Class<?> clazz = Class.forName("io.redspace.ironsspellbooks.player.ClientMagicData");
            Method m = clazz.getMethod("updateSpellSelectionManager");
            m.invoke(null);
        } catch (Exception | LinkageError ignored) {
        }
    }

    private String computeActiveSetSignature(Player player) {
        StringBuilder sb = new StringBuilder();
        for (Preset preset : PresetManager.clientPresets) {
            for (int i = 0; i < preset.phases.size(); i++) {
                if (TooltipRenderer.isPhaseActiveClient(player, preset.phases.get(i))) {
                    sb.append(preset.id).append(':').append(i).append(';');
                }
            }
        }
        return sb.toString();
    }
}

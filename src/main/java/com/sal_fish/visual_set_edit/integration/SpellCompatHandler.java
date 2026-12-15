package com.sal_fish.visual_set_edit.integration;

import com.sal_fish.visual_set_edit.config.PresetManager;
import com.sal_fish.visual_set_edit.data.Preset;
import com.sal_fish.visual_set_edit.data.SetPhase;
import com.sal_fish.visual_set_edit.data.effect.EffectEntry;
import com.sal_fish.visual_set_edit.data.effect.SpellLevelBoostEffectEntry;
import com.sal_fish.visual_set_edit.event.ActiveSetTracker;
import com.sal_fish.visual_set_edit.tooltip.TooltipRenderer;
import io.redspace.ironsspellbooks.api.events.ModifySpellLevelEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SpellCompatHandler {
    // 集成服务端与客户端共用同一份静态状态，键按端区分，避免 tick 缓存互相命中
    private static final Map<String, Long> CACHE_TICK = new ConcurrentHashMap<>();
    private static final Map<String, List<SpellLevelBoostEffectEntry>> CACHE_BOOSTS = new ConcurrentHashMap<>();

    public static void init() {
        NeoForge.EVENT_BUS.register(new SpellCompatHandler());
    }

    @SubscribeEvent
    public void onModifySpellLevel(ModifySpellLevelEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity == null) return;

        List<SpellLevelBoostEffectEntry> boosts = entity instanceof Player player
                ? playerBoosts(player)
                : entityBoosts(entity);
        if (boosts.isEmpty()) return;

        String spellId = event.getSpell().getSpellId();
        String schoolId = event.getSpell().getSchoolType() != null
                ? event.getSpell().getSchoolType().getId().toString()
                : null;

        int total = 0;
        for (SpellLevelBoostEffectEntry boost : boosts) {
            if (boost.boostAmount == 0) continue;
            if (boost.hasSpell() && !boost.spellId.equals(spellId)) continue;
            if (boost.hasSchool() && !boost.schoolId.equals(schoolId)) continue;
            total += boost.boostAmount;
        }
        if (total != 0) {
            event.setLevel(event.getLevel() + total);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        CACHE_TICK.remove("C:" + id);
        CACHE_TICK.remove("S:" + id);
        CACHE_BOOSTS.remove("C:" + id);
        CACHE_BOOSTS.remove("S:" + id);
    }

    private static List<SpellLevelBoostEffectEntry> playerBoosts(Player player) {
        boolean client = player.level().isClientSide;
        String key = (client ? "C:" : "S:") + player.getUUID();
        Long tick = CACHE_TICK.get(key);
        if (tick != null && tick == player.tickCount) {
            return CACHE_BOOSTS.getOrDefault(key, List.of());
        }

        List<SpellLevelBoostEffectEntry> found = new ArrayList<>();
        List<Preset> source = client ? PresetManager.clientPresets : PresetManager.getPresets();
        for (Preset preset : source) {
            for (SetPhase phase : preset.phases) {
                if (!phaseActive(player, phase)) continue;
                for (EffectEntry entry : phase.effects) {
                    if (entry instanceof SpellLevelBoostEffectEntry boost) found.add(boost);
                }
            }
        }

        CACHE_TICK.put(key, (long) player.tickCount);
        CACHE_BOOSTS.put(key, found);
        return found;
    }

    private static List<SpellLevelBoostEffectEntry> entityBoosts(LivingEntity entity) {
        List<SpellLevelBoostEffectEntry> found = new ArrayList<>();
        for (ActiveSetTracker.ActivePhase active : ActiveSetTracker.getActivePhases(entity)) {
            for (EffectEntry entry : active.phase().effects) {
                if (entry instanceof SpellLevelBoostEffectEntry boost) found.add(boost);
            }
        }
        return found;
    }

    // 判定用到 TooltipRenderer，服务端缺少客户端类时按未激活处理，不让事件链崩掉
    private static boolean phaseActive(Player player, SetPhase phase) {
        try {
            return TooltipRenderer.isPhaseActiveClient(player, phase);
        } catch (LinkageError | RuntimeException e) {
            return false;
        }
    }
}

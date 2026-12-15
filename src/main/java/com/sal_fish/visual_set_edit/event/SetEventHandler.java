package com.sal_fish.visual_set_edit.event;

import com.sal_fish.visual_set_edit.VisualSetEdit;
import com.sal_fish.visual_set_edit.api.SlotProvider;
import com.sal_fish.visual_set_edit.config.PresetManager;
import com.sal_fish.visual_set_edit.data.NbtMatchRule;
import com.sal_fish.visual_set_edit.data.Preset;
import com.sal_fish.visual_set_edit.data.SetPhase;
import com.sal_fish.visual_set_edit.data.SlotCondition;
import com.sal_fish.visual_set_edit.data.SlotProviderRegistry;
import com.sal_fish.visual_set_edit.data.effect.*;
import com.sal_fish.visual_set_edit.integration.CuriosSlotProvider;
import com.sal_fish.visual_set_edit.integration.IModIntegration;
import com.sal_fish.visual_set_edit.integration.IntegrationManager;
import com.sal_fish.visual_set_edit.network.ConditionStateSyncServer;
import com.sal_fish.visual_set_edit.network.S2CSyncPresetsPacket;
import com.sal_fish.visual_set_edit.util.VseLog;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.LogicalSide;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

public class SetEventHandler {

    private static final Set<UUID> UPDATING = new HashSet<>();
    private static final Set<UUID> PENDING_FIX = new HashSet<>();
    private static final Map<UUID, Long> LAST_HURT_TICKS = new HashMap<>();
    private static final Map<UUID, Float> LAST_HURT_AMOUNT = new HashMap<>();
    private static final Map<UUID, Integer> SNAPSHOT_HASH_CACHE = new HashMap<>();

    //公开辅助方法
    public static void forceReevaluate(LivingEntity entity) {
        SNAPSHOT_HASH_CACHE.remove(entity.getUUID());
    }
    public static void clearSnapshotCache(UUID uuid) {
        SNAPSHOT_HASH_CACHE.remove(uuid);
    }
    public static Long getLastHurtTick(LivingEntity entity) {
        return LAST_HURT_TICKS.get(entity.getUUID());
    }
    public static Float getLastHurtAmount(LivingEntity entity) {
        return LAST_HURT_AMOUNT.get(entity.getUUID());
    }

    public static void forceReloadAllEntities(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getEntities().getAll()) {
                if (!(entity instanceof LivingEntity living) || !living.isAlive()) continue;
                for (var active : ActiveSetTracker.getActivePhases(living)) {
                    for (EffectEntry entry : active.phase().effects) {
                        try {
                            entry.remove(living);
                        } catch (Exception e) {
                            VisualSetEdit.LOGGER.error("[VSE] Failed to remove effect during reload for {}", living, e);
                        }
                    }
                }
                SNAPSHOT_HASH_CACHE.remove(living.getUUID());
            }
        }
        ActiveSetTracker.clearAll();
    }

    // 清理上次会话残留的本模组 modifier：按命名空间筛出，保留当前仍激活效果所拥有的 uniqueId
    private void cleanupOrphanedModifiers(LivingEntity entity) {
        Set<String> managed = new HashSet<>();
        for (var active : ActiveSetTracker.getActivePhases(entity)) {
            for (EffectEntry entry : active.phase().effects) {
                if (entry instanceof AttributeEffectEntry attr) {
                    attr.ensureUniqueId();
                    managed.add(attr.uniqueId);
                } else if (entry instanceof DynamicAttributeEffectEntry dyn) {
                    dyn.ensureUniqueId();
                    managed.add(dyn.uniqueId);
                } else if (entry instanceof SlotCountEffectEntry slot) {
                    slot.ensureUniqueId();
                    managed.add(slot.uniqueId);
                }
            }
        }
        for (AttributeInstance instance : entity.getAttributes().getSyncableAttributes()) {
            for (AttributeModifier mod : new ArrayList<>(instance.getModifiers())) {
                ResourceLocation id = mod.id();
                if (!VisualSetEdit.MODID.equals(id.getNamespace())) continue;
                if (managed.contains(id.getPath())) continue;
                instance.removeModifier(id);
            }
        }
    }

    //事件处理
    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, new S2CSyncPresetsPacket(PresetManager.getPresets()));
            // 清理上次会话残留的摔落免疫标记与飞行计数
            player.getPersistentData().remove("vse_fallimmune");
            AbilityEffectEntry.clearFlightCounter(player.getUUID());
            cleanupOrphanedModifiers(player);
            recreateEffects(player);
            IntegrationManager.cleanupCuriosSlotModifiers(player);
            SNAPSHOT_HASH_CACHE.remove(player.getUUID());
            // 清掉缓存让下次 tick 立刻重发条件状态
            ConditionStateSyncServer.invalidate(player.getUUID());
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        AbilityEffectEntry.clearFlightCounter(event.getEntity().getUUID());
        AttributeEffectEntry.clearOrphans(event.getEntity().getUUID());
        clearSnapshotCache(event.getEntity().getUUID());
        ConditionStateSyncServer.invalidate(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public void onEquipmentChange(LivingEquipmentChangeEvent event) {
        reevaluateIfChanged(event.getEntity(), true);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onPlayerClone(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getEntity() instanceof ServerPlayer newPlayer) {
            ServerPlayer oldPlayer = (ServerPlayer) event.getOriginal();
            DynamicAttributeEffectEntry.transferDynamicData(oldPlayer, newPlayer);
            // 克隆后清理残留（persistentData 从旧玩家复制而来）
            newPlayer.getPersistentData().remove("vse_fallimmune");
            AbilityEffectEntry.clearFlightCounter(newPlayer.getUUID());
            recreateEffects(newPlayer);
            IntegrationManager.cleanupCuriosSlotModifiers(newPlayer);
            SNAPSHOT_HASH_CACHE.remove(newPlayer.getUUID());
            ConditionStateSyncServer.invalidate(newPlayer.getUUID());
        }
    }

    @SubscribeEvent
    public void onLivingDamagePre(LivingDamageEvent.Pre event) {
        LivingEntity target = event.getEntity();
        LAST_HURT_TICKS.put(target.getUUID(), target.level().getGameTime());
        LAST_HURT_AMOUNT.put(target.getUUID(), event.getNewDamage());

        if (event.getSource().getEntity() instanceof LivingEntity attacker) {
            // 攻击者触发：ON_ATTACK
            for (var active : ActiveSetTracker.getActivePhases(attacker)) {
                for (EffectEntry entry : active.phase().effects) {
                    if (entry instanceof CommandEffectEntry cmd && cmd.trigger == CommandEffectEntry.Trigger.ON_ATTACK) {
                        cmd.executeCommands(attacker, cmd.commands, target);
                    }
                }
            }

            // 被攻击者触发：ON_HURT
            for (var active : ActiveSetTracker.getActivePhases(target)) {
                for (EffectEntry entry : active.phase().effects) {
                    if (entry instanceof CommandEffectEntry cmd && cmd.trigger == CommandEffectEntry.Trigger.ON_HURT) {
                        cmd.executeCommands(target, cmd.commands, attacker);
                    }
                }
            }

            // 药水 ATTACK_TARGET
            for (var active : ActiveSetTracker.getActivePhases(attacker)) {
                for (EffectEntry entry : active.phase().effects) {
                    if (entry instanceof PotionEffectEntry pot && "ATTACK_TARGET".equals(pot.target)) {
                        if (pot.durationSeconds != -1 && pot.cooldownSeconds > 0) {
                            pot.ensureUniqueId();
                            long lastApplied = attacker.getPersistentData().getLong("vse_cd_" + pot.uniqueId);
                            long now = attacker.level().getGameTime();
                            long cooldownTicks = pot.cooldownSeconds * 20L;
                            if (lastApplied > 0 && (now - lastApplied) < cooldownTicks) {
                                continue;
                            }
                        }

                        ResourceLocation rl = ResourceLocation.tryParse(pot.mobEffectId);
                        if (rl != null) {
                            MobEffect effect = BuiltInRegistries.MOB_EFFECT.get(rl);
                            if (effect != null) {
                                int dur = pot.durationSeconds == -1 ? MobEffectInstance.INFINITE_DURATION :
                                        (pot.durationSeconds <= 0 ? 60 : pot.durationSeconds * 20);
                                Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect);
                                target.addEffect(new MobEffectInstance(holder, dur, pot.amplifier, false, pot.showParticles), attacker);

                                // 记录冷却时间
                                if (pot.durationSeconds != -1 && pot.cooldownSeconds > 0) {
                                    pot.ensureUniqueId();
                                    attacker.getPersistentData().putLong("vse_cd_" + pot.uniqueId, attacker.level().getGameTime());
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        LivingEntity killer = null;
        if (event.getSource().getEntity() instanceof LivingEntity source) {
            killer = source;
        }

        // 死亡者触发：ON_DEATH
        for (var active : ActiveSetTracker.getActivePhases(dead)) {
            for (EffectEntry entry : active.phase().effects) {
                if (entry instanceof CommandEffectEntry cmd && cmd.trigger == CommandEffectEntry.Trigger.ON_DEATH) {
                    cmd.executeCommands(dead, cmd.commands, killer);
                }
            }
        }

        if (killer != null) {
            // 击杀者触发：ON_KILL
            for (var active : ActiveSetTracker.getActivePhases(killer)) {
                for (EffectEntry entry : active.phase().effects) {
                    if (entry instanceof CommandEffectEntry cmd && cmd.trigger == CommandEffectEntry.Trigger.ON_KILL) {
                        cmd.executeCommands(killer, cmd.commands, dead);
                    }
                }
            }

            // 击杀计数
            for (var active : ActiveSetTracker.getActivePhases(killer)) {
                for (EffectEntry effect : active.phase().effects) {
                    if (effect instanceof DynamicAttributeEffectEntry dynEff
                            && dynEff.variableType == DynamicAttributeEffectEntry.VariableType.KILL_COUNT_SINCE_EQUIP) {
                        DynamicAttributeEffectEntry.incrementKillCount(killer, dynEff);
                    }
                }
            }

            // 击杀指定生物：ON_KILL_SPECIFIC
            for (var active : ActiveSetTracker.getActivePhases(killer)) {
                for (EffectEntry entry : active.phase().effects) {
                    if (entry instanceof CommandEffectEntry cmd && cmd.trigger == CommandEffectEntry.Trigger.ON_KILL_SPECIFIC) {
                        if (cmd.targetFilter == null || cmd.targetFilter.isEmpty() || cmd.targetFilter.matches(dead)) {
                            cmd.executeCommands(killer, cmd.commands, dead);
                        }
                    }
                }
            }
        }

        // 清理内存
        SNAPSHOT_HASH_CACHE.remove(dead.getUUID());
        // 玩家会以同一 UUID 重生，phases 必须留到重生时对账：装备还在（死亡不掉落）则佩戴计时续期，
        // 装备掉了则走失效分支归零；怪物死亡后不回来，直接清
        if (!(dead instanceof Player)) {
            ActiveSetTracker.removeEntity(dead);
        }
    }

    @SubscribeEvent
    public void onEntityTickPost(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity entity)) return;
        if (entity.level().isClientSide) return;

        if (entity.getPersistentData().getBoolean("vse_fallimmune")) {
            entity.fallDistance = 0;
        }

        if (PENDING_FIX.remove(entity.getUUID())) {
            ensureAllPermanentEffectsApplied(entity);
        }

        if (entity.tickCount % 20 == 0) {
            reevaluateIfChanged(entity, false);
            ensureAllPermanentEffectsApplied(entity);
            ensureAllPermanentAttributes(entity);
            processTimedPotionEffects(entity);
            processAuras(entity);
            processRepeatingCommands(entity);
            processDynamicAttributes(entity);
            processTimedAttributes(entity);
            // 玩家额外同步条件成立状态，供客户端 tooltip 使用
            if (entity instanceof ServerPlayer serverPlayer) {
                ConditionStateSyncServer.tick(serverPlayer);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onMobEffectApplicable(MobEffectEvent.Applicable event) {
        LivingEntity entity = event.getEntity();
        Holder<MobEffect> effectHolder = event.getEffectInstance().getEffect();
        if (isImmuneToEffect(entity, effectHolder)) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    @SubscribeEvent
    public void onMobEffectAdded(MobEffectEvent.Added event) {
        LivingEntity entity = event.getEntity();
        Holder<MobEffect> effectHolder = event.getEffectInstance().getEffect();
        if (isImmuneToEffect(entity, effectHolder)) {
            UPDATING.add(entity.getUUID());
            entity.removeEffect(effectHolder);
            UPDATING.remove(entity.getUUID());
        }
        SNAPSHOT_HASH_CACHE.remove(entity.getUUID());
    }

    @SubscribeEvent
    public void onMobEffectRemoved(MobEffectEvent.Remove event) {
        LivingEntity entity = event.getEntity();
        if (UPDATING.contains(entity.getUUID())) return;

        Holder<MobEffect> removedEffectHolder = event.getEffect();
        ResourceLocation removedKey = BuiltInRegistries.MOB_EFFECT.getKey(removedEffectHolder.value());
        if (removedKey != null) {
            String removedKeyStr = removedKey.toString();
            for (var active : ActiveSetTracker.getActivePhases(entity)) {
                for (EffectEntry entry : active.phase().effects) {
                    if (entry instanceof PotionEffectEntry pot && "SELF".equals(pot.target)) {
                        if (removedKeyStr.equals(pot.mobEffectId)) {
                            PENDING_FIX.add(entity.getUUID());
                            break;
                        }
                    }
                }
            }
        }
        SNAPSHOT_HASH_CACHE.remove(entity.getUUID());
    }

    @SubscribeEvent
    public void onMobEffectExpired(MobEffectEvent.Expired event) {
        SNAPSHOT_HASH_CACHE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getSide() != LogicalSide.SERVER) return;
        Player player = event.getEntity();
        BlockState targetState = event.getLevel().getBlockState(event.getPos());
        handleInstantTrigger(player, CommandEffectEntry.Trigger.ON_INTERACT_BLOCK, targetState, null);
    }

    @SubscribeEvent
    public void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getSide() != LogicalSide.SERVER) return;
        Player player = event.getEntity();
        Entity target = event.getTarget();
        handleInstantTrigger(player, CommandEffectEntry.Trigger.ON_INTERACT_ENTITY, null, target);
    }

    @SubscribeEvent
    public void onBlockPlaced(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (!(event.getEntity() instanceof LivingEntity living)) return;
        BlockState placedState = event.getPlacedBlock();
        handleInstantTrigger(living, CommandEffectEntry.Trigger.ON_PLACE_BLOCK, placedState, null);
    }

    @SubscribeEvent
    public void onBlockBroken(BlockEvent.BreakEvent event) {
        if (event.getLevel().isClientSide()) return;
        Player player = event.getPlayer();
        BlockState brokenState = event.getState();
        handleInstantTrigger(player, CommandEffectEntry.Trigger.ON_BREAK_BLOCK, brokenState, null);
    }

    @SubscribeEvent
    public void onPlayerWakeUp(PlayerWakeUpEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        handleInstantTrigger(event.getEntity(), CommandEffectEntry.Trigger.ON_WAKE_UP, null, null);
    }

    //核心评估逻辑
    private boolean isImmuneToEffect(LivingEntity entity, Holder<MobEffect> effectHolder) {
        ResourceLocation effectKey = BuiltInRegistries.MOB_EFFECT.getKey(effectHolder.value());
        if (effectKey == null) return false;
        String effectId = effectKey.toString();

        for (var active : ActiveSetTracker.getActivePhases(entity)) {
            for (EffectEntry entry : active.phase().effects) {
                if (entry instanceof PotionEffectEntry pot
                        && "IMMUNE".equals(pot.target)
                        && effectId.equals(pot.mobEffectId)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void reevaluateIfChanged(LivingEntity entity, boolean force) {
        if (!force) {
            int currentHash = computeDynamicHash(entity);
            Integer lastHash = SNAPSHOT_HASH_CACHE.get(entity.getUUID());
            if (lastHash != null && lastHash == currentHash) {
                evaluateTimeSensitivePhases(entity);
                return;
            }
            SNAPSHOT_HASH_CACHE.put(entity.getUUID(), currentHash);
        } else {
            SNAPSHOT_HASH_CACHE.remove(entity.getUUID());
        }

        fullReevaluate(entity);
    }

    private void fullReevaluate(LivingEntity entity) {
        PhaseEvalContext ctx = new PhaseEvalContext(entity);
        Set<String> equippedIds = collectEquippedItemIds(entity, ctx);
        Set<String> candidatePresetIds = new HashSet<>();
        for (String id : equippedIds) candidatePresetIds.addAll(PresetManager.getPresetIdsForItem(id));

        // 加入所有零件套预设 ID：玩家取全集；非玩家仅取"非玩家可匹配"子集（载入期静态分析，见 PresetManager）
        candidatePresetIds.addAll(entity instanceof Player ? PresetManager.ZERO_COUNT_PRESET_IDS : PresetManager.ZERO_COUNT_PRESET_IDS_NON_PLAYER);

        List<ActiveSetTracker.ActivePhase> newPhases;
        if (candidatePresetIds.isEmpty()) {
            newPhases = evaluateAllPresets(entity, ctx);
        } else {
            newPhases = new ArrayList<>();
            for (String pid : candidatePresetIds) {
                Preset preset = PresetManager.getPresetById(pid);
                if (preset == null) continue;
                for (int i = 0; i < preset.phases.size(); i++) {
                    SetPhase phase = preset.phases.get(i);
                    if (isPhaseActive(entity, phase, ctx)) {
                        newPhases.add(new ActiveSetTracker.ActivePhase(preset.id, i, phase));
                    }
                }
            }
        }

        List<ActiveSetTracker.ActivePhase> oldPhases = ActiveSetTracker.getActivePhases(entity);
        if (phasesEqual(oldPhases, newPhases) && phasesContentEqual(oldPhases, newPhases)) return;

        recreateEffectsFromList(entity, newPhases);
    }

    private void evaluateTimeSensitivePhases(LivingEntity entity) {
        Set<String> timeSensitiveIds = PresetManager.TIME_SENSITIVE_PHASE_IDS;
        if (timeSensitiveIds.isEmpty()) return;

        PhaseEvalContext ctx = new PhaseEvalContext(entity);
        List<ActiveSetTracker.ActivePhase> oldPhases = ActiveSetTracker.getActivePhases(entity);
        List<ActiveSetTracker.ActivePhase> newPhases = new ArrayList<>();

        // 保留所有非时间敏感阶段的旧激活状态
        for (ActiveSetTracker.ActivePhase old : oldPhases) {
            String key = old.presetId() + ":" + old.phaseIndex();
            if (!timeSensitiveIds.contains(key)) {
                newPhases.add(old);
            }
        }

        // 重新评估所有时间敏感阶段
        for (String key : timeSensitiveIds) {
            String[] parts = key.split(":", 2);
            if (parts.length != 2) continue;
            String presetId = parts[0];
            int phaseIndex;
            try {
                phaseIndex = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                continue;
            }
            Preset preset = PresetManager.getPresetById(presetId);
            if (preset == null || phaseIndex < 0 || phaseIndex >= preset.phases.size()) continue;
            SetPhase phase = preset.phases.get(phaseIndex);
            if (isPhaseActive(entity, phase, ctx)) {
                newPhases.add(new ActiveSetTracker.ActivePhase(presetId, phaseIndex, phase));
            }
        }

        if (!phasesEqual(oldPhases, newPhases)) {
            recreateEffectsFromList(entity, newPhases);
        }
    }

    private int computeDynamicHash(LivingEntity entity) {
        int health = (int) entity.getHealth();
        int food = entity instanceof ServerPlayer player ? player.getFoodData().getFoodLevel() : 0;
        int armor = entity.getArmorValue();
        int xpLevel = entity instanceof ServerPlayer player ? player.experienceLevel : 0;
        int fallDistance = (int) entity.fallDistance;

        boolean submerged = entity.isInWaterOrBubble();
        boolean sneaking = entity.isCrouching();
        boolean sprinting = entity.isSprinting();
        boolean swimming = entity.isSwimming();
        boolean onGround = entity.onGround();
        boolean onWall = entity.onClimbable();
        boolean flying = entity instanceof ServerPlayer player && player.getAbilities().flying;
        boolean sleeping = entity.isSleeping();
        boolean riding = entity.isPassenger();
        boolean onFire = entity.isOnFire();
        boolean inLava = entity.isInLava();

        var level = entity.level();
        int dimensionHash = level.dimension().location().hashCode();
        var biomeHolder = level.getBiome(entity.blockPosition());
        int biomeHash = biomeHolder.unwrapKey().map(k -> k.location().hashCode()).orElse(0);
        int blockY = entity.blockPosition().getY();
        boolean isRaining = level.isRaining();
        boolean isThundering = level.isThundering();
        int moonPhase = level.getMoonPhase();
        int skyLight = level.getBrightness(LightLayer.SKY, entity.blockPosition());
        int blockLight = level.getBrightness(LightLayer.BLOCK, entity.blockPosition());
        int temperature = (int) (biomeHolder.value().getBaseTemperature() * 100);

        int effectHash = 1;
        var activeEffects = entity.getActiveEffects();
        if (!activeEffects.isEmpty()) {
            int[] effectIds = new int[activeEffects.size()];
            int idx = 0;
            for (MobEffectInstance inst : activeEffects) {
                ResourceLocation key = BuiltInRegistries.MOB_EFFECT.getKey(inst.getEffect().value());
                effectIds[idx++] = key == null ? 0 : key.hashCode();
            }
            Arrays.sort(effectIds);
            for (int id : effectIds) effectHash = effectHash * 31 + id;
        }

        double mana = 0, manaPercent = 0;
        if (IntegrationManager.isIronSpellsLoaded()) {
            IModIntegration is = IntegrationManager.getIronSpells();
            mana = is.getMana(entity);
            manaPercent = is.getManaPercent(entity);
        }

        int tagHash = 1;
        if (!entity.getTags().isEmpty()) {
            String[] tags = entity.getTags().toArray(new String[0]);
            Arrays.sort(tags);
            for (String t : tags) tagHash = tagHash * 31 + t.hashCode();
        }

        int result = 1;
        result = 31 * result + health;
        result = 31 * result + food;
        result = 31 * result + armor;
        result = 31 * result + xpLevel;
        result = 31 * result + fallDistance;
        result = 31 * result + (submerged ? 1 : 0);
        result = 31 * result + (sneaking ? 1 : 0);
        result = 31 * result + (sprinting ? 1 : 0);
        result = 31 * result + (swimming ? 1 : 0);
        result = 31 * result + (onGround ? 1 : 0);
        result = 31 * result + (onWall ? 1 : 0);
        result = 31 * result + (flying ? 1 : 0);
        result = 31 * result + (sleeping ? 1 : 0);
        result = 31 * result + (riding ? 1 : 0);
        result = 31 * result + (onFire ? 1 : 0);
        result = 31 * result + (inLava ? 1 : 0);
        result = 31 * result + dimensionHash;
        result = 31 * result + biomeHash;
        result = 31 * result + blockY;
        result = 31 * result + (isRaining ? 1 : 0);
        result = 31 * result + (isThundering ? 1 : 0);
        result = 31 * result + moonPhase;
        result = 31 * result + skyLight;
        result = 31 * result + blockLight;
        result = 31 * result + temperature;
        result = 31 * result + effectHash;
        result = 31 * result + tagHash;
        result = 31 * result + Double.hashCode(mana);
        result = 31 * result + Double.hashCode(manaPercent);
        return result;
    }

    //效果维护
    private void processRepeatingCommands(LivingEntity entity) {
        long gameTime = entity.level().getGameTime();
        for (var active : ActiveSetTracker.getActivePhases(entity)) {
            for (EffectEntry entry : active.phase().effects) {
                if (entry instanceof CommandEffectEntry cmd && cmd.trigger == CommandEffectEntry.Trigger.REPEAT) {
                    cmd.ensureUniqueId();
                    String key = "vse_cmd_" + cmd.uniqueId;
                    long lastExec = entity.getPersistentData().getLong(key);
                    long intervalTicks = cmd.repeatIntervalSeconds * 20L;
                    if (intervalTicks <= 0) continue;

                    if (lastExec == 0) {
                        entity.getPersistentData().putLong(key, gameTime);
                        continue;
                    }

                    if (gameTime - lastExec >= intervalTicks) {
                        cmd.executeCommands(entity, cmd.commands);
                        entity.getPersistentData().putLong(key, gameTime);
                    }
                }
            }
        }
    }

    private void processTimedPotionEffects(LivingEntity entity) {
        for (ActiveSetTracker.ActivePhase active : ActiveSetTracker.getActivePhases(entity)) {
            for (EffectEntry entry : active.phase().effects) {
                if (entry instanceof PotionEffectEntry pot
                        && "SELF".equals(pot.target)
                        && pot.durationSeconds != -1) {
                    pot.apply(entity);
                }
            }
        }
    }

    private void processAuras(LivingEntity entity) {
        for (ActiveSetTracker.ActivePhase active : ActiveSetTracker.getActivePhases(entity)) {
            for (EffectEntry entry : active.phase().effects) {
                if (entry instanceof AuraEffectEntry aura) aura.update(entity, 20);
            }
        }
    }

    private void processDynamicAttributes(LivingEntity entity) {
        for (var active : ActiveSetTracker.getActivePhases(entity)) {
            for (EffectEntry entry : active.phase().effects) {
                if (entry instanceof DynamicAttributeEffectEntry dyn) {
                    dyn.updateModifier(entity);
                }
            }
        }
    }

    //限时属性周期（生效 N 秒 -> 冷却 -> 重新触发）
    private void processTimedAttributes(LivingEntity entity) {
        for (var active : ActiveSetTracker.getActivePhases(entity)) {
            for (EffectEntry entry : active.phase().effects) {
                if (entry instanceof AttributeEffectEntry attr) {
                    attr.updateTimed(entity);
                }
            }
        }
        List<AttributeEffectEntry> orphans = AttributeEffectEntry.getOrphaned(entity.getUUID());
        if (orphans != null) {
            for (AttributeEffectEntry attr : new ArrayList<>(orphans)) {
                attr.updateTimed(entity);
            }
        }
    }

    private void ensureAllPermanentEffectsApplied(LivingEntity entity) {
        for (var active : ActiveSetTracker.getActivePhases(entity)) {
            for (EffectEntry entry : active.phase().effects) {
                if (entry instanceof PotionEffectEntry pot && "SELF".equals(pot.target)) {
                    if (pot.durationSeconds != -1) continue;

                    ResourceLocation rl = ResourceLocation.tryParse(pot.mobEffectId);
                    if (rl != null) {
                        MobEffect effect = BuiltInRegistries.MOB_EFFECT.get(rl);
                        if (effect != null) {
                            Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect);
                            MobEffectInstance current = entity.getEffect(holder);
                            if (current == null || current.getDuration() < 10) {
                                int dur = MobEffectInstance.INFINITE_DURATION;
                                entity.addEffect(new MobEffectInstance(holder, dur, pot.amplifier, false, pot.showParticles), null);
                            }
                        }
                    }
                }
            }
        }
    }

    private void ensureAllPermanentAttributes(LivingEntity entity) {
        for (var active : ActiveSetTracker.getActivePhases(entity)) {
            for (EffectEntry entry : active.phase().effects) {
                if (entry instanceof AttributeEffectEntry attr) {
                    if (attr.durationSeconds > 0) continue; // 限时属性由 processTimedAttributes 管理，避免到期后立即补回
                    attr.ensureUniqueId();
                    ResourceLocation rl = ResourceLocation.tryParse(attr.attributeId);
                    if (rl != null) {
                        var attribute = BuiltInRegistries.ATTRIBUTE.get(rl);
                        if (attribute != null) {
                            Holder<net.minecraft.world.entity.ai.attributes.Attribute> holder = BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attribute);
                            var instance = entity.getAttribute(holder);
                            if (instance != null) {
                                ResourceLocation modifierId = ResourceLocation.fromNamespaceAndPath("visual_set_edit", attr.uniqueId);
                                if (instance.getModifier(modifierId) == null) {
                                    attr.apply(entity);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private SetPhase deepCopyPhase(SetPhase original) {
        String json = original.contentSignature();
        SetPhase copy = PresetManager.GSON.fromJson(json, SetPhase.class);
        copy.initEffects();
        return copy;
    }

    //装备收集与阶段比较
    private Set<String> collectEquippedItemIds(LivingEntity entity, PhaseEvalContext ctx) {
        Set<String> ids = new HashSet<>();
        addItemId(ids, entity.getItemBySlot(EquipmentSlot.MAINHAND));
        addItemId(ids, entity.getItemBySlot(EquipmentSlot.OFFHAND));
        addItemId(ids, entity.getItemBySlot(EquipmentSlot.HEAD));
        addItemId(ids, entity.getItemBySlot(EquipmentSlot.CHEST));
        addItemId(ids, entity.getItemBySlot(EquipmentSlot.LEGS));
        addItemId(ids, entity.getItemBySlot(EquipmentSlot.FEET));

        for (SlotProvider provider : SlotProviderRegistry.all()) {
            // curios 与 isPhaseActive 共用本次求值的同一份快照，避免一次求值里把 curios 读两遍
            if (CuriosSlotProvider.ID.equals(provider.id())) {
                for (List<ItemStack> stacks : ctx.curios().values()) {
                    if (stacks == null) continue;
                    for (ItemStack stack : stacks) {
                        addItemId(ids, stack);
                    }
                }
                continue;
            }
            try {
                List<String> slotIds = provider.slotIds(entity);
                if (slotIds == null) continue;
                for (String slotId : slotIds) {
                    List<ItemStack> stacks = provider.stacks(entity, slotId);
                    if (stacks == null) continue;
                    for (ItemStack stack : stacks) {
                        addItemId(ids, stack);
                    }
                }
            } catch (Exception e) {
                VseLog.warnOnce("vse.slotProvider.collect." + provider.id(), "[VSE] 槽位来源读取失败: " + provider.id(), e);
            }
        }
        ids.remove("minecraft:air");
        return ids;
    }

    private void addItemId(Set<String> ids, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id != null) ids.add(id.toString());
    }

    private List<ActiveSetTracker.ActivePhase> evaluateAllPresets(LivingEntity entity, PhaseEvalContext ctx) {
        List<ActiveSetTracker.ActivePhase> newPhases = new ArrayList<>();
        for (Preset preset : PresetManager.getPresets()) {
            for (int i = 0; i < preset.phases.size(); i++) {
                SetPhase phase = preset.phases.get(i);
                if (isPhaseActive(entity, phase, ctx)) {
                    newPhases.add(new ActiveSetTracker.ActivePhase(preset.id, i, phase));
                }
            }
        }
        return newPhases;
    }

    // 一次求值内复用的上下文：curios 背包最多读一次（求值过程中装备不会变）
    private static final class PhaseEvalContext {
        private final LivingEntity entity;
        private Map<String, List<ItemStack>> curiosStacks;
        private boolean curiosResolved;

        private PhaseEvalContext(LivingEntity entity) {
            this.entity = entity;
        }

        Map<String, List<ItemStack>> curios() {
            if (!curiosResolved) {
                curiosResolved = true;
                Map<String, List<ItemStack>> stacks = null;
                if (IntegrationManager.isCuriosLoaded()) {
                    try {
                        stacks = IntegrationManager.getCurios().getAllEquippedStacks(entity);
                    } catch (Throwable t) {
                        VseLog.warnOnce("vse.curios.collect", "[VSE] 读取 curios 装备失败", t);
                    }
                }
                curiosStacks = stacks != null ? stacks : Collections.emptyMap();
            }
            return curiosStacks;
        }
    }

    private boolean phasesEqual(List<ActiveSetTracker.ActivePhase> a, List<ActiveSetTracker.ActivePhase> b) {
        if (a.size() != b.size()) return false;
        Set<String> setA = new HashSet<>();
        for (var phase : a) setA.add(phase.presetId() + ":" + phase.phaseIndex());
        for (var phase : b) if (!setA.contains(phase.presetId() + ":" + phase.phaseIndex())) return false;
        return true;
    }

    private boolean phasesContentEqual(List<ActiveSetTracker.ActivePhase> a, List<ActiveSetTracker.ActivePhase> b) {
        for (var old : a) {
            String key = old.presetId() + ":" + old.phaseIndex();
            ActiveSetTracker.ActivePhase match = null;
            for (var n : b) {
                if ((n.presetId() + ":" + n.phaseIndex()).equals(key)) {
                    match = n;
                    break;
                }
            }
            if (match == null || !phaseContentMatches(old.phase(), match.phase())) return false;
        }
        return true;
    }

    // 两个 phase 的效果内容是否一致
    private boolean phaseContentMatches(SetPhase a, SetPhase b) {
        if (a == b) return true;
        return a.contentSignature().equals(b.contentSignature());
    }

    //效果重建
    private void recreateEffects(LivingEntity entity) {
        List<ActiveSetTracker.ActivePhase> newPhases = evaluateAllPresets(entity, new PhaseEvalContext(entity));
        recreateEffectsFromList(entity, newPhases);
    }

    private void recreateEffectsFromList(LivingEntity entity, List<ActiveSetTracker.ActivePhase> newPhases) {
        if (!entity.isAlive() || entity.isDeadOrDying()) return;
        UPDATING.add(entity.getUUID());
        float healthRatio = entity.getMaxHealth() > 0 ? entity.getHealth() / entity.getMaxHealth() : 1.0f;
        List<ActiveSetTracker.ActivePhase> oldPhases = ActiveSetTracker.getActivePhases(entity);
        Map<String, ActiveSetTracker.ActivePhase> oldPhaseMap = new HashMap<>();
        for (var old : oldPhases) {
            oldPhaseMap.put(old.presetId() + ":" + old.phaseIndex(), old);
        }
        List<ActiveSetTracker.ActivePhase> finalPhases = new ArrayList<>();
        for (var old : oldPhases) {
            String key = old.presetId() + ":" + old.phaseIndex();
            boolean stillActive = false;
            for (var n : newPhases) {
                if ((n.presetId() + ":" + n.phaseIndex()).equals(key)) {
                    stillActive = true;
                    break;
                }
            }
            if (!stillActive) {
                for (EffectEntry entry : old.phase().effects) {
                    entry.remove(entity);
                    if (entry instanceof DynamicAttributeEffectEntry dyn) {
                        dyn.clearWearTimer(entity);
                    }
                }
            }
        }
        if (!entity.isAlive() || entity.isDeadOrDying()) {
            UPDATING.remove(entity.getUUID());
            return;
        }
        for (var n : newPhases) {
            String key = n.presetId() + ":" + n.phaseIndex();
            ActiveSetTracker.ActivePhase oldPhase = oldPhaseMap.get(key);

            if (oldPhase != null) {
                if (phaseContentMatches(oldPhase.phase(), n.phase())) {
                    finalPhases.add(oldPhase);
                } else {
                    for (EffectEntry entry : oldPhase.phase().effects) {
                        entry.remove(entity);
                    }
                    for (EffectEntry oldEntry : oldPhase.phase().effects) {
                        if (oldEntry instanceof PotionEffectEntry oldPot
                                && "SELF".equals(oldPot.target)
                                && oldPot.durationSeconds != -1
                                && oldPot.mobEffectId != null) {
                            boolean stillInNew = n.phase().effects.stream().anyMatch(e ->
                                    e instanceof PotionEffectEntry np
                                            && oldPot.mobEffectId.equals(np.mobEffectId)
                                            && oldPot.target.equals(np.target));
                            if (stillInNew) {
                                ResourceLocation potRl = ResourceLocation.tryParse(oldPot.mobEffectId);
                                MobEffect effect = potRl != null ? BuiltInRegistries.MOB_EFFECT.get(potRl) : null;
                                if (effect != null) entity.removeEffect(BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect));
                            }
                        }
                    }
                    SetPhase independentPhase = deepCopyPhase(n.phase());
                    ActiveSetTracker.ActivePhase newActive =
                            new ActiveSetTracker.ActivePhase(n.presetId(), n.phaseIndex(), independentPhase);
                    finalPhases.add(newActive);
                    for (EffectEntry entry : independentPhase.effects) {
                        entry.apply(entity);
                    }
                }
            } else {
                SetPhase independentPhase = deepCopyPhase(n.phase());
                ActiveSetTracker.ActivePhase newActive =
                        new ActiveSetTracker.ActivePhase(n.presetId(), n.phaseIndex(), independentPhase);
                finalPhases.add(newActive);
                for (EffectEntry entry : independentPhase.effects) {
                    entry.apply(entity);
                }
            }
        }
        ActiveSetTracker.setActivePhases(entity, finalPhases);
        if (entity.getMaxHealth() > 0) {
            float newHealth = entity.getMaxHealth() * Math.min(healthRatio, 1.0f);
            entity.setHealth(Math.max(newHealth, 1.0f));
        }
        UPDATING.remove(entity.getUUID());
    }

    private boolean isPhaseActive(LivingEntity entity, SetPhase phase, PhaseEvalContext ctx) {
        List<SlotCondition> sortedConditions = phase.getSortedSlotConditions();

        int matched = 0;

        // curios 快照按需取，且一次求值内所有阶段共用
        Map<String, List<ItemStack>> curiosStacks = null;
        if (phase.hasCuriosSlotCondition() && IntegrationManager.isCuriosLoaded()) {
            curiosStacks = ctx.curios();
        }

        // 只有存在需要"占用索引"的条件（curios / 第三方来源）时才分配
        Map<String, Set<Integer>> usedIndices = null;

        for (SlotCondition cond : sortedConditions) {
            if (cond == null || cond.slot == null) continue;
            String thirdParty = thirdPartyProviderId(cond.slot);
            if (thirdParty != null) {
                if (usedIndices == null) usedIndices = new HashMap<>();
                if (matchProviderSlot(entity, thirdParty, cond, usedIndices)) matched++;
            } else if (cond.slot.startsWith("curios:") && IntegrationManager.isCuriosLoaded()) {
                String realSlotId = cond.slot.substring(7);
                List<ItemStack> stacks;

                if (cond.slot.equals(IModIntegration.ANY_CURIOS_SLOT)) {
                    boolean found = false;
                    if (curiosStacks != null) {
                        for (Map.Entry<String, List<ItemStack>> entry : curiosStacks.entrySet()) {
                            String slotId = entry.getKey();
                            List<ItemStack> slotStacks = entry.getValue();
                            for (int i = 0; i < slotStacks.size(); i++) {
                                ItemStack stack = slotStacks.get(i);
                                if (cond.matches(stack)) {
                                    boolean used = usedIndices != null && usedIndices.containsKey(slotId)
                                            && usedIndices.get(slotId).contains(i);
                                    if (!used) {
                                        if (usedIndices == null) usedIndices = new HashMap<>();
                                        usedIndices.computeIfAbsent(slotId, k -> new HashSet<>()).add(i);
                                        found = true;
                                        break;
                                    }
                                }
                            }
                            if (found) break;
                        }
                    }
                    if (found) matched++;
                } else {
                    stacks = curiosStacks != null ? curiosStacks.getOrDefault(realSlotId, Collections.emptyList()) : Collections.emptyList();
                    boolean found = false;
                    for (int i = 0; i < stacks.size(); i++) {
                        ItemStack stack = stacks.get(i);
                        boolean matches = cond.matches(stack);
                        boolean used = usedIndices != null && usedIndices.containsKey(realSlotId)
                                && usedIndices.get(realSlotId).contains(i);

                        if (used) continue;
                        if (matches) {
                            found = true;
                            if (usedIndices == null) usedIndices = new HashMap<>();
                            usedIndices.computeIfAbsent(realSlotId, k -> new HashSet<>()).add(i);
                            break;
                        }
                    }
                    if (found) matched++;
                }
            } else {
                ItemStack stack = equipmentAt(entity, cond.slot);
                if (cond.matches(stack)) matched++;
            }
        }

        if (matched < phase.requiredCount) return false;
        for (var cond : phase.additionalConditions) {
            if (!cond.test(entity)) return false;
        }
        return true;
    }

    // 穿戴槽位直取，替代每次求值现建一张 HashMap
    private static ItemStack equipmentAt(LivingEntity entity, String slot) {
        if (slot == null) return ItemStack.EMPTY;
        return switch (slot) {
            case "HEAD" -> entity.getItemBySlot(EquipmentSlot.HEAD);
            case "CHEST" -> entity.getItemBySlot(EquipmentSlot.CHEST);
            case "LEGS" -> entity.getItemBySlot(EquipmentSlot.LEGS);
            case "FEET" -> entity.getItemBySlot(EquipmentSlot.FEET);
            case "MAINHAND" -> entity.getItemBySlot(EquipmentSlot.MAINHAND);
            case "OFFHAND" -> entity.getItemBySlot(EquipmentSlot.OFFHAND);
            default -> ItemStack.EMPTY;
        };
    }

    // 非 curios 的注册来源；curios 走原有分支
    private static String thirdPartyProviderId(String slotKey) {
        String providerId = SlotProviderRegistry.providerIdOf(slotKey);
        return providerId == null || CuriosSlotProvider.ID.equals(providerId) ? null : providerId;
    }

    // any 键遍历该来源全部槽位，普通键只查对应槽位
    private boolean matchProviderSlot(LivingEntity entity, String providerId,
                                      SlotCondition cond, Map<String, Set<Integer>> used) {
        SlotProvider provider = SlotProviderRegistry.get(providerId);
        if (provider == null) return false;
        try {
            if (SlotProviderRegistry.isAnyKey(cond.slot)) {
                List<String> ids = provider.slotIds(entity);
                if (ids != null) {
                    for (String id : ids) {
                        if (matchProviderStacks(provider, entity, providerId + ":" + id, cond, used)) return true;
                    }
                }
                return false;
            }
            return matchProviderStacks(provider, entity, cond.slot, cond, used);
        } catch (Exception e) {
            VseLog.warnOnce("vse.slotProvider.match." + providerId, "[VSE] 槽位来源判定失败: " + providerId, e);
            return false;
        }
    }

    // 命中则占用该索引，避免同一物品被多个条件重复计数
    private boolean matchProviderStacks(SlotProvider provider, LivingEntity entity, String key,
                                        SlotCondition cond, Map<String, Set<Integer>> used) {
        List<ItemStack> stacks = provider.stacks(entity, SlotProviderRegistry.slotIdOf(key));
        if (stacks == null) return false;
        Set<Integer> taken = used.get(key);
        for (int i = 0; i < stacks.size(); i++) {
            if (taken != null && taken.contains(i)) continue;
            if (cond.matches(stacks.get(i))) {
                used.computeIfAbsent(key, k -> new HashSet<>()).add(i);
                return true;
            }
        }
        return false;
    }

    private void handleInstantTrigger(LivingEntity entity, CommandEffectEntry.Trigger trigger,
                                      BlockState blockState, Entity targetEntity) {
        if (entity.level().isClientSide) return;
        List<ActiveSetTracker.ActivePhase> activePhases = ActiveSetTracker.getActivePhases(entity);
        if (activePhases.isEmpty()) return;

        for (ActiveSetTracker.ActivePhase active : activePhases) {
            for (EffectEntry entry : active.phase().effects) {
                if (!(entry instanceof CommandEffectEntry cmd)) continue;
                if (cmd.trigger != trigger) continue;
                if (blockState != null) {
                    if (!cmd.targetFilter.matches(blockState)) continue;
                }
                if (targetEntity != null) {
                    if (!cmd.targetFilter.matches(targetEntity)) continue;
                }

                cmd.executeCommands(entity, cmd.commands, targetEntity);
            }
        }
    }
}

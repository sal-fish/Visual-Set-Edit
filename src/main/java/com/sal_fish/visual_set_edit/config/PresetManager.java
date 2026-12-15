package com.sal_fish.visual_set_edit.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.sal_fish.visual_set_edit.VisualSetEdit;
import com.sal_fish.visual_set_edit.data.ConditionStateCache;
import com.sal_fish.visual_set_edit.data.Preset;
import com.sal_fish.visual_set_edit.data.SetPhase;
import com.sal_fish.visual_set_edit.data.SlotCondition;
import com.sal_fish.visual_set_edit.data.condition.CompositeCondition;
import com.sal_fish.visual_set_edit.data.condition.Condition;
import com.sal_fish.visual_set_edit.data.condition.ConditionAdapter;
import com.sal_fish.visual_set_edit.data.condition.EnvironmentCondition;
import com.sal_fish.visual_set_edit.data.condition.RangeCondition;
import com.sal_fish.visual_set_edit.data.effect.EffectEntry;
import com.sal_fish.visual_set_edit.data.effect.EffectEntryAdapter;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class PresetManager {
    public static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(EffectEntry.class, new EffectEntryAdapter())
            .registerTypeAdapter(Condition.class, new ConditionAdapter())
            .serializeSpecialFloatingPointValues()
            .setPrettyPrinting()
            .create();

    private static final Path OLD_PRESETS_FILE = FMLPaths.CONFIGDIR.get().resolve("visual_set_edit/presets.json");
    private static final Path PRESETS_DIR = FMLPaths.CONFIGDIR.get().resolve("visual_set_edit/presets");

    private static List<Preset> presets = new ArrayList<>();
    public static List<Preset> clientPresets = new ArrayList<>();

    private static final Map<String, Set<String>> ITEM_TO_PRESETS = new HashMap<>();
    public static final Set<String> ZERO_COUNT_PRESET_IDS = new HashSet<>();
    public static final Set<String> ZERO_COUNT_PRESET_IDS_NON_PLAYER = new HashSet<>();
    private static final Map<String, Preset> PRESET_BY_ID = new HashMap<>();
    public static final Set<String> TIME_SENSITIVE_PHASE_IDS = new HashSet<>();

    public static List<Preset> getPresets() {
        return Collections.unmodifiableList(presets);
    }

    public static Preset getPresetById(String id) {
        return PRESET_BY_ID.get(id);
    }

    public static Set<String> getPresetIdsForItem(String itemId) {
        Set<String> ids = ITEM_TO_PRESETS.get(itemId);
        return ids != null ? ids : Collections.emptySet();
    }

    // 加载
    public static void loadPresets() {
        List<Preset> loaded = new ArrayList<>();

        // 1. 优先从新目录加载
        if (Files.exists(PRESETS_DIR)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(PRESETS_DIR, "*.json")) {
                for (Path file : stream) {
                    try {
                        String json = Files.readString(file);
                        Preset preset = GSON.fromJson(json, Preset.class);
                        if (preset != null) {
                            preset.initAfterLoad();
                            loaded.add(preset);
                        }
                    } catch (Exception e) {
                        VisualSetEdit.LOGGER.error("Failed to load preset from {}", file, e);
                    }
                }
            } catch (IOException e) {
                VisualSetEdit.LOGGER.error("Failed to read presets directory", e);
            }
        }

        if (loaded.isEmpty() && Files.exists(OLD_PRESETS_FILE)) {
            try {
                String json = Files.readString(OLD_PRESETS_FILE);
                List<Preset> oldPresets = GSON.fromJson(json, new TypeToken<List<Preset>>(){}.getType());
                if (oldPresets != null) {
                    loaded = oldPresets;
                    // 迁移后保存为新格式
                    presets = loaded;
                    savePresets(presets);
                    // 删除旧文件（可选）
                    Files.delete(OLD_PRESETS_FILE);
                }
            } catch (Exception e) {
                VisualSetEdit.LOGGER.error("Failed to load old presets file", e);
            }
        }

        presets = loaded;
        for (Preset p : presets) p.initAfterLoad();
        SlotCondition.clearNbtCache();
        rebuildIndex();
        VisualSetEdit.LOGGER.info("VSE loaded {} presets.", presets.size());
    }

    // 保存
    public static void savePresets(List<Preset> newPresets) {
        try {
            Files.createDirectories(PRESETS_DIR);

            // 清除目录中所有旧的预设文件
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(PRESETS_DIR, "*.json")) {
                for (Path file : stream) {
                    Files.delete(file);
                }
            } catch (IOException e) {
                VisualSetEdit.LOGGER.error("Failed to clean presets directory", e);
            }

            // 写入每个预设到单独的文件
            for (Preset preset : newPresets) {
                String json = GSON.toJson(preset);
                Path file = PRESETS_DIR.resolve(preset.id + ".json");
                Files.writeString(file, json, StandardCharsets.UTF_8);
            }

            /*
            String fullJson = GSON.toJson(newPresets);
            Files.writeString(OLD_PRESETS_FILE, fullJson, StandardCharsets.UTF_8);
            */

            presets = new ArrayList<>(newPresets);
            for (Preset p : presets) p.initAfterLoad();
            SlotCondition.clearNbtCache();
            rebuildIndex();
            VisualSetEdit.LOGGER.info("VSE presets saved.");
        } catch (IOException e) {
            VisualSetEdit.LOGGER.error("VSE preset saving failed", e);
        }
    }

    public static void clientCachePresets(List<Preset> list) {
        clientPresets = list != null ? list : new ArrayList<>();
        for (Preset p : clientPresets) p.initAfterLoad();
        SlotCondition.clearNbtCache();
        // 预设结构变了，旧的条件状态位图作废
        ConditionStateCache.clear();
        rebuildIndex();
    }

    // 索引重建
    public static void rebuildIndex() {
        ITEM_TO_PRESETS.clear();
        ZERO_COUNT_PRESET_IDS.clear();
        ZERO_COUNT_PRESET_IDS_NON_PLAYER.clear();
        PRESET_BY_ID.clear();
        TIME_SENSITIVE_PHASE_IDS.clear();

        // 填充 PRESET_BY_ID 并检查零件套和时间敏感阶段
        for (Preset preset : presets) {
            PRESET_BY_ID.put(preset.id, preset);

            boolean isZeroCount = false;
            for (int i = 0; i < preset.phases.size(); i++) {
                SetPhase phase = preset.phases.get(i);
                if (phase.requiredCount <= 0) {
                    isZeroCount = true;
                }
                // 检查需要周期性补评的条件：昼夜时间、脚下方块、结构、区间。这些都不在动态快照哈希里
                // （区间即使字段在哈希内，也是整数截断，边界带小数时同样不刷新），哈希不变时
                // 只有 evaluateTimeSensitivePhases 会跑到，不在此登记就会滞后
                boolean needsPeriodicReeval = false;
                for (Condition cond : phase.additionalConditions) {
                    if (requiresPeriodicReeval(cond)) {
                        needsPeriodicReeval = true;
                        break;
                    }
                }
                if (needsPeriodicReeval) {
                    TIME_SENSITIVE_PHASE_IDS.add(preset.id + ":" + i);
                }
            }
            if (isZeroCount) {
                ZERO_COUNT_PRESET_IDS.add(preset.id);
                boolean nonPlayerPossible = false;
                for (SetPhase phase : preset.phases) {
                    boolean blocked = false;
                    if (phase.additionalConditions != null) {
                        for (Condition cond : phase.additionalConditions) {
                            if (cond.requiresPlayer()) { blocked = true; break; }
                        }
                    }
                    if (!blocked) { nonPlayerPossible = true; break; }
                }
                if (nonPlayerPossible) {
                    ZERO_COUNT_PRESET_IDS_NON_PLAYER.add(preset.id);
                }
            }

            // 构建物品索引（原有逻辑）
            for (SlotCondition cond : preset.getAllSlotConditions()) {
                if (cond.itemId != null && !cond.itemId.isEmpty()
                        && (cond.tagId == null || cond.tagId.isEmpty())) {
                    ITEM_TO_PRESETS
                            .computeIfAbsent(cond.itemId, k -> new HashSet<>())
                            .add(preset.id);
                }
                else if (cond.tagId != null && !cond.tagId.isEmpty()) {
                    ResourceLocation tagRl = ResourceLocation.tryParse(cond.tagId);
                    if (tagRl != null) {
                        TagKey<Item> tagKey = TagKey.create(Registries.ITEM, tagRl);
                        BuiltInRegistries.ITEM.getTag(tagKey).ifPresent(tag -> {
                            for (Holder<Item> holder : tag) {
                                Item item = holder.value();
                                ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
                                if (itemId != null) {
                                    ITEM_TO_PRESETS
                                            .computeIfAbsent(itemId.toString(), k -> new HashSet<>())
                                            .add(preset.id);
                                }
                            }
                        });
                    }
                }
            }
        }
    }

    // 该条件是否需要每 20 tick 补评一次。组合条件要递归进去，否则被 composite 包一层就会漏掉
    private static boolean requiresPeriodicReeval(Condition cond) {
        if (cond instanceof EnvironmentCondition env) {
            // STRUCTURE 也在这里：快照哈希只含 blockY，横向跨结构边界时原料不变，不补评会滞后
            return "TIME".equals(env.field) || "ON_BLOCK".equals(env.field) || "STRUCTURE".equals(env.field);
        }
        // 区间条件一律补评：字段可能不在快照哈希里（时间、坐标精确值、速度……），
        // 即使在哈希里也是整数截断，边界带小数时不会触发重算
        if (cond instanceof RangeCondition) return true;
        if (cond instanceof CompositeCondition comp && comp.children != null) {
            for (Condition child : comp.children) {
                if (requiresPeriodicReeval(child)) return true;
            }
        }
        return false;
    }
}
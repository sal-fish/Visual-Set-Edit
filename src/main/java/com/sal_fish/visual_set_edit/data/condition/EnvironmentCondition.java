package com.sal_fish.visual_set_edit.data.condition;

import com.google.gson.annotations.Expose;
import com.sal_fish.visual_set_edit.api.ConditionFieldSpec;
import com.sal_fish.visual_set_edit.integration.IntegrationManager;
import com.sal_fish.visual_set_edit.util.ExpressionEvaluator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraftforge.registries.ForgeRegistries;

public class EnvironmentCondition extends Condition {
    @Expose public String field;
    @Expose public String comparator;
    @Expose public String value;
    // 仅 field=ON_BLOCK 使用：blockTagId 非空时优先于 blockId，两者都空表示任意非空气方块
    @Expose public String blockId;
    @Expose public String blockTagId;
    // 仅 field=STRUCTURE 使用：structureTagId 非空时优先于 structureId，两者都空表示任意结构
    @Expose public String structureId;
    @Expose public String structureTagId;

    public EnvironmentCondition() { this.type = "environment"; }

    @Override
    public boolean test(LivingEntity entity) {
        Level level = entity.level();
        BlockPos pos = entity.blockPosition();
        // value 含成对 %占位符% 时走表达式分支
        if (ExpressionEvaluator.looksLikeExpression(value)) {
            double target = ExpressionEvaluator.resolveThreshold(entity, value);
            return Double.isFinite(target) && testDynamic(entity, level, pos, target);
        }
        try {
        return switch (field) {
            case "LIGHT_SKY" -> compare(level.getBrightness(LightLayer.SKY, pos), comparator, Integer.parseInt(value));
            case "LIGHT_BLOCK" ->
                    compare(level.getBrightness(LightLayer.BLOCK, pos), comparator, Integer.parseInt(value));
            case "DIMENSION" -> level.dimension().location().toString().equals(value);
            case "BIOME" ->
                    level.getBiome(pos).unwrapKey().map(k -> k.location().toString().equals(value)).orElse(false);
            case "Y" -> compare(pos.getY(), comparator, Integer.parseInt(value));
            case "ON_BLOCK" -> isStandingOn(entity);
            case "STRUCTURE" -> isInStructure(entity);
            case "WEATHER" -> {
                boolean rain = level.isRaining();
                yield switch (value) {
                    case "RAIN" -> rain;
                    case "THUNDER" -> level.isThundering();
                    case "CLEAR" -> !rain;
                    default -> false;
                };
            }
            case "MOON_PHASE" -> compare(level.getMoonPhase(), comparator, Integer.parseInt(value));
            case "TIME" -> {
                int time = (int) (level.getDayTime() % 24000);
                yield compare(time, comparator, Integer.parseInt(value));
            }
            case "TEMPERATURE" -> {
                float temp = level.getBiome(pos).get().getBaseTemperature();
                yield compare((int) (temp * 100), comparator, Integer.parseInt(value));
            }
            case "L2H_CHUNK_DIFFICULTY" -> compare(IntegrationManager.getL2ChunkDifficulty(entity), comparator, Integer.parseInt(value));
            case "L2H_PLAYER_DIFFICULTY" -> compare(IntegrationManager.getL2PlayerDifficulty(entity), comparator, Integer.parseInt(value));
            default -> ConditionFieldRegistry.test("environment", entity, field, comparator, value);
        };
        } catch (NumberFormatException e) {
            return false;
        }
    }

    // 仅数值型字段
    private boolean testDynamic(LivingEntity entity, Level level, BlockPos pos, double target) {
        int t = (int) target;
        return switch (field) {
            case "LIGHT_SKY" -> compare(level.getBrightness(LightLayer.SKY, pos), comparator, t);
            case "LIGHT_BLOCK" -> compare(level.getBrightness(LightLayer.BLOCK, pos), comparator, t);
            case "Y" -> compare(pos.getY(), comparator, t);
            case "MOON_PHASE" -> compare(level.getMoonPhase(), comparator, t);
            case "TIME" -> compare((int) (level.getDayTime() % 24000), comparator, t);
            case "TEMPERATURE" -> compare((int) (level.getBiome(pos).get().getBaseTemperature() * 100), comparator, t);
            case "L2H_CHUNK_DIFFICULTY" -> compare(IntegrationManager.getL2ChunkDifficulty(entity), comparator, t);
            case "L2H_PLAYER_DIFFICULTY" -> compare(IntegrationManager.getL2PlayerDifficulty(entity), comparator, t);
            default -> ConditionFieldRegistry.testDynamic("environment", entity, field, comparator, t);
        };
    }

    private boolean compare(int actual, String comp, int val) {
        return switch (comp) {
            case "EQ" -> actual == val;
            case "GT" -> actual > val;
            case "LT" -> actual < val;
            case "GTE" -> actual >= val;
            case "LTE" -> actual <= val;
            case "NEQ" -> actual != val;
            default -> false;
        };
    }

    // 脚下方块：取 Entity.getOnPos()，半砖/雪层/台阶也能拿到实际支撑格，比 blockPosition().below() 准
    private boolean isStandingOn(LivingEntity entity) {
        // 必须着地：跳跃、下落途中不算站在方块上
        if (!entity.onGround()) return false;
        BlockPos pos = entity.getOnPos();
        BlockState state = entity.level().getBlockState(pos);

        // tag 优先，与 SlotCondition 口径一致
        if (blockTagId != null && !blockTagId.isBlank()) {
            ResourceLocation tagRl = ResourceLocation.tryParse(blockTagId.trim());
            if (tagRl == null) return false;
            return state.is(TagKey.create(Registries.BLOCK, tagRl));
        }
        if (blockId != null && !blockId.isBlank()) {
            ResourceLocation req = ResourceLocation.tryParse(blockId.trim());
            if (req == null) return false;
            Block block = ForgeRegistries.BLOCKS.getValue(req);
            return block != null && state.is(block);
        }
        // 两者都空 → 站在任意非空气方块上
        return !state.isAir();
    }

    // 结构内判定：结构数据只在服务端持有，客户端一律不成立
    private boolean isInStructure(LivingEntity entity) {
        if (!(entity.level() instanceof ServerLevel serverLevel)) return false;
        BlockPos pos = entity.blockPosition();
        // tag 优先，与脚下方块口径一致
        if (structureTagId != null && !structureTagId.isBlank()) {
            ResourceLocation tagRl = ResourceLocation.tryParse(structureTagId.trim());
            if (tagRl == null) return false;
            return serverLevel.structureManager()
                    .getStructureWithPieceAt(pos, TagKey.create(Registries.STRUCTURE, tagRl))
                    .isValid();
        }
        if (structureId != null && !structureId.isBlank()) {
            ResourceLocation id = ResourceLocation.tryParse(structureId.trim());
            if (id == null) return false;
            // 不在结构里时返回的是 StructureStart.INVALID_START 而非 null，必须用 isValid 判定
            return serverLevel.structureManager()
                    .getStructureWithPieceAt(pos, ResourceKey.create(Registries.STRUCTURE, id))
                    .isValid();
        }
        // 两者都空 → 处在任意结构内
        for (Structure structure : serverLevel.structureManager().getAllStructuresAt(pos).keySet()) {
            if (serverLevel.structureManager().getStructureWithPieceAt(pos, structure).isValid()) return true;
        }
        return false;
    }

    @Override
    public boolean requiresPlayer() {
        ConditionFieldSpec spec = ConditionFieldRegistry.get("environment", field);
        return spec != null && ConditionFieldRegistry.requiresPlayer(spec);
    }

    @Override
    public String getDisplayText() {
        String name = ConditionText.field("environment", field);

        // 脚下方块没有 comparator/value，走专用描述
        if ("ON_BLOCK".equals(field)) {
            if (blockTagId != null && !blockTagId.isBlank()) {
                String tag = blockTagId.trim();
                return ConditionText.tr("visual_set_edit.tooltip.cond.on_block.tag", "站在 #" + tag, tag);
            }
            if (blockId != null && !blockId.isBlank()) {
                String block = blockDisplayName(blockId);
                return ConditionText.tr("visual_set_edit.tooltip.cond.on_block", "站在 " + block, block);
            }
            return ConditionText.tr("visual_set_edit.tooltip.cond.on_block.any", "站在任意方块");
        }

        if ("STRUCTURE".equals(field)) {
            if (structureTagId != null && !structureTagId.isBlank()) {
                String tag = structureTagId.trim();
                return ConditionText.tr("visual_set_edit.tooltip.cond.structure.tag", "位于 #" + tag, tag);
            }
            if (structureId != null && !structureId.isBlank()) {
                String structure = ConditionText.entry("structure", structureId);
                return ConditionText.tr("visual_set_edit.tooltip.cond.structure", "位于 " + structure, structure);
            }
            return ConditionText.tr("visual_set_edit.tooltip.cond.structure.any", "位于任意结构");
        }

        // 外部注册的字段优先用注册方提供的描述，内置分支不覆盖它
        ConditionFieldSpec spec = ConditionFieldRegistry.get("environment", field);
        if (spec != null) return ConditionFieldRegistry.describe(spec, comparator, value);

        // 值本身是注册表 id 或固定档位的字段，按「字段: 值」显示，不再露出 EQ 这种原始枚举
        if ("DIMENSION".equals(field) || "BIOME".equals(field)) {
            String kind = "DIMENSION".equals(field) ? "dimension" : "biome";
            String valueText = ConditionText.entry(kind, value);
            return ConditionText.tr("visual_set_edit.tooltip.cond.named",
                    name + ": " + valueText, name, valueText);
        }
        if ("WEATHER".equals(field)) {
            String valueText = ConditionText.enumValue("weather", value == null ? "" : value.trim());
            return ConditionText.tr("visual_set_edit.tooltip.cond.named",
                    name + ": " + valueText, name, valueText);
        }
        // 月相是 0~7 的档位，等号比较时直接翻成月相名，其余比较符保留数值
        if ("MOON_PHASE".equals(field) && "EQ".equals(comparator)) {
            Integer phase = parseMoonPhase(value);
            if (phase != null) {
                String moon = ConditionText.tr("visual_set_edit.tooltip.cond.moon." + phase, null);
                if (moon != null) {
                    return ConditionText.tr("visual_set_edit.tooltip.cond.named",
                            name + ": " + moon, name, moon);
                }
            }
        }

        String val = value == null ? "" : value.trim();
        if (val.isEmpty()) return name;
        return name + " " + ConditionText.op(comparator) + " " + val;
    }

    // 月相档位：非数字或超出 0~7 返回 null，调用方退回数值显示
    private static Integer parseMoonPhase(String raw) {
        try {
            int phase = Integer.parseInt(raw == null ? "" : raw.trim());
            return phase >= 0 && phase <= 7 ? phase : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // 方块名走原版描述键，取不到时回退 id
    private static String blockDisplayName(String rawId) {
        if (rawId == null) return "";
        String trimmed = rawId.trim();
        if (trimmed.isEmpty()) return "";
        ResourceLocation id = ResourceLocation.tryParse(trimmed);
        if (id == null) return trimmed;
        Block block = ForgeRegistries.BLOCKS.getValue(id);
        return block != null
                ? Component.translatable(block.getDescriptionId()).getString()
                : id.toString();
    }
}
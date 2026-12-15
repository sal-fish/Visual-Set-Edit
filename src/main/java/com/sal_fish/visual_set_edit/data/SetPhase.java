package com.sal_fish.visual_set_edit.data;

import com.google.gson.annotations.Expose;
import com.sal_fish.visual_set_edit.config.PresetManager;
import com.sal_fish.visual_set_edit.data.condition.Condition;
import com.sal_fish.visual_set_edit.data.effect.EffectEntry;
import com.sal_fish.visual_set_edit.integration.IModIntegration;
import com.sal_fish.visual_set_edit.lang.Localizable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class SetPhase implements Localizable {
    @Expose public String translationKey;
    /** null = 老存档，按有没有键推断；false = 明确用纯文本 */
    @Expose public Boolean localized;
    @Expose public String fallbackName;
    @Expose public int requiredCount = 0;
    @Expose public List<SlotCondition> slotConditions = new ArrayList<>();
    @Expose public List<EffectEntry> effects = new ArrayList<>();
    @Expose public List<Condition> additionalConditions = new ArrayList<>();
    @Expose public boolean showTooltip = true; // 该阶段是否在套装 tooltip 中显示

    // 以下均为求值用缓存，由 initEffects() 置空后按需重建（transient，不进存档）

    // 槽位条件的求值顺序：带 NBT 规则的条件优先。稳定排序，等价于原来每次求值时现排一遍
    private transient List<SlotCondition> sortedSlotConditions;
    // 该阶段是否含 curios 槽位条件，避免每次求值都扫一遍条件表
    private transient boolean curiosSlotConditionChecked;
    private transient boolean hasCuriosSlotCondition;
    // 内容签名（整段 JSON）。"阶段内容是否变化"的比较复用它，避免每次比较都重新序列化
    private transient String contentSignature;

    public void initEffects() {
        for (EffectEntry effect : effects) {
            effect.initAfterLoad();
        }
        // 效果 initAfterLoad 可能改字段，缓存必须在它之后失效；下次取用时才重建
        sortedSlotConditions = null;
        curiosSlotConditionChecked = false;
        contentSignature = null;
    }

    // 求值用槽位条件顺序；slotConditions 数量变化时自动重建（GUI 增删条件后不必显式通知）
    public List<SlotCondition> getSortedSlotConditions() {
        List<SlotCondition> cached = sortedSlotConditions;
        if (cached != null && cached.size() == slotConditions.size()) return cached;

        List<SlotCondition> sorted = new ArrayList<>(slotConditions);
        sorted.sort(Comparator.comparingInt(cond -> (cond.nbtRule == NbtMatchRule.IGNORE) ? 1 : 0));
        cached = Collections.unmodifiableList(sorted);
        sortedSlotConditions = cached;
        return cached;
    }

    public boolean hasCuriosSlotCondition() {
        if (!curiosSlotConditionChecked) {
            boolean found = false;
            for (SlotCondition cond : slotConditions) {
                if (cond == null || cond.slot == null) continue;
                if (cond.slot.startsWith("curios:") || cond.slot.equals(IModIntegration.ANY_CURIOS_SLOT)) {
                    found = true;
                    break;
                }
            }
            hasCuriosSlotCondition = found;
            curiosSlotConditionChecked = true;
        }
        return hasCuriosSlotCondition;
    }

    // 整段内容签名。只在服务端"判断阶段内容有没有变"时用到，客户端不会触发
    public String contentSignature() {
        String sig = contentSignature;
        if (sig == null) {
            sig = PresetManager.GSON.toJson(this);
            contentSignature = sig;
        }
        return sig;
    }

    public void invalidateContentSignature() {
        contentSignature = null;
    }

    // ---- Localizable：阶段名可以走本地化键 ----

    @Override
    public String getPlainText() {
        return fallbackName;
    }

    @Override
    public void setPlainText(String text) {
        fallbackName = text;
    }

    @Override
    public String getTranslationKey() {
        return translationKey;
    }

    @Override
    public void setTranslationKey(String key) {
        translationKey = key;
    }

    @Override
    public Boolean getLocalizedFlag() {
        return localized;
    }

    @Override
    public void setLocalizedFlag(Boolean flag) {
        localized = flag;
    }
}

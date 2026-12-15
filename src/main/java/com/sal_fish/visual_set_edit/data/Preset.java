package com.sal_fish.visual_set_edit.data;

import com.google.gson.annotations.Expose;
import com.sal_fish.visual_set_edit.data.effect.EffectEntry;
import com.sal_fish.visual_set_edit.lang.Localizable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class Preset implements Localizable {
    @Expose public String id;
    @Expose public String translationKey;
    /** null = 老存档，按有没有键推断；false = 明确用纯文本 */
    @Expose public Boolean localized;
    @Expose public String fallbackName;
    @Expose public int tooltipColor = 0xFFAA00;
    @Expose public List<SetPhase> phases = new ArrayList<>();
    @Expose public boolean showTooltip = true;
    @Expose public List<String> customTooltipLines = new ArrayList<>();
    @Expose public List<String> backgroundStoryLines = new ArrayList<>();
    /** 背景故事整段的翻译键（老存档没有，= 纯文本） */
    @Expose public String backgroundStoryKey;
    /** null = 老存档，按有没有键推断 */
    @Expose public Boolean backgroundStoryLocalized;

    private transient List<SlotCondition> allSlots;

    // 背景故事整块算一条文本；transient，不进 JSON，懒建（Gson 走 Unsafe 时也不会是 null）
    private transient Localizable backgroundStory;

    /** 背景故事的可本地化视图：多行合成一段，按 \n 拆回去 */
    public Localizable backgroundStory() {
        if (backgroundStory == null) backgroundStory = new StoryText();
        return backgroundStory;
    }

    public void initAfterLoad() {
        allSlots = new ArrayList<>();
        for (SetPhase phase : phases) {
            allSlots.addAll(phase.slotConditions);
            phase.initEffects();
        }
    }

    public void resetAllUniqueIds() {
        for (SetPhase phase : phases) {
            for (EffectEntry effect : phase.effects) {
                effect.resetUniqueId();
            }
            // uniqueId 变了，内容签名必须重算，否则会被当成"内容未变"
            phase.invalidateContentSignature();
        }
    }

    public List<SlotCondition> getAllSlotConditions() {
        if (allSlots == null) initAfterLoad();
        return allSlots;
    }

    // ---- Localizable：套装名可以走本地化键 ----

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

    private final class StoryText implements Localizable {

        @Override
        public String getPlainText() {
            return backgroundStoryLines == null ? "" : String.join("\n", backgroundStoryLines);
        }

        @Override
        public void setPlainText(String text) {
            List<String> lines = new ArrayList<>();
            if (text != null && !text.isEmpty()) {
                lines.addAll(Arrays.asList(text.split("\n", -1)));
            }
            // 末尾空行没意义，去掉；中间的空行保留，可以在 tooltip 里留间距
            while (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) {
                lines.remove(lines.size() - 1);
            }
            backgroundStoryLines = lines;
        }

        @Override
        public String getTranslationKey() {
            return backgroundStoryKey;
        }

        @Override
        public void setTranslationKey(String key) {
            backgroundStoryKey = (key == null || key.isEmpty()) ? null : key;
        }

        @Override
        public Boolean getLocalizedFlag() {
            return backgroundStoryLocalized;
        }

        @Override
        public void setLocalizedFlag(Boolean flag) {
            backgroundStoryLocalized = flag;
        }
    }
}

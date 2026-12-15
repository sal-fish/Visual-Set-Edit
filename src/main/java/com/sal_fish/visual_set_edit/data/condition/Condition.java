package com.sal_fish.visual_set_edit.data.condition;

import com.google.gson.annotations.Expose;
import com.sal_fish.visual_set_edit.lang.Localizable;
import com.sal_fish.visual_set_edit.lang.VseLang;
import net.minecraft.world.entity.LivingEntity;

public abstract class Condition implements Localizable {
    @Expose public String type;
    @Expose public String customDisplayText = "";
    @Expose public String translationKey;
    /** null = 老存档，按有没有键推断；false = 明确用纯文本 */
    @Expose public Boolean localized;

    public abstract boolean test(LivingEntity entity);
    public abstract String getDisplayText();
    public boolean requiresPlayer() { return false; }

    public String getFinalDisplayText() {
        String custom = customDisplayText;
        String plain = (custom != null && !custom.isEmpty()) ? custom : getDisplayText();
        if (isLocalized()) {
            String key = translationKey;
            if (key != null && !key.isEmpty()) return VseLang.resolve(key, plain);
        }
        return plain;
    }

    // ---- Localizable：自定义描述可以走本地化键 ----

    @Override
    public String getPlainText() {
        return customDisplayText;
    }

    @Override
    public void setPlainText(String text) {
        customDisplayText = text;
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

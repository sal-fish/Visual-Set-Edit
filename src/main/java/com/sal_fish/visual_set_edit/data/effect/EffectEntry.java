package com.sal_fish.visual_set_edit.data.effect;

import com.google.gson.annotations.Expose;
import com.sal_fish.visual_set_edit.lang.Localizable;
import com.sal_fish.visual_set_edit.lang.VseLang;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.LivingEntity;

import java.util.Locale;

public abstract class EffectEntry implements Localizable {
    @Expose public String type;
    @Expose public String customDisplayText = "";
    @Expose public String translationKey;
    /** null = 老存档，按有没有键推断；false = 明确用纯文本 */
    @Expose public Boolean localized;
    @Expose public String customColor = "white";
    @Expose public boolean showPointer = true;

    public abstract void apply(LivingEntity entity);
    public abstract void remove(LivingEntity entity);
    public abstract String getDisplayText();

    // 被光环等容器内嵌时用：只保留载荷本身的简短描述，具体施加方式由容器决定
    public String getShortDisplayText() {
        return getDisplayText();
    }

    public void initAfterLoad() {}

    public void resetUniqueId() {}

    public String getFinalDisplayText() {
        // 老存档或手写 JSON 里 customDisplayText 可能是显式 null，tooltip 每帧都会走这里
        String custom = customDisplayText;
        String plain = (custom == null || custom.isEmpty()) ? getDisplayText() : custom;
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

    public TextColor getFinalColor() {
        return parseColor(customColor);
    }

    private static TextColor parseColor(String color) {
        if (color == null || color.isEmpty()) {
            return TextColor.fromLegacyFormat(ChatFormatting.GRAY);
        }

        // 优先尝试解析为 Hex 颜色（如 #FF0000）
        if (color.startsWith("#")) {
            TextColor hex = TextColor.parseColor(color).result().orElse(null);
            if (hex != null) return hex;
        }

        // 兼容原版颜色名称（如 white, gold）
        ChatFormatting formatting = ChatFormatting.getByName(color.toLowerCase(Locale.ROOT));
        if (formatting != null && formatting.getColor() != null) {
            return TextColor.fromLegacyFormat(formatting);
        }

        // 最后尝试直接解析（可能包含其他格式）
        TextColor parsed = TextColor.parseColor(color).result().orElse(null);
        if (parsed != null) return parsed;

        return TextColor.fromLegacyFormat(ChatFormatting.GRAY);
    }
}
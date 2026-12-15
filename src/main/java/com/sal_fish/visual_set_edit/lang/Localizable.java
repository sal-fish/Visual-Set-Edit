package com.sal_fish.visual_set_edit.lang;

/**
 * 一段可以"纯文本"或"本地化"显示的文本。
 * <p>
 * 纯文本直接读 plain；本地化读 translationKey，去 config/visual_set_edit/lang/*.json 里取译文，
 * 取不到就回退到 plain（再取不到回退到自动生成的描述）。
 */
public interface Localizable {

    String getPlainText();

    void setPlainText(String text);

    String getTranslationKey();

    void setTranslationKey(String key);

    /**
     * 显式的模式开关。null = 老存档，按"有没有键"推断，保持原有行为。
     */
    Boolean getLocalizedFlag();

    void setLocalizedFlag(Boolean flag);

    default boolean isLocalized() {
        Boolean flag = getLocalizedFlag();
        if (flag != null) return flag;
        String key = getTranslationKey();
        return key != null && !key.isEmpty();
    }

    default String displayText() {
        return VseLang.text(this);
    }
}

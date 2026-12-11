package com.sal_fish.visual_set_edit.lang;

/**
 * 编辑期的文本缓冲：编辑屏自己持有一份，保存时才写回数据对象，
 * 这样切换类型/重建界面不会丢内容。
 */
public class TextValue implements Localizable {

    public String plain = "";
    public String key;
    public Boolean localized;

    public static TextValue of(Localizable src) {
        TextValue v = new TextValue();
        v.loadFrom(src);
        return v;
    }

    public void loadFrom(Localizable src) {
        if (src == null) {
            plain = "";
            key = null;
            localized = null;
            return;
        }
        String p = src.getPlainText();
        plain = p != null ? p : "";
        key = src.getTranslationKey();
        localized = src.getLocalizedFlag();
    }

    public void applyTo(Localizable dst) {
        if (dst == null) return;
        dst.setPlainText(plain);
        dst.setTranslationKey(key);
        dst.setLocalizedFlag(localized);
    }

    @Override
    public String getPlainText() {
        return plain;
    }

    @Override
    public void setPlainText(String text) {
        plain = text;
    }

    @Override
    public String getTranslationKey() {
        return key;
    }

    @Override
    public void setTranslationKey(String k) {
        key = k;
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

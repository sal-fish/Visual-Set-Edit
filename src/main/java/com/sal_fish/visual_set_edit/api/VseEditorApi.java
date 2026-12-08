package com.sal_fish.visual_set_edit.api;

import com.sal_fish.visual_set_edit.gui.ConditionEditScreen;
import com.sal_fish.visual_set_edit.gui.ConditionEditorRegistry;
import com.sal_fish.visual_set_edit.gui.EffectEditScreen;
import com.sal_fish.visual_set_edit.gui.EffectEditorRegistry;

// 自定义编辑器的对外入口：外部 mod 注册效果/条件类型后，用它挂自己的编辑界面。
public final class VseEditorApi {

    private VseEditorApi() {}

    // 注册效果类型的自定义编辑器。
    // 必须在 VseApi.registerEffectType 之前调用：registerEffectType 会先占用该 id 的通用编辑器，
    // 先调它的话这里的注册会被忽略。
    public static void registerEffectEditor(String typeId, EffectEditorRegistry.Editor editor) {
        EffectEditorRegistry.register(typeId, editor);
    }

    // 注册条件类型的自定义编辑器。
    // 必须在 VseApi.registerConditionType 之前调用，原因同上。
    public static void registerConditionEditor(String typeId, ConditionEditorRegistry.Editor editor) {
        ConditionEditorRegistry.register(typeId, editor);
    }

    // 在效果编辑屏底部追加"保存"按钮；只能在 Editor.buildFields 内调用
    public static void saveEffectButton(EffectEditScreen screen, int centerX, int y, int totalWidth, int rowHeight) {
        screen.saveButton(centerX, y, totalWidth, rowHeight);
    }

    // 在条件编辑屏底部追加"保存"按钮；只能在 Editor.buildFields 内调用
    public static void saveConditionButton(ConditionEditScreen screen, int centerX, int y, int totalWidth, int rowHeight) {
        screen.saveButton(centerX, y, totalWidth, rowHeight);
    }

    // 追加"自定义显示文本 / 颜色 / 指针"三个字段，返回下一个可用的 y
    public static int buildEffectDisplayFields(EffectEditScreen screen, int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        return screen.buildCustomDisplayFields(centerX, y, totalWidth, rowHeight, spacing);
    }

    // 条件侧对应的显示字段，返回下一个可用的 y
    public static int buildConditionDisplayField(ConditionEditScreen screen, int centerX, int y, int totalWidth, int rowHeight, int spacing) {
        return screen.buildCustomDisplayField(centerX, y, totalWidth, rowHeight, spacing);
    }
}

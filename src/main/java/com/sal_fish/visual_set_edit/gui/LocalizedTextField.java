package com.sal_fish.visual_set_edit.gui;

import com.sal_fish.visual_set_edit.lang.Localizable;
import com.sal_fish.visual_set_edit.lang.VseLang;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 「模式 | 文本 | 语言」的输入控件。
 * <p>
 * 左边 CycleButton 在「纯文本 / 本地化」之间切换；本地化时出现第二个 CycleButton，
 * 在「键 / en_us / zh_cn / ...」之间切换，编辑区内容跟着换成该模式下的值。
 * <p>
 * 两种排布共用同一套状态机：
 * <ul>
 *   <li>默认（INLINE）：一行里「模式 | 单行框 | 语言」</li>
 *   <li>{@link #stacked}：上一行两个按钮，下一行整块多行框</li>
 * </ul>
 * 所有输入即时写进目标对象（或 VseLang 的 pending 缓冲），所以重建界面不会丢内容。
 * 译文只在「保存到服务器」时落盘。
 * <p>
 * 切换模式/语言不重建整屏，只改这几个控件自己的状态：重建会丢掉焦点和滚动位置，
 * 还会把点击事件里正在用的控件对象换掉。
 */
public class LocalizedTextField {

    public static final String MODE_TEXT = "TEXT";
    public static final String MODE_LOCALE = "LOCALE";
    /** 语言下拉里的伪语言：编辑键名本身 */
    public static final String SUB_KEY = "_KEY";

    private static final int MODE_WIDTH = 58;
    private static final int LOCALE_WIDTH = 68;
    private static final int GAP = 2;
    private static final int ROW_HEIGHT = 20;

    /** 编辑控件抽象：单行 EditBox 与多行 TextArea 共用同一套模式/语言逻辑 */
    public interface Editor {
        AbstractWidget widget();

        String getValue();

        void setValue(String value);

        void setResponder(Consumer<String> responder);
    }

    public interface EditorFactory {
        Editor create(Font font, int x, int y, int width, int height, Component narration);
    }

    private final Consumer<AbstractWidget> adder;
    private final Localizable target;
    private final String kind;
    private final Component label;
    private final EditorFactory factory;

    private String mode;
    private String sub;

    private Editor edit;
    private CycleButton<String> modeButton;
    private CycleButton<String> localeButton;

    /**
     * @param target 被编辑的对象，编辑即时生效
     * @param kind   自动生成键时的类型前缀（preset / phase / slot / cond / effect）
     */
    public LocalizedTextField(Consumer<AbstractWidget> adder, Localizable target, String kind, Component label) {
        this(adder, target, kind, label, LocalizedTextField::editBox);
    }

    private LocalizedTextField(Consumer<AbstractWidget> adder, Localizable target, String kind, Component label,
                                EditorFactory factory) {
        this.adder = adder;
        this.target = target;
        this.kind = kind;
        this.label = label;
        this.factory = factory;
        this.mode = target.isLocalized() ? MODE_LOCALE : MODE_TEXT;
        this.sub = SUB_KEY;
    }

    /** 多行版：上一行两个按钮，下一行整块文本区 */
    public static LocalizedTextField stacked(Consumer<AbstractWidget> adder, Localizable target, String kind,
                                             Component label) {
        return new LocalizedTextField(adder, target, kind, label, LocalizedTextField::textArea);
    }

    /** 画在 (centerX-totalWidth/2, y)，返回下一行的 y */
    public int build(Font font, int centerX, int y, int totalWidth, int rowHeight) {
        int x = centerX - totalWidth / 2;
        int editWidth = Math.max(40, totalWidth - MODE_WIDTH - LOCALE_WIDTH - GAP * 2);

        buildButtons(x, y, totalWidth, rowHeight);
        edit = factory.create(font, x + MODE_WIDTH + GAP, y, editWidth, rowHeight, label);
        bindEditor();

        return y + rowHeight;
    }

    /** 多行排布：按钮占一行，编辑区占下面 editorHeight 高；返回编辑区底部的 y */
    public int buildStacked(Font font, int x, int y, int totalWidth, int editorHeight) {
        buildButtons(x, y, totalWidth, ROW_HEIGHT);

        int editorY = y + ROW_HEIGHT + GAP * 2;
        edit = factory.create(font, x, editorY, totalWidth, editorHeight, label);
        bindEditor();

        return editorY + editorHeight;
    }

    /** 多行版的实际控件；单行排布下返回 null */
    public TextArea area() {
        return edit != null && edit.widget() instanceof TextArea area ? area : null;
    }

    /** 把编辑区的内容再写一遍（部分按钮会先调它再切屏，保证不漏） */
    public void commit() {
        if (edit != null) onEdited(edit.getValue());
    }

    public String getValue() {
        return edit != null ? edit.getValue() : currentValue();
    }

    // ---------------------------------------------------------------- 构建

    private void buildButtons(int x, int y, int totalWidth, int rowHeight) {
        modeButton = CycleButton.<String>builder(m -> Component.translatable("visual_set_edit.gui.localized.mode." + m))
                .withValues(MODE_TEXT, MODE_LOCALE)
                .displayOnlyValue()
                .withInitialValue(mode)
                .create(x, y, MODE_WIDTH, rowHeight,
                        Component.translatable("visual_set_edit.gui.localized.mode"),
                        (btn, value) -> switchMode(value));
        adder.accept(modeButton);

        List<String> subs = new ArrayList<>();
        subs.add(SUB_KEY);
        subs.addAll(VseLang.locales());
        if (!subs.contains(sub)) sub = SUB_KEY;
        localeButton = CycleButton.<String>builder(this::subLabel)
                .withValues(subs.toArray(new String[0]))
                .displayOnlyValue()
                .withInitialValue(sub)
                .create(x + totalWidth - LOCALE_WIDTH, y, LOCALE_WIDTH, rowHeight,
                        Component.translatable("visual_set_edit.gui.localized.locale"),
                        (btn, value) -> switchLocale(value));
        localeButton.visible = MODE_LOCALE.equals(mode);
        adder.accept(localeButton);
    }

    // 先灌值再挂 responder，避免初始化时触发一次写回
    private void bindEditor() {
        edit.setValue(currentValue());
        edit.setResponder(this::onEdited);
        adder.accept(edit.widget());
    }

    // ---------------------------------------------------------------- 模式切换

    private void switchMode(String value) {
        if (MODE_LOCALE.equals(value)) {
            // 先把纯文本存住，切回纯文本时还在
            target.setPlainText(currentValue());
            ensureKey();
            target.setLocalizedFlag(Boolean.TRUE);
            mode = MODE_LOCALE;
            sub = SUB_KEY;
        } else {
            target.setLocalizedFlag(Boolean.FALSE);
            mode = MODE_TEXT;
        }
        applyState();
    }

    private void switchLocale(String value) {
        ensureKey(); // 没键就没法写译文，先补一个
        sub = value;
        applyState();
    }

    /** 只改控件自身状态，不重建整屏 */
    private void applyState() {
        if (localeButton != null) {
            localeButton.visible = MODE_LOCALE.equals(mode);
            if (localeButton.visible) localeButton.setValue(sub);
        }
        if (edit != null) edit.setValue(currentValue());
    }

    /** 当前模式/语言下应显示的内容 */
    private String currentValue() {
        if (MODE_TEXT.equals(mode)) {
            String plain = target.getPlainText();
            return plain == null ? "" : plain;
        }
        String key = target.getTranslationKey();
        if (key == null || key.isEmpty()) return "";
        if (SUB_KEY.equals(sub)) return key;
        String text = VseLang.get(sub, key);
        return text == null ? "" : text;
    }

    private void onEdited(String text) {
        if (MODE_TEXT.equals(mode)) {
            target.setPlainText(text);
            return;
        }
        String key = target.getTranslationKey();
        if (key == null || key.isEmpty()) return;

        if (SUB_KEY.equals(sub)) {
            // 键名留空没有意义：不写回，空着等用户重新输
            String trimmed = text.trim();
            if (!trimmed.isEmpty()) target.setTranslationKey(trimmed);
            return;
        }
        VseLang.set(sub, key, text);
    }

    /** 没填键就自动生成一个，之后一直沿用 */
    private String ensureKey() {
        String key = target.getTranslationKey();
        if (key == null || key.isEmpty()) {
            key = VseLang.generateKey(kind);
            target.setTranslationKey(key);
        }
        return key;
    }

    private Component subLabel(String value) {
        if (SUB_KEY.equals(value)) {
            return Component.translatable("visual_set_edit.gui.localized.key");
        }
        return Component.literal(value);
    }

    // ---------------------------------------------------------------- 两种编辑控件

    private static Editor editBox(Font font, int x, int y, int width, int height, Component narration) {
        EditBox box = new EditBox(font, x, y, width, height, narration);
        box.setMaxLength(5201314);
        return new EditBoxEditor(box);
    }

    private static Editor textArea(Font font, int x, int y, int width, int height, Component narration) {
        return new TextArea(font, x, y, width, height, narration);
    }

    private static final class EditBoxEditor implements Editor {
        private final EditBox box;

        private EditBoxEditor(EditBox box) {
            this.box = box;
        }

        @Override
        public AbstractWidget widget() {
            return box;
        }

        @Override
        public String getValue() {
            return box.getValue();
        }

        @Override
        public void setValue(String value) {
            box.setValue(value);
        }

        @Override
        public void setResponder(Consumer<String> responder) {
            box.setResponder(responder);
        }
    }
}
